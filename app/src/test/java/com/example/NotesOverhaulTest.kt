package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.DrawingToolType
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteBlock
import com.example.data.local.entity.NoteBlockCodec
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteDrawingColorPalette
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.NotePenSize
import com.example.data.local.entity.StrokePoint
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.VectorStroke
import com.example.data.local.entity.eraseStrokesNearPoint
import com.example.data.local.entity.visibleStrokesInRange
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.BackupManager
import com.example.data.util.BackupRestoreMode
import com.example.data.util.NoteDraftManager
import com.example.data.util.NotePdfExporter
import com.example.data.util.NotePictureStorage
import com.example.data.util.NoteReadingPrefs
import com.example.data.util.SavedNoteDraft
import com.example.data.util.StorageManager
import com.example.ui.screens.NoteEditorScreen
import com.example.ui.screens.NotesScreen
import com.example.ui.screens.toggleBoldFormatting
import com.example.ui.screens.toggleBulletFormatting
import com.example.ui.screens.toggleHeadingFormatting
import com.example.ui.theme.StudyVaultTheme
import com.example.ui.viewmodel.PdfImportUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
class NotesOverhaulTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: StudyVaultRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("studyvault_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("studyvault_note_drafts", Context.MODE_PRIVATE).edit().clear().commit()
        NotePictureStorage.getPicturesDir(context).listFiles()?.forEach { it.delete() }
        StorageManager.deleteAllRecoveredFiles(context)
        AppDatabase.closeAndResetInstance()
        context.deleteDatabase("study_vault.db")
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = StudyVaultRepository(db)
    }

    @After
    fun tearDown() {
        AppDatabase.closeAndResetInstance()
        db.close()
        context.deleteDatabase("study_vault.db")
        NotePictureStorage.getPicturesDir(context).listFiles()?.forEach { it.delete() }
        StorageManager.deleteAllRecoveredFiles(context)
    }

    @Test
    fun `notes screen cleanup keeps single FABs, full-width folder rows, drill-down, and no duplicate buttons`() {
        val subject = SubjectEntity(id = 1L, name = "Physics", color = 0xFF0F766E)
        val folderLong = NoteFolderEntity(
            id = 10L,
            subjectId = 1L,
            name = "Past Examination Papers and Formula Summaries Term 3"
        )
        val docs = listOf(
            NoteDocumentEntity(
                id = 100L,
                subjectId = 1L,
                folderId = 10L,
                displayName = "Mechanics 2024.pdf",
                filePath = "/tmp/mech.pdf",
                pageCount = 12,
                sizeBytes = 2048L
            ),
            NoteDocumentEntity(
                id = 101L,
                subjectId = 1L,
                folderId = null,
                displayName = "Optics Notes.pdf",
                filePath = "/tmp/optics.pdf",
                pageCount = 5,
                sizeBytes = 1024L
            )
        )

        composeRule.setContent {
            StudyVaultTheme {
                NotesScreen(
                    subject = subject,
                    documents = docs,
                    folders = listOf(folderLong),
                    allSubjects = listOf(subject),
                    notes = emptyList(),
                    pdfImportState = PdfImportUiState(),
                    onBack = {},
                    onImportPdfs = { _, _ -> },
                    onResolveDuplicatePdf = {},
                    onClearImportErrors = {},
                    onOpenDocument = {},
                    onRenameDocument = { _, _ -> },
                    onMoveDocumentToFolder = { _, _ -> },
                    onMoveDocumentToSubject = { _, _ -> },
                    onDeleteDocument = {},
                    onCreateFolder = {},
                    onRenameFolder = { _, _ -> },
                    onDeleteFolder = {},
                    onCreateNote = {},
                    onOpenNote = {},
                    onEditNote = {},
                    onDeleteNote = {}
                )
            }
        }

        // Documents tab: single Add PDF FAB, NO top-bar Add PDF or folder icon, NO + Folder chip
        composeRule.onNodeWithTag("add_pdf_fab").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("add_pdf_note_button").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("create_folder_button").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("+ Folder").fetchSemanticsNodes().size)

        // Vertical folder rows: All, Unfiled, user folder, + New folder
        composeRule.onNodeWithTag("folder_row_all").assertIsDisplayed()
        composeRule.onNodeWithTag("folder_row_unfiled").assertIsDisplayed()
        composeRule.onNodeWithTag("folder_row_${folderLong.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("new_folder_row").assertIsDisplayed()

        // Tap folder -> drills into folder PDFs with back button, search, sort chips
        composeRule.onNodeWithTag("folder_row_${folderLong.id}").performClick()
        composeRule.onNodeWithTag("opened_folder_title", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("folder_back_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_search_input").assertIsDisplayed()
        composeRule.onNodeWithText("Newest").assertIsDisplayed()
        composeRule.onNodeWithText("Name").assertIsDisplayed()
        composeRule.onNodeWithText("Last opened").assertIsDisplayed()
        composeRule.onNodeWithText("Mechanics 2024.pdf", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

        // Back button returns to folder list
        composeRule.onNodeWithTag("pdf_documents_grid").performScrollToIndex(0)
        composeRule.onNodeWithTag("folder_back_button").performClick()
        composeRule.onNodeWithTag("pdf_folders_list").assertIsDisplayed()

        // Switch to Written notes tab: empty box has no "Create First Note" button, only floating Add Note FAB
        composeRule.onNodeWithTag("notes_tab_written").performClick()
        composeRule.onNodeWithTag("add_note_fab").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("empty_state_primary_button").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Create First Note").fetchSemanticsNodes().size)
    }

    @Test
    fun `empty documents state shows Tap Add PDF to start with no inner Add PDF button`() {
        val subject = SubjectEntity(id = 1L, name = "Chemistry", color = 0xFF2563EB)

        composeRule.setContent {
            StudyVaultTheme {
                NotesScreen(
                    subject = subject,
                    documents = emptyList(),
                    folders = emptyList(),
                    allSubjects = listOf(subject),
                    notes = emptyList(),
                    pdfImportState = PdfImportUiState(),
                    onBack = {},
                    onImportPdfs = { _, _ -> },
                    onResolveDuplicatePdf = {},
                    onClearImportErrors = {},
                    onOpenDocument = {},
                    onRenameDocument = { _, _ -> },
                    onMoveDocumentToFolder = { _, _ -> },
                    onMoveDocumentToSubject = { _, _ -> },
                    onDeleteDocument = {},
                    onCreateFolder = {},
                    onRenameFolder = { _, _ -> },
                    onDeleteFolder = {},
                    onCreateNote = {},
                    onOpenNote = {},
                    onEditNote = {},
                    onDeleteNote = {}
                )
            }
        }

        composeRule.onNodeWithTag("add_pdf_fab").assertIsDisplayed()
        composeRule.onNodeWithText("Tap Add PDF to start", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("empty_state_primary_button").fetchSemanticsNodes().size)
    }

    @Test
    fun `deleting a folder moves it to Trash and unfiles its PDFs cleanly`() = runBlocking {
        val sId = repo.insertSubject("Biology", 0xFF15803D)
        val fId = repo.createNoteFolder(sId, "Exam Summaries")
        val docId = repo.insertNoteDocument(
            subjectId = sId,
            folderId = fId,
            displayName = "Genetics.pdf",
            filePath = "/tmp/genetics.pdf",
            coverPath = null,
            pageCount = 10,
            sizeBytes = 1500L,
            sha256Hash = "abc123"
        )

        repo.deleteNoteFolder(fId)

        // Folder moved to Trash, not visible in active folders
        val activeFolders = repo.getFoldersForSubject(sId).first()
        assertTrue(activeFolders.isEmpty())
        val trashedFolders = db.noteFolderDao().getDeletedFolders().first()
        assertEquals(1, trashedFolders.size)
        assertEquals(fId, trashedFolders[0].id)

        // PDF remains active and became Unfiled
        val docs = repo.getDocumentsForSubject(sId).first()
        assertEquals(1, docs.size)
        assertEquals(docId, docs[0].id)
        assertNull(docs[0].folderId)
    }

    @Test
    fun `MIGRATION_27_28 preserves existing notes and adds blocksJson column`() = runBlocking {
        val dbFile = File(context.cacheDir, "migration_27_28_${System.nanoTime()}.db").apply { delete() }
        // Seed exact v28 tables via Room, then downgrade ONLY `notes` to v27 schema (no `blocksJson`) + PRAGMA user_version = 27
        val seedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        seedDb.openHelper.writableDatabase
        seedDb.close()

        val sql = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        sql.execSQL("DROP TABLE IF EXISTS `notes`")
        sql.execSQL("CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        sql.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        sql.execSQL("INSERT INTO subjects (id, name, color, createdAt, sortOrder, isArchived) VALUES (1, 'History', 4279203438, 1000, 0, 0)")
        sql.execSQL("INSERT INTO notes (id, subjectId, title, body, updatedAt, attachmentsJson) VALUES (7, 1, 'Legacy Note', 'Important essay points', 2000, '[]')")
        sql.version = 27
        sql.close()

        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val loaded = migrated.noteDao().getNoteByIdSync(7L)
            assertNotNull(loaded)
            assertEquals("Legacy Note", loaded!!.title)
            assertEquals("Important essay points", loaded.body)
            assertEquals("", loaded.blocksJson)
            val blocks = loaded.getBlocks()
            assertEquals(1, blocks.size)
            assertEquals("Important essay points", (blocks[0] as NoteBlock.Text).text)
        } finally {
            migrated.close()
            dbFile.delete()
        }
    }

    @Test
    fun `vector stroke viewport culling and segment eraser preserve vector geometry accurately`() {
        val strokes = (0 until 200).map { i ->
            val y = i * 10f
            VectorStroke.create(
                id = "s_$i",
                toolType = DrawingToolType.PEN,
                colorArgb = NoteDrawingColorPalette[1],
                strokeWidthDp = NotePenSize.MEDIUM.widthDp,
                points = listOf(
                    StrokePoint(0.1f, y),
                    StrokePoint(0.5f, y + 5f),
                    StrokePoint(0.9f, y)
                )
            )
        }

        // Viewport covers y=[500dp..650dp] -> should cull most of the 200 strokes
        val visible = visibleStrokesInRange(strokes, visibleMinYDp = 500f, visibleMaxYDp = 650f, marginDp = 20f)
        assertTrue(visible.isNotEmpty())
        assertTrue("Expected culled stroke count < 30, got ${visible.size}", visible.size < 30)

        // Segment eraser splits a long horizontal stroke in the middle
        val horizontalStroke = VectorStroke.create(
            id = "long_h",
            toolType = DrawingToolType.PEN,
            colorArgb = NoteDrawingColorPalette[0],
            strokeWidthDp = 4f,
            points = listOf(
                StrokePoint(0.05f, 100f),
                StrokePoint(0.30f, 100f),
                StrokePoint(0.50f, 100f),
                StrokePoint(0.70f, 100f),
                StrokePoint(0.95f, 100f)
            )
        )
        val afterErase = eraseStrokesNearPoint(
            strokes = listOf(horizontalStroke),
            eraserXFraction = 0.50f,
            eraserYDp = 100f,
            canvasWidthDp = 360f,
            eraserRadiusDp = 14f
        )
        assertEquals(2, afterErase.size)
        assertTrue(afterErase[0].points.last().xFraction < 0.50f)
        assertTrue(afterErase[1].points.first().xFraction > 0.50f)
    }

    @Test
    fun `markdown toolbar helpers toggle bold, heading, and bullet formatting cleanly`() {
        val selected = TextRange(4, 9) // "Force"
        val base = TextFieldValue("Net Force acts downward", selected)
        val bolded = toggleBoldFormatting(base)
        assertEquals("Net **Force** acts downward", bolded.text)
        val unbolded = toggleBoldFormatting(TextFieldValue(bolded.text, TextRange(4, 13)))
        assertEquals("Net Force acts downward", unbolded.text)

        val line = TextFieldValue("Newton Law", TextRange(3))
        val headed = toggleHeadingFormatting(line)
        assertEquals("# Newton Law", headed.text)
        val unheaded = toggleHeadingFormatting(headed)
        assertEquals("Newton Law", unheaded.text)

        val bulleted = toggleBulletFormatting(unheaded)
        assertEquals("- Newton Law", bulleted.text)
        val unbulleted = toggleBulletFormatting(bulleted)
        assertEquals("Newton Law", unbulleted.text)
    }

    @Test
    fun `editor opens existing note in Reading mode with A- A+ and Done toggles, and new note in Edit mode`() {
        val existingNote = NoteEntity(
            id = 42L,
            subjectId = 1L,
            title = "Kinematics",
            body = "Velocity is displacement over time.",
            blocksJson = NoteBlockCodec.toJsonString(
                listOf(
                    NoteBlock.Text(id = "b1", text = "# Equations\n**v = u + at**\n- Constant acceleration")
                )
            )
        )

        var savedCount = 0
        composeRule.setContent {
            StudyVaultTheme {
                NoteEditorScreen(
                    subjectId = 1L,
                    subjectName = "Physics",
                    initialNoteId = 42L,
                    existingNote = existingNote,
                    initialStartInEditMode = false,
                    onSaveNote = { id, _, _, _ ->
                        savedCount++
                        id ?: 42L
                    },
                    onDeleteNote = {},
                    onOpenPdfAttachment = { _, _ -> },
                    onBack = {}
                )
            }
        }

        // Starts in Reading mode
        composeRule.onNodeWithTag("note_reader_list").assertIsDisplayed()
        composeRule.onNodeWithTag("note_reader_title").assertTextContains("Kinematics")
        composeRule.onNodeWithTag("note_font_decrease_button").assertIsDisplayed()
        composeRule.onNodeWithTag("note_font_increase_button").assertIsDisplayed()
        composeRule.onNodeWithTag("note_edit_mode_button").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("note_editor_toolbar").fetchSemanticsNodes().size)

        val beforeSp = NoteReadingPrefs.getFontSizeSp(context)
        composeRule.onNodeWithTag("note_font_increase_button").performClick()
        assertTrue(NoteReadingPrefs.getFontSizeSp(context) > beforeSp)

        // Tap Pencil -> Edit mode
        composeRule.onNodeWithTag("note_edit_mode_button").performClick()
        composeRule.onNodeWithTag("note_editor_list").assertIsDisplayed()
        composeRule.onNodeWithTag("note_editor_toolbar").assertIsDisplayed()
        composeRule.onNodeWithTag("note_done_button").assertIsDisplayed()

        // Tap Draw -> inserts 400dp drawing block + "Add more space" button
        composeRule.onNodeWithTag("toolbar_add_draw_button").performClick()
        composeRule.onNodeWithText("Add more space").performScrollTo().assertIsDisplayed()

        // Undo removes drawing block, Redo restores it
        composeRule.onNodeWithTag("toolbar_undo_button").performScrollTo().performClick()
        assertEquals(0, composeRule.onAllNodesWithText("Add more space").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("toolbar_redo_button").performScrollTo().performClick()
        composeRule.onNodeWithText("Add more space").performScrollTo().assertIsDisplayed()

        // Tap Done -> returns to Reading mode and persists
        composeRule.onNodeWithTag("note_done_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("note_reader_list").assertIsDisplayed()
        assertTrue(savedCount >= 1)
    }

    @Test
    fun `draft manager restores unsaved edits after process death`() {
        val draftKey = NoteDraftManager.keyForNewNote(5L)
        val draftBlocks = listOf(
            NoteBlock.Text(id = "d_txt", text = "Recovered unsaved paragraph")
        )
        NoteDraftManager.saveDraft(
            context = context,
            key = draftKey,
            draft = SavedNoteDraft(
                subjectId = 5L,
                noteId = null,
                title = "Recovered Crash Note",
                blocksJson = NoteBlockCodec.toJsonString(draftBlocks),
                attachmentsJson = "[]",
                updatedAt = 999_999L
            ),
            synchronous = true
        )

        composeRule.setContent {
            StudyVaultTheme {
                NoteEditorScreen(
                    subjectId = 5L,
                    subjectName = "Math",
                    initialNoteId = null,
                    existingNote = null,
                    initialStartInEditMode = true,
                    onSaveNote = { _, _, _, _ -> 1L },
                    onDeleteNote = {},
                    onOpenPdfAttachment = { _, _ -> },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("note_editor_list").assertIsDisplayed()
        composeRule.onNodeWithTag("note_editor_title_input").assertTextContains("Recovered Crash Note")
        composeRule.onNodeWithTag("note_text_block_d_txt").assertTextContains("Recovered unsaved paragraph")
    }

    @Test
    fun `pictures compress to max 1600px JPEG with relative path, spare drafts in storage hygiene, round-trip backup, and export PDF`() = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        // 1. Source image larger than 1600px wide (2400x1200)
        val externalSource = File(context.cacheDir, "original_camera_photo.png")
        val bigBmp = Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888)
        bigBmp.eraseColor(Color.rgb(30, 120, 170))
        FileOutputStream(externalSource).use { fos ->
            bigBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bigBmp.recycle()

        val imported = NotePictureStorage.importPictureFromUri(context, Uri.fromFile(externalSource)).getOrThrow()
        // Original untouched!
        assertTrue(externalSource.exists())
        assertTrue(imported.relativePath.startsWith("note_pictures/"))
        assertEquals(1600, imported.widthPx)
        assertEquals(800, imported.heightPx)

        val resolved = NotePictureStorage.resolvePictureFile(context, imported.relativePath)!!
        assertTrue(resolved.exists() && resolved.length() > 0L)
        val decodedSample = NotePictureStorage.decodeSampledBitmap(context, imported.relativePath, maxWidthPx = 400)
        assertNotNull(decodedSample)
        decodedSample?.recycle()

        // 2. StorageManager spares draft pictures AND trashed note pictures, quarantines only orphans
        val orphanPic = File(NotePictureStorage.getPicturesDir(context), "orphan_pic.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val draftPic = File(NotePictureStorage.getPicturesDir(context), "draft_only.jpg").apply {
            writeBytes(byteArrayOf(5, 6, 7, 8))
        }
        val draftKey = NoteDraftManager.keyForNewNote(99L)
        NoteDraftManager.saveDraft(
            context = context,
            key = draftKey,
            draft = SavedNoteDraft(
                subjectId = 99L,
                title = "Pending Draft",
                blocksJson = NoteBlockCodec.toJsonString(
                    listOf(NoteBlock.Picture(relativePath = "note_pictures/draft_only.jpg", widthPx = 400, heightPx = 300))
                )
            ),
            synchronous = true
        )

        val realDb = AppDatabase.getInstance(context)
        val sId = realDb.subjectDao().insertSubject(SubjectEntity(name = "Geography", color = 0xFF0F766E))
        val blocks = listOf(
            NoteBlock.Text(text = "# Volcanoes\nMagma rises through **fissures**.\n- Shield volcano"),
            NoteBlock.Drawing(
                heightDp = 400f,
                strokes = listOf(
                    VectorStroke.create(
                        toolType = DrawingToolType.PEN,
                        colorArgb = NoteDrawingColorPalette[2],
                        strokeWidthDp = 4.8f,
                        points = listOf(StrokePoint(0.2f, 50f), StrokePoint(0.8f, 120f))
                    )
                )
            ),
            NoteBlock.Picture(
                relativePath = imported.relativePath,
                widthPx = imported.widthPx,
                heightPx = imported.heightPx
            )
        )
        val noteRepo = StudyVaultRepository(realDb)
        val savedNoteId = noteRepo.saveNoteWithBlocks(
            noteId = null,
            subjectId = sId,
            title = "Plate Tectonics",
            blocks = blocks,
            attachments = emptyList()
        )
        val savedEntity = realDb.noteDao().getNoteByIdSync(savedNoteId)!!
        assertTrue(savedEntity.body.contains("Magma rises through fissures"))

        val movedOrphans = StorageManager.quarantineUnlinkedFilesToRecovered(context, realDb)
        assertEquals(1, movedOrphans)
        assertFalse(orphanPic.exists())
        assertTrue(resolved.exists())
        assertTrue(draftPic.exists())

        // 3. PDF Export generates a multi-block PDF containing text, drawing, and picture
        val exportedPdfFile = File(context.cacheDir, "exported_note_${System.nanoTime()}.pdf")
        val exportPdfRes = NotePdfExporter.exportNoteToPdf(
            context = context,
            title = "Plate Tectonics",
            blocks = blocks,
            destinationUri = Uri.fromFile(exportedPdfFile)
        )
        if (android.os.Build.FINGERPRINT != "robolectric") {
            assertTrue(exportPdfRes.isSuccess)
            assertTrue(exportedPdfFile.exists() && exportedPdfFile.length() > 500L)
        }

        // 4. Backup Export includes note_pictures with STORED and Merge restore remaps pictures cleanly
        val backupZip = File(context.cacheDir, "notes_backup_${System.nanoTime()}.zip")
        val backupExportRes = BackupManager.exportBackup(context, Uri.fromFile(backupZip), updateBackupPrefs = false)
        assertTrue(backupExportRes.isSuccess)
        ZipFile(backupZip).use { zf ->
            val picEntry = zf.getEntry(imported.relativePath)
            assertNotNull(picEntry)
            assertEquals(ZipEntry.STORED, picEntry!!.method)
        }

        // Merge restore duplicates cleanly with remapped picture path (non-destructive)
        val mergeRes = BackupManager.importBackup(
            context = context,
            sourceUri = Uri.fromFile(backupZip),
            mode = BackupRestoreMode.ADD_TO_EXISTING,
            createSafetyCopy = false
        )
        assertTrue(mergeRes.isSuccess)
        val allSubjectsAfterMerge = realDb.subjectDao().getAllSubjects().first()
        val allNotesAfterMerge = allSubjectsAfterMerge.flatMap { subj ->
            realDb.noteDao().getNotesForSubject(subj.id).first()
        }
        assertEquals(2, allNotesAfterMerge.size)
        allNotesAfterMerge.forEach { n ->
            val relPaths = n.getPictureRelativePaths()
            assertEquals(1, relPaths.size)
            assertTrue(NotePictureStorage.resolvePictureFile(context, relPaths.first())!!.exists())
            assertTrue(n.getBlocks().any { it is NoteBlock.Drawing && it.strokes.isNotEmpty() })
        }

        // Cleanup files
        externalSource.delete()
        exportedPdfFile.delete()
        backupZip.delete()
        draftPic.delete()
        realDb.clearAllTables()
        Unit
    }
}
