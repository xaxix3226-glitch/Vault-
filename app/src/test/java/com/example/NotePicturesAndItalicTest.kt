package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.NoteBlock
import com.example.data.local.entity.NoteBlockCodec
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.BackupManager
import com.example.data.util.BackupRestoreMode
import com.example.data.util.NotePictureStorage
import com.example.ui.screens.NoteEditorScreen
import com.example.ui.screens.toggleItalicFormatting
import com.example.ui.theme.StudyVaultTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotePicturesAndItalicTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: StudyVaultRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = StudyVaultRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `picture block widthFraction and caption round-trip JSON and default missing widthFraction`() {
        val original = listOf(
            NoteBlock.Picture(
                id = "pic1",
                relativePath = "note_pictures/sample.jpg",
                widthPx = 1200,
                heightPx = 800,
                caption = "Force diagram on rough surface",
                widthFraction = 0.7f
            ),
            NoteBlock.Picture(
                id = "pic2",
                relativePath = "note_pictures/clamped.jpg",
                widthPx = 800,
                heightPx = 600,
                caption = "",
                widthFraction = 0.1f // below min -> clamped to 0.25f
            )
        )

        val encoded = NoteBlockCodec.toJsonString(original)
        val decoded = NoteBlockCodec.fromJsonString(encoded)
        assertEquals(2, decoded.size)

        val p1 = decoded[0] as NoteBlock.Picture
        assertEquals("note_pictures/sample.jpg", p1.relativePath)
        assertEquals("Force diagram on rough surface", p1.caption)
        assertEquals(0.7f, p1.widthFraction, 0.001f)

        val p2 = decoded[1] as NoteBlock.Picture
        assertEquals(NoteBlock.MIN_PICTURE_WIDTH_FRACTION, p2.widthFraction, 0.001f)

        // Legacy note JSON without widthFraction defaults to 1.0f
        val legacyJson = """[{"type":"picture","id":"old","relativePath":"note_pictures/old.jpg","widthPx":640,"heightPx":480,"caption":"Legacy"}]"""
        val legacyDecoded = NoteBlockCodec.fromJsonString(legacyJson).first() as NoteBlock.Picture
        assertEquals(NoteBlock.DEFAULT_PICTURE_WIDTH_FRACTION, legacyDecoded.widthFraction, 0.001f)
        assertEquals("Legacy", legacyDecoded.caption)
    }

    @Test
    fun `toggleItalicFormatting wraps unwraps inserts placeholder and preserves bold markers`() {
        val empty = toggleItalicFormatting(TextFieldValue("", TextRange(0)))
        assertEquals("*italic*", empty.text)
        assertEquals(TextRange(1, 7), empty.selection)

        val wrapped = toggleItalicFormatting(TextFieldValue("hello world", TextRange(0, 5)))
        assertEquals("*hello* world", wrapped.text)
        assertEquals(TextRange(1, 6), wrapped.selection)

        val unwrapped = toggleItalicFormatting(TextFieldValue("*hello* world", TextRange(0, 7)))
        assertEquals("hello world", unwrapped.text)
        assertEquals(TextRange(0, 5), unwrapped.selection)

        val boldPlusItalic = toggleItalicFormatting(TextFieldValue("**bold**", TextRange(0, 8)))
        assertEquals("***bold***", boldPlusItalic.text)
        assertEquals(TextRange(1, 9), boldPlusItalic.selection)

        val boldOnlyAgain = toggleItalicFormatting(TextFieldValue("***bold***", TextRange(0, 10)))
        assertEquals("**bold**", boldOnlyAgain.text)

        val stripped = NoteBlockCodec.stripInlineFormatting("# Title\n**bold** and *italic* with ***both***")
        assertEquals("Title\nbold and italic with both", stripped)
    }

    @Test
    fun `editor shows italic button next to bold, corner handles, S M L Full resize, caption, replace, and delete with undo`() {
        val picFile = createTestPictureFile("editor_pic_test.jpg")
        val relativePath = "note_pictures/${picFile.name}"

        val existingNote = NoteEntity(
            id = 101L,
            subjectId = 1L,
            title = "Friction Lab",
            body = "Compare the two cases.",
            blocksJson = NoteBlockCodec.toJsonString(
                listOf(
                    NoteBlock.Text(id = "t1", text = "Compare the two cases."),
                    NoteBlock.Picture(
                        id = "p1",
                        relativePath = relativePath,
                        widthPx = 800,
                        heightPx = 600,
                        caption = "",
                        widthFraction = 0.8f
                    )
                )
            )
        )

        val trashedPictures = mutableListOf<NoteBlock.Picture>()
        val undoneTrashIds = mutableListOf<Long>()

        composeRule.setContent {
            StudyVaultTheme {
                NoteEditorScreen(
                    subjectId = 1L,
                    subjectName = "Physics",
                    initialNoteId = 101L,
                    existingNote = existingNote,
                    initialStartInEditMode = true,
                    onSaveNote = { id, _, _, _ -> id ?: 101L },
                    onDeleteNote = {},
                    onOpenPdfAttachment = { _, _ -> },
                    onBack = {},
                    onMovePictureToTrash = { pic ->
                        trashedPictures.add(pic)
                        77L
                    },
                    onUndoTrashedPicture = { trashId ->
                        undoneTrashIds.add(trashId)
                    }
                )
            }
        }

        composeRule.waitForIdle()

        // Bold, Italic, and Picture buttons exist in normal editing toolbar
        composeRule.onNodeWithTag("toolbar_bold_button").assertIsDisplayed()
        composeRule.onNodeWithTag("toolbar_italic_button").assertIsDisplayed()
        composeRule.onNodeWithTag("toolbar_add_picture_button").assertIsDisplayed()

        // Picture button opens Gallery/Camera chooser
        composeRule.onNodeWithTag("toolbar_add_picture_button").performClick()
        composeRule.onNodeWithTag("pick_picture_gallery_button").assertIsDisplayed()
        composeRule.onNodeWithTag("take_picture_camera_button").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()

        // Tap picture -> selects it, shows 4 corner handles, live % badge, and controls toolbar
        composeRule.onNodeWithTag("note_picture_surface_p1").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("picture_controls_toolbar").assertIsDisplayed()
        composeRule.onNodeWithText("Drag a corner to resize").assertIsDisplayed()
        composeRule.onNodeWithTag("picture_handle_top_start_p1").assertExists()
        composeRule.onNodeWithTag("picture_handle_top_end_p1").assertExists()
        composeRule.onNodeWithTag("picture_handle_bottom_start_p1").assertExists()
        composeRule.onNodeWithTag("picture_handle_bottom_end_p1").assertExists()
        composeRule.onNodeWithTag("picture_size_badge_p1", useUnmergedTree = true).assertTextContains("80%")

        // S / M / L / Full resize presets update live % badge
        composeRule.onNodeWithTag("picture_size_s").performClick()
        composeRule.onNodeWithTag("picture_size_badge_p1", useUnmergedTree = true).assertTextContains("40%")

        composeRule.onNodeWithTag("picture_size_m").performClick()
        composeRule.onNodeWithTag("picture_size_badge_p1", useUnmergedTree = true).assertTextContains("60%")

        composeRule.onNodeWithTag("picture_size_l").performClick()
        composeRule.onNodeWithTag("picture_size_badge_p1", useUnmergedTree = true).assertTextContains("80%")

        composeRule.onNodeWithTag("picture_size_full").performClick()
        composeRule.onNodeWithTag("picture_size_badge_p1", useUnmergedTree = true).assertTextContains("100%")

        // Replace opens "Replace Picture" source chooser
        composeRule.onNodeWithTag("picture_toolbar_replace").performClick()
        composeRule.onNodeWithText("Replace Picture").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()

        // Caption dialog saves caption and shows it below picture
        composeRule.onNodeWithTag("picture_toolbar_caption").performClick()
        composeRule.onNodeWithTag("picture_caption_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("picture_caption_input").performTextClearance()
        composeRule.onNodeWithTag("picture_caption_input").performTextInput("Block pulled across a rough surface")
        composeRule.onNodeWithTag("picture_caption_save_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("picture_caption_p1").assertTextContains("Block pulled across a rough surface")

        // Delete moves picture to Trash and Undo restores it
        composeRule.onNodeWithTag("picture_toolbar_delete").performClick()
        composeRule.waitForIdle()
        assertEquals(1, trashedPictures.size)
        assertEquals(0, composeRule.onAllNodesWithTag("note_picture_block_p1").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Picture moved to Trash").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(77L), undoneTrashIds)
        composeRule.onNodeWithTag("note_picture_block_p1").assertExists()

        // Switch to reading view -> tapping picture opens full-screen pinch-to-zoom viewer
        composeRule.onNodeWithTag("note_done_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("note_picture_surface_p1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("note_picture_zoom_viewer").assertIsDisplayed()
        composeRule.onNodeWithTag("close_zoom_viewer_button").performClick()

        picFile.delete()
    }

    @Test
    fun `trash picture repository helper preserves image file and backup preserves widthFraction and caption`() = runBlocking(Dispatchers.IO) {
        val realDb = AppDatabase.getInstance(context)
        val subjectId = realDb.subjectDao().insertSubject(SubjectEntity(name = "Physics", color = 0xFF0F766E))

        val src = File(context.cacheDir, "backup_pic_src.png")
        val bmp = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(15, 118, 110))
        FileOutputStream(src).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        val imported = NotePictureStorage.importPictureFromUri(context, Uri.fromFile(src)).getOrThrow()
        val picFile = NotePictureStorage.resolvePictureFile(context, imported.relativePath)!!
        assertTrue(picFile.exists())

        val realRepo = StudyVaultRepository(realDb)
        val picBlock = NoteBlock.Picture(
            id = "pb_trash",
            relativePath = imported.relativePath,
            widthPx = imported.widthPx,
            heightPx = imported.heightPx,
            caption = "Measured incline",
            widthFraction = 0.6f
        )

        // Move picture to Trash creates a soft-deleted row and keeps the file
        val trashedId = realRepo.movePictureBlockToTrash(subjectId, picBlock)
        assertTrue(trashedId > 0L)
        val trashedRow = realDb.noteDao().getNoteByIdIncludingTrashSync(trashedId)
        assertNotNull(trashedRow)
        assertNotNull(trashedRow!!.deletedAt)
        assertEquals("Measured incline", trashedRow.title)
        assertTrue(picFile.exists())

        // Undo removes only the temporary trashed DB row and keeps the file
        realRepo.undoTrashedPicture(trashedId)
        assertNull(realDb.noteDao().getNoteByIdIncludingTrashSync(trashedId))
        assertTrue(picFile.exists())

        // Save in a real note and verify backup export/import keeps widthFraction & caption
        realRepo.saveNoteWithBlocks(
            subjectId = subjectId,
            noteId = null,
            title = "Inclined Planes",
            blocks = listOf(picBlock),
            attachments = emptyList()
        )
        val backupZip = File(context.cacheDir, "pic_attrs_backup_${System.nanoTime()}.zip")
        val exportRes = BackupManager.exportBackup(context, Uri.fromFile(backupZip), updateBackupPrefs = false)
        assertTrue(exportRes.isSuccess)

        val importRes = BackupManager.importBackup(
            context = context,
            sourceUri = Uri.fromFile(backupZip),
            mode = BackupRestoreMode.ADD_TO_EXISTING,
            createSafetyCopy = false
        )
        assertTrue(importRes.isSuccess)

        val allSubjects = realDb.subjectDao().getAllSubjects().first()
        val allNotes = allSubjects.flatMap { realDb.noteDao().getNotesForSubject(it.id).first() }
        assertEquals(2, allNotes.size)
        allNotes.forEach { n ->
            val p = n.getBlocks().filterIsInstance<NoteBlock.Picture>().single()
            assertEquals(0.6f, p.widthFraction, 0.001f)
            assertEquals("Measured incline", p.caption)
            assertTrue(p.relativePath.startsWith("note_pictures/"))
            assertTrue(NotePictureStorage.resolvePictureFile(context, p.relativePath)!!.exists())
        }

        src.delete()
        backupZip.delete()
        realDb.clearAllTables()
        Unit
    }

    private fun createTestPictureFile(name: String): File {
        val dir = NotePictureStorage.getPicturesDir(context)
        val file = File(dir, name)
        val bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(24, 96, 120))
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bmp.recycle()
        return file
    }
}
