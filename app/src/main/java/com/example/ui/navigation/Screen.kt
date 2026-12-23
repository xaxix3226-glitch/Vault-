package com.example.ui.navigation

import org.json.JSONArray
import org.json.JSONObject

sealed interface StudyVaultScreen {
    data object Home : StudyVaultScreen
    data object Settings : StudyVaultScreen
    data object StorageSettings : StudyVaultScreen
    data object Trash : StudyVaultScreen
    data object ArchivedSubjects : StudyVaultScreen
    data class SubjectHome(val subjectId: Long) : StudyVaultScreen
    data class SubjectSearch(val subjectId: Long, val initialRevisitOnly: Boolean = false) : StudyVaultScreen
    data class PracticeProblems(val subjectId: Long) : StudyVaultScreen
    data class Papers(val subjectId: Long) : StudyVaultScreen
    data class AddPaper(val subjectId: Long, val initialFolderId: Long? = null) : StudyVaultScreen
    data class PaperViewer(val subjectId: Long, val paperId: Long) : StudyVaultScreen
    data class ExportPdf(val subjectId: Long, val initialTopicId: Long? = null) : StudyVaultScreen
    data class TopicQuestions(val subjectId: Long, val topicId: Long, val topicName: String) : StudyVaultScreen
    data class QuestionViewer(
        val title: String,
        val subjectId: Long,
        val topicId: Long? = null,
        val tappedQuestionId: Long? = null,
        val questionIds: List<Long>,
        val initialIndex: Int = 0
    ) : StudyVaultScreen
    data class Favourites(val subjectId: Long) : StudyVaultScreen
    data class ReferenceSheets(val subjectId: Long) : StudyVaultScreen
    data class Notes(val subjectId: Long) : StudyVaultScreen
    data class NoteEditor(
        val subjectId: Long,
        val noteId: Long? = null,
        val startInEditMode: Boolean = (noteId == null)
    ) : StudyVaultScreen
    data class PdfNoteViewer(
        val subjectId: Long,
        val documentId: Long = 0L,
        val noteId: Long = 0L,
        val attachmentId: String = "",
        val filePath: String,
        val displayName: String,
        val initialPage: Int = 0
    ) : StudyVaultScreen
    data class ImportEngine(
        val subjectId: Long,
        val targetTopicId: Long? = null,
        val initialDocUri: String? = null,
        val initialDocUris: List<String>? = null,
        val replaceQuestionId: Long? = null,
        val isReplacingAnswer: Boolean = false,
        val resumeSessionId: String? = null,
        val aiReviewResultId: Long? = null,
        val aiFailedPaperId: Long? = null
    ) : StudyVaultScreen
    data class TextQuestionEditor(
        val subjectId: Long,
        val topicId: Long? = null,
        val editQuestionId: Long? = null,
        val addAnswerOnlyQuestionId: Long? = null
    ) : StudyVaultScreen
    data class AiImportSetup(
        val subjectId: Long,
        val targetTopicId: Long? = null,
        val libraryPaperId: Long? = null
    ) : StudyVaultScreen
    data class AiJobs(
        val subjectId: Long
    ) : StudyVaultScreen
    data class AiImportInbox(
        val subjectId: Long,
        val jobId: Long? = null,
        val questionLabelFilter: String? = null
    ) : StudyVaultScreen

    fun toJson(): JSONObject {
        return JSONObject().apply {
            when (this@StudyVaultScreen) {
                is Home -> put("type", "Home")
                is Settings -> put("type", "Settings")
                is StorageSettings -> put("type", "StorageSettings")
                is Trash -> put("type", "Trash")
                is ArchivedSubjects -> put("type", "ArchivedSubjects")
                is SubjectHome -> {
                    put("type", "SubjectHome")
                    put("subjectId", subjectId)
                }
                is SubjectSearch -> {
                    put("type", "SubjectSearch")
                    put("subjectId", subjectId)
                    put("initialRevisitOnly", initialRevisitOnly)
                }
                is PracticeProblems -> {
                    put("type", "PracticeProblems")
                    put("subjectId", subjectId)
                }
                is Papers -> {
                    put("type", "Papers")
                    put("subjectId", subjectId)
                }
                is AddPaper -> {
                    put("type", "AddPaper")
                    put("subjectId", subjectId)
                    if (initialFolderId != null) put("initialFolderId", initialFolderId)
                }
                is PaperViewer -> {
                    put("type", "PaperViewer")
                    put("subjectId", subjectId)
                    put("paperId", paperId)
                }
                is ExportPdf -> {
                    put("type", "ExportPdf")
                    put("subjectId", subjectId)
                    if (initialTopicId != null) put("initialTopicId", initialTopicId)
                }
                is TopicQuestions -> {
                    put("type", "TopicQuestions")
                    put("subjectId", subjectId)
                    put("topicId", topicId)
                    put("topicName", topicName)
                }
                is QuestionViewer -> {
                    put("type", "QuestionViewer")
                    put("title", title)
                    put("subjectId", subjectId)
                    if (topicId != null) put("topicId", topicId)
                    if (tappedQuestionId != null) put("tappedQuestionId", tappedQuestionId)
                    put("questionIds", JSONArray(questionIds))
                    put("initialIndex", initialIndex)
                }
                is Favourites -> {
                    put("type", "Favourites")
                    put("subjectId", subjectId)
                }
                is ReferenceSheets -> {
                    put("type", "ReferenceSheets")
                    put("subjectId", subjectId)
                }
                is Notes -> {
                    put("type", "Notes")
                    put("subjectId", subjectId)
                }
                is NoteEditor -> {
                    put("type", "NoteEditor")
                    put("subjectId", subjectId)
                    if (noteId != null) put("noteId", noteId)
                    put("startInEditMode", startInEditMode)
                }
                is PdfNoteViewer -> {
                    put("type", "PdfNoteViewer")
                    put("subjectId", subjectId)
                    put("documentId", documentId)
                    put("noteId", noteId)
                    put("attachmentId", attachmentId)
                    put("filePath", filePath)
                    put("displayName", displayName)
                    put("initialPage", initialPage)
                }
                is ImportEngine -> {
                    put("type", "ImportEngine")
                    put("subjectId", subjectId)
                    if (targetTopicId != null) put("targetTopicId", targetTopicId)
                    if (initialDocUri != null) put("initialDocUri", initialDocUri)
                    if (initialDocUris != null) put("initialDocUris", JSONArray(initialDocUris))
                    if (replaceQuestionId != null) put("replaceQuestionId", replaceQuestionId)
                    put("isReplacingAnswer", isReplacingAnswer)
                    if (resumeSessionId != null) put("resumeSessionId", resumeSessionId)
                    if (aiReviewResultId != null) put("aiReviewResultId", aiReviewResultId)
                    if (aiFailedPaperId != null) put("aiFailedPaperId", aiFailedPaperId)
                }
                is TextQuestionEditor -> {
                    put("type", "TextQuestionEditor")
                    put("subjectId", subjectId)
                    if (topicId != null) put("topicId", topicId)
                    if (editQuestionId != null) put("editQuestionId", editQuestionId)
                    if (addAnswerOnlyQuestionId != null) put("addAnswerOnlyQuestionId", addAnswerOnlyQuestionId)
                }
                is AiImportSetup -> {
                    put("type", "AiImportSetup")
                    put("subjectId", subjectId)
                    if (targetTopicId != null) put("targetTopicId", targetTopicId)
                    if (libraryPaperId != null) put("libraryPaperId", libraryPaperId)
                }
                is AiJobs -> {
                    put("type", "AiJobs")
                    put("subjectId", subjectId)
                }
                is AiImportInbox -> {
                    put("type", "AiImportInbox")
                    put("subjectId", subjectId)
                    if (jobId != null) put("jobId", jobId)
                    if (questionLabelFilter != null) put("questionLabelFilter", questionLabelFilter)
                }
            }
        }
    }

    companion object {
        fun backstackToJsonString(stack: List<StudyVaultScreen>): String {
            val arr = JSONArray()
            stack.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun backstackFromJsonString(jsonStr: String?): List<StudyVaultScreen> {
            if (jsonStr.isNullOrBlank()) return listOf(Home)
            return try {
                val arr = JSONArray(jsonStr)
                val list = mutableListOf<StudyVaultScreen>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    fromJson(obj)?.let { list.add(it) }
                }
                if (list.isEmpty()) listOf(Home) else list
            } catch (e: Exception) {
                listOf(Home)
            }
        }

        fun fromJson(obj: JSONObject): StudyVaultScreen? {
            return when (obj.optString("type")) {
                "Home" -> Home
                "Settings" -> Settings
                "StorageSettings" -> StorageSettings
                "Trash" -> Trash
                "ArchivedSubjects" -> ArchivedSubjects
                "SubjectHome" -> SubjectHome(obj.getLong("subjectId"))
                "SubjectSearch" -> SubjectSearch(
                    subjectId = obj.getLong("subjectId"),
                    initialRevisitOnly = obj.optBoolean("initialRevisitOnly", false)
                )
                "PracticeProblems" -> PracticeProblems(obj.getLong("subjectId"))
                "Papers" -> Papers(obj.getLong("subjectId"))
                "AddPaper" -> AddPaper(
                    subjectId = obj.getLong("subjectId"),
                    initialFolderId = if (obj.has("initialFolderId")) obj.getLong("initialFolderId") else null
                )
                "PaperViewer" -> PaperViewer(
                    subjectId = obj.getLong("subjectId"),
                    paperId = obj.getLong("paperId")
                )
                "ExportPdf" -> ExportPdf(
                    subjectId = obj.getLong("subjectId"),
                    initialTopicId = if (obj.has("initialTopicId")) obj.getLong("initialTopicId") else null
                )
                "TopicQuestions" -> TopicQuestions(
                    subjectId = obj.getLong("subjectId"),
                    topicId = obj.getLong("topicId"),
                    topicName = obj.optString("topicName", "Topic")
                )
                "QuestionViewer" -> {
                    val qArr = obj.optJSONArray("questionIds")
                    val ids = mutableListOf<Long>()
                    if (qArr != null) {
                        for (i in 0 until qArr.length()) ids.add(qArr.getLong(i))
                    }
                    QuestionViewer(
                        title = obj.optString("title", "Questions"),
                        subjectId = obj.getLong("subjectId"),
                        topicId = if (obj.has("topicId")) obj.getLong("topicId") else null,
                        tappedQuestionId = if (obj.has("tappedQuestionId")) obj.getLong("tappedQuestionId") else null,
                        questionIds = ids,
                        initialIndex = obj.optInt("initialIndex", 0)
                    )
                }
                "Favourites" -> Favourites(obj.getLong("subjectId"))
                "ReferenceSheets" -> ReferenceSheets(obj.getLong("subjectId"))
                "Notes" -> Notes(obj.getLong("subjectId"))
                "NoteEditor" -> NoteEditor(
                    subjectId = obj.getLong("subjectId"),
                    noteId = if (obj.has("noteId") && !obj.isNull("noteId")) obj.getLong("noteId") else null,
                    startInEditMode = obj.optBoolean("startInEditMode", false)
                )
                "PdfNoteViewer" -> PdfNoteViewer(
                    subjectId = obj.getLong("subjectId"),
                    documentId = obj.optLong("documentId", 0L),
                    noteId = obj.optLong("noteId", 0L),
                    attachmentId = obj.optString("attachmentId", ""),
                    filePath = obj.getString("filePath"),
                    displayName = obj.optString("displayName", "Document.pdf"),
                    initialPage = obj.optInt("initialPage", 0)
                )
                "ImportEngine" -> {
                    val uArr = obj.optJSONArray("initialDocUris")
                    val uris = if (uArr != null) {
                        MutableList(uArr.length()) { idx -> uArr.getString(idx) }
                    } else null
                    ImportEngine(
                        subjectId = obj.getLong("subjectId"),
                        targetTopicId = if (obj.has("targetTopicId")) obj.getLong("targetTopicId") else null,
                        initialDocUri = if (obj.has("initialDocUri")) obj.getString("initialDocUri") else null,
                        initialDocUris = uris,
                        replaceQuestionId = if (obj.has("replaceQuestionId")) obj.getLong("replaceQuestionId") else null,
                        isReplacingAnswer = obj.optBoolean("isReplacingAnswer", false),
                        resumeSessionId = if (obj.has("resumeSessionId")) obj.getString("resumeSessionId") else null,
                        aiReviewResultId = if (obj.has("aiReviewResultId")) obj.getLong("aiReviewResultId") else null,
                        aiFailedPaperId = if (obj.has("aiFailedPaperId")) obj.getLong("aiFailedPaperId") else null
                    )
                }
                "TextQuestionEditor" -> TextQuestionEditor(
                    subjectId = obj.getLong("subjectId"),
                    topicId = if (obj.has("topicId")) obj.getLong("topicId") else null,
                    editQuestionId = if (obj.has("editQuestionId")) obj.getLong("editQuestionId") else null,
                    addAnswerOnlyQuestionId = if (obj.has("addAnswerOnlyQuestionId")) obj.getLong("addAnswerOnlyQuestionId") else null
                )
                "AiImportSetup" -> AiImportSetup(
                    subjectId = obj.getLong("subjectId"),
                    targetTopicId = if (obj.has("targetTopicId")) obj.getLong("targetTopicId") else null,
                    libraryPaperId = if (obj.has("libraryPaperId")) obj.getLong("libraryPaperId") else null
                )
                "AiJobs" -> AiJobs(
                    subjectId = obj.getLong("subjectId")
                )
                "AiImportInbox" -> AiImportInbox(
                    subjectId = obj.getLong("subjectId"),
                    jobId = if (obj.has("jobId")) obj.getLong("jobId") else null,
                    questionLabelFilter = if (obj.has("questionLabelFilter")) obj.getString("questionLabelFilter") else null
                )
                else -> null
            }
        }
    }
}
