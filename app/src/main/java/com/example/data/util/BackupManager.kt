package com.example.data.util

import android.content.Context
import android.net.Uri
import com.example.data.local.AppDatabase
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object BackupManager {

    /**
     * Exports the local SQLite database and all cropped question/answer images
     * into a single compressed .zip file at the user-specified destination Uri.
     */
    fun exportBackup(context: Context, destinationUri: Uri): Result<Int> {
        return runCatching {
            // Checkpoint database to flush WAL log to main db file
            try {
                val db = AppDatabase.getInstance(context)
                db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").close()
            } catch (e: Exception) {
                e.printStackTrace()
            }

            var entryCount = 0
            val outputStream = context.contentResolver.openOutputStream(destinationUri)
                ?: throw IllegalStateException("Could not open destination stream")

            ZipOutputStream(outputStream).use { zipOut ->
                // 1. Pack database file
                val dbFile = context.getDatabasePath("study_vault.db")
                if (dbFile.exists()) {
                    addFileToZip(zipOut, dbFile, "database/study_vault.db")
                    entryCount++
                }

                // Pack WAL / SHM files if present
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

                // 2. Pack cropped images directory
                val imagesDir = File(context.filesDir, "question_vault")
                if (imagesDir.exists() && imagesDir.isDirectory) {
                    imagesDir.listFiles()?.forEach { imageFile ->
                        if (imageFile.isFile) {
                            addFileToZip(zipOut, imageFile, "images/${imageFile.name}")
                            entryCount++
                        }
                    }
                }

                // 3. Pack note attachments directory
                val noteAttachmentsDir = File(context.filesDir, "note_attachments")
                if (noteAttachmentsDir.exists() && noteAttachmentsDir.isDirectory) {
                    noteAttachmentsDir.listFiles()?.forEach { attachmentFile ->
                        if (attachmentFile.isFile) {
                            addFileToZip(zipOut, attachmentFile, "note_attachments/${attachmentFile.name}")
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

            val dbFile = context.getDatabasePath("study_vault.db")
            dbFile.parentFile?.mkdirs()
            val imagesDir = File(context.filesDir, "question_vault").apply { mkdirs() }
            val noteAttachmentsDir = File(context.filesDir, "note_attachments").apply { mkdirs() }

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
        val entry = ZipEntry(entryPath)
        zipOut.putNextEntry(entry)
        FileInputStream(file).use { input ->
            input.copyTo(zipOut)
        }
        zipOut.closeEntry()
    }
}
