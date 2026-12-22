package com.example.data.util

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteBlockCodec
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.QuestionAttemptEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class BackupRestoreMode {
    ADD_TO_EXISTING,
    REPLACE
}

data class BackupArchiveInfo(
    val entryCount: Int,
    val hasDatabase: Boolean,
    val archiveSizeBytes: Long = 0L,
    val createdAt: Long? = null,
    val subjectCount: Int = 0,
    val topicCount: Int = 0,
    val questionCount: Int = 0,
    val noteCount: Int = 0,
    val documentCount: Int = 0,
    val paperCount: Int = 0,
    val dbVersion: Int = AppDatabase.DATABASE_VERSION,
    val appVersionCode: Int = BuildConfig.VERSION_CODE,
    val formatVersion: Int = BackupManager.CURRENT_FORMAT_VERSION,
    val hasManifest: Boolean = false,
    val uncompressedEstimateBytes: Long = 0L
) {
    fun totalNotesAndPdfsCount(): Int = noteCount + documentCount
}

class InsufficientStorageException(val checkResult: LowStorageCheckResult) :
    IllegalStateException(checkResult.buildMessage())

object BackupManager {

    const val CURRENT_FORMAT_VERSION = 2
    private val PRECOMPRESSED_EXTENSIONS = setOf("webp", "jpg", "jpeg", "png", "pdf", "zip")
    private const val AUTO_BACKUP_PREFIX = "studyvault_auto_backup_"
    private const val DATABASE_ENTRY_PATH = "database/study_vault.db"
    private const val MANIFEST_ENTRY_PATH = "backup_manifest.json"
    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    /**
     * Exports the local SQLite database, manifest metadata, and all question/answer images & note attachments
     * into a .zip archive. Already-compressed media (WebP, JPEG, PNG, PDF) is written with
     * ZipEntry.STORED to avoid double-compressing and bloating backup size/CPU time.
     */
    fun exportBackup(
        context: Context,
        destinationUri: Uri,
        updateBackupPrefs: Boolean = true
    ): Result<Int> {
        return runCatching {
            val estimatedBytes = StorageManager.estimateVaultBackupBytes(context)
            val spaceCheck = StorageManager.checkFreeSpace(context, estimatedBytes)
            if (!spaceCheck.hasEnoughSpace) {
                throw InsufficientStorageException(spaceCheck)
            }

            val outputStream = context.contentResolver.openOutputStream(destinationUri)
                ?: throw IllegalStateException("Could not open destination stream")

            val entryCount = outputStream.use { out ->
                exportBackupToStream(context, out)
            }

            if (updateBackupPrefs) {
                BackupPreferences.markBackupSucceeded(context)
            }
            entryCount
        }
    }

    /**
     * Writes an automatic .zip backup into a user-selected SAF folder ([treeUri])
     * and keeps only the last 3 automatic backup archives in that folder.
     */
    fun exportAutoBackupToTree(context: Context, treeUri: Uri): Result<Int> {
        return runCatching {
            val estimatedBytes = StorageManager.estimateVaultBackupBytes(context)
            val spaceCheck = StorageManager.checkFreeSpace(context, estimatedBytes)
            if (!spaceCheck.hasEnoughSpace) {
                throw InsufficientStorageException(spaceCheck)
            }

            val resolver = context.contentResolver
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "$AUTO_BACKUP_PREFIX$timestamp.zip"

            val createdDocUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                "application/zip",
                fileName
            ) ?: throw IllegalStateException("Could not create backup file in selected folder")

            val entryCount = try {
                resolver.openOutputStream(createdDocUri)?.use { out ->
                    exportBackupToStream(context, out)
                } ?: throw IllegalStateException("Could not write to backup file")
            } catch (t: Throwable) {
                runCatching { DocumentsContract.deleteDocument(resolver, createdDocUri) }
                throw t
            }

            BackupPreferences.markBackupSucceeded(context)
            pruneAutoBackupsInTree(context, treeUri)
            entryCount
        }
    }

    private fun pruneAutoBackupsInTree(context: Context, treeUri: Uri) {
        runCatching {
            val resolver = context.contentResolver
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            data class DocItem(val docId: String, val name: String, val modified: Long)
            val backups = mutableListOf<DocItem>()

            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val modified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    if (docId != null && name != null &&
                        name.startsWith(AUTO_BACKUP_PREFIX) &&
                        name.endsWith(".zip", ignoreCase = true)
                    ) {
                        backups.add(DocItem(docId, name, modified))
                    }
                }
            }

            if (backups.size > BackupPreferences.MAX_AUTO_BACKUP_FILES) {
                val sortedNewestFirst = backups.sortedWith(
                    compareByDescending<DocItem> { it.name }.thenByDescending { it.modified }
                )
                sortedNewestFirst.drop(BackupPreferences.MAX_AUTO_BACKUP_FILES).forEach { old ->
                    val oldUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, old.docId)
                    runCatching { DocumentsContract.deleteDocument(resolver, oldUri) }
                }
            }
        }
    }

    fun resolveTreeFolderDisplayName(context: Context, treeUri: Uri): String {
        return runCatching {
            val resolver = context.contentResolver
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            resolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return@runCatching name
                    }
                }
                null
            } ?: treeDocId.substringAfterLast(':', treeDocId).ifBlank { "Selected Folder" }
        }.getOrDefault("Selected Folder")
    }

    private fun exportBackupToStream(context: Context, outputStream: OutputStream): Int {
        var subjectCount = 0
        var topicCount = 0
        var questionCount = 0
        var noteCount = 0
        var documentCount = 0
        var paperCount = 0

        val tempSnapshotDb = File(context.cacheDir, "backup_snapshot_${System.currentTimeMillis()}.db")
        var snapshotReady = false
        var snapshotHasWal = false
        try {
            val db = AppDatabase.getInstance(context)
            val writable = db.openHelper.writableDatabase
            try {
                writable.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                    cursor.moveToFirst()
                }
            } catch (_: Throwable) {
            }
            subjectCount = queryActiveCount(writable, "subjects")
            topicCount = queryActiveCount(writable, "topics")
            questionCount = queryActiveCount(writable, "questions")
            noteCount = queryActiveCount(writable, "notes")
            documentCount = queryActiveCount(writable, "note_documents")
            paperCount = queryActiveCount(writable, "papers")

            snapshotReady = try {
                if (tempSnapshotDb.exists()) tempSnapshotDb.delete()
                writable.execSQL("VACUUM INTO ?", arrayOf<Any>(tempSnapshotDb.absolutePath))
                tempSnapshotDb.exists() && tempSnapshotDb.length() > 0L
            } catch (_: Throwable) {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        var entryCount = 0
        try {
            ZipOutputStream(outputStream).use { zipOut ->
                // 0. Pack manifest JSON
                val manifestJson = JSONObject().apply {
                    put("formatVersion", CURRENT_FORMAT_VERSION)
                    put("appVersionCode", BuildConfig.VERSION_CODE)
                    put("dbVersion", AppDatabase.DATABASE_VERSION)
                    put("createdAt", System.currentTimeMillis())
                    put("subjectCount", subjectCount)
                    put("topicCount", topicCount)
                    put("questionCount", questionCount)
                    put("noteCount", noteCount)
                    put("documentCount", documentCount)
                    put("paperCount", paperCount)
                }.toString(2).toByteArray(Charsets.UTF_8)

                val manifestEntry = ZipEntry(MANIFEST_ENTRY_PATH).apply {
                    method = ZipEntry.DEFLATED
                }
                zipOut.putNextEntry(manifestEntry)
                zipOut.write(manifestJson)
                zipOut.closeEntry()
                entryCount++

                // 1. Pack database file (DEFLATED)
                val dbFile = context.getDatabasePath("study_vault.db")
                val dbSourceFile = if (snapshotReady) tempSnapshotDb else dbFile
                if (dbSourceFile.exists()) {
                    addFileToZip(zipOut, dbSourceFile, DATABASE_ENTRY_PATH)
                    entryCount++
                }

                if (!snapshotReady) {
                    val walFile = File(dbFile.parentFile, "study_vault.db-wal")
                    if (walFile.exists() && walFile.length() > 0L) {
                        addFileToZip(zipOut, walFile, "database/study_vault.db-wal")
                        entryCount++
                        snapshotHasWal = true
                    }
                }

            // 2. Pack cropped images & embedded media directories
            val imagesDir = File(context.filesDir, "question_vault")
            if (imagesDir.exists() && imagesDir.isDirectory) {
                imagesDir.listFiles()?.forEach { imageFile ->
                    if (imageFile.isFile) {
                        addFileToZip(zipOut, imageFile, "images/${imageFile.name}")
                        entryCount++
                    }
                }
            }
            val embeddedDir = File(context.filesDir, "embedded_media")
            if (embeddedDir.exists() && embeddedDir.isDirectory) {
                embeddedDir.listFiles()?.forEach { mediaFile ->
                    if (mediaFile.isFile) {
                        addFileToZip(zipOut, mediaFile, "embedded_media/${mediaFile.name}")
                        entryCount++
                    }
                }
            }

            // 3. Pack note attachments & PDFs directory (STORED for .pdf/.webp/.jpg/.png)
            val noteAttachmentsDir = File(context.filesDir, "note_attachments")
            if (noteAttachmentsDir.exists() && noteAttachmentsDir.isDirectory) {
                noteAttachmentsDir.listFiles()?.forEach { attachmentFile ->
                    if (attachmentFile.isFile) {
                        addFileToZip(zipOut, attachmentFile, "note_attachments/${attachmentFile.name}")
                        entryCount++
                    }
                }
            }

            // 3b. Pack written note pictures directory (STORED for .jpg/.webp/.png)
            val notePicturesDir = File(context.filesDir, NotePictureStorage.NOTE_PICTURES_DIR)
            if (notePicturesDir.exists() && notePicturesDir.isDirectory) {
                notePicturesDir.listFiles()?.forEach { picFile ->
                    if (picFile.isFile) {
                        addFileToZip(
                            zipOut,
                            picFile,
                            "${NotePictureStorage.NOTE_PICTURES_DIR}/${picFile.name}"
                        )
                        entryCount++
                    }
                }
            }

            // 3c. Pack reference sheets directory (STORED for .jpg/.webp/.png)
            val refSheetsDir = File(context.filesDir, ReferenceSheetStorage.REFERENCE_SHEETS_DIR)
            if (refSheetsDir.exists() && refSheetsDir.isDirectory) {
                refSheetsDir.listFiles()?.forEach { sheetFile ->
                    if (sheetFile.isFile) {
                        addFileToZip(
                            zipOut,
                            sheetFile,
                            "${ReferenceSheetStorage.REFERENCE_SHEETS_DIR}/${sheetFile.name}"
                        )
                        entryCount++
                    }
                }
            }

            // 4. Pack PDF cover thumbnails directory (STORED for .webp)
            val noteCoversDir = File(context.filesDir, "note_covers")
            if (noteCoversDir.exists() && noteCoversDir.isDirectory) {
                noteCoversDir.listFiles()?.forEach { coverFile ->
                    if (coverFile.isFile) {
                        addFileToZip(zipOut, coverFile, "note_covers/${coverFile.name}")
                        entryCount++
                    }
                }
            }

            // 5. Pack full exam papers & paper cover thumbnails
            val papersDir = File(context.filesDir, "papers")
            if (papersDir.exists() && papersDir.isDirectory) {
                papersDir.listFiles()?.forEach { paperFile ->
                    if (paperFile.isFile) {
                        addFileToZip(zipOut, paperFile, "papers/${paperFile.name}")
                        entryCount++
                    }
                }
            }
                val paperCoversDir = File(context.filesDir, "paper_covers")
                if (paperCoversDir.exists() && paperCoversDir.isDirectory) {
                    paperCoversDir.listFiles()?.forEach { coverFile ->
                        if (coverFile.isFile) {
                            addFileToZip(zipOut, coverFile, "paper_covers/${coverFile.name}")
                            entryCount++
                        }
                    }
                }
            }
        } finally {
            runCatching { tempSnapshotDb.delete() }
        }
        return entryCount
    }

    private fun queryActiveCount(db: androidx.sqlite.db.SupportSQLiteDatabase, table: String): Int {
        return runCatching {
            val hasDeletedAt = hasColumn(db, table, "deletedAt")
            val sql = if (hasDeletedAt) {
                "SELECT COUNT(*) FROM `$table` WHERE `deletedAt` IS NULL"
            } else {
                "SELECT COUNT(*) FROM `$table`"
            }
            db.query(sql).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        }.getOrDefault(0)
    }

    private fun hasColumn(db: androidx.sqlite.db.SupportSQLiteDatabase, table: String, column: String): Boolean {
        return runCatching {
            db.query("PRAGMA table_info(`$table`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (nameIdx >= 0 && c.getString(nameIdx) == column) return true
                }
            }
            false
        }.getOrDefault(false)
    }

    private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean {
        return runCatching {
            db.rawQuery("PRAGMA table_info(`$table`)", null).use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (nameIdx >= 0 && c.getString(nameIdx) == column) return true
                }
            }
            false
        }.getOrDefault(false)
    }

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean {
        return runCatching {
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                arrayOf(table)
            ).use { c -> c.moveToFirst() }
        }.getOrDefault(false)
    }

    /**
     * Copies [sourceUri] to a temporary staging file in cache and validates:
     * 1) Valid .zip archive with `database/study_vault.db`
     * 2) Valid readable SQLite database & manifest metadata
     * 3) Created by a compatible format/database/app version (rejects newer versions cleanly)
     * Returns counts (subjects, topics, questions, notes, pdfs), archive size, and backup date.
     */
    fun inspectBackupArchive(context: Context, sourceUri: Uri): Result<BackupArchiveInfo> {
        val tempArchive = File(context.cacheDir, "inspect_backup_${System.currentTimeMillis()}.zip")
        val tempDbDir = File(context.cacheDir, "inspect_db_${System.currentTimeMillis()}").apply { mkdirs() }
        return try {
            runCatching {
                val input = context.contentResolver.openInputStream(sourceUri)
                    ?: throw IllegalStateException("Could not open backup file.")
                input.use { src ->
                    FileOutputStream(tempArchive).use { out ->
                        src.copyTo(out)
                        out.fd.sync()
                    }
                }
                if (!tempArchive.exists() || tempArchive.length() <= 0L) {
                    throw IllegalArgumentException("Selected backup file is empty.")
                }
                inspectStagedArchive(tempArchive, tempDbDir)
            }
        } finally {
            runCatching { tempArchive.delete() }
            deleteRecursively(tempDbDir)
        }
    }

    private fun inspectStagedArchive(archiveFile: File, tempDbDir: File): BackupArchiveInfo {
        var hasDb = false
        var entryCount = 0
        var uncompressedTotal = 0L
        var manifestJsonText: String? = null
        var dbZipTimestamp: Long? = null
        val stagedDbFile = File(tempDbDir, "study_vault.db")
        val stagedWalFile = File(tempDbDir, "study_vault.db-wal")
        val stagedShmFile = File(tempDbDir, "study_vault.db-shm")

        ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zipIn ->
            var entry: ZipEntry? = zipIn.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entryCount++
                    if (entry.size > 0L) {
                        uncompressedTotal += entry.size
                    }
                    when (entry.name) {
                        MANIFEST_ENTRY_PATH -> {
                            manifestJsonText = zipIn.readBytes().toString(Charsets.UTF_8)
                        }
                        DATABASE_ENTRY_PATH -> {
                            hasDb = true
                            if (entry.time > 0L) dbZipTimestamp = entry.time
                            FileOutputStream(stagedDbFile).use { out ->
                                zipIn.copyTo(out)
                                out.fd.sync()
                            }
                        }
                        "database/study_vault.db-wal" -> {
                            FileOutputStream(stagedWalFile).use { out ->
                                zipIn.copyTo(out)
                                out.fd.sync()
                            }
                            if (stagedWalFile.length() == 0L) {
                                stagedWalFile.delete()
                            }
                        }
                        "database/study_vault.db-shm" -> {
                            // Never unpack volatile -shm files; SQLite rebuilds them if a non-empty WAL exists
                            stagedShmFile.delete()
                        }
                    }
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }

        if (entryCount == 0 || !hasDb || !stagedDbFile.exists() || stagedDbFile.length() < 100L) {
            throw IllegalArgumentException(
                "Selected file is not a valid StudyVault backup archive (missing database)."
            )
        }

        // Verify valid SQLite header
        val header = ByteArray(16)
        val readLen = FileInputStream(stagedDbFile).use { it.read(header) }
        if (readLen < 16 || !header.contentEquals(SQLITE_MAGIC)) {
            throw IllegalArgumentException(
                "The backup database inside this file appears damaged or unreadable."
            )
        }

        val manifestObj = manifestJsonText?.let { raw ->
            runCatching { JSONObject(raw) }.getOrNull()
        }

        var dbVersion = manifestObj?.optInt("dbVersion", -1) ?: -1
        val formatVersion = manifestObj?.optInt("formatVersion", 1) ?: 1
        val appVersionCode = manifestObj?.optInt("appVersionCode", 1) ?: 1
        var createdAt = manifestObj?.let {
            if (it.has("createdAt") && !it.isNull("createdAt")) it.optLong("createdAt") else null
        } ?: dbZipTimestamp

        var subjectCount = manifestObj?.optInt("subjectCount", -1) ?: -1
        var topicCount = manifestObj?.optInt("topicCount", -1) ?: -1
        var questionCount = manifestObj?.optInt("questionCount", -1) ?: -1
        var noteCount = manifestObj?.optInt("noteCount", -1) ?: -1
        var documentCount = manifestObj?.optInt("documentCount", -1) ?: -1
        var paperCount = manifestObj?.optInt("paperCount", -1) ?: -1

        // Open staged DB read-only to confirm DB version & counts directly
        val sqliteDb = try {
            SQLiteDatabase.openDatabase(
                stagedDbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
        } catch (t: Throwable) {
            throw IllegalArgumentException(
                "Could not open the StudyVault database inside this backup (${t.localizedMessage ?: "damaged file"})."
            )
        }

        try {
            val actualDbVersion = sqliteDb.version
            if (dbVersion <= 0) {
                dbVersion = actualDbVersion
            } else if (actualDbVersion > dbVersion) {
                dbVersion = actualDbVersion
            }

            if (formatVersion > CURRENT_FORMAT_VERSION ||
                dbVersion > AppDatabase.DATABASE_VERSION ||
                appVersionCode > BuildConfig.VERSION_CODE
            ) {
                throw IllegalArgumentException(
                    "This backup was created by a newer version of StudyVault (Database v$dbVersion). Update the app before restoring. Your existing data was not changed."
                )
            }

            if (!tableExists(sqliteDb, "subjects") || !tableExists(sqliteDb, "questions")) {
                throw IllegalArgumentException(
                    "Selected backup does not contain valid StudyVault tables. Your existing data was not changed."
                )
            }

            if (subjectCount < 0) subjectCount = queryActiveCountSqlite(sqliteDb, "subjects")
            if (topicCount < 0) topicCount = queryActiveCountSqlite(sqliteDb, "topics")
            if (questionCount < 0) questionCount = queryActiveCountSqlite(sqliteDb, "questions")
            if (noteCount < 0) noteCount = queryActiveCountSqlite(sqliteDb, "notes")
            if (documentCount < 0) {
                documentCount = if (tableExists(sqliteDb, "note_documents")) {
                    queryActiveCountSqlite(sqliteDb, "note_documents")
                } else 0
            }
            if (paperCount < 0) {
                paperCount = if (tableExists(sqliteDb, "papers")) {
                    queryActiveCountSqlite(sqliteDb, "papers")
                } else 0
            }
            if (createdAt == null || createdAt <= 0L) {
                createdAt = archiveFile.lastModified().takeIf { it > 0L }
            }
        } finally {
            runCatching { sqliteDb.close() }
        }

        return BackupArchiveInfo(
            entryCount = entryCount,
            hasDatabase = true,
            archiveSizeBytes = archiveFile.length(),
            createdAt = createdAt,
            subjectCount = subjectCount.coerceAtLeast(0),
            topicCount = topicCount.coerceAtLeast(0),
            questionCount = questionCount.coerceAtLeast(0),
            noteCount = noteCount.coerceAtLeast(0),
            documentCount = documentCount.coerceAtLeast(0),
            paperCount = paperCount.coerceAtLeast(0),
            dbVersion = dbVersion.coerceAtLeast(1),
            appVersionCode = appVersionCode.coerceAtLeast(1),
            formatVersion = formatVersion,
            hasManifest = manifestObj != null,
            uncompressedEstimateBytes = uncompressedTotal.coerceAtLeast(archiveFile.length())
        )
    }

    private fun queryActiveCountSqlite(db: SQLiteDatabase, table: String): Int {
        if (!tableExists(db, table)) return 0
        return runCatching {
            val hasDeletedAt = hasColumn(db, table, "deletedAt")
            val sql = if (hasDeletedAt) {
                "SELECT COUNT(*) FROM `$table` WHERE `deletedAt` IS NULL"
            } else {
                "SELECT COUNT(*) FROM `$table`"
            }
            db.rawQuery(sql, null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        }.getOrDefault(0)
    }

    /**
     * Imports and restores the database, question images, and note attachments from a .zip backup archive.
     * Supports:
     * - [BackupRestoreMode.REPLACE]: validates first, saves local safety copy (`before_restore_*.zip`),
     *   unpacks and verifies migration, and rolls back if verification fails.
     * - [BackupRestoreMode.ADD_TO_EXISTING]: validates first, copies media files under collision-safe
     *   names, and inserts remapped rows into the live Room database in a single atomic transaction
     *   without touching existing subjects/topics/questions/notes.
     */
    fun importBackup(
        context: Context,
        sourceUri: Uri,
        mode: BackupRestoreMode = BackupRestoreMode.REPLACE,
        createSafetyCopy: Boolean = true,
        onProgress: (message: String, fraction: Float?) -> Unit = { _, _ -> }
    ): Result<Int> {
        val tempArchive = File(context.cacheDir, "restore_stage_${System.currentTimeMillis()}.zip")
        val tempInspectDir = File(context.cacheDir, "restore_inspect_${System.currentTimeMillis()}").apply { mkdirs() }
        val newlyCreatedFiles = mutableListOf<File>()

        return try {
            runCatching {
                onProgress("Reading backup file...", 0.1f)
                val inputStream = context.contentResolver.openInputStream(sourceUri)
                    ?: throw IllegalStateException("Could not open source backup stream")
                inputStream.use { input ->
                    FileOutputStream(tempArchive).use { out ->
                        input.copyTo(out)
                        out.fd.sync()
                    }
                }

                onProgress("Checking backup compatibility...", 0.25f)
                val archiveInfo = inspectStagedArchive(tempArchive, tempInspectDir)

                // Low-storage pre-check (~2x estimated extracted size)
                val spaceCheck = StorageManager.checkFreeSpace(
                    context = context,
                    estimatedBytes = archiveInfo.uncompressedEstimateBytes
                )
                if (!spaceCheck.hasEnoughSpace) {
                    throw InsufficientStorageException(spaceCheck)
                }

                when (mode) {
                    BackupRestoreMode.ADD_TO_EXISTING -> {
                        importMergeIntoExisting(
                            context = context,
                            tempArchive = tempArchive,
                            tempStageDir = tempInspectDir,
                            newlyCreatedFiles = newlyCreatedFiles,
                            onProgress = onProgress
                        )
                    }
                    BackupRestoreMode.REPLACE -> {
                        importReplaceExisting(
                            context = context,
                            tempArchive = tempArchive,
                            createSafetyCopy = createSafetyCopy,
                            newlyCreatedFiles = newlyCreatedFiles,
                            onProgress = onProgress
                        )
                    }
                }
            }.onFailure {
                // Only remove partial newly written files created by this failed restore attempt
                newlyCreatedFiles.forEach { f -> runCatching { f.delete() } }
            }
        } finally {
            runCatching { tempArchive.delete() }
            deleteRecursively(tempInspectDir)
        }
    }

    private fun importReplaceExisting(
        context: Context,
        tempArchive: File,
        createSafetyCopy: Boolean,
        newlyCreatedFiles: MutableList<File>,
        onProgress: (String, Float?) -> Unit
    ): Int {
        val liveDbFile = context.getDatabasePath("study_vault.db")
        val dbParent = liveDbFile.parentFile?.apply { mkdirs() }
        val walFile = File(dbParent, "study_vault.db-wal")
        val shmFile = File(dbParent, "study_vault.db-shm")

        // 1. Save user-facing safety zip in filesDir/safety/before_restore_*.zip
        if (createSafetyCopy && liveDbFile.exists() && liveDbFile.length() > 0L) {
            onProgress("Saving local safety copy...", 0.35f)
            val safetyDir = DbSafetyManager.getSafetyDir(context)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safetyZip = File(safetyDir, "before_restore_$stamp.zip")
            runCatching {
                FileOutputStream(safetyZip).use { out ->
                    exportBackupToStream(context, out)
                    out.fd.sync()
                }
                DbSafetyManager.pruneRestoreSafetyArchives(safetyDir)
            }
        }

        // Also keep quick rollback copies of live DB files in cache in case migration verification fails
        val prevDbBackup = File(context.cacheDir, "prev_db_${System.currentTimeMillis()}.bak")
        val hadPrevDb = liveDbFile.exists() && liveDbFile.length() > 0L
        if (hadPrevDb) {
            runCatching { liveDbFile.copyTo(prevDbBackup, overwrite = true) }
        }

        var restoredCount = 0
        try {
            onProgress("Unpacking study vault...", 0.55f)
            AppDatabase.closeAndResetInstance()
            val journalFile = File(dbParent, "study_vault.db-journal")
            val tempRestoreDb = File(dbParent, "study_vault.db.restore.tmp")
            walFile.delete()
            shmFile.delete()
            journalFile.delete()
            tempRestoreDb.delete()

            val imagesDir = File(context.filesDir, "question_vault").apply { mkdirs() }
            val embeddedDir = File(context.filesDir, "embedded_media").apply { mkdirs() }
            val noteAttachmentsDir = File(context.filesDir, "note_attachments").apply { mkdirs() }
            val notePicturesDir = File(context.filesDir, NotePictureStorage.NOTE_PICTURES_DIR).apply { mkdirs() }
            val refSheetsDir = File(context.filesDir, ReferenceSheetStorage.REFERENCE_SHEETS_DIR).apply { mkdirs() }
            val noteCoversDir = File(context.filesDir, "note_covers").apply { mkdirs() }
            val papersDir = File(context.filesDir, "papers").apply { mkdirs() }
            val paperCoversDir = File(context.filesDir, "paper_covers").apply { mkdirs() }

            ZipInputStream(BufferedInputStream(FileInputStream(tempArchive))).use { zipIn ->
                var entry: ZipEntry? = zipIn.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val entryName = entry.name
                        val targetFile: File? = when {
                            entryName == "database/study_vault.db-wal" -> walFile
                            entryName == "database/study_vault.db-shm" -> null
                            entryName == DATABASE_ENTRY_PATH -> tempRestoreDb
                            entryName.startsWith("images/") ->
                                safeChildFile(imagesDir, entryName.substringAfter("images/"))
                            entryName.startsWith("embedded_media/") ->
                                safeChildFile(embeddedDir, entryName.substringAfter("embedded_media/"))
                            entryName.startsWith("note_attachments/") ->
                                safeChildFile(noteAttachmentsDir, entryName.substringAfter("note_attachments/"))
                            entryName.startsWith("${NotePictureStorage.NOTE_PICTURES_DIR}/") ->
                                safeChildFile(notePicturesDir, entryName.substringAfter("${NotePictureStorage.NOTE_PICTURES_DIR}/"))
                            entryName.startsWith("${ReferenceSheetStorage.REFERENCE_SHEETS_DIR}/") ->
                                safeChildFile(refSheetsDir, entryName.substringAfter("${ReferenceSheetStorage.REFERENCE_SHEETS_DIR}/"))
                            entryName.startsWith("note_covers/") ->
                                safeChildFile(noteCoversDir, entryName.substringAfter("note_covers/"))
                            entryName.startsWith("papers/") ->
                                safeChildFile(papersDir, entryName.substringAfter("papers/"))
                            entryName.startsWith("paper_covers/") ->
                                safeChildFile(paperCoversDir, entryName.substringAfter("paper_covers/"))
                            else -> null
                        }

                        if (targetFile != null) {
                            val existedBefore = targetFile.exists()
                            targetFile.parentFile?.mkdirs()
                            FileOutputStream(targetFile).use { out ->
                                zipIn.copyTo(out)
                                out.fd.sync()
                            }
                            if (targetFile == walFile && walFile.length() == 0L) {
                                walFile.delete()
                            } else {
                                if (!existedBefore && targetFile != tempRestoreDb && targetFile != liveDbFile && targetFile != walFile && targetFile != shmFile) {
                                    newlyCreatedFiles.add(targetFile)
                                }
                                restoredCount++
                            }
                        }
                    }
                    zipIn.closeEntry()
                    entry = zipIn.nextEntry
                }
            }

            if (tempRestoreDb.exists()) {
                liveDbFile.delete()
                if (!tempRestoreDb.renameTo(liveDbFile)) {
                    tempRestoreDb.copyTo(liveDbFile, overwrite = true)
                    tempRestoreDb.delete()
                }
            }

            onProgress("Updating restored database...", 0.85f)
            AppDatabase.verifyMigrationSafe(context).getOrThrow()
            onProgress("Restore complete!", 1f)
            return restoredCount
        } catch (t: Throwable) {
            // Roll back DB if unpacking/migration failed mid-way
            AppDatabase.closeAndResetInstance()
            if (hadPrevDb && prevDbBackup.exists()) {
                runCatching {
                    prevDbBackup.copyTo(liveDbFile, overwrite = true)
                    walFile.delete()
                    shmFile.delete()
                }
            }
            throw t
        } finally {
            runCatching { prevDbBackup.delete() }
        }
    }

    private fun importMergeIntoExisting(
        context: Context,
        tempArchive: File,
        tempStageDir: File,
        newlyCreatedFiles: MutableList<File>,
        onProgress: (String, Float?) -> Unit
    ): Int {
        onProgress("Copying study files...", 0.45f)
        val imagesDir = File(context.filesDir, "question_vault").apply { mkdirs() }
        val embeddedDir = File(context.filesDir, "embedded_media").apply { mkdirs() }
        val noteAttachmentsDir = File(context.filesDir, "note_attachments").apply { mkdirs() }
        val notePicturesDir = File(context.filesDir, NotePictureStorage.NOTE_PICTURES_DIR).apply { mkdirs() }
        val refSheetsDir = File(context.filesDir, ReferenceSheetStorage.REFERENCE_SHEETS_DIR).apply { mkdirs() }
        val noteCoversDir = File(context.filesDir, "note_covers").apply { mkdirs() }
        val papersDir = File(context.filesDir, "papers").apply { mkdirs() }
        val paperCoversDir = File(context.filesDir, "paper_covers").apply { mkdirs() }

        val stagedDbFile = File(tempStageDir, "study_vault.db")
        val imageNameMap = mutableMapOf<String, String>()
        val attachmentNameMap = mutableMapOf<String, String>()
        val pictureRelPathMap = mutableMapOf<String, String>()
        val refSheetRelPathMap = mutableMapOf<String, String>()
        val coverNameMap = mutableMapOf<String, String>()
        val paperFileNameMap = mutableMapOf<String, String>()
        val paperCoverNameMap = mutableMapOf<String, String>()
        val stamp = System.currentTimeMillis()
        var mergedCount = 0

        // Unpack media with collision-safe names so existing files are NEVER overwritten
        ZipInputStream(BufferedInputStream(FileInputStream(tempArchive))).use { zipIn ->
            var entry: ZipEntry? = zipIn.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val entryName = entry.name
                    when {
                        entryName.startsWith("images/") -> {
                            val rawName = File(entryName.substringAfter("images/")).name
                            if (rawName.isNotBlank()) {
                                val dest = allocateUniqueFile(imagesDir, rawName, stamp)
                                FileOutputStream(dest).use { out ->
                                    zipIn.copyTo(out)
                                    out.fd.sync()
                                }
                                newlyCreatedFiles.add(dest)
                                imageNameMap[rawName] = dest.absolutePath
                                mergedCount++
                            }
                        }
                        entryName.startsWith("embedded_media/") -> {
                            val rawName = File(entryName.substringAfter("embedded_media/")).name
                            if (rawName.isNotBlank()) {
                                val dest = File(embeddedDir, rawName)
                                if (!dest.exists()) {
                                    FileOutputStream(dest).use { out ->
                                        zipIn.copyTo(out)
                                        out.fd.sync()
                                    }
                                    newlyCreatedFiles.add(dest)
                                }
                                mergedCount++
                            }
                        }
                        entryName.startsWith("note_attachments/") -> {
                            val rawName = File(entryName.substringAfter("note_attachments/")).name
                            if (rawName.isNotBlank()) {
                                val dest = allocateUniqueFile(noteAttachmentsDir, rawName, stamp)
                                FileOutputStream(dest).use { out ->
                                    zipIn.copyTo(out)
                                    out.fd.sync()
                                }
                                newlyCreatedFiles.add(dest)
                                attachmentNameMap[rawName] = dest.absolutePath
                                mergedCount++
                            }
                        }
                        entryName.startsWith("${NotePictureStorage.NOTE_PICTURES_DIR}/") -> {
                            val rawName = File(entryName.substringAfter("${NotePictureStorage.NOTE_PICTURES_DIR}/")).name
                            if (rawName.isNotBlank()) {
                                val dest = allocateUniqueFile(notePicturesDir, rawName, stamp)
                                FileOutputStream(dest).use { out ->
                                    zipIn.copyTo(out)
                                    out.fd.sync()
                                }
                                newlyCreatedFiles.add(dest)
                                val newRel = "${NotePictureStorage.NOTE_PICTURES_DIR}/${dest.name}"
                                pictureRelPathMap["${NotePictureStorage.NOTE_PICTURES_DIR}/$rawName"] = newRel
                                pictureRelPathMap[rawName] = newRel
                                mergedCount++
                            }
                        }
                        entryName.startsWith("${ReferenceSheetStorage.REFERENCE_SHEETS_DIR}/") -> {
                            val rawName = File(entryName.substringAfter("${ReferenceSheetStorage.REFERENCE_SHEETS_DIR}/")).name
                            if (rawName.isNotBlank()) {
                                val dest = allocateUniqueFile(refSheetsDir, rawName, stamp)
                                FileOutputStream(dest).use { out ->
                                    zipIn.copyTo(out)
                                    out.fd.sync()
                                }
                                newlyCreatedFiles.add(dest)
                                val newRel = "${ReferenceSheetStorage.REFERENCE_SHEETS_DIR}/${dest.name}"
                                refSheetRelPathMap["${ReferenceSheetStorage.REFERENCE_SHEETS_DIR}/$rawName"] = newRel
                                refSheetRelPathMap[rawName] = newRel
                                mergedCount++
                            }
                        }
                        entryName.startsWith("note_covers/") -> {
                            val rawName = File(entryName.substringAfter("note_covers/")).name
                            if (rawName.isNotBlank()) {
                                val dest = allocateUniqueFile(noteCoversDir, rawName, stamp)
                                FileOutputStream(dest).use { out ->
                                    zipIn.copyTo(out)
                                    out.fd.sync()
                                }
                                newlyCreatedFiles.add(dest)
                                coverNameMap[rawName] = dest.absolutePath
                                mergedCount++
                            }
                        }
                        entryName.startsWith("papers/") -> {
                            val rawName = File(entryName.substringAfter("papers/")).name
                            if (rawName.isNotBlank()) {
                                val dest = allocateUniqueFile(papersDir, rawName, stamp)
                                FileOutputStream(dest).use { out ->
                                    zipIn.copyTo(out)
                                    out.fd.sync()
                                }
                                newlyCreatedFiles.add(dest)
                                paperFileNameMap[rawName] = dest.absolutePath
                                mergedCount++
                            }
                        }
                        entryName.startsWith("paper_covers/") -> {
                            val rawName = File(entryName.substringAfter("paper_covers/")).name
                            if (rawName.isNotBlank()) {
                                val dest = allocateUniqueFile(paperCoversDir, rawName, stamp)
                                FileOutputStream(dest).use { out ->
                                    zipIn.copyTo(out)
                                    out.fd.sync()
                                }
                                newlyCreatedFiles.add(dest)
                                paperCoverNameMap[rawName] = dest.absolutePath
                                mergedCount++
                            }
                        }
                    }
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }

        onProgress("Merging subjects, topics, and questions...", 0.75f)
        val stagedDb = SQLiteDatabase.openDatabase(
            stagedDbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        try {
            val liveDb = AppDatabase.getInstance(context)
            val sqliteOpenHelper = liveDb.openHelper.writableDatabase
            sqliteOpenHelper.beginTransaction()
            try {
                val subjectIdMap = mutableMapOf<Long, Long>()
                val topicIdMap = mutableMapOf<Long, Long>()
                val folderIdMap = mutableMapOf<Long, Long>()
                val paperFolderIdMap = mutableMapOf<Long, Long>()
                val defaultPaperFolderBySubject = mutableMapOf<Long, Long>()
                val questionIdMap = mutableMapOf<Long, Long>()

                val subjHasDeletedAt = hasColumn(stagedDb, "subjects", "deletedAt")
                val subjWhere = if (subjHasDeletedAt) "WHERE deletedAt IS NULL" else ""
                val subjOrder = if (hasColumn(stagedDb, "subjects", "sortOrder")) "sortOrder ASC, id ASC" else "id ASC"
                stagedDb.rawQuery("SELECT * FROM subjects $subjWhere ORDER BY $subjOrder", null).use { c ->
                    val idIdx = c.getColumnIndexOrThrow("id")
                    val nameIdx = c.getColumnIndexOrThrow("name")
                    val colorIdx = c.getColumnIndexOrThrow("color")
                    val createdIdx = c.getColumnIndex("createdAt")
                    val lastPracIdx = c.getColumnIndex("lastPractisedAt")
                    val sortOrderIdx = c.getColumnIndex("sortOrder")
                    val isArchivedIdx = c.getColumnIndex("isArchived")
                    while (c.moveToNext()) {
                        val oldId = c.getLong(idIdx)
                        val newId = insertSubjectSync(
                            sqliteOpenHelper,
                            name = c.getString(nameIdx),
                            color = c.getLong(colorIdx),
                            createdAt = if (createdIdx >= 0 && !c.isNull(createdIdx)) c.getLong(createdIdx) else stamp,
                            lastPractisedAt = if (lastPracIdx >= 0 && !c.isNull(lastPracIdx)) c.getLong(lastPracIdx) else null,
                            sortOrder = if (sortOrderIdx >= 0 && !c.isNull(sortOrderIdx)) c.getInt(sortOrderIdx) else 0,
                            isArchived = if (isArchivedIdx >= 0 && !c.isNull(isArchivedIdx)) c.getInt(isArchivedIdx) != 0 else false
                        )
                        subjectIdMap[oldId] = newId
                        mergedCount++
                    }
                }

                val pendingTopicContinuePositions = mutableListOf<Triple<Long, Long, Long>>()
                val topicHasDeletedAt = hasColumn(stagedDb, "topics", "deletedAt")
                val topicWhere = if (topicHasDeletedAt) "WHERE deletedAt IS NULL" else ""
                val topicOrder = if (hasColumn(stagedDb, "topics", "sortOrder")) "sortOrder ASC, id ASC" else "id ASC"
                stagedDb.rawQuery("SELECT * FROM topics $topicWhere ORDER BY $topicOrder", null).use { c ->
                    val idIdx = c.getColumnIndexOrThrow("id")
                    val subjIdx = c.getColumnIndexOrThrow("subjectId")
                    val nameIdx = c.getColumnIndexOrThrow("name")
                    val colorIdx = c.getColumnIndex("color")
                    val sortOrderIdx = c.getColumnIndex("sortOrder")
                    val lastQIdx = c.getColumnIndex("lastQuestionId")
                    val lastOpenedIdx = c.getColumnIndex("lastOpenedAt")
                    while (c.moveToNext()) {
                        val oldId = c.getLong(idIdx)
                        val mappedSubjectId = subjectIdMap[c.getLong(subjIdx)] ?: continue
                        val newId = insertTopicSync(
                            sqliteOpenHelper,
                            subjectId = mappedSubjectId,
                            name = c.getString(nameIdx),
                            color = if (colorIdx >= 0 && !c.isNull(colorIdx)) c.getLong(colorIdx) else 0xFF0F766EL,
                            sortOrder = if (sortOrderIdx >= 0 && !c.isNull(sortOrderIdx)) c.getInt(sortOrderIdx) else 0
                        )
                        topicIdMap[oldId] = newId
                        if (lastQIdx >= 0 && !c.isNull(lastQIdx) && lastOpenedIdx >= 0 && !c.isNull(lastOpenedIdx)) {
                            pendingTopicContinuePositions.add(
                                Triple(newId, c.getLong(lastQIdx), c.getLong(lastOpenedIdx))
                            )
                        }
                        mergedCount++
                    }
                }

                if (tableExists(stagedDb, "note_folders")) {
                    val fHasDeletedAt = hasColumn(stagedDb, "note_folders", "deletedAt")
                    val fWhere = if (fHasDeletedAt) "WHERE deletedAt IS NULL" else ""
                    stagedDb.rawQuery("SELECT * FROM note_folders $fWhere ORDER BY id ASC", null).use { c ->
                        val idIdx = c.getColumnIndexOrThrow("id")
                        val subjIdx = c.getColumnIndexOrThrow("subjectId")
                        val nameIdx = c.getColumnIndexOrThrow("name")
                        val createdIdx = c.getColumnIndex("createdAt")
                        while (c.moveToNext()) {
                            val oldId = c.getLong(idIdx)
                            val mappedSubjectId = subjectIdMap[c.getLong(subjIdx)] ?: continue
                            val newId = insertNoteFolderSync(
                                sqliteOpenHelper,
                                subjectId = mappedSubjectId,
                                name = c.getString(nameIdx),
                                createdAt = if (createdIdx >= 0 && !c.isNull(createdIdx)) c.getLong(createdIdx) else stamp
                            )
                            folderIdMap[oldId] = newId
                            mergedCount++
                        }
                    }
                }

                if (tableExists(stagedDb, "notes")) {
                    val nHasDeletedAt = hasColumn(stagedDb, "notes", "deletedAt")
                    val nWhere = if (nHasDeletedAt) "WHERE deletedAt IS NULL" else ""
                    stagedDb.rawQuery("SELECT * FROM notes $nWhere ORDER BY id ASC", null).use { c ->
                        val subjIdx = c.getColumnIndexOrThrow("subjectId")
                        val titleIdx = c.getColumnIndexOrThrow("title")
                        val bodyIdx = c.getColumnIndexOrThrow("body")
                        val updIdx = c.getColumnIndex("updatedAt")
                        val attIdx = c.getColumnIndex("attachmentsJson")
                        val blocksIdx = c.getColumnIndex("blocksJson")
                        while (c.moveToNext()) {
                            val mappedSubjectId = subjectIdMap[c.getLong(subjIdx)] ?: continue
                            val rawAttJson = if (attIdx >= 0 && !c.isNull(attIdx)) c.getString(attIdx) else "[]"
                            val remappedAtts = NoteAttachment.listFromJsonString(rawAttJson).map { att ->
                                val fileName = File(att.filePath).name
                                val newPath = attachmentNameMap[fileName] ?: att.filePath
                                att.copy(filePath = newPath)
                            }
                            val rawBlocksJson = if (blocksIdx >= 0 && !c.isNull(blocksIdx)) c.getString(blocksIdx) else ""
                            val remappedBlocksJson = NoteBlockCodec.remapPicturePathsInJson(rawBlocksJson, pictureRelPathMap)
                            insertNoteSync(
                                sqliteOpenHelper,
                                subjectId = mappedSubjectId,
                                title = c.getString(titleIdx),
                                body = c.getString(bodyIdx),
                                updatedAt = if (updIdx >= 0 && !c.isNull(updIdx)) c.getLong(updIdx) else stamp,
                                attachmentsJson = NoteAttachment.listToJsonString(remappedAtts),
                                blocksJson = remappedBlocksJson
                            )
                            mergedCount++
                        }
                    }
                }

                if (tableExists(stagedDb, "note_documents")) {
                    val dHasDeletedAt = hasColumn(stagedDb, "note_documents", "deletedAt")
                    val dWhere = if (dHasDeletedAt) "WHERE deletedAt IS NULL" else ""
                    stagedDb.rawQuery("SELECT * FROM note_documents $dWhere ORDER BY id ASC", null).use { c ->
                        val subjIdx = c.getColumnIndexOrThrow("subjectId")
                        val folderIdx = c.getColumnIndex("folderId")
                        val nameIdx = c.getColumnIndexOrThrow("displayName")
                        val pathIdx = c.getColumnIndexOrThrow("filePath")
                        val pagesIdx = c.getColumnIndexOrThrow("pageCount")
                        val sizeIdx = c.getColumnIndexOrThrow("sizeBytes")
                        val coverIdx = c.getColumnIndex("coverPath")
                        val hashIdx = c.getColumnIndex("sha256Hash")
                        val addedIdx = c.getColumnIndex("addedAt")
                        val openedIdx = c.getColumnIndex("lastOpenedAt")
                        val lastPageIdx = c.getColumnIndex("lastPage")
                        while (c.moveToNext()) {
                            val mappedSubjectId = subjectIdMap[c.getLong(subjIdx)] ?: continue
                            val mappedFolderId = if (folderIdx >= 0 && !c.isNull(folderIdx)) {
                                folderIdMap[c.getLong(folderIdx)]
                            } else null
                            val rawFilePath = c.getString(pathIdx)
                            val newFilePath = attachmentNameMap[File(rawFilePath).name] ?: rawFilePath
                            val rawCover = if (coverIdx >= 0 && !c.isNull(coverIdx)) c.getString(coverIdx) else null
                            val newCoverPath = rawCover?.let { coverNameMap[File(it).name] ?: it }
                            insertNoteDocumentSync(
                                sqliteOpenHelper,
                                subjectId = mappedSubjectId,
                                folderId = mappedFolderId,
                                displayName = c.getString(nameIdx),
                                filePath = newFilePath,
                                pageCount = c.getInt(pagesIdx),
                                sizeBytes = c.getLong(sizeIdx),
                                coverPath = newCoverPath,
                                sha256Hash = if (hashIdx >= 0 && !c.isNull(hashIdx)) c.getString(hashIdx) else "",
                                addedAt = if (addedIdx >= 0 && !c.isNull(addedIdx)) c.getLong(addedIdx) else stamp,
                                lastOpenedAt = if (openedIdx >= 0 && !c.isNull(openedIdx)) c.getLong(openedIdx) else 0L,
                                lastPage = if (lastPageIdx >= 0 && !c.isNull(lastPageIdx)) c.getInt(lastPageIdx) else 0
                            )
                            mergedCount++
                        }
                    }
                }

                val qHasDeletedAt = hasColumn(stagedDb, "questions", "deletedAt")
                val qWhere = if (qHasDeletedAt) "WHERE deletedAt IS NULL" else ""
                stagedDb.rawQuery("SELECT * FROM questions $qWhere ORDER BY id ASC", null).use { c ->
                    val idIdx = c.getColumnIndexOrThrow("id")
                    val subjIdx = c.getColumnIndex("subjectId")
                    val topicIdx = c.getColumnIndexOrThrow("topicId")
                    val qPathIdx = c.getColumnIndex("questionImagePath")
                    val aPathIdx = c.getColumnIndex("answerImagePath")
                    val favIdx = c.getColumnIndex("isFavourite")
                    val labelIdx = c.getColumnIndex("label")
                    val marksIdx = c.getColumnIndex("marks")
                    val timeIdx = c.getColumnIndex("timeTakenSeconds")
                    val attemptAtIdx = c.getColumnIndex("lastAttemptAt")
                    val hashIdx = c.getColumnIndex("questionHash")
                    val revisitIdx = c.getColumnIndex("isRevisit")
                    val pracIdx = c.getColumnIndex("practisedAt")
                    val yearIdx = c.getColumnIndex("paperYear")
                    val paperIdx = c.getColumnIndex("paperType")
                    val sortIndexIdx = c.getColumnIndex("sortIndex")
                    val sourceTextIdx = c.getColumnIndex("sourceText")
                    val answerSourceTextIdx = c.getColumnIndex("answerSourceText")
                    val rendererVersionIdx = c.getColumnIndex("rendererVersion")
                    val isDoneIdx = c.getColumnIndex("isDone")

                    while (c.moveToNext()) {
                        val oldId = c.getLong(idIdx)
                        val mappedTopicId = topicIdMap[c.getLong(topicIdx)] ?: continue
                        val oldSubjId = if (subjIdx >= 0 && !c.isNull(subjIdx)) c.getLong(subjIdx) else 0L
                        val mappedSubjectId = subjectIdMap[oldSubjId]
                            ?: queryTopicSubjectId(sqliteOpenHelper, mappedTopicId)

                        val rawQPath = if (qPathIdx >= 0 && !c.isNull(qPathIdx)) c.getString(qPathIdx) else null
                        val newQPath = rawQPath?.let { imageNameMap[File(it).name] ?: it }
                        val rawAPath = if (aPathIdx >= 0 && !c.isNull(aPathIdx)) c.getString(aPathIdx) else null
                        val newAPath = rawAPath?.let { imageNameMap[File(it).name] ?: it }

                        val isDoneVal = if (isDoneIdx >= 0 && !c.isNull(isDoneIdx)) c.getInt(isDoneIdx) != 0 else false
                        val newQId = insertQuestionSync(
                            sqliteOpenHelper,
                            subjectId = mappedSubjectId,
                            topicId = mappedTopicId,
                            questionImagePath = newQPath,
                            answerImagePath = newAPath,
                            isFavourite = if (favIdx >= 0 && !c.isNull(favIdx)) c.getInt(favIdx) != 0 else false,
                            label = if (labelIdx >= 0 && !c.isNull(labelIdx)) c.getString(labelIdx) else null,
                            marks = if (marksIdx >= 0 && !c.isNull(marksIdx)) c.getInt(marksIdx) else null,
                            timeTakenSeconds = if (timeIdx >= 0 && !c.isNull(timeIdx)) c.getInt(timeIdx) else null,
                            lastAttemptAt = if (attemptAtIdx >= 0 && !c.isNull(attemptAtIdx)) c.getLong(attemptAtIdx) else null,
                            questionHash = if (hashIdx >= 0 && !c.isNull(hashIdx)) c.getString(hashIdx) else null,
                            isRevisit = if (revisitIdx >= 0 && !c.isNull(revisitIdx)) c.getInt(revisitIdx) != 0 else false,
                            practisedAt = if (pracIdx >= 0 && !c.isNull(pracIdx)) c.getLong(pracIdx) else null,
                            paperYear = if (yearIdx >= 0 && !c.isNull(yearIdx)) c.getInt(yearIdx) else null,
                            paperType = if (paperIdx >= 0 && !c.isNull(paperIdx)) c.getString(paperIdx) else null,
                            sortIndex = if (sortIndexIdx >= 0 && !c.isNull(sortIndexIdx)) c.getInt(sortIndexIdx) else 0,
                            sourceText = if (sourceTextIdx >= 0 && !c.isNull(sourceTextIdx)) c.getString(sourceTextIdx) else null,
                            answerSourceText = if (answerSourceTextIdx >= 0 && !c.isNull(answerSourceTextIdx)) c.getString(answerSourceTextIdx) else null,
                            rendererVersion = if (rendererVersionIdx >= 0 && !c.isNull(rendererVersionIdx)) c.getInt(rendererVersionIdx) else 1,
                            isDone = isDoneVal
                        )
                        questionIdMap[oldId] = newQId
                        if (isDoneVal && !tableExists(stagedDb, "question_completions")) {
                            val qcCv = android.content.ContentValues().apply {
                                put("questionId", newQId)
                                put("completedAt", stamp)
                            }
                            sqliteOpenHelper.insert("question_completions", SQLiteDatabase.CONFLICT_NONE, qcCv)
                        }
                        mergedCount++
                    }
                }

                for ((newTopicId, oldLastQuestionId, lastOpenedAt) in pendingTopicContinuePositions) {
                    val mappedQuestionId = questionIdMap[oldLastQuestionId] ?: continue
                    val cv = android.content.ContentValues().apply {
                        put("lastQuestionId", mappedQuestionId)
                        put("lastOpenedAt", lastOpenedAt)
                    }
                    sqliteOpenHelper.update(
                        "topics",
                        SQLiteDatabase.CONFLICT_NONE,
                        cv,
                        "id = ?",
                        arrayOf<Any>(newTopicId)
                    )
                }

                if (tableExists(stagedDb, "paper_folders")) {
                    val pfHasDeletedAt = hasColumn(stagedDb, "paper_folders", "deletedAt")
                    val pfWhere = if (pfHasDeletedAt) "WHERE deletedAt IS NULL" else ""
                    stagedDb.rawQuery("SELECT * FROM paper_folders $pfWhere ORDER BY id ASC", null).use { c ->
                        val idIdx = c.getColumnIndexOrThrow("id")
                        val subjIdx = c.getColumnIndexOrThrow("subjectId")
                        val nameIdx = c.getColumnIndexOrThrow("name")
                        val createdIdx = c.getColumnIndex("createdAt")
                        while (c.moveToNext()) {
                            val oldId = c.getLong(idIdx)
                            val mappedSubjectId = subjectIdMap[c.getLong(subjIdx)] ?: continue
                            val newId = insertPaperFolderSync(
                                sqliteOpenHelper,
                                subjectId = mappedSubjectId,
                                name = c.getString(nameIdx),
                                createdAt = if (createdIdx >= 0 && !c.isNull(createdIdx)) c.getLong(createdIdx) else stamp
                            )
                            paperFolderIdMap[oldId] = newId
                            mergedCount++
                        }
                    }
                }

                if (tableExists(stagedDb, "papers")) {
                    val pHasDeletedAt = hasColumn(stagedDb, "papers", "deletedAt")
                    val pWhere = if (pHasDeletedAt) "WHERE deletedAt IS NULL" else ""
                    stagedDb.rawQuery("SELECT * FROM papers $pWhere ORDER BY id ASC", null).use { c ->
                        val subjIdx = c.getColumnIndexOrThrow("subjectId")
                        val pFolderIdx = c.getColumnIndex("folderId")
                        val nameIdx = c.getColumnIndexOrThrow("name")
                        val yearIdx = c.getColumnIndex("paperYear")
                        val typeIdx = c.getColumnIndex("paperType")
                        val marksIdx = c.getColumnIndex("totalMarks")
                        val pdfIdx = c.getColumnIndexOrThrow("paperPdfPath")
                        val memoIdx = c.getColumnIndex("memoPdfPath")
                        val coverIdx = c.getColumnIndex("coverPath")
                        val pagesIdx = c.getColumnIndexOrThrow("pageCount")
                        val memoPagesIdx = c.getColumnIndex("memoPageCount")
                        val sizeIdx = c.getColumnIndexOrThrow("paperSizeBytes")
                        val memoSizeIdx = c.getColumnIndex("memoSizeBytes")
                        val hashIdx = c.getColumnIndex("sha256Hash")
                        val lastTimeIdx = c.getColumnIndex("lastTimeTakenSeconds")
                        val lastAttemptIdx = c.getColumnIndex("lastAttemptAt")
                        val lastPageIdx = c.getColumnIndex("lastPage")
                        val addedIdx = c.getColumnIndex("addedAt")
                        while (c.moveToNext()) {
                            val mappedSubjectId = subjectIdMap[c.getLong(subjIdx)] ?: continue
                            val mappedFolderId = if (pFolderIdx >= 0 && !c.isNull(pFolderIdx)) {
                                paperFolderIdMap[c.getLong(pFolderIdx)]
                            } else {
                                null
                            } ?: defaultPaperFolderBySubject.getOrPut(mappedSubjectId) {
                                insertPaperFolderSync(
                                    sqliteOpenHelper,
                                    subjectId = mappedSubjectId,
                                    name = "My papers",
                                    createdAt = stamp
                                )
                            }
                            val rawPdf = c.getString(pdfIdx)
                            val newPdf = paperFileNameMap[File(rawPdf).name] ?: rawPdf
                            val rawMemo = if (memoIdx >= 0 && !c.isNull(memoIdx)) c.getString(memoIdx) else null
                            val newMemo = rawMemo?.let { paperFileNameMap[File(it).name] ?: it }
                            val rawCover = if (coverIdx >= 0 && !c.isNull(coverIdx)) c.getString(coverIdx) else null
                            val newCover = rawCover?.let { paperCoverNameMap[File(it).name] ?: it }
                            val cv = android.content.ContentValues().apply {
                                put("subjectId", mappedSubjectId)
                                put("folderId", mappedFolderId)
                                put("name", c.getString(nameIdx))
                                if (yearIdx >= 0 && !c.isNull(yearIdx)) put("paperYear", c.getInt(yearIdx))
                                if (typeIdx >= 0 && !c.isNull(typeIdx)) put("paperType", c.getString(typeIdx))
                                put("totalMarks", if (marksIdx >= 0 && !c.isNull(marksIdx)) c.getInt(marksIdx) else 150)
                                put("paperPdfPath", newPdf)
                                if (newMemo != null) put("memoPdfPath", newMemo)
                                if (newCover != null) put("coverPath", newCover)
                                put("pageCount", c.getInt(pagesIdx))
                                put("memoPageCount", if (memoPagesIdx >= 0 && !c.isNull(memoPagesIdx)) c.getInt(memoPagesIdx) else 0)
                                put("paperSizeBytes", c.getLong(sizeIdx))
                                put("memoSizeBytes", if (memoSizeIdx >= 0 && !c.isNull(memoSizeIdx)) c.getLong(memoSizeIdx) else 0L)
                                put("sha256Hash", if (hashIdx >= 0 && !c.isNull(hashIdx)) c.getString(hashIdx) else "")
                                if (lastTimeIdx >= 0 && !c.isNull(lastTimeIdx)) put("lastTimeTakenSeconds", c.getInt(lastTimeIdx))
                                if (lastAttemptIdx >= 0 && !c.isNull(lastAttemptIdx)) put("lastAttemptAt", c.getLong(lastAttemptIdx))
                                put("lastPage", if (lastPageIdx >= 0 && !c.isNull(lastPageIdx)) c.getInt(lastPageIdx) else 0)
                                put("addedAt", if (addedIdx >= 0 && !c.isNull(addedIdx)) c.getLong(addedIdx) else stamp)
                            }
                            sqliteOpenHelper.insert("papers", SQLiteDatabase.CONFLICT_NONE, cv)
                            mergedCount++
                        }
                    }
                }

                if (tableExists(stagedDb, "question_attempts")) {
                    stagedDb.rawQuery("SELECT * FROM question_attempts ORDER BY id ASC", null).use { c ->
                        val qIdIdx = c.getColumnIndexOrThrow("questionId")
                        val timeIdx = c.getColumnIndexOrThrow("timeTakenSeconds")
                        val targetIdx = c.getColumnIndex("targetSeconds")
                        val marksIdx = c.getColumnIndex("marks")
                        val compIdx = c.getColumnIndexOrThrow("completedAt")
                        while (c.moveToNext()) {
                            val mappedQId = questionIdMap[c.getLong(qIdIdx)] ?: continue
                            val cv = android.content.ContentValues().apply {
                                put("questionId", mappedQId)
                                put("timeTakenSeconds", c.getInt(timeIdx))
                                if (targetIdx >= 0 && !c.isNull(targetIdx)) put("targetSeconds", c.getInt(targetIdx))
                                if (marksIdx >= 0 && !c.isNull(marksIdx)) put("marks", c.getInt(marksIdx))
                                put("completedAt", c.getLong(compIdx))
                            }
                            sqliteOpenHelper.insert("question_attempts", SQLiteDatabase.CONFLICT_NONE, cv)
                        }
                    }
                }

                if (tableExists(stagedDb, "question_completions")) {
                    stagedDb.rawQuery("SELECT * FROM question_completions ORDER BY id ASC", null).use { c ->
                        val qIdIdx = c.getColumnIndexOrThrow("questionId")
                        val compIdx = c.getColumnIndexOrThrow("completedAt")
                        while (c.moveToNext()) {
                            val mappedQId = questionIdMap[c.getLong(qIdIdx)] ?: continue
                            val cv = android.content.ContentValues().apply {
                                put("questionId", mappedQId)
                                put("completedAt", c.getLong(compIdx))
                            }
                            sqliteOpenHelper.insert("question_completions", SQLiteDatabase.CONFLICT_NONE, cv)
                        }
                    }
                }

                if (tableExists(stagedDb, "reference_sheets")) {
                    val rsHasDeletedAt = hasColumn(stagedDb, "reference_sheets", "deletedAt")
                    val rsWhere = if (rsHasDeletedAt) "WHERE deletedAt IS NULL" else ""
                    stagedDb.rawQuery("SELECT * FROM reference_sheets $rsWhere ORDER BY id ASC", null).use { c ->
                        val subjIdx = c.getColumnIndexOrThrow("subjectId")
                        val nameIdx = c.getColumnIndexOrThrow("name")
                        val allTopicsIdx = c.getColumnIndex("allTopics")
                        val topicIdsIdx = c.getColumnIndex("topicIdsJson")
                        val imgPathsIdx = c.getColumnIndex("imagePathsJson")
                        val lastIdxIdx = c.getColumnIndex("lastViewedIndex")
                        val createdIdx = c.getColumnIndex("createdAt")
                        val updatedIdx = c.getColumnIndex("updatedAt")
                        while (c.moveToNext()) {
                            val mappedSubjId = subjectIdMap[c.getLong(subjIdx)] ?: continue
                            val rawTopicIdsJson = if (topicIdsIdx >= 0 && !c.isNull(topicIdsIdx)) c.getString(topicIdsIdx) else "[]"
                            val remappedTopicIds = com.example.data.local.entity.ReferenceSheetEntity
                                .parseTopicIds(rawTopicIdsJson)
                                .mapNotNull { topicIdMap[it] }
                            val rawImgJson = if (imgPathsIdx >= 0 && !c.isNull(imgPathsIdx)) c.getString(imgPathsIdx) else "[]"
                            val remappedImgPaths = com.example.data.local.entity.ReferenceSheetEntity
                                .parseImagePaths(rawImgJson)
                                .map { rel -> refSheetRelPathMap[rel] ?: refSheetRelPathMap[File(rel).name] ?: rel }
                            val cv = android.content.ContentValues().apply {
                                put("subjectId", mappedSubjId)
                                put("name", c.getString(nameIdx))
                                put("allTopics", if (allTopicsIdx >= 0 && !c.isNull(allTopicsIdx)) c.getInt(allTopicsIdx) else 1)
                                put("topicIdsJson", com.example.data.local.entity.ReferenceSheetEntity.encodeTopicIds(remappedTopicIds))
                                put("imagePathsJson", com.example.data.local.entity.ReferenceSheetEntity.encodeImagePaths(remappedImgPaths))
                                put("lastViewedIndex", if (lastIdxIdx >= 0 && !c.isNull(lastIdxIdx)) c.getInt(lastIdxIdx) else 0)
                                put("createdAt", if (createdIdx >= 0 && !c.isNull(createdIdx)) c.getLong(createdIdx) else stamp)
                                put("updatedAt", if (updatedIdx >= 0 && !c.isNull(updatedIdx)) c.getLong(updatedIdx) else stamp)
                            }
                            sqliteOpenHelper.insert("reference_sheets", SQLiteDatabase.CONFLICT_NONE, cv)
                            mergedCount++
                        }
                    }
                }

                sqliteOpenHelper.setTransactionSuccessful()
            } finally {
                sqliteOpenHelper.endTransaction()
            }
            liveDb.invalidationTracker.refreshVersionsAsync()
        } finally {
            runCatching { stagedDb.close() }
        }

        onProgress("Added backup contents cleanly!", 1f)
        return mergedCount
    }

    private fun allocateUniqueFile(dir: File, originalName: String, stamp: Long): File {
        var candidate = File(dir, originalName)
        if (!candidate.exists()) return candidate
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "merged_${stamp}_${counter}_$originalName")
            counter++
        }
        return candidate
    }

    private fun insertSubjectSync(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        name: String,
        color: Long,
        createdAt: Long,
        lastPractisedAt: Long?,
        sortOrder: Int = 0,
        isArchived: Boolean = false
    ): Long {
        val cv = android.content.ContentValues().apply {
            put("name", name)
            put("color", color)
            put("createdAt", createdAt)
            if (lastPractisedAt != null) put("lastPractisedAt", lastPractisedAt)
            put("sortOrder", sortOrder)
            put("isArchived", if (isArchived) 1 else 0)
        }
        return db.insert("subjects", SQLiteDatabase.CONFLICT_NONE, cv)
    }

    private fun insertTopicSync(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        subjectId: Long,
        name: String,
        color: Long,
        sortOrder: Int = 0
    ): Long {
        val cv = android.content.ContentValues().apply {
            put("subjectId", subjectId)
            put("name", name)
            put("color", color)
            put("sortOrder", sortOrder)
        }
        return db.insert("topics", SQLiteDatabase.CONFLICT_NONE, cv)
    }

    private fun insertNoteFolderSync(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        subjectId: Long,
        name: String,
        createdAt: Long
    ): Long {
        val cv = android.content.ContentValues().apply {
            put("subjectId", subjectId)
            put("name", name)
            put("createdAt", createdAt)
        }
        return db.insert("note_folders", SQLiteDatabase.CONFLICT_NONE, cv)
    }

    private fun insertPaperFolderSync(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        subjectId: Long,
        name: String,
        createdAt: Long
    ): Long {
        val cv = android.content.ContentValues().apply {
            put("subjectId", subjectId)
            put("name", name)
            put("createdAt", createdAt)
        }
        return db.insert("paper_folders", SQLiteDatabase.CONFLICT_NONE, cv)
    }

    private fun insertNoteSync(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        subjectId: Long,
        title: String,
        body: String,
        updatedAt: Long,
        attachmentsJson: String,
        blocksJson: String = ""
    ): Long {
        val cv = android.content.ContentValues().apply {
            put("subjectId", subjectId)
            put("title", title)
            put("body", body)
            put("updatedAt", updatedAt)
            put("attachmentsJson", attachmentsJson)
            put("blocksJson", blocksJson)
        }
        return db.insert("notes", SQLiteDatabase.CONFLICT_NONE, cv)
    }

    private fun insertNoteDocumentSync(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        subjectId: Long,
        folderId: Long?,
        displayName: String,
        filePath: String,
        pageCount: Int,
        sizeBytes: Long,
        coverPath: String?,
        sha256Hash: String,
        addedAt: Long,
        lastOpenedAt: Long,
        lastPage: Int
    ): Long {
        val cv = android.content.ContentValues().apply {
            put("subjectId", subjectId)
            if (folderId != null) put("folderId", folderId)
            put("displayName", displayName)
            put("filePath", filePath)
            put("pageCount", pageCount)
            put("sizeBytes", sizeBytes)
            if (coverPath != null) put("coverPath", coverPath)
            put("sha256Hash", sha256Hash)
            put("addedAt", addedAt)
            put("lastOpenedAt", lastOpenedAt)
            put("lastPage", lastPage)
        }
        return db.insert("note_documents", SQLiteDatabase.CONFLICT_NONE, cv)
    }

    private fun queryTopicSubjectId(db: androidx.sqlite.db.SupportSQLiteDatabase, topicId: Long): Long {
        return db.query("SELECT subjectId FROM topics WHERE id = ?", arrayOf(topicId)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    private fun insertQuestionSync(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        subjectId: Long,
        topicId: Long,
        questionImagePath: String?,
        answerImagePath: String?,
        isFavourite: Boolean,
        label: String?,
        marks: Int?,
        timeTakenSeconds: Int?,
        lastAttemptAt: Long?,
        questionHash: String?,
        isRevisit: Boolean,
        practisedAt: Long?,
        paperYear: Int?,
        paperType: String?,
        sortIndex: Int = 0,
        sourceText: String? = null,
        answerSourceText: String? = null,
        rendererVersion: Int = 1,
        isDone: Boolean = false
    ): Long {
        val cv = android.content.ContentValues().apply {
            put("subjectId", subjectId)
            put("topicId", topicId)
            if (questionImagePath != null) put("questionImagePath", questionImagePath)
            if (answerImagePath != null) put("answerImagePath", answerImagePath)
            put("isFavourite", if (isFavourite) 1 else 0)
            if (label != null) put("label", label)
            if (marks != null) put("marks", marks)
            if (timeTakenSeconds != null) put("timeTakenSeconds", timeTakenSeconds)
            if (lastAttemptAt != null) put("lastAttemptAt", lastAttemptAt)
            if (questionHash != null) put("questionHash", questionHash)
            put("isRevisit", if (isRevisit) 1 else 0)
            if (practisedAt != null) put("practisedAt", practisedAt)
            if (paperYear != null) put("paperYear", paperYear)
            if (paperType != null) put("paperType", paperType)
            put("sortIndex", sortIndex)
            if (sourceText != null) put("sourceText", sourceText)
            if (answerSourceText != null) put("answerSourceText", answerSourceText)
            put("rendererVersion", rendererVersion)
            put("isDone", if (isDone) 1 else 0)
        }
        return db.insert("questions", SQLiteDatabase.CONFLICT_NONE, cv)
    }

    private fun deleteRecursively(file: File) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteRecursively(it) }
        }
        runCatching { file.delete() }
    }

    private fun safeChildFile(parentDir: File, relativeName: String): File? {
        if (relativeName.isBlank()) return null
        val fileName = File(relativeName).name
        if (fileName.isBlank() || fileName == "." || fileName == "..") return null
        val target = File(parentDir, fileName)
        return if (target.canonicalPath.startsWith(parentDir.canonicalPath)) target else null
    }

    private fun addFileToZip(zipOut: ZipOutputStream, file: File, entryPath: String) {
        val ext = file.extension.lowercase()
        val entry = ZipEntry(entryPath)
        if (ext in PRECOMPRESSED_EXTENSIONS) {
            val length = file.length()
            val crc = computeCrc32(file)
            entry.method = ZipEntry.STORED
            entry.size = length
            entry.compressedSize = length
            entry.crc = crc
        } else {
            entry.method = ZipEntry.DEFLATED
        }
        zipOut.putNextEntry(entry)
        FileInputStream(file).use { input ->
            input.copyTo(zipOut)
        }
        zipOut.closeEntry()
    }

    private fun computeCrc32(file: File): Long {
        val crc = CRC32()
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                crc.update(buffer, 0, read)
            }
        }
        return crc.value
    }
}
