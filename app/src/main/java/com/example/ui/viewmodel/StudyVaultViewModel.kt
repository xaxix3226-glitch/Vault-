package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.dao.QuestionWithTopicInfo
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.repository.StudyVaultStats
import com.example.data.repository.SubjectStudyMeta
import com.example.data.util.ImageStorageManager
import com.example.ui.navigation.StudyVaultScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StudyVaultViewModel(
    private val app: Application,
    private val repository: StudyVaultRepository
) : AndroidViewModel(app) {

    // ---------------- Navigation Backstack ----------------
    private val _backstack = MutableStateFlow<List<StudyVaultScreen>>(listOf(StudyVaultScreen.Home))
    val backstack: StateFlow<List<StudyVaultScreen>> = _backstack.asStateFlow()

    fun navigateTo(screen: StudyVaultScreen) {
        _backstack.value = _backstack.value + screen
    }

    fun navigateBack(): Boolean {
        if (_backstack.value.size > 1) {
            _backstack.value = _backstack.value.dropLast(1)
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

    fun addTopic(subjectId: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.insertTopic(subjectId, name)
        }
    }

    fun updateTopic(id: Long, subjectId: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateTopic(id, subjectId, name)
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

    fun addNote(subjectId: Long, title: String, body: String) {
        if (title.isBlank() && body.isBlank()) return
        viewModelScope.launch {
            repository.insertNote(
                subjectId = subjectId,
                title = if (title.isBlank()) "Untitled Note" else title,
                body = body
            )
        }
    }

    fun updateNote(id: Long, subjectId: Long, title: String, body: String) {
        viewModelScope.launch {
            repository.updateNote(
                id = id,
                subjectId = subjectId,
                title = if (title.isBlank()) "Untitled Note" else title,
                body = body
            )
        }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch {
            repository.deleteNoteById(id)
        }
    }

    // ---------------- Question Actions ----------------
    fun getQuestionsForTopic(topicId: Long): Flow<List<QuestionEntity>> =
        repository.getQuestionsForTopic(topicId)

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
        onSaved: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val qId = repository.insertQuestion(
                topicId = topicId,
                questionImagePath = questionImagePath,
                answerImagePath = answerImagePath,
                label = label,
                isFavourite = false
            )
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
            val result = com.example.data.util.BackupManager.exportBackup(app, destinationUri)
            onResult(result)
        }
    }

    fun importBackup(sourceUri: Uri, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val result = com.example.data.util.BackupManager.importBackup(app, sourceUri)
            onResult(result)
        }
    }

    // ---------------- Quiz Flow & Results ----------------
    fun generateQuizQuestions(
        selectedTopicIds: List<Long>,
        questionLimit: Int?,
        shuffle: Boolean,
        onGenerated: (List<Long>) -> Unit
    ) {
        viewModelScope.launch {
            val questions = repository.getQuestionsForTopicsSync(selectedTopicIds)
            var prepared = questions
            if (shuffle) {
                prepared = prepared.shuffled()
            }
            if (questionLimit != null && questionLimit > 0) {
                prepared = prepared.take(questionLimit)
            }
            onGenerated(prepared.map { it.id })
        }
    }

    fun saveQuizResult(
        subjectId: Long,
        score: Int,
        total: Int,
        missedQuestionIds: List<Long>,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveQuizResult(subjectId, score, total)
            onSaved()
        }
    }

    // ---------------- Sample Starter Data ----------------
    fun populateSampleData() {
        viewModelScope.launch {
            val mathId = repository.insertSubject("Mathematics", 0xFF0F766E)
            val physicsId = repository.insertSubject("Physics", 0xFF2563EB)
            val compSciId = repository.insertSubject("Computer Science", 0xFF7C3AED)

            val calculusTopicId = repository.insertTopic(mathId, "Calculus & Limits")
            val lAlgTopicId = repository.insertTopic(mathId, "Linear Algebra")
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

            // Seed starter questions in Calculus and Thermodynamics for instant practice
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
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val db = AppDatabase.getInstance(application)
                    val repo = StudyVaultRepository(db)
                    return StudyVaultViewModel(application, repo) as T
                }
            }
        }
    }
}
