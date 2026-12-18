package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.data.DataModule
import com.example.data.ai.AcceptAiResultOutcome
import com.example.data.ai.AiAcceptProgress
import com.example.data.ai.AiImportQueueManager
import com.example.data.ai.AiJobClearSnapshot
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiSettingsState
import com.example.data.ai.BulkAcceptReport
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.GeminiModelsResult
import com.example.data.ai.ScannedPageReaderMode
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.ai.TesseractDownloadUiState
import com.example.data.ai.TesseractLanguage
import com.example.data.ai.TesseractOcrManager
import com.example.data.local.dao.QuestionWithTopicInfo
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.PaperFolderEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.QuestionTrimUndoState
import com.example.data.repository.StudyVaultRepository
import com.example.ui.components.AiKeyTestUiState
import com.example.data.repository.StudyVaultStats
import com.example.data.repository.SubjectDeleteImpact
import com.example.data.repository.SubjectStudyMeta
import com.example.data.repository.TopicDeleteImpact
import com.example.data.repository.TopicPracticeStats
import com.example.data.repository.TrashSubjectGroup
import com.example.data.util.AppThemeMode
import com.example.data.util.AppearanceSettings
import com.example.data.util.BackupManager
import com.example.data.util.BackupPreferences
import com.example.data.util.BackupPrefsState
import com.example.data.util.BackupRestoreMode
import com.example.data.util.CompressionQuality
import com.example.data.util.DeviceCapabilityUtils
import com.example.data.util.ImageProcessingUtils
import com.example.data.util.ImageStorageManager
import com.example.data.util.ImportSessionManager
import com.example.data.util.InsufficientStorageException
import com.example.data.util.LowMemoryProfile
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.MathTextStrandRenderer
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.PaperDisplayMode
import com.example.data.util.PdfExportOptions
import com.example.data.util.PdfExportPlanSummary
import com.example.data.util.QuestionShareManager
import com.example.data.util.RecompressionReport
import com.example.data.util.SavedImportSession
import com.example.data.util.StorageManager
import com.example.data.util.StorageSettings
import com.example.data.util.StorageSummary
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.data.util.TopicExportBundle
import com.example.ui.navigation.StudyVaultScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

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

data class ContinueStudyInfo(
    val question: QuestionEntity,
    val subjectId: Long,
    val subjectName: String,
    val subjectColor: Long,
    val topicName: String,
    val scrollY: Int
)

sealed interface TrashUndoTarget {
    data class Subject(val id: Long) : TrashUndoTarget
    data class Topic(val id: Long) : TrashUndoTarget
    data class Question(val id: Long) : TrashUndoTarget
    data class Paper(val id: Long) : TrashUndoTarget
    data class PaperFolder(val id: Long) : TrashUndoTarget
    data class Note(val id: Long) : TrashUndoTarget
    data class NoteDocument(val id: Long) : TrashUndoTarget
    data class NoteFolder(val id: Long) : TrashUndoTarget
    data class AiJob(val id: Long, val snapshot: AiJobClearSnapshot? = null) : TrashUndoTarget
}

data class TrashPromptState(
    val targets: List<TrashUndoTarget>,
    val version: Long,
    val customMessage: String? = null
) {
    val itemCount: Int get() = targets.size
    val message: String
        get() = customMessage ?: if (targets.size <= 1) {
            "Moved to Trash"
        } else {
            "${targets.size} items moved to Trash"
        }
}

sealed interface PaperSlotSource {
    data class PdfUri(
        val uri: Uri,
        val displayName: String,
        val sizeBytes: Long
    ) : PaperSlotSource

    data class ImageUris(
        val uris: List<Uri>,
        val displayName: String,
        val sizeBytes: Long
    ) : PaperSlotSource

    data class TextStrand(
        val stagedWebpPath: String,
        val stagedCoverPath: String?,
        val rawText: String,
        val autoDetectMath: Boolean,
        val displayName: String,
        val sizeBytes: Long
    ) : PaperSlotSource
}

class StudyVaultViewModel(
    private val app: Application,
    private val repository: StudyVaultRepository,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : AndroidViewModel(app) {

    // ---------------- First-Launch Onboarding, Interrupted Import & Continue Study ----------------
    private val _welcomeCompleted = MutableStateFlow(TimerSettings.hasCompletedWelcomeOnboarding(app))
    val welcomeCompleted: StateFlow<Boolean> = _welcomeCompleted.asStateFlow()

    private val _activeImportSession = MutableStateFlow(ImportSessionManager.getActiveSession(app))
    val activeImportSession: StateFlow<SavedImportSession?> = _activeImportSession.asStateFlow()

    private val _lastOpenedQuestionId = MutableStateFlow(TimerSettings.getLastOpenedQuestionId(app))

    fun completeWelcomeOnboarding() {
        TimerSettings.setWelcomeOnboardingCompleted(app, true)
        _welcomeCompleted.value = true
    }

    fun refreshActiveImportSession() {
        _activeImportSession.value = ImportSessionManager.getActiveSession(app)
    }

    fun discardActiveImportSession() {
        viewModelScope.launch(Dispatchers.IO) {
            ImportSessionManager.discardSession(app)
            _activeImportSession.value = null
        }
    }

    // ---------------- Backup & Data Safety State ----------------
    private val _backupPrefs = MutableStateFlow(BackupPreferences.getState(app))
    val backupPrefs: StateFlow<BackupPrefsState> = _backupPrefs.asStateFlow()

    private val _hasAnyData = MutableStateFlow(false)
    val hasAnyData: StateFlow<Boolean> = _hasAnyData.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            AiKeyStoreManager.refreshState(app)
            repository.migrateLegacyDonePrefsIfNeeded(app)
            repository.runStartupCleanup(app)
            _activeImportSession.value = ImportSessionManager.getActiveSession(app)
            val hasData = repository.hasAnyDataIncludingTrash()
            _hasAnyData.value = hasData
            _backupPrefs.value = BackupPreferences.ensureFirstDataCreatedAt(app, hasData)
            if (BackupPreferences.isAutoBackupDue(_backupPrefs.value)) {
                runAutoBackupInternal()
            }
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

    fun replaceCurrentWith(screen: StudyVaultScreen) {
        val current = _backstack.value
        val next = if (current.size > 1) current.dropLast(1) + screen else listOf(screen)
        _backstack.value = next
        savedStateHandle["nav_backstack_json"] = StudyVaultScreen.backstackToJsonString(next)
    }

    // ---------------- Appearance & Device Profile ----------------
    val lowMemoryProfile: LowMemoryProfile = DeviceCapabilityUtils.getProfile(app)

    private val _appThemeMode = MutableStateFlow(AppearanceSettings.getAppThemeMode(app))
    val appThemeMode: StateFlow<AppThemeMode> = _appThemeMode.asStateFlow()

    private val _paperDisplayMode = MutableStateFlow(AppearanceSettings.getPaperDisplayMode(app))
    val paperDisplayMode: StateFlow<PaperDisplayMode> = _paperDisplayMode.asStateFlow()

    fun setAppThemeMode(mode: AppThemeMode) {
        AppearanceSettings.setAppThemeMode(app, mode)
        _appThemeMode.value = mode
    }

    fun setPaperDisplayMode(mode: PaperDisplayMode) {
        AppearanceSettings.setPaperDisplayMode(app, mode)
        _paperDisplayMode.value = mode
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

    val archivedSubjects: StateFlow<List<SubjectEntity>> = repository.archivedSubjects
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val archivedSubjectCount: StateFlow<Int> = repository.archivedSubjectCount
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val continueStudyItem: StateFlow<ContinueStudyInfo?> = combine(
        _lastOpenedQuestionId,
        repository.allActiveQuestions,
        repository.allSubjects,
        repository.allActiveTopics
    ) { lastId, allQuestions, allSubjects, allTopics ->
        if (lastId <= 0L) return@combine null
        val question = allQuestions.firstOrNull { it.id == lastId } ?: return@combine null
        val topic = allTopics.firstOrNull { it.id == question.topicId } ?: return@combine null
        val subject = allSubjects.firstOrNull {
            it.id == (if (question.subjectId != 0L) question.subjectId else topic.subjectId)
        } ?: return@combine null
        ContinueStudyInfo(
            question = question,
            subjectId = subject.id,
            subjectName = subject.name,
            subjectColor = subject.color,
            topicName = topic.name,
            scrollY = TimerSettings.getQuestionScrollY(app, question.id)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    fun markQuestionOpened(question: QuestionEntity) {
        if (question.id <= 0L) return
        _lastOpenedQuestionId.value = question.id
        TimerSettings.setLastOpenedQuestionId(app, question.id)
    }

    // ---------------- Trash State & Global Trash Prompt ----------------
    val trashGroups: StateFlow<List<TrashSubjectGroup>> = repository.getTrashGroupedBySubject()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val trashItemCount: StateFlow<Int> = trashGroups
        .map { groups -> groups.sumOf { it.entries.size } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    private val _trashPromptState = MutableStateFlow<TrashPromptState?>(null)
    val trashPromptState: StateFlow<TrashPromptState?> = _trashPromptState.asStateFlow()

    private fun recordSoftDelete(
        targets: List<TrashUndoTarget>,
        customMessage: String? = null
    ) {
        if (targets.isEmpty()) return
        val existing = _trashPromptState.value
        val merged = if (existing != null) existing.targets + targets else targets
        val resolvedMessage = when {
            existing == null -> customMessage
            customMessage != null && existing.customMessage == customMessage -> customMessage
            existing.customMessage == "Job cleared" && customMessage != null -> customMessage
            else -> null
        }
        _trashPromptState.value = TrashPromptState(
            targets = merged,
            version = System.nanoTime(),
            customMessage = resolvedMessage
        )
    }

    fun dismissTrashPrompt() {
        _trashPromptState.value = null
    }

    fun undoTrashPrompt() {
        val current = _trashPromptState.value ?: return
        _trashPromptState.value = null
        viewModelScope.launch {
            val aiSnapshots = mutableListOf<AiJobClearSnapshot>()
            current.targets.asReversed().forEach { target ->
                when (target) {
                    is TrashUndoTarget.Subject -> repository.restoreSubject(target.id)
                    is TrashUndoTarget.Topic -> repository.restoreTopic(target.id)
                    is TrashUndoTarget.Question -> repository.restoreQuestion(target.id)
                    is TrashUndoTarget.Paper -> repository.restorePaper(target.id)
                    is TrashUndoTarget.PaperFolder -> repository.restorePaperFolder(target.id)
                    is TrashUndoTarget.Note -> repository.restoreNote(target.id)
                    is TrashUndoTarget.NoteDocument -> repository.restoreNoteDocument(target.id)
                    is TrashUndoTarget.NoteFolder -> repository.restoreNoteFolder(target.id)
                    is TrashUndoTarget.AiJob -> {
                        val snap = target.snapshot
                        if (snap != null) {
                            aiSnapshots.add(snap)
                        } else {
                            repository.restoreAiJob(target.id)
                        }
                    }
                }
            }
            if (aiSnapshots.isNotEmpty()) {
                aiRepository.restoreClearedJobsFromUndo(aiSnapshots, enqueueWorker = true)
            }
        }
    }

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

    private val _lowStorageWarning = MutableStateFlow<LowStorageCheckResult?>(null)
    val lowStorageWarning: StateFlow<LowStorageCheckResult?> = _lowStorageWarning.asStateFlow()

    fun dismissLowStorageWarning() {
        _lowStorageWarning.value = null
    }

    fun reportLowStorageWarning(check: LowStorageCheckResult) {
        _lowStorageWarning.value = check
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageSummary.value = repository.getStorageSummary(app)
        }
    }

    fun setCompressionQuality(quality: CompressionQuality) {
        StorageSettings.setQuality(app, quality)
        _compressionQuality.value = quality
    }

    fun deleteRecoveredFile(path: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                StorageManager.deleteRecoveredFile(path)
            }
            refreshStorageStats()
        }
    }

    fun deleteAllRecoveredFiles(onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                StorageManager.deleteAllRecoveredFiles(app)
            }
            refreshStorageStats()
            onDone(count)
        }
    }

    fun exportRecoveredFile(sourcePath: String, destinationUri: Uri, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val src = File(sourcePath)
                    if (!src.exists()) throw IllegalStateException("File no longer exists")
                    val out = app.contentResolver.openOutputStream(destinationUri)
                        ?: throw IllegalStateException("Could not open export destination")
                    out.use { output ->
                        FileInputStream(src).use { input ->
                            input.copyTo(output)
                        }
                    }
                    Unit
                }
            }
            onResult(result)
        }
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
            val spaceCheck = withContext(Dispatchers.IO) {
                repository.checkCompressionFreeSpace(app)
            }
            if (!spaceCheck.hasEnoughSpace) {
                _lowStorageWarning.value = spaceCheck
                return@launch
            }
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
                repository.deleteNoteDocument(documentId)
            }
            recordSoftDelete(listOf(TrashUndoTarget.NoteDocument(documentId)))
            refreshStorageStats()
            onRemoved()
        }
    }

    // ---------------- Subject Actions ----------------
    fun addSubject(name: String, color: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.insertSubject(name, color)
            _hasAnyData.value = true
            _backupPrefs.value = BackupPreferences.ensureFirstDataCreatedAt(app, true)
        }
    }

    fun updateSubject(id: Long, name: String, color: Long) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateSubject(id, name, color)
        }
    }

    suspend fun getSubjectDeleteImpact(subjectId: Long): SubjectDeleteImpact =
        withContext(Dispatchers.IO) { repository.getSubjectDeleteImpact(subjectId) }

    fun deleteSubject(subject: SubjectEntity) {
        viewModelScope.launch {
            repository.deleteSubject(subject)
            recordSoftDelete(listOf(TrashUndoTarget.Subject(subject.id)))
            val currentScreen = _backstack.value.lastOrNull()
            if (currentScreen is StudyVaultScreen.SubjectHome && currentScreen.subjectId == subject.id) {
                navigateBack()
            }
        }
    }

    fun archiveSubject(subjectId: Long) {
        viewModelScope.launch {
            repository.setSubjectArchived(subjectId, true)
            val currentScreen = _backstack.value.lastOrNull()
            if (currentScreen is StudyVaultScreen.SubjectHome && currentScreen.subjectId == subjectId) {
                navigateBack()
            }
        }
    }

    fun unarchiveSubject(subjectId: Long) {
        viewModelScope.launch {
            repository.setSubjectArchived(subjectId, false)
        }
    }

    fun reorderSubjects(orderedIds: List<Long>) {
        viewModelScope.launch {
            repository.reorderSubjects(orderedIds)
        }
    }

    // ---------------- Topic Actions ----------------
    fun getTopicsForSubject(subjectId: Long): Flow<List<TopicEntity>> =
        repository.getTopicsForSubject(subjectId)

    fun reorderTopics(orderedIds: List<Long>) {
        viewModelScope.launch {
            repository.reorderTopics(orderedIds)
        }
    }

    fun getTopicPracticeStatsForSubject(subjectId: Long): Flow<Map<Long, TopicPracticeStats>> =
        repository.getTopicPracticeStatsForSubject(subjectId)

    fun addTopic(subjectId: Long, name: String, color: Long? = null, onAdded: (Long) -> Unit = {}) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.insertTopic(subjectId, name, color)
            _hasAnyData.value = true
            _backupPrefs.value = BackupPreferences.ensureFirstDataCreatedAt(app, true)
            onAdded(id)
        }
    }

    fun updateTopic(id: Long, subjectId: Long, name: String, color: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateTopic(id, subjectId, name, color)
        }
    }

    suspend fun getTopicDeleteImpact(topicId: Long): TopicDeleteImpact =
        withContext(Dispatchers.IO) { repository.getTopicDeleteImpact(topicId) }

    fun deleteTopic(id: Long) {
        viewModelScope.launch {
            repository.deleteTopicById(id)
            recordSoftDelete(listOf(TrashUndoTarget.Topic(id)))
        }
    }

    // ---------------- Bulk Topic Question Actions ----------------
    fun moveQuestionsToTopic(questionIds: List<Long>, targetTopicId: Long) {
        if (questionIds.isEmpty()) return
        viewModelScope.launch {
            repository.moveQuestionsToTopic(questionIds, targetTopicId)
        }
    }

    fun setQuestionsFavourite(questionIds: List<Long>, isFavourite: Boolean) {
        if (questionIds.isEmpty()) return
        viewModelScope.launch {
            repository.setQuestionsFavourite(questionIds, isFavourite)
        }
    }

    fun setQuestionsRevisit(questionIds: List<Long>, isRevisit: Boolean) {
        if (questionIds.isEmpty()) return
        viewModelScope.launch {
            repository.setQuestionsRevisit(questionIds, isRevisit)
        }
    }

    fun deleteQuestions(questionIds: List<Long>) {
        if (questionIds.isEmpty()) return
        viewModelScope.launch {
            repository.deleteQuestionsByIds(questionIds)
            recordSoftDelete(questionIds.map { TrashUndoTarget.Question(it) })
        }
    }

    fun reorderQuestionsInTopic(orderedIds: List<Long>) {
        viewModelScope.launch {
            repository.reorderQuestionsInTopic(orderedIds)
        }
    }

    fun exportQuestionsToPdfUri(
        questions: List<QuestionEntity>,
        destinationUri: Uri,
        onResult: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                QuestionShareManager.writeQuestionsPdfToUri(app, questions, destinationUri)
            }
            onResult(res)
        }
    }

    fun exportTopicsToPdfUri(
        subjectName: String,
        topicIdsInOrder: List<Long>,
        allTopics: List<TopicEntity>,
        options: PdfExportOptions,
        destinationUri: Uri,
        onResult: (Result<PdfExportPlanSummary>) -> Unit
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                val bundles = topicIdsInOrder.mapNotNull { tid ->
                    val topic = allTopics.firstOrNull { it.id == tid } ?: return@mapNotNull null
                    val qs = repository.getQuestionsForTopicSync(tid)
                    TopicExportBundle(topic = topic, questionsInOrder = qs)
                }
                QuestionShareManager.writeTopicsExportPdfToUri(
                    context = app,
                    subjectName = subjectName,
                    bundles = bundles,
                    options = options,
                    destinationUri = destinationUri
                )
            }
            res.onFailure { err ->
                if (err is InsufficientStorageException) {
                    _lowStorageWarning.value = err.checkResult
                }
            }
            onResult(res)
        }
    }

    fun exportFullPapersToPdfUri(
        papersInOrder: List<PaperEntity>,
        options: PdfExportOptions,
        destinationUri: Uri,
        onResult: (Result<Int>) -> Unit
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                QuestionShareManager.writeFullPapersPdfToUri(
                    context = app,
                    papersInOrder = papersInOrder,
                    options = options,
                    destinationUri = destinationUri
                )
            }
            res.onFailure { err ->
                if (err is InsufficientStorageException) {
                    _lowStorageWarning.value = err.checkResult
                }
            }
            onResult(res)
        }
    }

    // ---------------- Full Papers & Folders Actions ----------------
    private val _selectedPaperFolderBySubject = MutableStateFlow<Map<Long, Long>>(emptyMap())
    val selectedPaperFolderBySubject: StateFlow<Map<Long, Long>> = _selectedPaperFolderBySubject.asStateFlow()

    fun setSelectedPaperFolder(subjectId: Long, folderId: Long) {
        _selectedPaperFolderBySubject.value = _selectedPaperFolderBySubject.value + (subjectId to folderId)
    }

    fun getPaperFoldersForSubject(subjectId: Long): Flow<List<PaperFolderEntity>> =
        repository.getPaperFoldersForSubject(subjectId)

    fun createPaperFolder(
        subjectId: Long,
        name: String,
        selectAfterCreate: Boolean = true,
        onCreated: (Long) -> Unit = {}
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.createPaperFolder(subjectId, name)
            if (id > 0L) {
                if (selectAfterCreate) {
                    setSelectedPaperFolder(subjectId, id)
                }
                onCreated(id)
            }
        }
    }

    fun renamePaperFolder(folderId: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            repository.renamePaperFolder(folderId, newName)
        }
    }

    fun deletePaperFolder(folderId: Long) {
        viewModelScope.launch {
            repository.deletePaperFolder(folderId)
            recordSoftDelete(listOf(TrashUndoTarget.PaperFolder(folderId)))
        }
    }

    fun getPapersForSubject(subjectId: Long): Flow<List<PaperEntity>> =
        repository.getPapersForSubject(subjectId)

    fun getPaperById(paperId: Long): Flow<PaperEntity?> =
        repository.getPaperById(paperId)

    fun renamePaper(paperId: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            repository.renamePaper(paperId, newName)
        }
    }

    fun movePaperToFolder(paperId: Long, targetFolderId: Long) {
        viewModelScope.launch {
            repository.movePaperToFolder(paperId, targetFolderId)
        }
    }

    fun replacePaperMemo(
        paperId: Long,
        memoUri: Uri,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val spaceCheck = withContext(Dispatchers.IO) {
                val est = StorageManager.estimateUriSizeBytes(app, listOf(memoUri))
                StorageManager.checkFreeSpace(app, est)
            }
            if (!spaceCheck.hasEnoughSpace) {
                _lowStorageWarning.value = spaceCheck
                onResult(Result.failure(InsufficientStorageException(spaceCheck)))
                return@launch
            }

            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val papersDir = StorageManager.getPapersDir(app)
                    val coversDir = StorageManager.getPaperCoversDir(app)
                    val prep = when (val m = NoteAttachmentManager.preparePdfDocumentImport(app, memoUri, papersDir, coversDir)) {
                        is NoteAttachmentManager.PdfImportPreparation.Ready -> m.item
                        is NoteAttachmentManager.PdfImportPreparation.Error -> throw IllegalStateException(m.message)
                    }
                    NoteAttachmentManager.deleteAttachmentFile(prep.coverPath)
                    repository.replacePaperMemo(
                        context = app,
                        paperId = paperId,
                        newMemoPath = prep.filePath,
                        memoPageCount = prep.pageCount,
                        memoSizeBytes = prep.sizeBytes
                    )
                }
            }
            res.onSuccess { refreshStorageStats() }
            onResult(res)
        }
    }

    fun recordPaperAttempt(paperId: Long, timeTakenSeconds: Int) {
        viewModelScope.launch {
            repository.recordPaperAttempt(paperId, timeTakenSeconds)
        }
    }

    fun updatePaperLastPage(paperId: Long, lastPage: Int) {
        viewModelScope.launch {
            repository.updatePaperLastPage(paperId, lastPage)
        }
    }

    fun deletePaper(paperId: Long) {
        viewModelScope.launch {
            repository.deletePaper(paperId)
            recordSoftDelete(listOf(TrashUndoTarget.Paper(paperId)))
        }
    }

    fun importFullPaper(
        subjectId: Long,
        folderId: Long? = null,
        paperUri: Uri,
        memoUri: Uri?,
        name: String,
        paperYear: Int?,
        paperType: String?,
        totalMarks: Int,
        compressPdf: Boolean,
        onProgress: (String) -> Unit = {},
        onResult: (Result<Long>) -> Unit
    ) {
        viewModelScope.launch {
            val uris = listOfNotNull(paperUri, memoUri)
            val spaceCheck = withContext(Dispatchers.IO) {
                val est = StorageManager.estimateUriSizeBytes(app, uris)
                StorageManager.checkFreeSpace(app, est)
            }
            if (!spaceCheck.hasEnoughSpace) {
                _lowStorageWarning.value = spaceCheck
                onResult(Result.failure(InsufficientStorageException(spaceCheck)))
                return@launch
            }

            var resolvedFolderId = folderId ?: 0L
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val targetFolderId = if (folderId != null && folderId > 0L) {
                        folderId
                    } else {
                        repository.ensureDefaultPaperFolderForSubject(subjectId)
                    }
                    resolvedFolderId = targetFolderId

                    val papersDir = StorageManager.getPapersDir(app)
                    val coversDir = StorageManager.getPaperCoversDir(app)
                    onProgress("Copying paper PDF...")
                    val paperPrep = when (
                        val p = NoteAttachmentManager.preparePdfDocumentImport(app, paperUri, papersDir, coversDir)
                    ) {
                        is NoteAttachmentManager.PdfImportPreparation.Ready -> p.item
                        is NoteAttachmentManager.PdfImportPreparation.Error -> throw IllegalStateException(p.message)
                    }

                    val memoPrep = if (memoUri != null) {
                        onProgress("Copying memo PDF...")
                        when (val m = NoteAttachmentManager.preparePdfDocumentImport(app, memoUri, papersDir, coversDir)) {
                            is NoteAttachmentManager.PdfImportPreparation.Ready -> m.item
                            is NoteAttachmentManager.PdfImportPreparation.Error -> {
                                NoteAttachmentManager.deleteAttachmentFile(paperPrep.filePath)
                                NoteAttachmentManager.deleteAttachmentFile(paperPrep.coverPath)
                                throw IllegalStateException(m.message)
                            }
                        }
                    } else null

                    val cleanName = name.trim().ifBlank {
                        paperPrep.displayName
                            .removeSuffix(".pdf")
                            .removeSuffix(".PDF")
                            .replace('_', ' ')
                            .trim()
                    }
                    val entity = PaperEntity(
                        subjectId = subjectId,
                        folderId = targetFolderId,
                        name = cleanName,
                        paperYear = paperYear?.takeIf { it in 1980..2100 },
                        paperType = paperType?.trim()?.ifBlank { null },
                        totalMarks = totalMarks.coerceIn(1, 500),
                        paperPdfPath = paperPrep.filePath,
                        memoPdfPath = memoPrep?.filePath,
                        coverPath = paperPrep.coverPath,
                        pageCount = paperPrep.pageCount,
                        memoPageCount = memoPrep?.pageCount ?: 0,
                        paperSizeBytes = paperPrep.sizeBytes,
                        memoSizeBytes = memoPrep?.sizeBytes ?: 0L,
                        sha256Hash = paperPrep.sha256Hash
                    )
                    val paperId = repository.insertPaper(entity)

                    if (compressPdf) {
                        onProgress("Compressing paper PDF...")
                        repository.compressPaperPdf(app, paperId) { done, total ->
                            onProgress("Compressing page $done of $total...")
                        }
                    }
                    paperId
                }
            }

            result.onSuccess {
                if (resolvedFolderId > 0L) {
                    setSelectedPaperFolder(subjectId, resolvedFolderId)
                }
                _hasAnyData.value = true
                _backupPrefs.value = BackupPreferences.ensureFirstDataCreatedAt(app, true)
                refreshStorageStats()
            }
            onResult(result)
        }
    }

    fun importFullPaperFromSources(
        subjectId: Long,
        folderId: Long? = null,
        paperSource: PaperSlotSource,
        memoSource: PaperSlotSource?,
        name: String,
        compressPdf: Boolean,
        onProgress: (String) -> Unit = {},
        onResult: (Result<Long>) -> Unit
    ) {
        viewModelScope.launch {
            val allUris = buildList {
                when (paperSource) {
                    is PaperSlotSource.PdfUri -> add(paperSource.uri)
                    is PaperSlotSource.ImageUris -> addAll(paperSource.uris)
                    is PaperSlotSource.TextStrand -> {}
                }
                when (memoSource) {
                    is PaperSlotSource.PdfUri -> add(memoSource.uri)
                    is PaperSlotSource.ImageUris -> addAll(memoSource.uris)
                    is PaperSlotSource.TextStrand, null -> {}
                }
            }
            val spaceCheck = withContext(Dispatchers.IO) {
                val est = StorageManager.estimateUriSizeBytes(app, allUris).coerceAtLeast(512L * 1024L)
                StorageManager.checkFreeSpace(app, est)
            }
            if (!spaceCheck.hasEnoughSpace) {
                _lowStorageWarning.value = spaceCheck
                onResult(Result.failure(InsufficientStorageException(spaceCheck)))
                return@launch
            }

            var resolvedFolderId = folderId ?: 0L
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val targetFolderId = if (folderId != null && folderId > 0L) {
                        folderId
                    } else {
                        repository.ensureDefaultPaperFolderForSubject(subjectId)
                    }
                    resolvedFolderId = targetFolderId

                    val papersDir = StorageManager.getPapersDir(app)
                    val coversDir = StorageManager.getPaperCoversDir(app)

                    fun prepareSlot(
                        src: PaperSlotSource,
                        isMemo: Boolean
                    ): NoteAttachmentManager.PreparedPdfImport {
                        val roleLabel = if (isMemo) "memo" else "paper"
                        return when (src) {
                            is PaperSlotSource.PdfUri -> {
                                onProgress("Copying $roleLabel PDF...")
                                when (val p = NoteAttachmentManager.preparePdfDocumentImport(app, src.uri, papersDir, coversDir)) {
                                    is NoteAttachmentManager.PdfImportPreparation.Ready -> p.item
                                    is NoteAttachmentManager.PdfImportPreparation.Error -> throw IllegalStateException(p.message)
                                }
                            }
                            is PaperSlotSource.ImageUris -> {
                                onProgress("Building $roleLabel from images...")
                                MathTextStrandRenderer.buildPdfFromImageUris(
                                    context = app,
                                    uris = src.uris,
                                    targetDir = papersDir,
                                    coversDir = coversDir,
                                    filePrefix = if (isMemo) "memo_images" else "paper_images"
                                ).getOrElse { throw it }
                            }
                            is PaperSlotSource.TextStrand -> {
                                onProgress("Saving typed $roleLabel...")
                                val staged = File(src.stagedWebpPath)
                                if (!staged.exists() || staged.length() <= 0L) {
                                    throw IllegalStateException("Typed $roleLabel render file was not found.")
                                }
                                if (!papersDir.exists()) papersDir.mkdirs()
                                if (!coversDir.exists()) coversDir.mkdirs()
                                val destFile = File(
                                    papersDir,
                                    "${if (isMemo) "memo_text" else "paper_text"}_${System.currentTimeMillis()}.webp"
                                )
                                staged.inputStream().use { input ->
                                    java.io.FileOutputStream(destFile).use { output ->
                                        input.copyTo(output)
                                        output.fd.sync()
                                    }
                                }
                                val destCoverPath = src.stagedCoverPath
                                    ?.let { File(it) }
                                    ?.takeIf { it.exists() && it.length() > 0L }
                                    ?.let { coverSrc ->
                                        val coverDest = File(coversDir, "cover_${destFile.name}")
                                        coverSrc.inputStream().use { input ->
                                            java.io.FileOutputStream(coverDest).use { output ->
                                                input.copyTo(output)
                                                output.fd.sync()
                                            }
                                        }
                                        coverDest.absolutePath
                                    }
                                val hash = ImageProcessingUtils.computeFileSha256(destFile.absolutePath).orEmpty()
                                NoteAttachmentManager.PreparedPdfImport(
                                    displayName = src.displayName,
                                    filePath = destFile.absolutePath,
                                    coverPath = destCoverPath,
                                    pageCount = 1,
                                    sizeBytes = destFile.length(),
                                    sha256Hash = hash
                                )
                            }
                        }
                    }

                    val paperPrep = prepareSlot(paperSource, isMemo = false)
                    val memoPrep = if (memoSource != null) {
                        try {
                            prepareSlot(memoSource, isMemo = true)
                        } catch (t: Throwable) {
                            NoteAttachmentManager.deleteAttachmentFile(paperPrep.filePath)
                            NoteAttachmentManager.deleteAttachmentFile(paperPrep.coverPath)
                            throw t
                        }
                    } else null

                    val cleanName = name.trim().ifBlank {
                        paperPrep.displayName
                            .removeSuffix(".pdf")
                            .removeSuffix(".PDF")
                            .replace('_', ' ')
                            .trim()
                            .ifBlank { "Untitled paper" }
                    }
                    val entity = PaperEntity(
                        subjectId = subjectId,
                        folderId = targetFolderId,
                        name = cleanName,
                        paperYear = null,
                        paperType = null,
                        totalMarks = 150,
                        paperPdfPath = paperPrep.filePath,
                        memoPdfPath = memoPrep?.filePath,
                        coverPath = paperPrep.coverPath,
                        pageCount = paperPrep.pageCount,
                        memoPageCount = memoPrep?.pageCount ?: 0,
                        paperSizeBytes = paperPrep.sizeBytes,
                        memoSizeBytes = memoPrep?.sizeBytes ?: 0L,
                        sha256Hash = paperPrep.sha256Hash
                    )
                    val paperId = repository.insertPaper(entity)

                    if (compressPdf && QuestionShareManager.isPdfFilePath(paperPrep.filePath)) {
                        onProgress("Compressing paper PDF...")
                        repository.compressPaperPdf(app, paperId) { done, total ->
                            onProgress("Compressing page $done of $total...")
                        }
                    }
                    paperId
                }
            }

            result.onSuccess {
                if (resolvedFolderId > 0L) {
                    setSelectedPaperFolder(subjectId, resolvedFolderId)
                }
                _hasAnyData.value = true
                _backupPrefs.value = BackupPreferences.ensureFirstDataCreatedAt(app, true)
                refreshStorageStats()
            }
            onResult(result)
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
            _hasAnyData.value = true
            _backupPrefs.value = BackupPreferences.ensureFirstDataCreatedAt(app, true)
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
                context = app,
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
            recordSoftDelete(listOf(TrashUndoTarget.Note(id)))
        }
    }

    fun renamePdfAttachment(noteId: Long, attachmentId: String, newDisplayName: String) {
        viewModelScope.launch {
            repository.renamePdfAttachment(noteId, attachmentId, newDisplayName)
        }
    }

    fun deletePdfAttachment(noteId: Long, attachmentId: String) {
        viewModelScope.launch {
            val movedWholeNoteToTrash = repository.deletePdfAttachment(app, noteId, attachmentId)
            if (movedWholeNoteToTrash) {
                recordSoftDelete(listOf(TrashUndoTarget.Note(noteId)))
            }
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
            recordSoftDelete(listOf(TrashUndoTarget.NoteFolder(folderId)))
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
            val spaceCheck = withContext(Dispatchers.IO) {
                val estimatedBytes = StorageManager.estimateUriSizeBytes(app, uris)
                StorageManager.checkFreeSpace(app, estimatedBytes)
            }
            if (!spaceCheck.hasEnoughSpace) {
                _lowStorageWarning.value = spaceCheck
                return@launch
            }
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

            if (addedCount > 0) {
                _hasAnyData.value = true
                _backupPrefs.value = BackupPreferences.ensureFirstDataCreatedAt(app, true)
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
                repository.deleteNoteDocument(documentId)
            }
            recordSoftDelete(listOf(TrashUndoTarget.NoteDocument(documentId)))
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
            _hasAnyData.value = true
            _backupPrefs.value = BackupPreferences.recordQuestionAdded(app)
            checkAndRunAutoBackupInBackground()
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

    fun updateQuestionLabelAndMarks(id: Long, label: String?, marks: Int?) {
        viewModelScope.launch {
            repository.updateQuestionLabelAndMarks(id, label, marks)
            if (marks != null) {
                _timerPreferences.value = TimerSettings.setLastSuggestedMarks(app, marks)
            }
        }
    }

    fun updateQuestionDetails(
        id: Long,
        label: String?,
        marks: Int?,
        paperYear: Int?,
        paperType: String?
    ) {
        viewModelScope.launch {
            repository.updateQuestionDetails(id, label, marks, paperYear, paperType)
            if (marks != null) {
                _timerPreferences.value = TimerSettings.setLastSuggestedMarks(app, marks)
            }
        }
    }

    fun trimSavedQuestion(
        questionId: Long,
        topFraction: Float,
        bottomFraction: Float,
        onResult: (Result<QuestionTrimUndoState>) -> Unit
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                repository.trimSavedQuestion(app, questionId, topFraction, bottomFraction)
            }
            onResult(res)
        }
    }

    fun undoQuestionTrim(
        undoState: QuestionTrimUndoState,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                repository.undoQuestionTrim(undoState)
            }
            onResult(res)
        }
    }

    fun recordQuestionAttempt(
        questionId: Long,
        timeTakenSeconds: Int,
        targetSeconds: Int?,
        marks: Int?
    ) {
        viewModelScope.launch {
            repository.recordQuestionAttempt(questionId, timeTakenSeconds, targetSeconds, marks)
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

    fun toggleQuestionRevisit(id: Long, currentRevisit: Boolean) {
        viewModelScope.launch {
            repository.setQuestionRevisit(id, !currentRevisit)
        }
    }

    fun toggleQuestionDone(question: QuestionEntity) {
        if (question.id <= 0L) return
        viewModelScope.launch {
            repository.setQuestionDone(question.id, !question.isDone)
        }
    }

    fun deleteQuestion(question: QuestionEntity) {
        viewModelScope.launch {
            repository.deleteQuestion(question)
            recordSoftDelete(listOf(TrashUndoTarget.Question(question.id)))
        }
    }

    suspend fun openQuestionFromNotification(questionId: Long) {
        if (questionId <= 0L) return
        val q = withContext(Dispatchers.IO) { repository.getQuestionByIdSync(questionId) } ?: return
        val topic = withContext(Dispatchers.IO) { repository.getTopicByIdSync(q.topicId) }
        val resolvedSubjectId = if (q.subjectId > 0L) q.subjectId else (topic?.subjectId ?: 0L)
        if (resolvedSubjectId <= 0L) return
        val topicQuestions = withContext(Dispatchers.IO) {
            repository.getQuestionsForTopicSync(q.topicId)
        }
        val questionIds = topicQuestions.map { it.id }.ifEmpty { listOf(q.id) }
        val initialIdx = questionIds.indexOf(q.id).coerceAtLeast(0)
        setSelectedSubjectId(resolvedSubjectId)
        navigateTo(
            StudyVaultScreen.QuestionViewer(
                title = topic?.name ?: (q.label ?: "Question"),
                subjectId = resolvedSubjectId,
                topicId = q.topicId,
                tappedQuestionId = q.id,
                questionIds = questionIds,
                initialIndex = initialIdx
            )
        )
    }

    /**
     * Inserts the question row inside a DB transaction and returns Result<Long>.
     * Files are already written & synced before calling this; if the DB fails, files stay intact on disk.
     */
    suspend fun saveCroppedQuestionSafe(
        topicId: Long,
        questionImagePath: String,
        answerImagePath: String?,
        label: String?,
        subjectId: Long? = null,
        marks: Int? = null,
        paperYear: Int? = null,
        paperType: String? = null,
        sourceText: String? = null,
        answerSourceText: String? = null
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val qId = repository.insertQuestion(
                topicId = topicId,
                questionImagePath = questionImagePath,
                answerImagePath = answerImagePath,
                label = label,
                isFavourite = false,
                subjectId = subjectId,
                marks = marks,
                paperYear = paperYear,
                paperType = paperType,
                sourceText = sourceText,
                answerSourceText = answerSourceText
            )
            withContext(Dispatchers.Main) {
                if (marks != null) {
                    _timerPreferences.value = TimerSettings.setLastSuggestedMarks(app, marks)
                }
                _hasAnyData.value = true
                _backupPrefs.value = BackupPreferences.recordQuestionAdded(app)
            }
            if (BackupPreferences.isAutoBackupDue(_backupPrefs.value)) {
                runAutoBackupInternal()
            }
            qId
        }
    }

    suspend fun getQuestionByIdSync(id: Long): QuestionEntity? = withContext(Dispatchers.IO) {
        repository.getQuestionByIdSync(id)
    }

    suspend fun updateTextQuestionSafe(
        questionId: Long,
        newQuestionImagePath: String,
        newAnswerImagePath: String?,
        newSourceText: String,
        newAnswerSourceText: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            repository.updateTextQuestion(
                questionId = questionId,
                newQuestionImagePath = newQuestionImagePath,
                newAnswerImagePath = newAnswerImagePath,
                newSourceText = newSourceText,
                newAnswerSourceText = newAnswerSourceText
            )
        }
    }

    suspend fun attachTextAnswerSafe(
        questionId: Long,
        newAnswerImagePath: String,
        newAnswerSourceText: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            repository.attachTextAnswerToQuestion(
                questionId = questionId,
                newAnswerImagePath = newAnswerImagePath,
                newAnswerSourceText = newAnswerSourceText
            )
        }
    }

    suspend fun findDuplicateTextQuestionInTopic(
        topicId: Long,
        rawSourceText: String,
        excludeQuestionId: Long? = null
    ): QuestionEntity? = withContext(Dispatchers.IO) {
        repository.findDuplicateTextQuestionInTopic(topicId, rawSourceText, excludeQuestionId)
    }

    suspend fun replaceCropSafe(id: Long, newImagePath: String, isAnswer: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (isAnswer) {
                    repository.replaceAnswerCrop(app, id, newImagePath)
                } else {
                    repository.replaceQuestionCrop(app, id, newImagePath)
                }
            }
        }

    fun saveCroppedQuestion(
        topicId: Long,
        questionImagePath: String,
        answerImagePath: String?,
        label: String?,
        subjectId: Long? = null,
        marks: Int? = null,
        paperYear: Int? = null,
        paperType: String? = null,
        onSaved: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            saveCroppedQuestionSafe(
                topicId = topicId,
                questionImagePath = questionImagePath,
                answerImagePath = answerImagePath,
                label = label,
                subjectId = subjectId,
                marks = marks,
                paperYear = paperYear,
                paperType = paperType
            ).onSuccess { qId -> onSaved(qId) }
        }
    }

    fun replaceQuestionCrop(id: Long, newImagePath: String) {
        viewModelScope.launch {
            repository.replaceQuestionCrop(app, id, newImagePath)
        }
    }

    fun replaceAnswerCrop(id: Long, newImagePath: String) {
        viewModelScope.launch {
            repository.replaceAnswerCrop(app, id, newImagePath)
        }
    }

    suspend fun isCropDuplicate(subjectId: Long, candidateHash: String): Boolean {
        return repository.isCropDuplicateInSubject(subjectId, candidateHash)
    }

    suspend fun findDuplicateQuestionInTopic(
        topicId: Long,
        candidateHash: String,
        excludeQuestionId: Long? = null
    ): QuestionEntity? {
        return repository.findDuplicateQuestionInTopic(topicId, candidateHash, excludeQuestionId)
    }

    // ---------------- Optional Online "Import with AI" Actions ----------------
    private val aiRepository by lazy { DataModule.provideAiImportRepository(app) }

    val aiSettingsState: StateFlow<AiSettingsState> = AiKeyStoreManager.settingsState
    val tesseractUiState: StateFlow<TesseractDownloadUiState> = TesseractOcrManager.uiState

    private val _aiKeyTestState = MutableStateFlow<AiKeyTestUiState>(AiKeyTestUiState.Idle)
    val aiKeyTestState: StateFlow<AiKeyTestUiState> = _aiKeyTestState.asStateFlow()

    private val _focusAiImportInSettings = MutableStateFlow(false)
    val focusAiImportInSettings: StateFlow<Boolean> = _focusAiImportInSettings.asStateFlow()

    private val _addedAiJobBannerSubjectId = MutableStateFlow<Long?>(null)
    val addedAiJobBannerSubjectId: StateFlow<Long?> = _addedAiJobBannerSubjectId.asStateFlow()

    private val _aiAcceptProgress = MutableStateFlow(AiAcceptProgress())
    val aiAcceptProgress: StateFlow<AiAcceptProgress> = _aiAcceptProgress.asStateFlow()

    fun showAddedAiJobBanner(subjectId: Long) {
        _addedAiJobBannerSubjectId.value = subjectId
    }

    fun dismissAddedAiJobBanner() {
        _addedAiJobBannerSubjectId.value = null
    }

    fun openSettingsAtAiImport() {
        _focusAiImportInSettings.value = true
        navigateTo(StudyVaultScreen.Settings)
    }

    fun consumeFocusAiImportInSettings() {
        _focusAiImportInSettings.value = false
    }

    fun getAiKeyPlaintext(): String = AiKeyStoreManager.getApiKey(app)

    fun saveAiKey(key: String) {
        AiKeyStoreManager.saveApiKey(app, key)
        if (key.isBlank()) {
            _aiKeyTestState.value = AiKeyTestUiState.Idle
        } else {
            viewModelScope.launch {
                aiRepository.resumeAllKeyPausedJobs(enqueueWorker = true)
            }
        }
    }

    fun removeAiKey() {
        AiKeyStoreManager.removeApiKey(app)
        _aiKeyTestState.value = AiKeyTestUiState.Idle
    }

    fun testAiKey(key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) {
            _aiKeyTestState.value = AiKeyTestUiState.Failure("Enter your Gemini API key first.")
            return
        }
        AiKeyStoreManager.saveApiKey(app, clean)
        _aiKeyTestState.value = AiKeyTestUiState.Testing
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                aiRepository.getGeminiClient().testKeyAndListModels(clean)
            }
            _aiKeyTestState.value = when (result) {
                is GeminiModelsResult.Success -> {
                    AiKeyStoreManager.saveAvailableModels(app, result.models, keepSelectionIfPresent = true)
                    aiRepository.resumeAllKeyPausedJobs(enqueueWorker = true)
                    AiKeyTestUiState.Success(result.models.size)
                }
                is GeminiModelsResult.InvalidKey -> AiKeyTestUiState.Failure(result.reason)
                is GeminiModelsResult.QuotaReached -> AiKeyTestUiState.Failure(result.reason)
                is GeminiModelsResult.NoInternet -> AiKeyTestUiState.Failure(result.reason)
                is GeminiModelsResult.Error -> AiKeyTestUiState.Failure(result.reason)
            }
        }
    }

    fun selectAiModel(model: GeminiModelOption) {
        AiKeyStoreManager.selectModel(app, model)
    }

    fun setAiWifiOnly(enabled: Boolean) {
        AiKeyStoreManager.setWifiOnly(app, enabled)
        AiImportQueueManager.rescheduleForNetworkPreferenceChange(app)
    }

    fun setAiCutQuestionsAutomatically(enabled: Boolean) {
        AiKeyStoreManager.setCutQuestionsAutomatically(app, enabled)
    }

    fun setScannedPageReaderMode(mode: ScannedPageReaderMode) {
        AiKeyStoreManager.setScannedPageReaderMode(app, mode)
    }

    fun downloadTesseractLanguage(language: TesseractLanguage) {
        TesseractOcrManager.startDownload(app, language)
    }

    fun downloadTesseractDefaultPack() {
        TesseractOcrManager.startDownloadDefaultPack(app)
    }

    fun cancelTesseractDownload(language: TesseractLanguage) {
        TesseractOcrManager.cancelDownload(app, language)
    }

    fun removeTesseractLanguage(language: TesseractLanguage) {
        TesseractOcrManager.removeLanguage(app, language)
    }

    fun markTesseractPromptHandled() {
        AiKeyStoreManager.setTesseractPromptHandled(app, true)
    }

    fun dismissTesseractHint() {
        AiKeyStoreManager.dismissTesseractHint(app)
    }

    fun dismissAiModelNotice() {
        AiKeyStoreManager.clearModelAutoSwitchNotice(app)
    }

    fun acceptAiPrivacyConsent() {
        AiKeyStoreManager.setConsentAccepted(app, true)
    }

    fun markAiNotificationPermissionAsked() {
        AiKeyStoreManager.setNotificationPermissionAsked(app, true)
    }

    val activeAiQueueCount: StateFlow<Int> = aiRepository.getRunnableJobCount()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    fun getAiJobsForSubject(subjectId: Long): Flow<List<AiImportJobEntity>> =
        aiRepository.getJobsForSubject(subjectId)

    fun getAiJobById(jobId: Long): Flow<AiImportJobEntity?> =
        aiRepository.getJobById(jobId)

    fun getAiPapersForSubject(subjectId: Long): Flow<List<AiImportPaperEntity>> =
        aiRepository.getPapersForSubject(subjectId)

    fun getAiPapersForJob(jobId: Long): Flow<List<AiImportPaperEntity>> =
        aiRepository.getPapersForJob(jobId)

    fun getAiPendingResultsForSubject(subjectId: Long): Flow<List<AiImportResultEntity>> =
        aiRepository.getPendingResultsForSubject(subjectId)

    fun getAiPendingResultsForJob(jobId: Long): Flow<List<AiImportResultEntity>> =
        aiRepository.getPendingResultsForJob(jobId)

    fun getAiDismissedResultsForSubject(subjectId: Long): Flow<List<AiImportResultEntity>> =
        aiRepository.getDismissedResultsForSubject(subjectId)

    fun getAiDismissedResultsForJob(jobId: Long): Flow<List<AiImportResultEntity>> =
        aiRepository.getDismissedResultsForJob(jobId)

    fun getAiAllResultsForSubject(subjectId: Long): Flow<List<AiImportResultEntity>> =
        aiRepository.getAllResultsForSubject(subjectId)

    fun getAiPendingResultCountForSubject(subjectId: Long): Flow<Int> =
        aiRepository.getPendingResultCountForSubject(subjectId)

    fun startAiImportJob(
        subjectId: Long,
        topicId: Long,
        promptText: String,
        draftPapers: List<StagedPaperDraftInput>,
        promptRequests: List<String> = emptyList(),
        onResult: (Result<Long>) -> Unit
    ) {
        viewModelScope.launch {
            val res = aiRepository.createAndStartJob(
                subjectId = subjectId,
                topicId = topicId,
                promptText = promptText,
                draftPapers = draftPapers,
                promptRequests = promptRequests,
                enqueueWorker = true
            )
            onResult(res)
        }
    }

    fun pauseAiJob(jobId: Long) {
        viewModelScope.launch {
            aiRepository.pauseJob(jobId)
        }
    }

    fun cancelAiJob(jobId: Long) {
        viewModelScope.launch {
            aiRepository.cancelJob(jobId)
        }
    }

    fun resumeAiJob(jobId: Long) {
        viewModelScope.launch {
            aiRepository.resumeJob(jobId, enqueueWorker = true)
        }
    }

    fun tryDailyPausedAiJobsNow() {
        viewModelScope.launch {
            aiRepository.tryDailyLimitJobsNow(enqueueWorker = true)
        }
    }

    fun clearAiJobToTrash(jobId: Long, stopRunning: Boolean = false) {
        viewModelScope.launch {
            val snapshot = aiRepository.clearJobToTrashWithUndo(jobId, stopRunningRequest = stopRunning)
            if (snapshot != null) {
                recordSoftDelete(
                    targets = listOf(TrashUndoTarget.AiJob(jobId, snapshot)),
                    customMessage = "Job cleared"
                )
            }
        }
    }

    fun clearFinishedAiJobsToTrash(subjectId: Long) {
        viewModelScope.launch {
            val snapshots = aiRepository.clearFinishedJobsToTrash(subjectId)
            if (snapshots.isNotEmpty()) {
                recordSoftDelete(
                    targets = snapshots.map { TrashUndoTarget.AiJob(it.job.id, it) },
                    customMessage = "Job cleared"
                )
            }
        }
    }

    fun retryFailedAiPaper(paperId: Long) {
        viewModelScope.launch {
            aiRepository.retryFailedPaper(paperId, enqueueWorker = true)
        }
    }

    fun openAiJobInboxFromNotification(subjectId: Long, jobId: Long) {
        if (subjectId <= 0L || jobId <= 0L) return
        setSelectedSubjectId(subjectId)
        val nextStack = listOf(
            StudyVaultScreen.Home,
            StudyVaultScreen.SubjectHome(subjectId),
            StudyVaultScreen.AiJobs(subjectId),
            StudyVaultScreen.AiImportInbox(subjectId = subjectId, jobId = jobId)
        )
        _backstack.value = nextStack
        savedStateHandle["nav_backstack_json"] = StudyVaultScreen.backstackToJsonString(nextStack)
    }

    fun acceptAiResult(
        resultId: Long,
        allowDuplicate: Boolean,
        onOutcome: (AcceptAiResultOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val outcome = aiRepository.acceptResult(
                resultId = resultId,
                allowDuplicate = allowDuplicate,
                onProgress = { _aiAcceptProgress.value = it }
            )
            if (outcome is AcceptAiResultOutcome.Saved) {
                _hasAnyData.value = true
                _backupPrefs.value = BackupPreferences.recordQuestionAdded(app)
                refreshStorageStats()
            }
            onOutcome(outcome)
        }
    }

    fun acceptAllHighConfidenceAiResults(
        subjectId: Long,
        jobId: Long? = null,
        questionLabelFilter: String? = null,
        onReport: (BulkAcceptReport) -> Unit
    ) {
        viewModelScope.launch {
            val report = aiRepository.acceptAllHighConfidence(
                subjectId = subjectId,
                jobId = jobId,
                questionLabelFilter = questionLabelFilter,
                onProgress = { _aiAcceptProgress.value = it }
            )
            if (report.acceptedCount > 0) {
                _hasAnyData.value = true
                _backupPrefs.value = BackupPreferences.recordQuestionAdded(app)
                refreshStorageStats()
            }
            onReport(report)
        }
    }

    suspend fun ensureAiResultLowResPreview(resultId: Long, forMemo: Boolean): String? {
        return aiRepository.ensureLowResCutPreviewCached(resultId, forMemo)
    }

    fun updateAiResultPages(
        resultId: Long,
        qFrom: Int,
        qTo: Int,
        memoFrom: Int?,
        memoTo: Int?,
        onDone: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            onDone(aiRepository.updateResultPages(resultId, qFrom, qTo, memoFrom, memoTo))
        }
    }

    fun updateAiResultTrim(
        resultId: Long,
        qTop: Float,
        qBot: Float,
        mTop: Float,
        mBot: Float
    ) {
        viewModelScope.launch {
            aiRepository.updateResultTrim(resultId, qTop, qBot, mTop, mBot)
        }
    }

    fun renderAiResultPreview(
        resultId: Long,
        forMemo: Boolean,
        onReady: (Result<String>) -> Unit
    ) {
        viewModelScope.launch {
            onReady(aiRepository.renderResultStrandPreview(resultId, forMemo))
        }
    }

    suspend fun getAiResultAndPaperForReview(resultId: Long): Pair<AiImportResultEntity, AiImportPaperEntity>? {
        return withContext(Dispatchers.IO) {
            val res = aiRepository.getResultByIdSync(resultId) ?: return@withContext null
            val paper = aiRepository.getPaperByIdSync(res.paperItemId) ?: return@withContext null
            res to paper
        }
    }

    suspend fun getAiPaperByIdSync(paperId: Long): AiImportPaperEntity? {
        return withContext(Dispatchers.IO) {
            aiRepository.getPaperByIdSync(paperId)
        }
    }

    suspend fun getAiJobByIdSync(jobId: Long): AiImportJobEntity? {
        return withContext(Dispatchers.IO) {
            aiRepository.getJobByIdSync(jobId)
        }
    }

    fun addAiReferencePageToResult(
        resultId: Long,
        pageNumber: Int,
        onDone: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = aiRepository.addReferencePageToResult(resultId, pageNumber).map { Unit }
            onDone(res)
        }
    }

    suspend fun addAiReferencePageAndGetSync(
        resultId: Long,
        pageNumber: Int
    ): AiImportResultEntity? {
        return withContext(Dispatchers.IO) {
            aiRepository.addReferencePageToResult(resultId, pageNumber).getOrNull()
        }
    }

    suspend fun markAiResultAcceptedFromReview(resultId: Long, savedQuestionId: Long) {
        aiRepository.markResultAcceptedFromManualReview(resultId, savedQuestionId)
        withContext(Dispatchers.Main) {
            _hasAnyData.value = true
            _backupPrefs.value = BackupPreferences.recordQuestionAdded(app)
        }
        refreshStorageStats()
    }

    fun dismissAiResult(resultId: Long) {
        viewModelScope.launch {
            aiRepository.dismissResult(resultId)
        }
    }

    fun restoreAiResult(resultId: Long) {
        viewModelScope.launch {
            aiRepository.restoreDismissedResult(resultId)
        }
    }

    fun deleteDismissedAiResult(resultId: Long) {
        viewModelScope.launch {
            aiRepository.deleteDismissedResultPermanently(resultId)
            refreshStorageStats()
        }
    }

    fun clearAllDismissedAiResults(subjectId: Long, jobId: Long? = null) {
        viewModelScope.launch {
            aiRepository.clearAllDismissedForSubject(subjectId, jobId = jobId)
            refreshStorageStats()
        }
    }

    // ---------------- Trash Actions ----------------
    fun restoreSubject(subjectId: Long) {
        viewModelScope.launch { repository.restoreSubject(subjectId) }
    }

    fun restorePaper(paperId: Long) {
        viewModelScope.launch { repository.restorePaper(paperId) }
    }

    fun restorePaperFolder(folderId: Long) {
        viewModelScope.launch { repository.restorePaperFolder(folderId) }
    }

    fun restoreTopic(topicId: Long) {
        viewModelScope.launch { repository.restoreTopic(topicId) }
    }

    fun restoreQuestion(questionId: Long) {
        viewModelScope.launch { repository.restoreQuestion(questionId) }
    }

    fun restoreNote(noteId: Long) {
        viewModelScope.launch { repository.restoreNote(noteId) }
    }

    fun restoreNoteDocument(documentId: Long) {
        viewModelScope.launch { repository.restoreNoteDocument(documentId) }
    }

    fun restoreNoteFolder(folderId: Long) {
        viewModelScope.launch { repository.restoreNoteFolder(folderId) }
    }

    fun restoreAiJob(jobId: Long) {
        viewModelScope.launch { repository.restoreAiJob(jobId) }
    }

    fun deleteSubjectForever(subjectId: Long) {
        viewModelScope.launch {
            repository.deleteSubjectForever(app, subjectId)
            refreshStorageStats()
        }
    }

    fun deleteTopicForever(topicId: Long) {
        viewModelScope.launch {
            repository.deleteTopicForever(topicId)
            refreshStorageStats()
        }
    }

    fun deleteQuestionForever(questionId: Long) {
        viewModelScope.launch {
            repository.deleteQuestionForever(questionId)
            refreshStorageStats()
        }
    }

    fun deletePaperForever(paperId: Long) {
        viewModelScope.launch {
            repository.deletePaperForever(paperId)
            refreshStorageStats()
        }
    }

    fun deletePaperFolderForever(folderId: Long) {
        viewModelScope.launch {
            repository.deletePaperFolderForever(folderId)
            refreshStorageStats()
        }
    }

    fun deleteNoteForever(noteId: Long) {
        viewModelScope.launch {
            repository.deleteNoteForever(app, noteId)
            refreshStorageStats()
        }
    }

    fun deleteNoteDocumentForever(documentId: Long) {
        viewModelScope.launch {
            repository.deleteNoteDocumentForever(app, documentId)
            refreshStorageStats()
        }
    }

    fun deleteNoteFolderForever(folderId: Long) {
        viewModelScope.launch {
            repository.deleteNoteFolderForever(folderId)
            refreshStorageStats()
        }
    }

    fun deleteAiJobForever(jobId: Long) {
        viewModelScope.launch {
            repository.deleteAiJobForever(app, jobId)
            refreshStorageStats()
        }
    }

    fun emptyTrash(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.emptyTrash(app)
            refreshStorageStats()
            onDone()
        }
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

    // ---------------- Backup, Auto-Backup & Restore ----------------
    fun setAutoBackupEnabled(enabled: Boolean) {
        _backupPrefs.value = BackupPreferences.setAutoBackupEnabled(app, enabled)
        if (enabled && !_backupPrefs.value.folderUri.isNullOrBlank()) {
            checkAndRunAutoBackupInBackground()
        }
    }

    fun setBackupFolder(treeUri: Uri) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            app.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val folderName = BackupManager.resolveTreeFolderDisplayName(app, treeUri)
        _backupPrefs.value = BackupPreferences.setBackupFolder(app, treeUri.toString(), folderName)
        if (_backupPrefs.value.autoBackupEnabled) {
            checkAndRunAutoBackupInBackground()
        }
    }

    fun runBackupToSelectedFolder(onResult: (Result<Int>) -> Unit) {
        val uriStr = _backupPrefs.value.folderUri
        if (uriStr.isNullOrBlank()) {
            onResult(Result.failure(IllegalStateException("Choose a backup folder first")))
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                BackupManager.exportAutoBackupToTree(app, Uri.parse(uriStr))
            }
            result.onFailure { err ->
                if (err is InsufficientStorageException) {
                    _lowStorageWarning.value = err.checkResult
                }
            }
            _backupPrefs.value = BackupPreferences.getState(app)
            onResult(result)
        }
    }

    private fun checkAndRunAutoBackupInBackground() {
        viewModelScope.launch(Dispatchers.IO) {
            if (BackupPreferences.isAutoBackupDue(_backupPrefs.value)) {
                runAutoBackupInternal()
            }
        }
    }

    private fun runAutoBackupInternal(): Result<Int>? {
        val uriStr = _backupPrefs.value.folderUri ?: return null
        val res = BackupManager.exportAutoBackupToTree(app, Uri.parse(uriStr))
        _backupPrefs.value = BackupPreferences.getState(app)
        return res
    }

    fun checkAutoBackupOnForeground() {
        viewModelScope.launch(Dispatchers.IO) {
            val hasData = repository.hasAnyDataIncludingTrash()
            _hasAnyData.value = hasData
            _backupPrefs.value = BackupPreferences.ensureFirstDataCreatedAt(app, hasData)
            if (BackupPreferences.isAutoBackupDue(_backupPrefs.value)) {
                runAutoBackupInternal()
            }
        }
    }

    fun dismissBackupReminder() {
        _backupPrefs.value = BackupPreferences.dismissReminder(app)
    }

    fun markUninstallWarningShown() {
        _backupPrefs.value = BackupPreferences.markUninstallWarningShown(app)
    }

    fun exportBackup(destinationUri: Uri, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                BackupManager.exportBackup(app, destinationUri, updateBackupPrefs = true)
            }
            result.onFailure { err ->
                if (err is InsufficientStorageException) {
                    _lowStorageWarning.value = err.checkResult
                }
            }
            _backupPrefs.value = BackupPreferences.getState(app)
            onResult(result)
        }
    }

    fun importBackup(sourceUri: Uri, onResult: (Result<Int>) -> Unit) {
        importBackupWithMode(
            sourceUri = sourceUri,
            mode = BackupRestoreMode.REPLACE,
            onResult = onResult
        )
    }

    fun importBackupWithMode(
        sourceUri: Uri,
        mode: BackupRestoreMode,
        onProgress: (String, Float?) -> Unit = { _, _ -> },
        onResult: (Result<Int>) -> Unit
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                BackupManager.importBackup(
                    context = app,
                    sourceUri = sourceUri,
                    mode = mode,
                    createSafetyCopy = true,
                    onProgress = { msg, frac ->
                        viewModelScope.launch(Dispatchers.Main) {
                            onProgress(msg, frac)
                        }
                    }
                )
            }
            result.onSuccess {
                _hasAnyData.value = repository.hasAnyDataIncludingTrash()
                refreshStorageStats()
            }.onFailure { err ->
                if (err is InsufficientStorageException) {
                    _lowStorageWarning.value = err.checkResult
                }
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
            _hasAnyData.value = true
            _backupPrefs.value = BackupPreferences.ensureFirstDataCreatedAt(app, true)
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
