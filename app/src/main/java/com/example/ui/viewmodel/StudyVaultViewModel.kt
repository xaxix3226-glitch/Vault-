package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.data.DataModule
import com.example.data.local.dao.QuestionWithTopicInfo
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.repository.StudyVaultStats
import com.example.data.repository.SubjectStudyMeta
import com.example.data.util.CompressionQuality
import com.example.data.util.ImageStorageManager
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.RecompressionReport
import com.example.data.util.StorageManager
import com.example.data.util.StorageSettings
import com.example.data.util.StorageSummary
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.ui.navigation.StudyVaultScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CompressionUiState(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val lastReport: RecompressionReport? = null
)

data class PendingDuplicatePdf(
    val subjectId: Long,
    val folderId: Long?,
    val prepared: NoteAttachmentManager.PreparedPdfImport
)

data class PdfImportUiState(
    val isImporting: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val currentFileName: String = "",
    val pendingDuplicates: List<PendingDuplicatePdf> = emptyList(),
    val importErrors: List<String> = emptyList(),
    val lastImportedCount: Int = 0
)

class StudyVaultViewModel(
    private val app: Application,
    private val repository: StudyVaultRepository,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : AndroidViewModel(app) {

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repository.runStartupCleanup(app)
        }
    }

    // ---------------- Navigation Backstack (Survives Rotation & Process Death) ----------------
    private val _backstack = MutableStateFlow<List<StudyVaultScreen>>(
        StudyVaultScreen.backstackFromJsonString(savedStateHandle["nav_backstack_json"])
    )
    val backstack: StateFlow<List<StudyVaultScreen>> = _backstack.asStateFlow()

    fun navigateTo(screen: StudyVaultScreen) {
        val next = _backstack.value + screen
        _backstack.value = next
        savedStateHandle["nav_backstack_json"] = StudyVaultScreen.backstackToJsonString(next)
    }

    fun navigateBack(): Boolean {
        if (_backstack.value.size > 1) {
            val next = _backstack.value.dropLast(1)
            _backstack.value = next
            savedStateHandle["nav_backstack_json"] = StudyVaultScreen.backstackToJsonString(next)
            return true
        }
        return false
    }

    // ---------------- Stats & Subjects ----------------
    val stats: StateFlow<StudyVaultStats> = repository.liveStats
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = StudyVaultStats()
        )

    val subjects: StateFlow<List<SubjectEntity>> = repository.allSubjects
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Current subject details for subject screens
    private val _selectedSubjectId = MutableStateFlow<Long?>(null)

    fun setSelectedSubjectId(id: Long?) {
        _selectedSubjectId.value = id
    }

    val selectedSubject: StateFlow<SubjectEntity?> = _selectedSubjectId
        .flatMapLatest { id ->
            if (id != null) repository.getSubjectById(id) else flowOf(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val selectedSubjectStudyMeta: StateFlow<SubjectStudyMeta> = _selectedSubjectId
        .flatMapLatest { id ->
            if (id != null) repository.getSubjectStudyMeta(id) else flowOf(SubjectStudyMeta())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SubjectStudyMeta()
        )

    // ---------------- Storage & Quality Settings ----------------
    private val _storageSummary = MutableStateFlow(StorageSummary())
    val storageSummary: StateFlow<StorageSummary> = _storageSummary.asStateFlow()

    private val _compressionQuality = MutableStateFlow(StorageSettings.getQuality(app))
    val compressionQuality: StateFlow<CompressionQuality> = _compressionQuality.asStateFlow()

    private val _compressionUiState = MutableStateFlow(CompressionUiState())
    val compressionUiState: StateFlow<CompressionUiState> = _compressionUiState.asStateFlow()

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageSummary.value = repository.getStorageSummary(app)
        }
    }

    fun setCompressionQuality(quality: CompressionQuality) {
        StorageSettings.setQuality(app, quality)
        _compressionQuality.value = quality
    }

    // ---------------- Timer Settings & Question Marks Memory ----------------
    private val _timerPreferences = MutableStateFlow(TimerSettings.getPreferences(app))
    val timerPreferences: StateFlow<TimerPreferences> = _timerPreferences.asStateFlow()

    fun stepMinutesPerMark(deltaTenths: Int) {
        val next = _timerPreferences.value.minutesPerMarkTenths + deltaTenths
        _timerPreferences.value = TimerSettings.setMinutesPerMarkTenths(app, next)
    }

    fun setTimerSoundEnabled(enabled: Boolean) {
        _timerPreferences.value = TimerSettings.setSoundEnabled(app, enabled)
    }

    fun setTimerVibrationEnabled(enabled: Boolean) {
        _timerPreferences.value = TimerSettings.setVibrationEnabled(app, enabled)
    }

    fun setShowTimerOnQuestions(show: Boolean) {
        _timerPreferences.value = TimerSettings.setShowTimerOnQuestions(app, show)
    }

    fun saveLastSuggestedMarks(marks: Int?) {
        if (marks != null) {
            _timerPreferences.value = TimerSettings.setLastSuggestedMarks(app, marks)
        }
    }

    fun compressExistingQuestions() {
        if (_compressionUiState.value.isRunning) return
        val quality = _compressionQuality.value
        viewModelScope.launch {
            _compressionUiState.value = CompressionUiState(isRunning = true, processed = 0, total = 0)
            val report = repository.compressExistingQuestions(app, quality) { processed, total ->
                _compressionUiState.value = CompressionUiState(
                    isRunning = true,
                    processed = processed,
                    total = total
                )
            }
            _compressionUiState.value = CompressionUiState(
                isRunning = false,
                processed = report.processedCount,
                total = report.processedCount,
                lastReport = report
            )
            refreshStorageStats()
        }
    }

    fun clearAppCache(onCleared: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) {
                StorageManager.clearAllCache(app)
            }
            refreshStorageStats()
            onCleared(freed)
        }
    }

    fun removeStoredPdfFromStorageSettings(documentId: Long, onRemoved: () -> Unit = {}) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.deleteNoteDocument(app, documentId)
            }
            refreshStorageStats()
            onRemoved()
        }
    }

    // ---------------- Subject Actions ----------------
    fun addSubject(name: String, color: Long) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.insertSubject(name, color)
        }
    }

    fun updateSubject(id: Long, name: String, color: Long) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateSubject(id, name, color)
        }
    }

    fun deleteSubject(subject: SubjectEntity) {
        viewModelScope.launch {
            repository.deleteSubject(subject)
            val currentScreen = _backstack.value.lastOrNull()
            if (currentScreen is StudyVaultScreen.SubjectHome && currentScreen.subjectId == subject.id) {
                navigateBack()
            }
        }
    }

    // ---------------- Topic Actions ----------------
    fun getTopicsForSubject(subjectId: Long): Flow<List<TopicEntity>> =
        repository.getTopicsForSubject(subjectId)

    fun addTopic(subjectId: Long, name: String, color: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.insertTopic(subjectId, name, color)
        }
    }

    fun updateTopic(id: Long, subjectId: Long, name: String, color: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateTopic(id, subjectId, name, color)
        }
    }

    fun deleteTopic(id: Long) {
        viewModelScope.launch {
            repository.deleteTopicById(id)
        }
    }

    // ---------------- Note Actions ----------------
    fun getNotesForSubject(subjectId: Long): Flow<List<NoteEntity>> =
        repository.getNotesForSubject(subjectId)

    fun addNote(subjectId: Long, title: String, body: String, attachments: List<NoteAttachment> = emptyList()) {
        if (title.isBlank() && body.isBlank() && attachments.isEmpty()) return
        viewModelScope.launch {
            repository.insertNote(
                subjectId = subjectId,
                title = if (title.isBlank()) attachments.firstOrNull()?.displayName?.removeSuffix(".pdf") ?: "Untitled Note" else title,
                body = body,
                attachmentsJson = NoteAttachment.listToJsonString(attachments)
            )
        }
    }

    fun updateNote(
        id: Long,
        subjectId: Long,
        title: String,
        body: String,
        attachments: List<NoteAttachment>? = null
    ) {
        viewModelScope.launch {
            repository.updateNote(
                id = id,
                subjectId = subjectId,
                title = if (title.isBlank()) attachments?.firstOrNull()?.displayName?.removeSuffix(".pdf") ?: "Untitled Note" else title,
                body = body,
                attachmentsJson = attachments?.let { NoteAttachment.listToJsonString(it) }
            )
        }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch {
            repository.deleteNoteById(id)
        }
    }

    fun renamePdfAttachment(noteId: Long, attachmentId: String, newDisplayName: String) {
        viewModelScope.launch {
            repository.renamePdfAttachment(noteId, attachmentId, newDisplayName)
        }
    }

    fun deletePdfAttachment(noteId: Long, attachmentId: String) {
        viewModelScope.launch {
            repository.deletePdfAttachment(app, noteId, attachmentId)
        }
    }

    // ---------------- Notes PDF Library & Folders ----------------
    private val _pdfImportUiState = MutableStateFlow(PdfImportUiState())
    val pdfImportUiState: StateFlow<PdfImportUiState> = _pdfImportUiState.asStateFlow()

    fun getFoldersForSubject(subjectId: Long): Flow<List<NoteFolderEntity>> =
        repository.getFoldersForSubject(subjectId)

    fun createNoteFolder(subjectId: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createNoteFolder(subjectId, name)
        }
    }

    fun renameNoteFolder(folderId: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            repository.renameNoteFolder(folderId, newName)
        }
    }

    fun deleteNoteFolder(folderId: Long) {
        viewModelScope.launch {
            repository.deleteNoteFolder(folderId)
        }
    }

    fun getDocumentsForSubject(subjectId: Long): Flow<List<NoteDocumentEntity>> =
        repository.getDocumentsForSubject(subjectId)

    fun importPdfDocuments(
        subjectId: Long,
        folderId: Long?,
        uris: List<Uri>
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _pdfImportUiState.value = PdfImportUiState(
                isImporting = true,
                processed = 0,
                total = uris.size,
                currentFileName = "Preparing PDFs..."
            )
            val duplicates = mutableListOf<PendingDuplicatePdf>()
            val errors = mutableListOf<String>()
            var addedCount = 0

            uris.forEachIndexed { idx, uri ->
                val resolvedName = withContext(Dispatchers.IO) {
                    NoteAttachmentManager.resolvePdfDisplayName(app, uri)
                }
                _pdfImportUiState.value = _pdfImportUiState.value.copy(
                    processed = idx,
                    currentFileName = resolvedName
                )

                val prep = withContext(Dispatchers.IO) {
                    NoteAttachmentManager.preparePdfDocumentImport(app, uri)
                }
                when (prep) {
                    is NoteAttachmentManager.PdfImportPreparation.Error -> {
                        errors.add(prep.message)
                    }
                    is NoteAttachmentManager.PdfImportPreparation.Ready -> {
                        val existingDup = withContext(Dispatchers.IO) {
                            repository.findDuplicatePdfInSubject(subjectId, prep.item.sha256Hash)
                        }
                        if (existingDup != null) {
                            duplicates.add(
                                PendingDuplicatePdf(
                                    subjectId = subjectId,
                                    folderId = folderId,
                                    prepared = prep.item
                                )
                            )
                        } else {
                            repository.insertNoteDocument(
                                subjectId = subjectId,
                                folderId = folderId,
                                displayName = prep.item.displayName,
                                filePath = prep.item.filePath,
                                coverPath = prep.item.coverPath,
                                pageCount = prep.item.pageCount,
                                sizeBytes = prep.item.sizeBytes,
                                sha256Hash = prep.item.sha256Hash
                            )
                            addedCount++
                        }
                    }
                }
                _pdfImportUiState.value = _pdfImportUiState.value.copy(
                    processed = idx + 1
                )
            }

            _pdfImportUiState.value = PdfImportUiState(
                isImporting = false,
                processed = uris.size,
                total = uris.size,
                currentFileName = "",
                pendingDuplicates = duplicates,
                importErrors = errors,
                lastImportedCount = addedCount
            )
        }
    }

    fun resolveDuplicatePdf(addAnyway: Boolean) {
        val current = _pdfImportUiState.value
        val first = current.pendingDuplicates.firstOrNull() ?: return
        val remaining = current.pendingDuplicates.drop(1)
        _pdfImportUiState.value = current.copy(pendingDuplicates = remaining)

        viewModelScope.launch {
            if (addAnyway) {
                repository.insertNoteDocument(
                    subjectId = first.subjectId,
                    folderId = first.folderId,
                    displayName = first.prepared.displayName,
                    filePath = first.prepared.filePath,
                    coverPath = first.prepared.coverPath,
                    pageCount = first.prepared.pageCount,
                    sizeBytes = first.prepared.sizeBytes,
                    sha256Hash = first.prepared.sha256Hash
                )
            } else {
                withContext(Dispatchers.IO) {
                    NoteAttachmentManager.deleteAttachmentFile(first.prepared.filePath)
                    NoteAttachmentManager.deleteAttachmentFile(first.prepared.coverPath)
                }
            }
        }
    }

    fun clearPdfImportErrors() {
        _pdfImportUiState.value = _pdfImportUiState.value.copy(importErrors = emptyList())
    }

    fun renameNoteDocument(documentId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameNoteDocument(documentId, newName)
        }
    }

    fun moveNoteDocumentToFolder(documentId: Long, folderId: Long?) {
        viewModelScope.launch {
            repository.moveNoteDocumentToFolder(documentId, folderId)
        }
    }

    fun moveNoteDocumentToSubject(documentId: Long, targetSubjectId: Long) {
        viewModelScope.launch {
            repository.moveNoteDocumentToSubject(documentId, targetSubjectId)
        }
    }

    fun deleteNoteDocument(documentId: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.deleteNoteDocument(app, documentId)
            }
        }
    }

    fun markPdfDocumentOpened(documentId: Long, lastPage: Int) {
        if (documentId <= 0L) return
        viewModelScope.launch {
            repository.updateDocumentReadingProgress(
                documentId = documentId,
                lastPage = lastPage,
                lastOpenedAt = System.currentTimeMillis()
            )
        }
    }

    fun updatePdfDocumentLastPage(documentId: Long, lastPage: Int) {
        if (documentId <= 0L) return
        viewModelScope.launch {
            repository.updateDocumentReadingProgress(
                documentId = documentId,
                lastPage = lastPage,
                lastOpenedAt = null
            )
        }
    }

    // ---------------- Question Actions ----------------
    fun getQuestionsForTopic(topicId: Long): Flow<List<QuestionEntity>> =
        repository.getQuestionsForTopic(topicId)

    fun getQuestionsByIds(ids: List<Long>): Flow<List<QuestionEntity>> =
        repository.getQuestionsByIds(ids)

    fun getQuestionsForSubjectAll(subjectId: Long): Flow<List<QuestionEntity>> =
        repository.getQuestionsForSubject(subjectId)

    fun getFavouriteQuestionsForSubject(subjectId: Long): Flow<List<QuestionWithTopicInfo>> =
        repository.getFavouriteQuestionsForSubject(subjectId)

    fun addQuestionFromUris(
        topicId: Long,
        questionUri: Uri?,
        answerUri: Uri?,
        label: String?,
        onComplete: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val qPath = questionUri?.let {
                ImageStorageManager.copyImageToInternalStorage(app, it, "question")
            }
            val aPath = answerUri?.let {
                ImageStorageManager.copyImageToInternalStorage(app, it, "answer")
            }

            val questionId = repository.insertQuestion(
                topicId = topicId,
                questionImagePath = qPath,
                answerImagePath = aPath,
                label = label,
                isFavourite = false
            )
            onComplete(questionId)
        }
    }

    fun updateQuestionLabel(id: Long, label: String?) {
        viewModelScope.launch {
            repository.updateQuestionLabel(id, label)
        }
    }

    fun updateQuestionMarks(id: Long, marks: Int?) {
        viewModelScope.launch {
            repository.updateQuestionMarks(id, marks)
            if (marks != null) {
                _timerPreferences.value = TimerSettings.setLastSuggestedMarks(app, marks)
            }
        }
    }

    fun moveQuestionToTopic(id: Long, newTopicId: Long) {
        viewModelScope.launch {
            repository.moveQuestionToTopic(id, newTopicId)
        }
    }

    fun toggleQuestionFavourite(id: Long, currentFavourite: Boolean) {
        viewModelScope.launch {
            repository.setQuestionFavourite(id, !currentFavourite)
        }
    }

    fun deleteQuestion(question: QuestionEntity) {
        viewModelScope.launch {
            repository.deleteQuestion(question)
        }
    }

    fun saveCroppedQuestion(
        topicId: Long,
        questionImagePath: String,
        answerImagePath: String?,
        label: String?,
        subjectId: Long? = null,
        marks: Int? = null,
        onSaved: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val qId = repository.insertQuestion(
                topicId = topicId,
                questionImagePath = questionImagePath,
                answerImagePath = answerImagePath,
                label = label,
                isFavourite = false,
                subjectId = subjectId,
                marks = marks
            )
            if (marks != null) {
                _timerPreferences.value = TimerSettings.setLastSuggestedMarks(app, marks)
            }
            onSaved(qId)
        }
    }

    fun replaceQuestionCrop(id: Long, newImagePath: String) {
        viewModelScope.launch {
            repository.replaceQuestionCrop(id, newImagePath)
        }
    }

    fun replaceAnswerCrop(id: Long, newImagePath: String) {
        viewModelScope.launch {
            repository.replaceAnswerCrop(id, newImagePath)
        }
    }

    suspend fun isCropDuplicate(subjectId: Long, candidateHash: String): Boolean {
        return repository.isCropDuplicateInSubject(subjectId, candidateHash)
    }

    // ---------------- Last Used Subject & Topic Persistence ----------------
    private val prefs = app.getSharedPreferences("studyvault_prefs", android.content.Context.MODE_PRIVATE)

    fun getLastUsedSubjectId(): Long = prefs.getLong("last_subject_id", -1L)

    fun getLastUsedTopicId(): Long = prefs.getLong("last_topic_id", -1L)

    fun saveLastUsedDestination(subjectId: Long, topicId: Long) {
        prefs.edit()
            .putLong("last_subject_id", subjectId)
            .putLong("last_topic_id", topicId)
            .apply()
    }

    // ---------------- Backup & Restore ----------------
    fun exportBackup(destinationUri: Uri, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                com.example.data.util.BackupManager.exportBackup(app, destinationUri)
            }
            onResult(result)
        }
    }

    fun importBackup(sourceUri: Uri, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                com.example.data.util.BackupManager.importBackup(app, sourceUri)
            }
            onResult(result)
        }
    }

    // ---------------- Sample Starter Data ----------------
    fun populateSampleData() {
        viewModelScope.launch {
            val mathId = repository.insertSubject("Mathematics", 0xFF0F766E)
            val physicsId = repository.insertSubject("Physics", 0xFF2563EB)
            val compSciId = repository.insertSubject("Computer Science", 0xFF7C3AED)

            val calculusTopicId = repository.insertTopic(mathId, "Calculus & Limits")
            repository.insertTopic(mathId, "Linear Algebra")
            repository.insertTopic(mathId, "Probability & Statistics")

            val thermoTopicId = repository.insertTopic(physicsId, "Thermodynamics")
            repository.insertTopic(physicsId, "Electromagnetism")

            repository.insertTopic(compSciId, "Data Structures")
            repository.insertTopic(compSciId, "Algorithms")

            repository.insertNote(
                mathId,
                "Derivatives Reference",
                "• Power rule: d/dx(x^n) = n*x^(n-1)\n• Product rule: (uv)' = u'v + uv'\n• Quotient rule: (u/v)' = (u'v - uv') / v^2"
            )
            repository.insertNote(
                physicsId,
                "Laws of Thermodynamics",
                "1. Energy cannot be created or destroyed.\n2. Entropy of an isolated system always increases.\n3. Entropy approaches a constant value as temperature approaches absolute zero."
            )

            repository.insertQuestion(
                topicId = calculusTopicId,
                questionImagePath = null,
                answerImagePath = null,
                label = "Limit of sin(x)/x as x approaches 0",
                isFavourite = true
            )
            repository.insertQuestion(
                topicId = calculusTopicId,
                questionImagePath = null,
                answerImagePath = null,
                label = "Evaluate derivative of e^(2x) * cos(x)",
                isFavourite = false
            )
            repository.insertQuestion(
                topicId = thermoTopicId,
                questionImagePath = null,
                answerImagePath = null,
                label = "State the 2nd Law of Thermodynamics with entropy equation",
                isFavourite = true
            )
        }
    }

    companion object {
        fun provideFactory(application: Application): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                    val repo = DataModule.provideRepository(application)
                    val savedStateHandle = extras.createSavedStateHandle()
                    return StudyVaultViewModel(application, repo, savedStateHandle) as T
                }
            }
        }
    }
}
