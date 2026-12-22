package com.example.data.util

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer

object DbSafetyManager {

    private const val TAG = "DbSafetyManager"
    private const val SAFETY_DIR_NAME = "safety"
    private const val MAX_DB_BACKUPS_TO_KEEP = 3
    private const val MAX_RESTORE_SAFETY_COPIES = 3

    private val _migrationError = MutableStateFlow<String?>(null)
    val migrationError: StateFlow<String?> = _migrationError.asStateFlow()

    private val _isDatabaseUpdating = MutableStateFlow(false)
    val isDatabaseUpdating: StateFlow<Boolean> = _isDatabaseUpdating.asStateFlow()

    fun getSafetyDir(context: Context): File {
        return File(context.filesDir, SAFETY_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun recordMigrationError(message: String) {
        _migrationError.value = message
    }

    fun clearMigrationError() {
        _migrationError.value = null
    }

    fun setDatabaseUpdating(updating: Boolean) {
        _isDatabaseUpdating.value = updating
    }

    fun isDatabaseUpdatePending(
        context: Context,
        targetVersion: Int,
        dbFile: File = context.getDatabasePath("study_vault.db")
    ): Boolean {
        if (!dbFile.exists() || dbFile.length() < 100L) return false
        val currentVersion = readSqliteUserVersion(dbFile)
        return currentVersion in 1 until targetVersion
    }

    /**
     * Reads SQLite's user_version integer directly from header bytes 60..63 without modifying
     * or opening the database file. Returns 0 if the file does not exist or is not a SQLite DB.
     */
    fun readSqliteUserVersion(dbFile: File): Int {
        if (!dbFile.exists() || dbFile.length() < 100L) return 0
        return try {
            RandomAccessFile(dbFile, "r").use { raf ->
                val header = ByteArray(100)
                val read = raf.read(header)
                if (read < 64) return 0
                val magic = String(header, 0, 15, Charsets.US_ASCII)
                if (!magic.startsWith("SQLite format 3")) return 0
                ByteBuffer.wrap(header, 60, 4).int
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read SQLite user_version from ${dbFile.name}", e)
            0
        }
    }

    /**
     * Copies [dbFile] to `filesDir/safety/db-before-v{existingVersion}.bak` BEFORE a schema
     * migration runs, retaining only the last 3 `.bak` copies.
     * Never throws if copying fails unexpectedly, though logs any failure clearly.
     */
    fun backupDatabaseBeforeMigrationIfNeeded(
        context: Context,
        targetVersion: Int,
        dbFile: File = context.getDatabasePath("study_vault.db")
    ): File? {
        if (!dbFile.exists() || dbFile.length() < 100L) return null
        val currentVersion = readSqliteUserVersion(dbFile)
        if (currentVersion <= 0 || currentVersion >= targetVersion) return null

        return try {
            val safetyDir = getSafetyDir(context)
            val destBak = File(safetyDir, "db-before-v$currentVersion.bak")
            val tempBak = File(safetyDir, "db-before-v$currentVersion.bak.tmp")

            // If this pre-migration snapshot wasn't already created, write it atomically
            if (!destBak.exists() || destBak.length() <= 0L) {
                FileInputStream(dbFile).use { input ->
                    FileOutputStream(tempBak).use { out ->
                        input.copyTo(out)
                        out.fd.sync()
                    }
                }
                if (tempBak.exists() && tempBak.length() > 0L) {
                    if (destBak.exists()) destBak.delete()
                    if (!tempBak.renameTo(destBak)) {
                        tempBak.copyTo(destBak, overwrite = true)
                        tempBak.delete()
                    }
                } else {
                    tempBak.delete()
                    return null
                }

                // Also preserve sidecar WAL/SHM if present on disk before migration touches anything
                val walFile = File(dbFile.parentFile, "${dbFile.name}-wal")
                if (walFile.exists() && walFile.length() > 0L) {
                    val destWal = File(safetyDir, "${destBak.name}-wal")
                    FileInputStream(walFile).use { input ->
                        FileOutputStream(destWal).use { out ->
                            input.copyTo(out)
                            out.fd.sync()
                        }
                    }
                }
            }

            pruneOldBackups(safetyDir)
            destBak
        } catch (e: Exception) {
            Log.e(TAG, "Failed creating pre-migration DB safety copy", e)
            null
        }
    }

    private fun pruneOldBackups(safetyDir: File) {
        val bakFiles = safetyDir.listFiles { f ->
            f.isFile && f.name.startsWith("db-before-v") && f.name.endsWith(".bak")
        }?.sortedByDescending { it.lastModified() } ?: return

        if (bakFiles.size > MAX_DB_BACKUPS_TO_KEEP) {
            bakFiles.drop(MAX_DB_BACKUPS_TO_KEEP).forEach { oldBak ->
                runCatching { oldBak.delete() }
                runCatching { File(safetyDir, "${oldBak.name}-wal").delete() }
                runCatching { File(safetyDir, "${oldBak.name}-shm").delete() }
            }
        }
    }

    fun listDatabaseSafetyBackups(context: Context): List<File> {
        val safetyDir = getSafetyDir(context)
        return safetyDir.listFiles { f ->
            f.isFile && f.name.startsWith("db-before-v") && f.name.endsWith(".bak")
        }?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    fun pruneRestoreSafetyArchives(safetyDir: File) {
        val archives = safetyDir.listFiles { f ->
            f.isFile && f.name.startsWith("before_restore_") && f.name.endsWith(".zip")
        }?.sortedByDescending { it.lastModified() } ?: return

        if (archives.size > MAX_RESTORE_SAFETY_COPIES) {
            archives.drop(MAX_RESTORE_SAFETY_COPIES).forEach { old ->
                runCatching { old.delete() }
            }
        }
    }
}
