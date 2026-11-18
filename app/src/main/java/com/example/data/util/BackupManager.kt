package com.example.data.util

import android.content.Context
import android.net.Uri
import com.example.data.local.AppDatabase
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object BackupManager {

    private val PRECOMPRESSED_EXTENSIONS = setOf("webp", "jpg", "jpeg", "png", "pdf", "zip")

    /**
     * Exports the local SQLite database and all question/answer images & note attachments
     * into a .zip archive. Already-compressed media (WebP, JPEG, PNG, PDF) is written with
     * ZipEntry.STORED to avoid double-compressing and bloating backup size/CPU time.
     */
    fun exportBackup(context: Context, destinationUri: Uri): Result<Int> {
        return runCatching {
            try {
                val db = AppDatabase.getInstance(context)
                db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                    cursor.moveToFirst()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            var entryCount = 0
            val outputStream = context.contentResolver.openOutputStream(destinationUri)
                ?: throw IllegalStateException("Could not open destination stream")

            ZipOutputStream(outputStream).use { zipOut ->
                // 1. Pack database file (DEFLATED)
                val dbFile = context.getDatabasePath("study_vault.db")
                if (dbFile.exists()) {
                    addFileToZip(zipOut, dbFile, "database/study_vault.db")
                    entryCount++
                }

                val walFile = File(dbFile.parentFile, "study_vault.db-wal")
                if (walFile.exists()) {
                    addFileToZip(zipOut, walFile, "database/study_vault.db-wal")
                    entryCount++
                }

                val shmFile = File(dbFile.parentFile, "study_vault.db-shm")
                if (shmFile.exists()) {
                    addFileToZip(zipOut, shmFile, "database/study_vault.db-shm")
                    entryCount++
                }

                // 2. Pack cropped images directory (STORED for .webp/.jpg/.png)
                val imagesDir = File(context.filesDir, "question_vault")
                if (imagesDir.exists() && imagesDir.isDirectory) {
                    imagesDir.listFiles()?.forEach { imageFile ->
                        if (imageFile.isFile) {
                            addFileToZip(zipOut, imageFile, "images/${imageFile.name}")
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
            }

            entryCount
        }
    }

    /**
     * Imports and restores the database, question images, and note attachments from a .zip backup archive.
     */
    fun importBackup(context: Context, sourceUri: Uri): Result<Int> {
        return runCatching {
            var restoredCount = 0
            val inputStream: InputStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Could not open source backup stream")

            AppDatabase.closeAndResetInstance()

            val dbFile = context.getDatabasePath("study_vault.db")
            dbFile.parentFile?.mkdirs()
            File(dbFile.parentFile, "study_vault.db-wal").delete()
            File(dbFile.parentFile, "study_vault.db-shm").delete()
            val imagesDir = File(context.filesDir, "question_vault").apply { mkdirs() }
            val noteAttachmentsDir = File(context.filesDir, "note_attachments").apply { mkdirs() }
            val noteCoversDir = File(context.filesDir, "note_covers").apply { mkdirs() }

            ZipInputStream(inputStream).use { zipIn ->
                var entry: ZipEntry? = zipIn.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val entryName = entry.name
                        val targetFile: File? = when {
                            entryName.startsWith("database/study_vault.db-wal") ->
                                File(dbFile.parentFile, "study_vault.db-wal")
                            entryName.startsWith("database/study_vault.db-shm") ->
                                File(dbFile.parentFile, "study_vault.db-shm")
                            entryName.startsWith("database/study_vault.db") ->
                                dbFile
                            entryName.startsWith("images/") -> {
                                val fileName = entryName.substringAfter("images/")
                                File(imagesDir, fileName)
                            }
                            entryName.startsWith("note_attachments/") -> {
                                val fileName = entryName.substringAfter("note_attachments/")
                                File(noteAttachmentsDir, fileName)
                            }
                            entryName.startsWith("note_covers/") -> {
                                val fileName = entryName.substringAfter("note_covers/")
                                File(noteCoversDir, fileName)
                            }
                            else -> null
                        }

                        if (targetFile != null) {
                            targetFile.parentFile?.mkdirs()
                            FileOutputStream(targetFile).use { out ->
                                zipIn.copyTo(out)
                            }
                            restoredCount++
                        }
                    }
                    zipIn.closeEntry()
                    entry = zipIn.nextEntry
                }
            }

            restoredCount
        }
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
