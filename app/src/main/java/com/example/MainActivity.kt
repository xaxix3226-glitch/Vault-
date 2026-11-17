package com.example

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.AddQuestionDialog
import com.example.ui.navigation.StudyVaultScreen
import com.example.ui.screens.DocumentViewerScreen
import com.example.ui.screens.FavouritesScreen
import com.example.ui.screens.MainHomeScreen
import com.example.ui.screens.NotesScreen
import com.example.ui.screens.PracticeProblemsScreen
import com.example.ui.screens.QuestionListScreen
import com.example.ui.screens.QuestionViewerScreen
import com.example.ui.screens.QuizFlowScreen
import com.example.ui.screens.QuizResultsScreen
import com.example.ui.screens.QuizSetupScreen
import com.example.ui.screens.SubjectHomeScreen
import com.example.ui.theme.StudyVaultTheme
import com.example.ui.viewmodel.StudyVaultViewModel

class MainActivity : ComponentActivity() {

    private val sharedUrisState = mutableStateOf<List<Uri>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleSendIntent(intent)
        enableEdgeToEdge()
        setContent {
            StudyVaultTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    StudyVaultApp(
                        sharedUris = sharedUrisState.value,
                        onSharedUrisHandled = { sharedUrisState.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSendIntent(intent)
    }

    private fun handleSendIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri: Uri? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                } ?: intent.data

                if (uri != null) {
                    sharedUrisState.value = listOf(uri)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris: ArrayList<Uri>? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }

                if (!uris.isNullOrEmpty()) {
                    sharedUrisState.value = uris
                }
            }
        }
    }
}

@Composable
fun StudyVaultApp(
    sharedUris: List<Uri>? = null,
    onSharedUrisHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val viewModel: StudyVaultViewModel = viewModel(
        factory = StudyVaultViewModel.provideFactory(app)
    )

    val backstack by viewModel.backstack.collectAsStateWithLifecycle()
    val currentScreen = backstack.lastOrNull() ?: StudyVaultScreen.Home

    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val subjects by viewModel.subjects.collectAsStateWithLifecycle()
    val activeSubject by viewModel.selectedSubject.collectAsStateWithLifecycle()
    val subjectStudyMeta by viewModel.selectedSubjectStudyMeta.collectAsStateWithLifecycle()

    var showQuickAddDialog by remember { mutableStateOf(false) }

    // Handle incoming shared PDF or Images from other apps
    LaunchedEffect(sharedUris, subjects) {
        if (!sharedUris.isNullOrEmpty()) {
            val targetSubject = activeSubject ?: subjects.firstOrNull()
            if (targetSubject != null) {
                viewModel.setSelectedSubjectId(targetSubject.id)
                viewModel.navigateTo(
                    StudyVaultScreen.ImportEngine(
                        subjectId = targetSubject.id,
                        initialDocUri = if (sharedUris.size == 1) sharedUris.first().toString() else null,
                        initialDocUris = sharedUris.map { it.toString() }
                    )
                )
                onSharedUrisHandled()
            }
        }
    }

    // Keep activeSubject in sync when screen changes to a subject-based route
    LaunchedEffect(currentScreen) {
        val subjectId = when (currentScreen) {
            is StudyVaultScreen.SubjectHome -> currentScreen.subjectId
            is StudyVaultScreen.PracticeProblems -> currentScreen.subjectId
            is StudyVaultScreen.Notes -> currentScreen.subjectId
            is StudyVaultScreen.TopicQuestions -> currentScreen.subjectId
            is StudyVaultScreen.Favourites -> currentScreen.subjectId
            is StudyVaultScreen.QuizSetup -> currentScreen.subjectId
            is StudyVaultScreen.QuizFlow -> currentScreen.subjectId
            is StudyVaultScreen.QuizResults -> currentScreen.subjectId
            is StudyVaultScreen.ImportEngine -> currentScreen.subjectId
            else -> null
        }
        viewModel.setSelectedSubjectId(subjectId)
    }

    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "ScreenTransition"
    ) { screen ->
        when (screen) {
            is StudyVaultScreen.Home -> {
                MainHomeScreen(
                    stats = stats,
                    subjects = subjects,
                    onSubjectClick = { subject ->
                        viewModel.setSelectedSubjectId(subject.id)
                        viewModel.navigateTo(StudyVaultScreen.SubjectHome(subject.id))
                    },
                    onAddSubject = { name, color ->
                        viewModel.addSubject(name, color)
                    },
                    onUpdateSubject = { id, name, color ->
                        viewModel.updateSubject(id, name, color)
                    },
                    onDeleteSubject = { subject ->
                        viewModel.deleteSubject(subject)
                    },
                    onPopulateSampleData = {
                        viewModel.populateSampleData()
                    },
                    onExportBackup = { destinationUri, onResult ->
                        viewModel.exportBackup(destinationUri, onResult)
                    },
                    onImportBackup = { sourceUri, onResult ->
                        viewModel.importBackup(sourceUri, onResult)
                    }
                )
            }

            is StudyVaultScreen.SubjectHome -> {
                SubjectHomeScreen(
                    subject = activeSubject,
                    studyMeta = subjectStudyMeta,
                    onBack = { viewModel.navigateBack() },
                    onNavigateToPractice = {
                        viewModel.navigateTo(StudyVaultScreen.PracticeProblems(screen.subjectId))
                    },
                    onNavigateToNotes = {
                        viewModel.navigateTo(StudyVaultScreen.Notes(screen.subjectId))
                    },
                    onNavigateToQuiz = {
                        viewModel.navigateTo(StudyVaultScreen.QuizSetup(screen.subjectId))
                    },
                    onNavigateToFavourites = {
                        viewModel.navigateTo(StudyVaultScreen.Favourites(screen.subjectId))
                    },
                    onNavigateToImportPaper = {
                        viewModel.navigateTo(StudyVaultScreen.ImportEngine(subjectId = screen.subjectId))
                    }
                )
            }

            is StudyVaultScreen.PracticeProblems -> {
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                PracticeProblemsScreen(
                    subject = activeSubject,
                    topics = topics,
                    onBack = { viewModel.navigateBack() },
                    onTopicClick = { topic ->
                        viewModel.navigateTo(
                            StudyVaultScreen.TopicQuestions(
                                subjectId = screen.subjectId,
                                topicId = topic.id,
                                topicName = topic.name
                            )
                        )
                    },
                    onAddTopic = { name ->
                        viewModel.addTopic(screen.subjectId, name)
                    },
                    onUpdateTopic = { id, name ->
                        viewModel.updateTopic(id, screen.subjectId, name)
                    },
                    onDeleteTopic = { topic ->
                        viewModel.deleteTopic(topic.id)
                    }
                )
            }

            is StudyVaultScreen.TopicQuestions -> {
                val questions by viewModel.getQuestionsForTopic(screen.topicId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                QuestionListScreen(
                    topicName = screen.topicName,
                    currentTopicId = screen.topicId,
                    allTopics = topics,
                    questions = questions,
                    onBack = { viewModel.navigateBack() },
                    onQuestionClick = { index ->
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = screen.topicName,
                                questionIds = questions.map { it.id },
                                initialIndex = index
                            )
                        )
                    },
                    onOpenImportEngine = {
                        viewModel.navigateTo(
                            StudyVaultScreen.ImportEngine(
                                subjectId = screen.subjectId,
                                targetTopicId = screen.topicId
                            )
                        )
                    },
                    onQuickAddQuestion = { qUri, aUri, label ->
                        viewModel.addQuestionFromUris(screen.topicId, qUri, aUri, label)
                    },
                    onReplaceQuestionCrop = { qId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.ImportEngine(
                                subjectId = screen.subjectId,
                                replaceQuestionId = qId,
                                isReplacingAnswer = false
                            )
                        )
                    },
                    onReplaceAnswerCrop = { qId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.ImportEngine(
                                subjectId = screen.subjectId,
                                replaceQuestionId = qId,
                                isReplacingAnswer = true
                            )
                        )
                    },
                    onToggleFavourite = { question ->
                        viewModel.toggleQuestionFavourite(question.id, question.isFavourite)
                    },
                    onUpdateLabel = { id, label ->
                        viewModel.updateQuestionLabel(id, label)
                    },
                    onMoveTopic = { id, targetTopicId ->
                        viewModel.moveQuestionToTopic(id, targetTopicId)
                    },
                    onDeleteQuestion = { question ->
                        viewModel.deleteQuestion(question)
                    }
                )
            }

            is StudyVaultScreen.QuestionViewer -> {
                val subjectId = activeSubject?.id ?: 0L
                val topicQuestions by viewModel.getQuestionsForSubjectAll(subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                val displayQuestions = remember(screen.questionIds, topicQuestions) {
                    val idMap = topicQuestions.associateBy { it.id }
                    screen.questionIds.mapNotNull { idMap[it] }
                }

                QuestionViewerScreen(
                    title = screen.title,
                    questions = displayQuestions,
                    initialIndex = screen.initialIndex,
                    onBack = { viewModel.navigateBack() },
                    onToggleFavourite = { question ->
                        viewModel.toggleQuestionFavourite(question.id, question.isFavourite)
                    },
                    onAttachAnswer = { questionId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.ImportEngine(
                                subjectId = subjectId,
                                replaceQuestionId = questionId,
                                isReplacingAnswer = true
                            )
                        )
                    }
                )
            }

            is StudyVaultScreen.Favourites -> {
                val favourites by viewModel.getFavouriteQuestionsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                FavouritesScreen(
                    subjectName = activeSubject?.name ?: "Subject",
                    favouriteQuestions = favourites,
                    onBack = { viewModel.navigateBack() },
                    onQuestionClick = { index ->
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = "Favourites: ${activeSubject?.name ?: ""}",
                                questionIds = favourites.map { it.id },
                                initialIndex = index
                            )
                        )
                    },
                    onToggleFavourite = { questionId ->
                        viewModel.toggleQuestionFavourite(questionId, true)
                    }
                )
            }

            is StudyVaultScreen.QuizSetup -> {
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                QuizSetupScreen(
                    subjectName = activeSubject?.name ?: "Subject",
                    topics = topics,
                    onBack = { viewModel.navigateBack() },
                    onStartQuiz = { selectedTopicIds, questionLimit, shuffle ->
                        viewModel.generateQuizQuestions(
                            selectedTopicIds = selectedTopicIds,
                            questionLimit = questionLimit,
                            shuffle = shuffle
                        ) { questionIds ->
                            if (questionIds.isNotEmpty()) {
                                viewModel.navigateTo(
                                    StudyVaultScreen.QuizFlow(
                                        subjectId = screen.subjectId,
                                        questionIds = questionIds
                                    )
                                )
                            }
                        }
                    }
                )
            }

            is StudyVaultScreen.QuizFlow -> {
                val subjectId = screen.subjectId
                val allSubjectQuestions by viewModel.getQuestionsForSubjectAll(subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                val quizQuestions = remember(screen.questionIds, allSubjectQuestions) {
                    val idMap = allSubjectQuestions.associateBy { it.id }
                    screen.questionIds.mapNotNull { idMap[it] }
                }

                QuizFlowScreen(
                    questions = quizQuestions,
                    onExit = { viewModel.navigateBack() },
                    onQuizComplete = { score, total, missedQuestionIds ->
                        viewModel.saveQuizResult(
                            subjectId = screen.subjectId,
                            score = score,
                            total = total,
                            missedQuestionIds = missedQuestionIds
                        ) {
                            viewModel.navigateTo(
                                StudyVaultScreen.QuizResults(
                                    subjectId = screen.subjectId,
                                    score = score,
                                    total = total,
                                    missedQuestionIds = missedQuestionIds
                                )
                            )
                        }
                    }
                )
            }

            is StudyVaultScreen.QuizResults -> {
                val subjectId = screen.subjectId
                val allSubjectQuestions by viewModel.getQuestionsForSubjectAll(subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                val missedQuestions = remember(screen.missedQuestionIds, allSubjectQuestions) {
                    val idMap = allSubjectQuestions.associateBy { it.id }
                    screen.missedQuestionIds.mapNotNull { idMap[it] }
                }

                QuizResultsScreen(
                    score = screen.score,
                    total = screen.total,
                    missedQuestions = missedQuestions,
                    onReviewQuestion = { index ->
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = "Quiz Review",
                                questionIds = missedQuestions.map { it.id },
                                initialIndex = index
                            )
                        )
                    },
                    onRetryMissed = {
                        viewModel.navigateTo(
                            StudyVaultScreen.QuizFlow(
                                subjectId = screen.subjectId,
                                questionIds = screen.missedQuestionIds
                            )
                        )
                    },
                    onBackToSubject = {
                        while (viewModel.backstack.value.lastOrNull() !is StudyVaultScreen.SubjectHome &&
                            viewModel.backstack.value.size > 1
                        ) {
                            viewModel.navigateBack()
                        }
                    }
                )
            }

            is StudyVaultScreen.Notes -> {
                val notes by viewModel.getNotesForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                NotesScreen(
                    subject = activeSubject,
                    notes = notes,
                    onBack = { viewModel.navigateBack() },
                    onAddNote = { title, body ->
                        viewModel.addNote(screen.subjectId, title, body)
                    },
                    onUpdateNote = { id, title, body ->
                        viewModel.updateNote(id, screen.subjectId, title, body)
                    },
                    onDeleteNote = { note ->
                        viewModel.deleteNote(note.id)
                    }
                )
            }

            is StudyVaultScreen.ImportEngine -> {
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                DocumentViewerScreen(
                    subjectId = screen.subjectId,
                    topics = topics,
                    targetTopicId = screen.targetTopicId,
                    initialDocUri = screen.initialDocUri?.let { Uri.parse(it) },
                    initialDocUris = screen.initialDocUris?.map { Uri.parse(it) },
                    replaceQuestionId = screen.replaceQuestionId,
                    isReplacingAnswer = screen.isReplacingAnswer,
                    allSubjects = subjects,
                    onBack = { viewModel.navigateBack() },
                    onSaveQuestion = { topicId, qCropPath, aCropPath, label ->
                        viewModel.saveCroppedQuestion(topicId, qCropPath, aCropPath, label)
                    },
                    onReplaceCrop = { qId, cropPath, isAnswer ->
                        if (isAnswer) {
                            viewModel.replaceAnswerCrop(qId, cropPath)
                        } else {
                            viewModel.replaceQuestionCrop(qId, cropPath)
                        }
                        Toast.makeText(context, "Crop successfully replaced!", Toast.LENGTH_SHORT).show()
                        viewModel.navigateBack()
                    },
                    onAddNewTopic = { name ->
                        viewModel.addTopic(screen.subjectId, name)
                    },
                    onQuickAdd = {
                        showQuickAddDialog = true
                    },
                    onCheckDuplicate = { sId, hash ->
                        viewModel.isCropDuplicate(sId, hash)
                    },
                    onSaveDestination = { sId, tId ->
                        viewModel.saveLastUsedDestination(sId, tId)
                    }
                )
            }
        }
    }

    if (showQuickAddDialog) {
        val activeId = activeSubject?.id ?: 0L
        val topics by viewModel.getTopicsForSubject(activeId).collectAsStateWithLifecycle(initialValue = emptyList())
        AddQuestionDialog(
            onDismiss = { showQuickAddDialog = false },
            onConfirm = { qUri, aUri, label ->
                val topicId = topics.firstOrNull()?.id
                if (topicId != null) {
                    viewModel.addQuestionFromUris(topicId, qUri, aUri, label)
                }
                showQuickAddDialog = false
            }
        )
    }
}
