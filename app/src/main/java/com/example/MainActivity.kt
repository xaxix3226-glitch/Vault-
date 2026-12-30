package com.example

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ai.AiImportNotificationManager
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.util.AppThemeMode
import com.example.data.util.AppearanceSettings
import com.example.data.util.BackupManager
import com.example.data.util.CrashRecoveryManager
import com.example.data.util.DbSafetyManager
import com.example.timer.ExamTimerNotificationManager
import com.example.ui.components.LowStorageWarningDialog
import com.example.ui.components.StartupLoadingScreen
import com.example.ui.navigation.StudyVaultScreen
import com.example.ui.screens.AddPaperScreen
import com.example.ui.screens.AiImportFlowScreen
import com.example.ui.screens.AiImportInboxScreen
import com.example.ui.screens.AiJobsScreen
import com.example.ui.screens.FullPaperSavePrompt
import com.example.ui.screens.AiReviewInitData
import com.example.ui.screens.ArchivedSubjectsScreen
import com.example.ui.screens.DocumentViewerScreen
import com.example.ui.screens.ExportPdfScreen
import com.example.ui.screens.FavouritesScreen
import com.example.ui.screens.MainHomeScreen
import com.example.ui.screens.NoteEditorScreen
import com.example.ui.screens.NotesScreen
import com.example.ui.screens.PaperViewerScreen
import com.example.ui.screens.PapersScreen
import com.example.ui.screens.PdfNoteViewerScreen
import com.example.ui.screens.PracticeProblemsScreen
import com.example.ui.screens.QuestionListScreen
import com.example.ui.screens.QuestionViewerScreen
import com.example.ui.screens.ReferenceSheetsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageSettingsScreen
import com.example.ui.screens.SubjectHomeScreen
import com.example.ui.screens.SubjectSearchScreen
import com.example.ui.screens.TextQuestionEditorScreen
import com.example.ui.screens.TrashScreen
import com.example.ui.screens.WelcomeOnboardingScreen
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.StudyVaultTheme
import com.example.ui.theme.WarmAmber
import com.example.ui.viewmodel.StudyVaultViewModel
import com.example.ui.viewmodel.TrashPromptState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    companion object {
        internal const val STARTUP_TIMEOUT_MS = 6_000L

        @Volatile
        var hasCompletedColdStart: Boolean = false
    }

    private val sharedUrisState = mutableStateOf<List<Uri>?>(null)
    private val pendingNotificationQuestionIdState = mutableStateOf<Long?>(null)
    private val pendingAiNotificationTargetState = mutableStateOf<Pair<Long, Long>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        val isFreshStart = savedInstanceState == null && !hasCompletedColdStart
        var keepNativeSplash = isFreshStart
        splashScreen.setKeepOnScreenCondition { keepNativeSplash }

        val initialThemeMode = AppearanceSettings.getAppThemeMode(this)
        val initialPaperDisplayMode = AppearanceSettings.getPaperDisplayMode(this)
        keepNativeSplash = false

        handleSendIntent(intent)
        enableEdgeToEdge()
        setContent {
            StudyVaultTheme(
                themeMode = initialThemeMode,
                paperDisplayMode = initialPaperDisplayMode
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    StudyVaultApp(
                        isFreshStart = isFreshStart,
                        onStartupFinished = { hasCompletedColdStart = true },
                        sharedUris = sharedUrisState.value,
                        onSharedUrisHandled = { sharedUrisState.value = null },
                        pendingNotificationQuestionId = pendingNotificationQuestionIdState.value,
                        onNotificationQuestionHandled = { pendingNotificationQuestionIdState.value = null },
                        pendingAiNotificationTarget = pendingAiNotificationTargetState.value,
                        onAiNotificationHandled = { pendingAiNotificationTargetState.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSendIntent(intent)
    }

    private fun handleSendIntent(intent: Intent?) {
        if (intent == null) return
        val notifQuestionId = intent.getLongExtra(ExamTimerNotificationManager.EXTRA_OPEN_QUESTION_ID, -1L)
        if (notifQuestionId > 0L) {
            pendingNotificationQuestionIdState.value = notifQuestionId
            intent.removeExtra(ExamTimerNotificationManager.EXTRA_OPEN_QUESTION_ID)
        }
        val aiSubjectId = intent.getLongExtra(AiImportNotificationManager.EXTRA_OPEN_AI_SUBJECT_ID, -1L)
        val aiJobId = intent.getLongExtra(AiImportNotificationManager.EXTRA_OPEN_AI_JOB_ID, -1L)
        if (aiSubjectId > 0L && aiJobId > 0L) {
            pendingAiNotificationTargetState.value = aiSubjectId to aiJobId
            intent.removeExtra(AiImportNotificationManager.EXTRA_OPEN_AI_SUBJECT_ID)
            intent.removeExtra(AiImportNotificationManager.EXTRA_OPEN_AI_JOB_ID)
        }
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

internal fun canExitStartupLoading(
    migrationCheckDone: Boolean,
    firstScreenReady: Boolean,
    startupTimedOut: Boolean,
    isDatabaseUpdating: Boolean
): Boolean {
    return (migrationCheckDone && firstScreenReady) || (startupTimedOut && !isDatabaseUpdating)
}

@Composable
fun StudyVaultApp(
    isFreshStart: Boolean = true,
    onStartupFinished: () -> Unit = {},
    sharedUris: List<Uri>? = null,
    onSharedUrisHandled: () -> Unit = {},
    pendingNotificationQuestionId: Long? = null,
    onNotificationQuestionHandled: () -> Unit = {},
    pendingAiNotificationTarget: Pair<Long, Long>? = null,
    onAiNotificationHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val scope = rememberCoroutineScope()

    var retryMigrationTrigger by remember { mutableIntStateOf(0) }
    var migrationCheckDone by remember { mutableStateOf(!isFreshStart) }
    var startupTimedOut by remember { mutableStateOf(false) }
    var firstScreenReady by remember { mutableStateOf(!isFreshStart) }
    val migrationError by DbSafetyManager.migrationError.collectAsStateWithLifecycle()
    val isDatabaseUpdating by DbSafetyManager.isDatabaseUpdating.collectAsStateWithLifecycle()

    LaunchedEffect(retryMigrationTrigger) {
        if (!isFreshStart && retryMigrationTrigger == 0) {
            migrationCheckDone = true
            return@LaunchedEffect
        }
        val pendingUpdate = withContext(Dispatchers.IO) {
            DbSafetyManager.isDatabaseUpdatePending(app, AppDatabase.DATABASE_VERSION)
        }
        if (pendingUpdate) {
            DbSafetyManager.setDatabaseUpdating(true)
        }
        migrationCheckDone = false
        withContext(Dispatchers.IO) {
            AppDatabase.verifyMigrationSafe(app)
        }
        migrationCheckDone = true
    }

    LaunchedEffect(isFreshStart, retryMigrationTrigger) {
        startupTimedOut = false
        delay(MainActivity.STARTUP_TIMEOUT_MS)
        startupTimedOut = true
    }

    val restoreFromErrorLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    BackupManager.importBackup(app, uri, createSafetyCopy = false)
                }
                res.onSuccess { count ->
                    DbSafetyManager.clearMigrationError()
                    Toast.makeText(context, "Restored $count items from backup.", Toast.LENGTH_LONG).show()
                    retryMigrationTrigger++
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.localizedMessage ?: "Restore failed. Original database kept untouched.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val allowShowContent = canExitStartupLoading(
        migrationCheckDone = migrationCheckDone,
        firstScreenReady = firstScreenReady,
        startupTimedOut = startupTimedOut,
        isDatabaseUpdating = isDatabaseUpdating
    )

    LaunchedEffect(allowShowContent) {
        if (allowShowContent && migrationError == null) {
            onStartupFinished()
        }
    }

    when {
        migrationError != null -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("migration_error_screen")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = DangerRed,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Database Update Error",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Your study data was NOT deleted. StudyVault stopped opening the database to protect your existing records and saved a pre-migration copy inside private storage.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = migrationError ?: "Unknown database error",
                            style = MaterialTheme.typography.bodySmall,
                            color = DangerRed,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = { retryMigrationTrigger++ },
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("migration_retry_button")
                        ) {
                            Text("Try Again", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                restoreFromErrorLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("migration_restore_backup_button")
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore from Backup")
                        }
                    }
                }
            }
        }
        !migrationCheckDone && !allowShowContent -> {
            StartupLoadingScreen(isUpdatingDatabase = isDatabaseUpdating)
        }
        else -> {
            Box(modifier = Modifier.fillMaxSize()) {
                StudyVaultAppContent(
                    app = app,
                    isStartupVisible = !allowShowContent,
                    startupTimedOut = startupTimedOut,
                    onInitialDataReady = { firstScreenReady = true },
                    sharedUris = sharedUris,
                    onSharedUrisHandled = onSharedUrisHandled,
                    pendingNotificationQuestionId = pendingNotificationQuestionId,
                    onNotificationQuestionHandled = onNotificationQuestionHandled,
                    pendingAiNotificationTarget = pendingAiNotificationTarget,
                    onAiNotificationHandled = onAiNotificationHandled
                )
                if (!allowShowContent) {
                    StartupLoadingScreen(isUpdatingDatabase = isDatabaseUpdating)
                }
            }
        }
    }
}

@Composable
private fun StudyVaultAppContent(
    app: Application,
    isStartupVisible: Boolean = false,
    startupTimedOut: Boolean = false,
    onInitialDataReady: () -> Unit = {},
    sharedUris: List<Uri>?,
    onSharedUrisHandled: () -> Unit,
    pendingNotificationQuestionId: Long?,
    onNotificationQuestionHandled: () -> Unit,
    pendingAiNotificationTarget: Pair<Long, Long>?,
    onAiNotificationHandled: () -> Unit
) {
    val context = LocalContext.current
    val viewModel: StudyVaultViewModel = viewModel(
        factory = StudyVaultViewModel.provideFactory(app)
    )

    val isInitialDataLoaded by viewModel.isInitialDataLoaded.collectAsStateWithLifecycle()
    LaunchedEffect(isInitialDataLoaded) {
        if (isInitialDataLoaded) {
            onInitialDataReady()
        }
    }

    if (isStartupVisible) {
        // Hold off composing the first screen until DB data + settings are ready
        // so it renders completely on its very first frame with no layout jump.
        return
    }

    // A reopened app can reuse the process (no cold start) but still build a new ViewModel,
    // so wait for its data too instead of flashing the empty home screen.
    if (!isInitialDataLoaded && !startupTimedOut) {
        StartupLoadingScreen(isUpdatingDatabase = false)
        return
    }

    val backstack by viewModel.backstack.collectAsStateWithLifecycle()
    val currentScreen = backstack.lastOrNull() ?: StudyVaultScreen.Home

    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val subjects by viewModel.subjects.collectAsStateWithLifecycle()
    val activeSubject by viewModel.selectedSubject.collectAsStateWithLifecycle()
    val subjectStudyMeta by viewModel.selectedSubjectStudyMeta.collectAsStateWithLifecycle()
    val backupPrefs by viewModel.backupPrefs.collectAsStateWithLifecycle()
    val hasAnyData by viewModel.hasAnyData.collectAsStateWithLifecycle()
    val welcomeCompleted by viewModel.welcomeCompleted.collectAsStateWithLifecycle()
    val activeImportSession by viewModel.activeImportSession.collectAsStateWithLifecycle()
    val continueStudyItem by viewModel.continueStudyItem.collectAsStateWithLifecycle()
    val continueStudyItems by viewModel.continueStudyItems.collectAsStateWithLifecycle()
    val lowStorageWarning by viewModel.lowStorageWarning.collectAsStateWithLifecycle()
    val appThemeMode by viewModel.appThemeMode.collectAsStateWithLifecycle()
    val paperDisplayMode by viewModel.paperDisplayMode.collectAsStateWithLifecycle()
    val archivedSubjects by viewModel.archivedSubjects.collectAsStateWithLifecycle()
    val archivedSubjectCount by viewModel.archivedSubjectCount.collectAsStateWithLifecycle()
    val trashPromptState by viewModel.trashPromptState.collectAsStateWithLifecycle()
    val selectedPaperFolders by viewModel.selectedPaperFolderBySubject.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettingsState.collectAsStateWithLifecycle()
    val tesseractState by viewModel.tesseractUiState.collectAsStateWithLifecycle()
    val completionSummaries by viewModel.questionCompletionSummaries.collectAsStateWithLifecycle()

    var pendingCrashReport by remember {
        mutableStateOf(CrashRecoveryManager.getPendingCrashReport(app))
    }

    val effectiveDarkTheme = when (appThemeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val hostActivity = context as? ComponentActivity
    DisposableEffect(hostActivity, effectiveDarkTheme) {
        hostActivity?.enableEdgeToEdge(
            statusBarStyle = if (effectiveDarkTheme) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                )
            },
            navigationBarStyle = if (effectiveDarkTheme) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                )
            }
        )
        onDispose {}
    }

    LaunchedEffect(Unit) {
        viewModel.checkAutoBackupOnForeground()
    }

    LaunchedEffect(pendingNotificationQuestionId) {
        val targetQuestionId = pendingNotificationQuestionId
        if (targetQuestionId != null && targetQuestionId > 0L) {
            if (!welcomeCompleted) {
                viewModel.completeWelcomeOnboarding()
            }
            viewModel.openQuestionFromNotification(targetQuestionId)
            onNotificationQuestionHandled()
        }
    }

    LaunchedEffect(pendingAiNotificationTarget) {
        val target = pendingAiNotificationTarget
        if (target != null && target.first > 0L && target.second > 0L) {
            if (!welcomeCompleted) {
                viewModel.completeWelcomeOnboarding()
            }
            viewModel.openAiJobInboxFromNotification(target.first, target.second)
            onAiNotificationHandled()
        }
    }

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

    // Keep activeSubject and crash-recovery screen summary in sync with currentScreen
    LaunchedEffect(currentScreen) {
        val subjectId = when (currentScreen) {
            is StudyVaultScreen.SubjectHome -> currentScreen.subjectId
            is StudyVaultScreen.PracticeProblems -> currentScreen.subjectId
            is StudyVaultScreen.Papers -> currentScreen.subjectId
            is StudyVaultScreen.AddPaper -> currentScreen.subjectId
            is StudyVaultScreen.PaperViewer -> currentScreen.subjectId
            is StudyVaultScreen.ExportPdf -> currentScreen.subjectId
            is StudyVaultScreen.Notes -> currentScreen.subjectId
            is StudyVaultScreen.NoteEditor -> currentScreen.subjectId
            is StudyVaultScreen.PdfNoteViewer -> currentScreen.subjectId
            is StudyVaultScreen.TopicQuestions -> currentScreen.subjectId
            is StudyVaultScreen.SubjectSearch -> currentScreen.subjectId
            is StudyVaultScreen.QuestionViewer -> currentScreen.subjectId
            is StudyVaultScreen.Favourites -> currentScreen.subjectId
            is StudyVaultScreen.ImportEngine -> currentScreen.subjectId
            is StudyVaultScreen.TextQuestionEditor -> currentScreen.subjectId
            is StudyVaultScreen.AiImportSetup -> currentScreen.subjectId
            is StudyVaultScreen.AiJobs -> currentScreen.subjectId
            is StudyVaultScreen.AiImportInbox -> currentScreen.subjectId
            is StudyVaultScreen.ReferenceSheets -> currentScreen.subjectId
            else -> null
        }
        viewModel.setSelectedSubjectId(subjectId)

        val summary = when (currentScreen) {
            is StudyVaultScreen.Home -> "Home"
            is StudyVaultScreen.Settings -> "Settings"
            is StudyVaultScreen.StorageSettings -> "Storage Settings"
            is StudyVaultScreen.Trash -> "Trash"
            is StudyVaultScreen.ArchivedSubjects -> "Archived Subjects"
            is StudyVaultScreen.SubjectHome -> "Subject Home (#${currentScreen.subjectId})"
            is StudyVaultScreen.SubjectSearch -> "Subject Search (#${currentScreen.subjectId})"
            is StudyVaultScreen.PracticeProblems -> "Topics (#${currentScreen.subjectId})"
            is StudyVaultScreen.Papers -> "Papers (#${currentScreen.subjectId})"
            is StudyVaultScreen.AddPaper -> "Add Paper (#${currentScreen.subjectId})"
            is StudyVaultScreen.PaperViewer -> "Paper Viewer (#${currentScreen.paperId})"
            is StudyVaultScreen.ExportPdf -> "Export PDF (#${currentScreen.subjectId})"
            is StudyVaultScreen.TopicQuestions -> "Questions: ${currentScreen.topicName}"
            is StudyVaultScreen.QuestionViewer -> "Viewer: ${currentScreen.title}"
            is StudyVaultScreen.Favourites -> "Favourites (#${currentScreen.subjectId})"
            is StudyVaultScreen.Notes -> "Notes (#${currentScreen.subjectId})"
            is StudyVaultScreen.NoteEditor -> "Note Editor (#${currentScreen.subjectId})"
            is StudyVaultScreen.PdfNoteViewer -> "PDF Viewer: ${currentScreen.displayName}"
            is StudyVaultScreen.ImportEngine -> "Import Paper (#${currentScreen.subjectId})"
            is StudyVaultScreen.TextQuestionEditor -> "Type or Paste (#${currentScreen.subjectId})"
            is StudyVaultScreen.AiImportSetup -> "Import with AI (#${currentScreen.subjectId})"
            is StudyVaultScreen.AiJobs -> "AI jobs (#${currentScreen.subjectId})"
            is StudyVaultScreen.AiImportInbox -> "AI Review Inbox (#${currentScreen.subjectId})"
            is StudyVaultScreen.ReferenceSheets -> "Reference Sheets (#${currentScreen.subjectId})"
        }
        CrashRecoveryManager.setCurrentScreenSummary(app, summary)
    }

    StudyVaultTheme(
        themeMode = appThemeMode,
        paperDisplayMode = paperDisplayMode
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            lowStorageWarning?.let { warning ->
                LowStorageWarningDialog(
                    checkResult = warning,
                    onDismiss = { viewModel.dismissLowStorageWarning() },
                    onManageStorage = {
                        viewModel.dismissLowStorageWarning()
                        if (currentScreen !is StudyVaultScreen.StorageSettings) {
                            viewModel.navigateTo(StudyVaultScreen.StorageSettings)
                        }
                    }
                )
            }

            pendingCrashReport?.let { crashInfo ->
                AlertDialog(
                    onDismissRequest = {
                        CrashRecoveryManager.dismissPendingCrashReport(app)
                        pendingCrashReport = null
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = WarmAmber
                        )
                    },
                    title = {
                        Text(
                            text = "App Closed Unexpectedly",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "The app closed unexpectedly. Your data is safe.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Last screen: ${crashInfo.lastScreenSummary}\n${crashInfo.exceptionSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val emailIntent = CrashRecoveryManager.buildCrashReportEmailIntent(context, crashInfo)
                                runCatching {
                                    context.startActivity(Intent.createChooser(emailIntent, "Send crash report"))
                                }.onFailure {
                                    Toast.makeText(
                                        context,
                                        "No email app available to send the report.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                CrashRecoveryManager.dismissPendingCrashReport(app)
                                pendingCrashReport = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("crash_send_report_button")
                        ) {
                            Text("Send report", fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = {
                                CrashRecoveryManager.dismissPendingCrashReport(app)
                                pendingCrashReport = null
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("crash_dismiss_button")
                        ) {
                            Text("Dismiss")
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("crash_recovery_dialog")
                )
            }

            if (!welcomeCompleted && sharedUris.isNullOrEmpty()) {
                WelcomeOnboardingScreen(
                    onFinish = { viewModel.completeWelcomeOnboarding() },
                    onImportBackupWithMode = { uri, mode, onProgress, onResult ->
                        viewModel.importBackupWithMode(uri, mode, onProgress, onResult)
                    }
                )
                return@Surface
            }

            // The redesigned screens have their own backgrounds, so pick bar icon colours per screen.
            val barsView = LocalView.current
            LaunchedEffect(currentScreen, effectiveDarkTheme) {
                val window = (barsView.context as? android.app.Activity)?.window ?: return@LaunchedEffect
                val bars = androidx.core.view.WindowCompat.getInsetsController(window, barsView)
                val redesigned = currentScreen is StudyVaultScreen.Home ||
                    currentScreen is StudyVaultScreen.SubjectHome
                bars.isAppearanceLightStatusBars = when (currentScreen) {
                    is StudyVaultScreen.Home -> true
                    is StudyVaultScreen.SubjectHome -> false
                    else -> !effectiveDarkTheme
                }
                bars.isAppearanceLightNavigationBars = redesigned || !effectiveDarkTheme
            }

            // Kept above the screen switcher so scroll positions survive going back and forth.
            val homeListState = androidx.compose.foundation.lazy.rememberLazyListState()
            val subjectListStates = remember {
                mutableMapOf<Long, androidx.compose.foundation.lazy.LazyListState>()
            }

            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = currentScreen,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "ScreenTransition",
                    modifier = Modifier.fillMaxSize()
                ) { screen ->
                    when (screen) {
            is StudyVaultScreen.Home -> {
                val subjectCardCounts by viewModel.subjectCardCounts.collectAsStateWithLifecycle()
                MainHomeScreen(
                    stats = stats,
                    subjects = subjects,
                    cardCounts = subjectCardCounts,
                    listState = homeListState,
                    backupPrefs = backupPrefs,
                    hasAnyData = hasAnyData,
                    activeImportSession = activeImportSession,
                    continueStudyItem = continueStudyItem,
                    continueStudyItems = continueStudyItems,
                    onResumeImportSession = { session ->
                        viewModel.navigateTo(
                            StudyVaultScreen.ImportEngine(
                                subjectId = session.subjectId,
                                targetTopicId = session.topicId.takeIf { it > 0L },
                                replaceQuestionId = session.replaceQuestionId,
                                isReplacingAnswer = session.isReplacingAnswer,
                                resumeSessionId = session.sessionId
                            )
                        )
                    },
                    onDiscardImportSession = {
                        viewModel.discardActiveImportSession()
                    },
                    onContinueStudyClick = { info ->
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = info.topicName,
                                subjectId = info.subjectId,
                                topicId = info.topicId,
                                tappedQuestionId = info.question.id,
                                questionIds = emptyList(),
                                initialIndex = 0
                            )
                        )
                    },
                    onContinueStudyStartAgain = { info ->
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = info.topicName,
                                subjectId = info.subjectId,
                                topicId = info.topicId,
                                tappedQuestionId = info.firstQuestionId,
                                questionIds = emptyList(),
                                initialIndex = 0
                            )
                        )
                    },
                    onDismissContinueStudyItem = { topicId ->
                        viewModel.dismissContinueStudyItem(topicId)
                    },
                    onGetSubjectDeleteImpact = { subjectId ->
                        viewModel.getSubjectDeleteImpact(subjectId)
                    },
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
                    onArchiveSubject = { subject ->
                        viewModel.archiveSubject(subject.id)
                    },
                    onReorderSubjects = { orderedIds ->
                        viewModel.reorderSubjects(orderedIds)
                    },
                    onPopulateSampleData = {
                        viewModel.populateSampleData()
                    },
                    onExportBackup = { destinationUri, onResult ->
                        viewModel.exportBackup(destinationUri, onResult)
                    },
                    onImportBackup = { sourceUri, onResult ->
                        viewModel.importBackup(sourceUri, onResult)
                    },
                    onImportBackupWithMode = { sourceUri, mode, onProgress, onResult ->
                        viewModel.importBackupWithMode(sourceUri, mode, onProgress, onResult)
                    },
                    onToggleAutoBackup = { enabled ->
                        viewModel.setAutoBackupEnabled(enabled)
                    },
                    onSelectBackupFolder = { treeUri ->
                        viewModel.setBackupFolder(treeUri)
                    },
                    onRunBackupToFolder = { onResult ->
                        viewModel.runBackupToSelectedFolder(onResult)
                    },
                    onDismissBackupReminder = {
                        viewModel.dismissBackupReminder()
                    },
                    onMarkUninstallWarningShown = {
                        viewModel.markUninstallWarningShown()
                    },
                    onOpenSettings = {
                        viewModel.navigateTo(StudyVaultScreen.Settings)
                    }
                )
            }

            is StudyVaultScreen.Settings -> {
                val storageSummary by viewModel.storageSummary.collectAsStateWithLifecycle()
                val compressionQuality by viewModel.compressionQuality.collectAsStateWithLifecycle()
                val timerPrefs by viewModel.timerPreferences.collectAsStateWithLifecycle()
                val trashCount by viewModel.trashItemCount.collectAsStateWithLifecycle()
                val aiKeyTestState by viewModel.aiKeyTestState.collectAsStateWithLifecycle()
                val focusAiImport by viewModel.focusAiImportInSettings.collectAsStateWithLifecycle()
                val initialAiKeyText = remember(aiSettings.hasApiKey) {
                    viewModel.getAiKeyPlaintext()
                }

                SettingsScreen(
                    storageSummary = storageSummary,
                    compressionQuality = compressionQuality,
                    timerPreferences = timerPrefs,
                    trashItemCount = trashCount,
                    archivedSubjectCount = archivedSubjectCount,
                    appThemeMode = appThemeMode,
                    paperDisplayMode = paperDisplayMode,
                    backupPrefs = backupPrefs,
                    onSelectAppThemeMode = { viewModel.setAppThemeMode(it) },
                    onSelectPaperDisplayMode = { viewModel.setPaperDisplayMode(it) },
                    onStepMinutesPerMark = { delta -> viewModel.stepMinutesPerMark(delta) },
                    onSetTimerSound = { enabled -> viewModel.setTimerSoundEnabled(enabled) },
                    onSetTimerVibration = { enabled -> viewModel.setTimerVibrationEnabled(enabled) },
                    onSetShowTimerOnQuestions = { show -> viewModel.setShowTimerOnQuestions(show) },
                    onSelectDoneMarkerDuration = { duration -> viewModel.setDoneMarkerDuration(duration) },
                    onRefreshStorage = { viewModel.refreshStorageStats() },
                    onBack = { viewModel.navigateBack() },
                    onOpenStorageSettings = {
                        viewModel.navigateTo(StudyVaultScreen.StorageSettings)
                    },
                    onOpenTrash = {
                        viewModel.navigateTo(StudyVaultScreen.Trash)
                    },
                    onOpenArchived = {
                        viewModel.navigateTo(StudyVaultScreen.ArchivedSubjects)
                    },
                    onExportBackup = { destinationUri, onResult ->
                        viewModel.exportBackup(destinationUri, onResult)
                    },
                    onImportBackup = { sourceUri, onResult ->
                        viewModel.importBackup(sourceUri, onResult)
                    },
                    onImportBackupWithMode = { sourceUri, mode, onProgress, onResult ->
                        viewModel.importBackupWithMode(sourceUri, mode, onProgress, onResult)
                    },
                    onToggleAutoBackup = { enabled ->
                        viewModel.setAutoBackupEnabled(enabled)
                    },
                    onSelectBackupFolder = { treeUri ->
                        viewModel.setBackupFolder(treeUri)
                    },
                    onRunBackupToFolder = { onResult ->
                        viewModel.runBackupToSelectedFolder(onResult)
                    },
                    onMarkUninstallWarningShown = {
                        viewModel.markUninstallWarningShown()
                    },
                    aiSettings = aiSettings,
                    initialAiKeyText = initialAiKeyText,
                    aiKeyTestState = aiKeyTestState,
                    focusAiImport = focusAiImport,
                    onConsumeFocusAiImport = { viewModel.consumeFocusAiImportInSettings() },
                    onSaveAiKey = { viewModel.saveAiKey(it) },
                    onTestAiKey = { viewModel.testAiKey(it) },
                    onSelectAiModel = { viewModel.selectAiModel(it) },
                    onToggleAiWifiOnly = { viewModel.setAiWifiOnly(it) },
                    onToggleAiCutAutomatically = { viewModel.setAiCutQuestionsAutomatically(it) },
                    onToggleAiTrimEmptySpaceAutomatically = { viewModel.setAiTrimEmptySpaceAutomatically(it) },
                    tesseractState = tesseractState,
                    onSelectAiReaderMode = { viewModel.setScannedPageReaderMode(it) },
                    onDownloadTesseractLang = { viewModel.downloadTesseractLanguage(it) },
                    onCancelTesseractDownload = { viewModel.cancelTesseractDownload(it) },
                    onRemoveTesseractLang = { viewModel.removeTesseractLanguage(it) },
                    onAddExtraQuestionWord = { viewModel.addExtraQuestionWord(it) },
                    onRemoveExtraQuestionWord = { viewModel.removeExtraQuestionWord(it) },
                    onRemoveAiKey = { viewModel.removeAiKey() },
                    onDismissAiModelNotice = { viewModel.dismissAiModelNotice() }
                )
            }

            is StudyVaultScreen.StorageSettings -> {
                val storageSummary by viewModel.storageSummary.collectAsStateWithLifecycle()
                val compressionQuality by viewModel.compressionQuality.collectAsStateWithLifecycle()
                val compressionUiState by viewModel.compressionUiState.collectAsStateWithLifecycle()

                StorageSettingsScreen(
                    storageSummary = storageSummary,
                    selectedQuality = compressionQuality,
                    compressionState = compressionUiState,
                    onRefreshStats = { viewModel.refreshStorageStats() },
                    onSelectQuality = { quality -> viewModel.setCompressionQuality(quality) },
                    onCompressExisting = { viewModel.compressExistingQuestions() },
                    onClearCache = { onCleared -> viewModel.clearAppCache(onCleared) },
                    onRemoveStoredPdf = { documentId, onRemoved ->
                        viewModel.removeStoredPdfFromStorageSettings(documentId, onRemoved)
                    },
                    onDeleteRecoveredFile = { path ->
                        viewModel.deleteRecoveredFile(path)
                    },
                    onDeleteAllRecoveredFiles = { onDone ->
                        viewModel.deleteAllRecoveredFiles(onDone)
                    },
                    onExportRecoveredFile = { sourcePath, destUri, onResult ->
                        viewModel.exportRecoveredFile(sourcePath, destUri, onResult)
                    },
                    onBack = { viewModel.navigateBack() }
                )
            }

            is StudyVaultScreen.Trash -> {
                val trashGroups by viewModel.trashGroups.collectAsStateWithLifecycle()

                TrashScreen(
                    trashGroups = trashGroups,
                    onBack = { viewModel.navigateBack() },
                    onRestoreSubject = { viewModel.restoreSubject(it) },
                    onRestoreTopic = { viewModel.restoreTopic(it) },
                    onRestoreQuestion = { viewModel.restoreQuestion(it) },
                    onRestorePaper = { viewModel.restorePaper(it) },
                    onRestorePaperFolder = { viewModel.restorePaperFolder(it) },
                    onRestoreNote = { viewModel.restoreNote(it) },
                    onRestoreDocument = { viewModel.restoreNoteDocument(it) },
                    onRestoreFolder = { viewModel.restoreNoteFolder(it) },
                    onRestoreAiJob = { viewModel.restoreAiJob(it) },
                    onRestoreReferenceSheet = { viewModel.restoreReferenceSheet(it) },
                    onDeleteSubjectForever = { viewModel.deleteSubjectForever(it) },
                    onDeleteTopicForever = { viewModel.deleteTopicForever(it) },
                    onDeleteQuestionForever = { viewModel.deleteQuestionForever(it) },
                    onDeletePaperForever = { viewModel.deletePaperForever(it) },
                    onDeletePaperFolderForever = { viewModel.deletePaperFolderForever(it) },
                    onDeleteNoteForever = { viewModel.deleteNoteForever(it) },
                    onDeleteDocumentForever = { viewModel.deleteNoteDocumentForever(it) },
                    onDeleteFolderForever = { viewModel.deleteNoteFolderForever(it) },
                    onDeleteAiJobForever = { viewModel.deleteAiJobForever(it) },
                    onDeleteReferenceSheetForever = { viewModel.deleteReferenceSheetForever(it) },
                    onEmptyTrash = { viewModel.emptyTrash() }
                )
            }

            is StudyVaultScreen.ArchivedSubjects -> {
                ArchivedSubjectsScreen(
                    archivedSubjects = archivedSubjects,
                    onUnarchiveSubject = { subject -> viewModel.unarchiveSubject(subject.id) },
                    onBack = { viewModel.navigateBack() }
                )
            }

            is StudyVaultScreen.SubjectHome -> {
                val pendingAiInboxCount by viewModel.getAiPendingResultCountForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = 0)
                val subjectAiJobs by viewModel.getAiJobsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val subjectAiPapers by viewModel.getAiPapersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val addedAiBannerSubjectId by viewModel.addedAiJobBannerSubjectId.collectAsStateWithLifecycle()

                val showAiJobsRow = remember(subjectAiJobs, subjectAiPapers, pendingAiInboxCount) {
                    if (pendingAiInboxCount > 0) {
                        true
                    } else {
                        val hasFailedPaper = subjectAiPapers.any { it.status == AiImportPaperEntity.STATUS_FAILED }
                        val hasNonTerminalJob = subjectAiJobs.any { job ->
                            job.status == AiImportJobEntity.STATUS_QUEUED ||
                                job.status == AiImportJobEntity.STATUS_RUNNING ||
                                job.status == AiImportJobEntity.STATUS_PAUSED_USER ||
                                job.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
                                job.status == AiImportJobEntity.STATUS_PAUSED_NETWORK ||
                                job.status == AiImportJobEntity.STATUS_PAUSED_KEY ||
                                job.status == AiImportJobEntity.STATUS_PAUSED_QUOTA
                        }
                        hasNonTerminalJob || hasFailedPaper
                    }
                }

                val aiJobsSummary = remember(subjectAiJobs, subjectAiPapers, pendingAiInboxCount) {
                    val runningCount = subjectAiJobs.count { it.status == AiImportJobEntity.STATUS_RUNNING }
                    val queuedCount = subjectAiJobs.count { it.status == AiImportJobEntity.STATUS_QUEUED }
                    val pausedCount = subjectAiJobs.count {
                        it.status == AiImportJobEntity.STATUS_PAUSED_USER ||
                            it.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
                            it.status == AiImportJobEntity.STATUS_PAUSED_NETWORK ||
                            it.status == AiImportJobEntity.STATUS_PAUSED_KEY ||
                            it.status == AiImportJobEntity.STATUS_PAUSED_QUOTA
                    }
                    val failedCount = subjectAiPapers.count { it.status == AiImportPaperEntity.STATUS_FAILED }
                    val parts = buildList {
                        when {
                            runningCount > 0 -> add("$runningCount running")
                            queuedCount > 0 -> add("$queuedCount queued")
                            pausedCount > 0 -> add("$pausedCount paused")
                            failedCount > 0 -> add("Needs attention")
                        }
                        if (pendingAiInboxCount > 0) {
                            add("$pendingAiInboxCount ${if (pendingAiInboxCount == 1) "result" else "results"} to review")
                        }
                    }
                    parts.joinToString(" · ").ifBlank { null }
                }

                val showAddedBanner = addedAiBannerSubjectId == screen.subjectId
                LaunchedEffect(showAddedBanner) {
                    if (showAddedBanner) {
                        delay(10_000L)
                        viewModel.dismissAddedAiJobBanner()
                    }
                }

                val subjectTopics by remember(screen.subjectId) {
                    viewModel.getTopicsForSubject(screen.subjectId)
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val subjectTopicStats by remember(screen.subjectId) {
                    viewModel.getTopicPracticeStatsForSubject(screen.subjectId)
                }.collectAsStateWithLifecycle(initialValue = emptyMap())

                SubjectHomeScreen(
                    subject = activeSubject,
                    studyMeta = subjectStudyMeta,
                    topics = subjectTopics,
                    topicStats = subjectTopicStats,
                    listState = subjectListStates.getOrPut(screen.subjectId) {
                        androidx.compose.foundation.lazy.LazyListState()
                    },
                    onTopicClick = { topic ->
                        viewModel.navigateTo(
                            StudyVaultScreen.TopicQuestions(screen.subjectId, topic.id, topic.name)
                        )
                    },
                    onPractiseAll = {
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = activeSubject?.name ?: "All questions",
                                subjectId = screen.subjectId,
                                topicId = null,
                                questionIds = emptyList()
                            )
                        )
                    },
                    onBack = { viewModel.navigateBack() },
                    onNavigateToPractice = {
                        viewModel.navigateTo(StudyVaultScreen.PracticeProblems(screen.subjectId))
                    },
                    onNavigateToPapers = {
                        viewModel.navigateTo(StudyVaultScreen.Papers(screen.subjectId))
                    },
                    onNavigateToNotes = {
                        viewModel.navigateTo(StudyVaultScreen.Notes(screen.subjectId))
                    },
                    onNavigateToFavourites = {
                        viewModel.navigateTo(StudyVaultScreen.Favourites(screen.subjectId))
                    },
                    onNavigateToImportPaper = {
                        viewModel.navigateTo(StudyVaultScreen.ImportEngine(subjectId = screen.subjectId))
                    },
                    hasAiApiKey = aiSettings.hasApiKey,
                    pendingAiInboxCount = pendingAiInboxCount,
                    aiJobsSummary = aiJobsSummary,
                    showAiJobsRow = showAiJobsRow,
                    showAddedToAiJobsBanner = showAddedBanner,
                    onDismissAddedToAiJobsBanner = { viewModel.dismissAddedAiJobBanner() },
                    onNavigateToAiImport = {
                        viewModel.navigateTo(StudyVaultScreen.AiImportSetup(subjectId = screen.subjectId))
                    },
                    onNavigateToAiJobs = {
                        viewModel.navigateTo(StudyVaultScreen.AiJobs(subjectId = screen.subjectId))
                    },
                    onNavigateToAiInbox = {
                        viewModel.navigateTo(StudyVaultScreen.AiJobs(subjectId = screen.subjectId))
                    },
                    onNavigateToAiSettings = {
                        viewModel.openSettingsAtAiImport()
                    },
                    onAddTopicClick = {
                        viewModel.navigateTo(StudyVaultScreen.PracticeProblems(screen.subjectId))
                    },
                    onNavigateToSearch = {
                        viewModel.navigateTo(StudyVaultScreen.SubjectSearch(screen.subjectId))
                    },
                    onNavigateToRevisit = {
                        viewModel.navigateTo(
                            StudyVaultScreen.SubjectSearch(
                                subjectId = screen.subjectId,
                                initialRevisitOnly = true
                            )
                        )
                    },
                    onNavigateToExportPdf = {
                        viewModel.navigateTo(StudyVaultScreen.ExportPdf(screen.subjectId))
                    },
                    onNavigateToReferenceSheets = {
                        viewModel.navigateTo(StudyVaultScreen.ReferenceSheets(screen.subjectId))
                    }
                )
            }

            is StudyVaultScreen.ReferenceSheets -> {
                val sheets by viewModel.getReferenceSheetsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val refSubject = activeSubject?.takeIf { it.id == screen.subjectId }
                    ?: subjects.firstOrNull { it.id == screen.subjectId }

                ReferenceSheetsScreen(
                    subject = refSubject,
                    sheets = sheets,
                    topics = topics,
                    onBack = { viewModel.navigateBack() },
                    onImportImages = { uris ->
                        viewModel.importReferenceSheetImages(uris)
                    },
                    onCreateSheet = { name, allTopics, topicIds, imagePaths ->
                        viewModel.createReferenceSheet(
                            subjectId = screen.subjectId,
                            name = name,
                            allTopics = allTopics,
                            topicIds = topicIds,
                            imageRelativePaths = imagePaths
                        )
                    },
                    onUpdateSheet = { sheetId, name, allTopics, topicIds, imagePaths ->
                        viewModel.updateReferenceSheet(
                            sheetId = sheetId,
                            name = name,
                            allTopics = allTopics,
                            topicIds = topicIds,
                            imageRelativePaths = imagePaths
                        )
                    },
                    onRenameSheet = { sheetId, newName ->
                        viewModel.renameReferenceSheet(sheetId, newName)
                    },
                    onDeleteSheet = { sheetId ->
                        viewModel.deleteReferenceSheet(sheetId)
                    },
                    onLowStorage = { checkResult ->
                        viewModel.reportLowStorageWarning(checkResult)
                    }
                )
            }

            is StudyVaultScreen.SubjectSearch -> {
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val subjectQuestions by viewModel.getQuestionsForSubjectAll(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                SubjectSearchScreen(
                    subject = activeSubject,
                    topics = topics,
                    questions = subjectQuestions,
                    initialRevisitOnly = screen.initialRevisitOnly,
                    onBack = { viewModel.navigateBack() },
                    onQuestionClick = { question, topicName, topicQuestionIds ->
                        val initialIdx = topicQuestionIds.indexOf(question.id).coerceAtLeast(0)
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = topicName,
                                subjectId = screen.subjectId,
                                topicId = question.topicId,
                                tappedQuestionId = question.id,
                                questionIds = topicQuestionIds,
                                initialIndex = initialIdx
                            )
                        )
                    }
                )
            }

            is StudyVaultScreen.Papers -> {
                val folders by viewModel.getPaperFoldersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val papers by viewModel.getPapersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                PapersScreen(
                    subject = activeSubject,
                    folders = folders,
                    papers = papers,
                    selectedFolderId = selectedPaperFolders[screen.subjectId],
                    onSelectFolder = { folderId ->
                        viewModel.setSelectedPaperFolder(screen.subjectId, folderId)
                    },
                    onCreateFolder = { name ->
                        viewModel.createPaperFolder(screen.subjectId, name)
                    },
                    onRenameFolder = { folderId, newName ->
                        viewModel.renamePaperFolder(folderId, newName)
                    },
                    onDeleteFolder = { folder ->
                        viewModel.deletePaperFolder(folder.id)
                    },
                    onBack = { viewModel.navigateBack() },
                    onPaperClick = { paper ->
                        viewModel.navigateTo(
                            StudyVaultScreen.PaperViewer(
                                subjectId = screen.subjectId,
                                paperId = paper.id
                            )
                        )
                    },
                    onAddPaper = { activeFolderId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.AddPaper(
                                subjectId = screen.subjectId,
                                initialFolderId = activeFolderId
                            )
                        )
                    },
                    onRenamePaper = { paper, newName ->
                        viewModel.renamePaper(paper.id, newName)
                    },
                    onMovePaperToFolder = { paper, targetFolderId ->
                        viewModel.movePaperToFolder(paper.id, targetFolderId)
                    },
                    onReplaceMemo = { paperId, memoUri, onResult ->
                        viewModel.replacePaperMemo(paperId, memoUri, onResult)
                    },
                    onDeletePaper = { paper ->
                        viewModel.deletePaper(paper.id)
                    },
                    onFindQuestions = { paper ->
                        viewModel.navigateTo(
                            StudyVaultScreen.AiImportSetup(
                                subjectId = screen.subjectId,
                                libraryPaperId = paper.id
                            )
                        )
                    }
                )
            }

            is StudyVaultScreen.AddPaper -> {
                val folders by viewModel.getPaperFoldersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                AddPaperScreen(
                    subject = activeSubject,
                    folders = folders,
                    initialFolderId = screen.initialFolderId ?: selectedPaperFolders[screen.subjectId],
                    onBack = { viewModel.navigateBack() },
                    onCreateFolder = { name, onCreated ->
                        viewModel.createPaperFolder(
                            subjectId = screen.subjectId,
                            name = name,
                            selectAfterCreate = true,
                            onCreated = onCreated
                        )
                    },
                    onImportPaper = { folderId, paperSource, memoSource, name, compress, onProgress, onResult ->
                        viewModel.importFullPaperFromSources(
                            subjectId = screen.subjectId,
                            folderId = folderId,
                            paperSource = paperSource,
                            memoSource = memoSource,
                            name = name,
                            compressPdf = compress,
                            onProgress = onProgress,
                            onResult = onResult
                        )
                    },
                    onSavedSuccess = { _ ->
                        viewModel.navigateBack()
                    },
                    onLowStorage = { checkResult ->
                        viewModel.reportLowStorageWarning(checkResult)
                    }
                )
            }

            is StudyVaultScreen.PaperViewer -> {
                val paper by viewModel.getPaperById(screen.paperId)
                    .collectAsStateWithLifecycle(initialValue = null)
                val timerPrefs by viewModel.timerPreferences.collectAsStateWithLifecycle()

                PaperViewerScreen(
                    paper = paper,
                    timerPreferences = timerPrefs,
                    onBack = { viewModel.navigateBack() },
                    onRecordAttempt = { pId, sec ->
                        viewModel.recordPaperAttempt(pId, sec)
                    },
                    onUpdateLastPage = { pId, page ->
                        viewModel.updatePaperLastPage(pId, page)
                    },
                    onDeletePaper = { pId ->
                        viewModel.deletePaper(pId)
                    }
                )
            }

            is StudyVaultScreen.ExportPdf -> {
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val subjectQuestions by viewModel.getQuestionsForSubjectAll(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val papers by viewModel.getPapersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val questionsByTopic = remember(subjectQuestions) {
                    subjectQuestions.groupBy { it.topicId }
                }

                ExportPdfScreen(
                    subject = activeSubject,
                    topics = topics,
                    questionsByTopic = questionsByTopic,
                    papers = papers,
                    initialTopicId = screen.initialTopicId,
                    onBack = { viewModel.navigateBack() },
                    onExportTopicsPdf = { subjectName, topicIds, allTopics, opts, destUri, cb ->
                        viewModel.exportTopicsToPdfUri(subjectName, topicIds, allTopics, opts, destUri, cb)
                    },
                    onExportFullPapersPdf = { papersInOrder, opts, destUri, cb ->
                        viewModel.exportFullPapersToPdfUri(papersInOrder, opts, destUri, cb)
                    }
                )
            }

            is StudyVaultScreen.PracticeProblems -> {
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val topicPracticeStats by viewModel.getTopicPracticeStatsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyMap())

                PracticeProblemsScreen(
                    subject = activeSubject,
                    topics = topics,
                    topicPracticeStats = topicPracticeStats,
                    onGetTopicDeleteImpact = { topicId ->
                        viewModel.getTopicDeleteImpact(topicId)
                    },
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
                    onAddTopic = { name, color ->
                        viewModel.addTopic(screen.subjectId, name, color)
                    },
                    onUpdateTopic = { id, name, color ->
                        viewModel.updateTopic(id, screen.subjectId, name, color)
                    },
                    onDeleteTopic = { topic ->
                        viewModel.deleteTopic(topic.id)
                    },
                    onReorderTopics = { orderedIds ->
                        viewModel.reorderTopics(orderedIds)
                    },
                    onImportPaper = {
                        viewModel.navigateTo(StudyVaultScreen.ImportEngine(subjectId = screen.subjectId))
                    }
                )
            }

            is StudyVaultScreen.TopicQuestions -> {
                val questions by viewModel.getQuestionsForTopic(screen.topicId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val referenceSheets by viewModel.getReferenceSheetsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val timerPrefs by viewModel.timerPreferences.collectAsStateWithLifecycle()

                QuestionListScreen(
                    topicName = screen.topicName,
                    currentTopicId = screen.topicId,
                    allTopics = topics,
                    questions = questions,
                    suggestedMarks = timerPrefs.lastSuggestedMarks,
                    onBack = { viewModel.navigateBack() },
                    onQuestionClick = { questionId, index ->
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = screen.topicName,
                                subjectId = screen.subjectId,
                                topicId = screen.topicId,
                                tappedQuestionId = questionId,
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
                    onAttachTextAnswer = { qId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.TextQuestionEditor(
                                subjectId = screen.subjectId,
                                topicId = screen.topicId,
                                addAnswerOnlyQuestionId = qId
                            )
                        )
                    },
                    onEditTextQuestion = { qId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.TextQuestionEditor(
                                subjectId = screen.subjectId,
                                topicId = screen.topicId,
                                editQuestionId = qId
                            )
                        )
                    },
                    onToggleFavourite = { question ->
                        viewModel.toggleQuestionFavourite(question.id, question.isFavourite)
                    },
                    onToggleRevisit = { question ->
                        viewModel.toggleQuestionRevisit(question.id, question.isRevisit)
                    },
                    onToggleDone = { question ->
                        viewModel.toggleQuestionDone(question)
                    },
                    completionSummaries = completionSummaries,
                    onMarkQuestionDone = { qId ->
                        viewModel.markQuestionDoneManually(qId)
                    },
                    onUndoMarkQuestionDone = { qId, compId ->
                        viewModel.undoManualDoneCompletion(qId, compId)
                    },
                    referenceSheets = referenceSheets,
                    onUpdateReferenceSheetIndex = { sheetId, newIdx ->
                        viewModel.updateReferenceSheetLastViewedIndex(sheetId, newIdx)
                    },
                    onUpdateLabel = { id, label ->
                        viewModel.updateQuestionLabel(id, label)
                    },
                    onUpdateMarks = { id, marks ->
                        viewModel.updateQuestionMarks(id, marks)
                    },
                    onUpdateLabelAndMarks = { id, label, marks ->
                        viewModel.updateQuestionLabelAndMarks(id, label, marks)
                    },
                    onUpdateQuestionDetails = { id, label, marks, paperYear, paperType ->
                        viewModel.updateQuestionDetails(id, label, marks, paperYear, paperType)
                    },
                    onTrimQuestion = { qId, top, bottom, onRes ->
                        viewModel.trimSavedQuestion(qId, top, bottom, onRes)
                    },
                    onUndoTrim = { undoState, onRes ->
                        viewModel.undoQuestionTrim(undoState, onRes)
                    },
                    onMoveTopic = { id, targetTopicId ->
                        viewModel.moveQuestionToTopic(id, targetTopicId)
                    },
                    onDeleteQuestion = { question ->
                        viewModel.deleteQuestion(question)
                    },
                    onMoveQuestionsToTopic = { ids, targetTopicId ->
                        viewModel.moveQuestionsToTopic(ids, targetTopicId)
                    },
                    onSetQuestionsFavourite = { ids, fav ->
                        viewModel.setQuestionsFavourite(ids, fav)
                    },
                    onSetQuestionsRevisit = { ids, revisit ->
                        viewModel.setQuestionsRevisit(ids, revisit)
                    },
                    onBulkDeleteQuestions = { list ->
                        viewModel.deleteQuestions(list.map { it.id })
                    },
                    onExportQuestionsPdf = { list, destUri, cb ->
                        viewModel.exportQuestionsToPdfUri(list, destUri, cb)
                    },
                    onLowStorage = { checkResult ->
                        viewModel.reportLowStorageWarning(checkResult)
                    },
                    onRandomQuestionClick = { filtered, picked ->
                        val initialIdx = filtered.indexOfFirst { it.id == picked.id }.coerceAtLeast(0)
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = screen.topicName,
                                subjectId = screen.subjectId,
                                topicId = screen.topicId,
                                tappedQuestionId = picked.id,
                                questionIds = filtered.map { it.id },
                                initialIndex = initialIdx
                            )
                        )
                    }
                )
            }

            is StudyVaultScreen.QuestionViewer -> {
                val dbQuestions by remember(screen.topicId, screen.questionIds, screen.subjectId) {
                    when {
                        screen.questionIds.isNotEmpty() -> viewModel.getQuestionsByIds(screen.questionIds)
                        screen.topicId != null -> viewModel.getQuestionsForTopic(screen.topicId)
                        else -> viewModel.getQuestionsForSubjectAll(screen.subjectId)
                    }
                }.collectAsStateWithLifecycle(initialValue = null)

                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val referenceSheets by viewModel.getReferenceSheetsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val timerPrefs by viewModel.timerPreferences.collectAsStateWithLifecycle()

                val displayQuestions = remember(screen.questionIds, dbQuestions) {
                    val loaded = dbQuestions ?: return@remember emptyList()
                    if (screen.questionIds.isNotEmpty()) {
                        val idMap = loaded.associateBy { it.id }
                        val ordered = screen.questionIds.mapNotNull { idMap[it] }
                        if (ordered.isNotEmpty()) ordered else loaded
                    } else {
                        loaded
                    }
                }

                QuestionViewerScreen(
                    title = screen.title,
                    questions = displayQuestions,
                    topics = topics,
                    initialIndex = screen.initialIndex,
                    tappedQuestionId = screen.tappedQuestionId,
                    isLoading = dbQuestions == null,
                    timerPreferences = timerPrefs,
                    onQuestionOpened = { q -> viewModel.markQuestionOpened(q) },
                    onPersistMarksSuggestion = { m -> viewModel.saveLastSuggestedMarks(m) },
                    onRecordAttempt = { questionId, elapsedSec, targetSec, marks ->
                        viewModel.recordQuestionAttempt(questionId, elapsedSec, targetSec, marks)
                    },
                    onUpdateMarks = { id, marks -> viewModel.updateQuestionMarks(id, marks) },
                    onUpdateLabel = { id, label -> viewModel.updateQuestionLabel(id, label) },
                    onUpdateLabelAndMarks = { id, label, marks ->
                        viewModel.updateQuestionLabelAndMarks(id, label, marks)
                    },
                    onUpdateQuestionDetails = { id, label, marks, paperYear, paperType ->
                        viewModel.updateQuestionDetails(id, label, marks, paperYear, paperType)
                    },
                    onTrimQuestion = { qId, top, bottom, onRes ->
                        viewModel.trimSavedQuestion(qId, top, bottom, onRes)
                    },
                    onUndoTrim = { undoState, onRes ->
                        viewModel.undoQuestionTrim(undoState, onRes)
                    },
                    onMoveTopic = { id, targetTopicId -> viewModel.moveQuestionToTopic(id, targetTopicId) },
                    onDeleteQuestion = { q ->
                        viewModel.deleteQuestion(q)
                        if (displayQuestions.size <= 1) {
                            viewModel.navigateBack()
                        }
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
                    onBack = { viewModel.navigateBack() },
                    onToggleFavourite = { question ->
                        viewModel.toggleQuestionFavourite(question.id, question.isFavourite)
                    },
                    onToggleRevisit = { question ->
                        viewModel.toggleQuestionRevisit(question.id, question.isRevisit)
                    },
                    completionSummaries = completionSummaries,
                    onMarkQuestionDone = { qId ->
                        viewModel.markQuestionDoneManually(qId)
                    },
                    onUndoMarkQuestionDone = { qId, compId ->
                        viewModel.undoManualDoneCompletion(qId, compId)
                    },
                    referenceSheets = referenceSheets,
                    onUpdateReferenceSheetIndex = { sheetId, newIdx ->
                        viewModel.updateReferenceSheetLastViewedIndex(sheetId, newIdx)
                    },
                    onAttachAnswer = { questionId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.ImportEngine(
                                subjectId = screen.subjectId,
                                replaceQuestionId = questionId,
                                isReplacingAnswer = true
                            )
                        )
                    },
                    onAttachTextAnswer = { qId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.TextQuestionEditor(
                                subjectId = screen.subjectId,
                                topicId = screen.topicId,
                                addAnswerOnlyQuestionId = qId
                            )
                        )
                    },
                    onEditTextQuestion = { qId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.TextQuestionEditor(
                                subjectId = screen.subjectId,
                                topicId = screen.topicId,
                                editQuestionId = qId
                            )
                        )
                    },
                    onLowStorage = { checkResult ->
                        viewModel.reportLowStorageWarning(checkResult)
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
                        val tapped = favourites.getOrNull(index)
                        viewModel.navigateTo(
                            StudyVaultScreen.QuestionViewer(
                                title = "Favourites: ${activeSubject?.name ?: ""}",
                                subjectId = screen.subjectId,
                                tappedQuestionId = tapped?.id,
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

            is StudyVaultScreen.Notes -> {
                val notes by viewModel.getNotesForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val documents by viewModel.getDocumentsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val folders by viewModel.getFoldersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val pdfImportState by viewModel.pdfImportUiState.collectAsStateWithLifecycle()

                NotesScreen(
                    subject = activeSubject,
                    documents = documents,
                    folders = folders,
                    allSubjects = subjects,
                    notes = notes,
                    pdfImportState = pdfImportState,
                    onBack = { viewModel.navigateBack() },
                    onImportPdfs = { folderId, uris ->
                        viewModel.importPdfDocuments(screen.subjectId, folderId, uris)
                    },
                    onResolveDuplicatePdf = { addAnyway ->
                        viewModel.resolveDuplicatePdf(addAnyway)
                    },
                    onClearImportErrors = {
                        viewModel.clearPdfImportErrors()
                    },
                    onOpenDocument = { doc ->
                        viewModel.markPdfDocumentOpened(doc.id, doc.lastPage)
                        viewModel.navigateTo(
                            StudyVaultScreen.PdfNoteViewer(
                                subjectId = screen.subjectId,
                                documentId = doc.id,
                                filePath = doc.filePath,
                                displayName = doc.displayName,
                                initialPage = doc.lastPage
                            )
                        )
                    },
                    onRenameDocument = { documentId, newName ->
                        viewModel.renameNoteDocument(documentId, newName)
                    },
                    onMoveDocumentToFolder = { documentId, folderId ->
                        viewModel.moveNoteDocumentToFolder(documentId, folderId)
                    },
                    onMoveDocumentToSubject = { documentId, targetSubjectId ->
                        viewModel.moveNoteDocumentToSubject(documentId, targetSubjectId)
                    },
                    onDeleteDocument = { documentId ->
                        viewModel.deleteNoteDocument(documentId)
                    },
                    onCreateFolder = { name ->
                        viewModel.createNoteFolder(screen.subjectId, name)
                    },
                    onRenameFolder = { folderId, newName ->
                        viewModel.renameNoteFolder(folderId, newName)
                    },
                    onDeleteFolder = { folderId ->
                        viewModel.deleteNoteFolder(folderId)
                    },
                    onCreateNote = {
                        viewModel.navigateTo(
                            StudyVaultScreen.NoteEditor(
                                subjectId = screen.subjectId,
                                noteId = null,
                                startInEditMode = true
                            )
                        )
                    },
                    onOpenNote = { note ->
                        viewModel.navigateTo(
                            StudyVaultScreen.NoteEditor(
                                subjectId = screen.subjectId,
                                noteId = note.id,
                                startInEditMode = false
                            )
                        )
                    },
                    onEditNote = { note ->
                        viewModel.navigateTo(
                            StudyVaultScreen.NoteEditor(
                                subjectId = screen.subjectId,
                                noteId = note.id,
                                startInEditMode = true
                            )
                        )
                    },
                    onDeleteNote = { note ->
                        viewModel.deleteNote(note.id)
                    },
                    onOpenPdfAttachment = { noteId, attachment ->
                        viewModel.navigateTo(
                            StudyVaultScreen.PdfNoteViewer(
                                subjectId = screen.subjectId,
                                noteId = noteId,
                                attachmentId = attachment.id,
                                filePath = attachment.filePath,
                                displayName = attachment.displayName
                            )
                        )
                    },
                    onLowStorage = { checkResult ->
                        viewModel.reportLowStorageWarning(checkResult)
                    }
                )
            }

            is StudyVaultScreen.NoteEditor -> {
                val existingNoteState = screen.noteId?.let { id ->
                    viewModel.getNoteById(id).collectAsStateWithLifecycle(initialValue = null).value
                }
                val editorSubject = activeSubject?.takeIf { it.id == screen.subjectId }
                    ?: subjects.firstOrNull { it.id == screen.subjectId }

                NoteEditorScreen(
                    subjectId = screen.subjectId,
                    subjectName = editorSubject?.name ?: "Notes",
                    initialNoteId = screen.noteId,
                    existingNote = existingNoteState,
                    initialStartInEditMode = screen.startInEditMode,
                    onSaveNote = { noteId, title, blocks, attachments ->
                        viewModel.saveNoteWithBlocks(
                            subjectId = screen.subjectId,
                            noteId = noteId,
                            title = title,
                            blocks = blocks,
                            attachments = attachments
                        )
                    },
                    onDeleteNote = { noteId ->
                        viewModel.deleteNote(noteId)
                    },
                    onOpenPdfAttachment = { noteId, attachment ->
                        viewModel.navigateTo(
                            StudyVaultScreen.PdfNoteViewer(
                                subjectId = screen.subjectId,
                                noteId = noteId,
                                attachmentId = attachment.id,
                                filePath = attachment.filePath,
                                displayName = attachment.displayName
                            )
                        )
                    },
                    onBack = { viewModel.navigateBack() },
                    onMovePictureToTrash = { pictureBlock ->
                        viewModel.movePictureBlockToTrash(screen.subjectId, pictureBlock)
                    },
                    onUndoTrashedPicture = { trashedNoteId ->
                        viewModel.undoTrashedPicture(trashedNoteId)
                    }
                )
            }

            is StudyVaultScreen.PdfNoteViewer -> {
                PdfNoteViewerScreen(
                    documentId = screen.documentId,
                    noteId = screen.noteId,
                    attachmentId = screen.attachmentId,
                    filePath = screen.filePath,
                    initialDisplayName = screen.displayName,
                    initialPage = screen.initialPage,
                    onPageChanged = { pageIdx ->
                        if (screen.documentId > 0L) {
                            viewModel.updatePdfDocumentLastPage(screen.documentId, pageIdx)
                        }
                    },
                    onBack = { viewModel.navigateBack() },
                    onRenameAttachment = { noteId, attachmentId, newName ->
                        if (screen.documentId > 0L) {
                            viewModel.renameNoteDocument(screen.documentId, newName)
                        } else {
                            viewModel.renamePdfAttachment(noteId, attachmentId, newName)
                        }
                    },
                    onDeleteAttachment = { noteId, attachmentId ->
                        if (screen.documentId > 0L) {
                            viewModel.deleteNoteDocument(screen.documentId)
                        } else {
                            viewModel.deletePdfAttachment(noteId, attachmentId)
                        }
                    }
                )
            }

            is StudyVaultScreen.ImportEngine -> {
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val subjectQuestions by viewModel.getQuestionsForSubjectAll(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val importSubject = activeSubject?.takeIf { it.id == screen.subjectId }
                    ?: subjects.firstOrNull { it.id == screen.subjectId }

                val aiReviewId = screen.aiReviewResultId
                val aiFailedPaperId = screen.aiFailedPaperId
                var aiReviewData by remember(aiReviewId) { mutableStateOf<AiReviewInitData?>(null) }
                var aiFailedPaper by remember(aiFailedPaperId) { mutableStateOf<com.example.data.local.entity.AiImportPaperEntity?>(null) }
                var aiReviewLoaded by remember(aiReviewId, aiFailedPaperId) {
                    mutableStateOf(aiReviewId == null && aiFailedPaperId == null)
                }

                LaunchedEffect(aiReviewId, aiFailedPaperId) {
                    when {
                        aiReviewId != null -> {
                            aiReviewLoaded = false
                            val pair = viewModel.getAiResultAndPaperForReview(aiReviewId)
                            aiReviewData = pair?.let { AiReviewInitData(it.first, it.second) }
                            aiFailedPaper = null
                            aiReviewLoaded = true
                        }
                        aiFailedPaperId != null -> {
                            aiReviewLoaded = false
                            aiReviewData = null
                            aiFailedPaper = viewModel.getAiPaperByIdSync(aiFailedPaperId)
                            aiReviewLoaded = true
                        }
                        else -> {
                            aiReviewData = null
                            aiFailedPaper = null
                            aiReviewLoaded = true
                        }
                    }
                }

                if (!aiReviewLoaded) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = DeepTeal)
                    }
                } else if ((aiReviewId != null && aiReviewData == null) || (aiFailedPaperId != null && aiFailedPaper == null)) {
                    LaunchedEffect(aiReviewId, aiFailedPaperId) {
                        viewModel.navigateBack()
                    }
                } else {
                    DocumentViewerScreen(
                        subjectId = screen.subjectId,
                        subject = importSubject,
                        topics = topics,
                        existingQuestionsInSubject = subjectQuestions,
                        targetTopicId = screen.targetTopicId,
                        initialDocUri = screen.initialDocUri?.let { Uri.parse(it) },
                        initialDocUris = screen.initialDocUris?.map { Uri.parse(it) },
                        replaceQuestionId = screen.replaceQuestionId,
                        isReplacingAnswer = screen.isReplacingAnswer,
                        initialSession = if (screen.resumeSessionId != null) activeImportSession else null,
                        targetQuestionLabel = if (screen.replaceQuestionId != null) {
                            subjectQuestions.firstOrNull { it.id == screen.replaceQuestionId }?.label
                        } else null,
                        allSubjects = subjects,
                        getTopicsForSubject = { sId -> viewModel.getTopicsForSubject(sId) },
                        aiReviewData = aiReviewData,
                        aiFailedPaper = aiFailedPaper,
                        onAiReviewAccepted = { resId, savedQId ->
                            viewModel.markAiResultAcceptedFromReview(resId, savedQId)
                        },
                        onAiAddReferencePage = { resId, pageNum ->
                            viewModel.addAiReferencePageAndGetSync(resId, pageNum)
                        },
                        onBack = { viewModel.navigateBack() },
                        onSaveQuestion = { savedSubjectId, topicId, qCropPath, aCropPath, label, marks, paperYear, paperType ->
                            viewModel.saveCroppedQuestionSafe(
                                topicId = topicId,
                                questionImagePath = qCropPath,
                                answerImagePath = aCropPath,
                                label = label,
                                subjectId = savedSubjectId,
                                marks = marks,
                                paperYear = paperYear,
                                paperType = paperType
                            )
                        },
                        onReplaceCrop = { qId, cropPath, isAnswer ->
                            viewModel.replaceCropSafe(qId, cropPath, isAnswer)
                        },
                        onAddNewTopic = { targetSubjectId, name, onAdded ->
                            viewModel.addTopic(targetSubjectId, name, onAdded = onAdded)
                        },
                        onCheckDuplicate = { sId, hash ->
                            viewModel.isCropDuplicate(sId, hash)
                        },
                        onCheckTopicDuplicate = { topicId, hash ->
                            viewModel.findDuplicateQuestionInTopic(topicId, hash)
                        },
                        onViewExistingQuestion = { sId, tId, qId ->
                            viewModel.navigateTo(
                                StudyVaultScreen.QuestionViewer(
                                    title = topics.firstOrNull { it.id == tId }?.name ?: "Topic",
                                    subjectId = sId,
                                    topicId = tId,
                                    tappedQuestionId = qId,
                                    questionIds = emptyList(),
                                    initialIndex = 0
                                )
                            )
                        },
                        onSessionSaved = { viewModel.refreshActiveImportSession() },
                        onSessionFinishedOrDiscarded = { viewModel.refreshActiveImportSession() },
                        onSaveDestination = { sId, tId ->
                            viewModel.saveLastUsedDestination(sId, tId)
                        },
                        onLowStorage = { checkResult ->
                            viewModel.reportLowStorageWarning(checkResult)
                        },
                        onOpenTypeOrPaste = { chosenTopicId ->
                            viewModel.replaceCurrentWith(
                                StudyVaultScreen.TextQuestionEditor(
                                    subjectId = screen.subjectId,
                                    topicId = chosenTopicId
                                )
                            )
                        }
                    )
                }
            }

            is StudyVaultScreen.TextQuestionEditor -> {
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val editorSubject = activeSubject?.takeIf { it.id == screen.subjectId }
                    ?: subjects.firstOrNull { it.id == screen.subjectId }

                val needsTargetLoad = screen.editQuestionId != null || screen.addAnswerOnlyQuestionId != null
                var loadedTargetQuestion by remember(screen.editQuestionId, screen.addAnswerOnlyQuestionId) {
                    mutableStateOf<com.example.data.local.entity.QuestionEntity?>(null)
                }
                var targetLoaded by remember(screen.editQuestionId, screen.addAnswerOnlyQuestionId) {
                    mutableStateOf(!needsTargetLoad)
                }

                LaunchedEffect(screen.editQuestionId, screen.addAnswerOnlyQuestionId) {
                    val targetId = screen.addAnswerOnlyQuestionId ?: screen.editQuestionId
                    if (targetId != null) {
                        loadedTargetQuestion = viewModel.getQuestionByIdSync(targetId)
                        targetLoaded = true
                    }
                }

                if (!targetLoaded) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = DeepTeal)
                    }
                } else {
                    TextQuestionEditorScreen(
                        subjectId = screen.subjectId,
                        subject = editorSubject,
                        topics = topics,
                        initialTopicId = screen.topicId,
                        editQuestion = if (screen.addAnswerOnlyQuestionId == null && screen.editQuestionId != null) {
                            loadedTargetQuestion
                        } else null,
                        addAnswerOnlyQuestion = if (screen.addAnswerOnlyQuestionId != null) {
                            loadedTargetQuestion
                        } else null,
                        onBack = { viewModel.navigateBack() },
                        onAddNewTopic = { targetSubjectId, name, onAdded ->
                            viewModel.addTopic(targetSubjectId, name, onAdded = onAdded)
                        },
                        onSaveNewTextQuestion = { savedSubjectId, topicId, qPath, aPath, srcText, ansSrcText ->
                            viewModel.saveCroppedQuestionSafe(
                                topicId = topicId,
                                questionImagePath = qPath,
                                answerImagePath = aPath,
                                label = null,
                                subjectId = savedSubjectId,
                                sourceText = srcText,
                                answerSourceText = ansSrcText
                            )
                        },
                        onUpdateTextQuestion = { qId, newQPath, newAPath, newSrcText, newAnsSrcText ->
                            viewModel.updateTextQuestionSafe(
                                questionId = qId,
                                newQuestionImagePath = newQPath,
                                newAnswerImagePath = newAPath,
                                newSourceText = newSrcText,
                                newAnswerSourceText = newAnsSrcText
                            )
                        },
                        onAttachTextAnswer = { qId, newAPath, newAnsSrcText ->
                            viewModel.attachTextAnswerSafe(
                                questionId = qId,
                                newAnswerImagePath = newAPath,
                                newAnswerSourceText = newAnsSrcText
                            )
                        },
                        onLowStorage = { checkResult ->
                            viewModel.reportLowStorageWarning(checkResult)
                        },
                        onCheckDuplicateText = { targetTopicId, rawSourceText, excludeQId ->
                            viewModel.findDuplicateTextQuestionInTopic(
                                topicId = targetTopicId,
                                rawSourceText = rawSourceText,
                                excludeQuestionId = excludeQId
                            )
                        },
                        onCheckDuplicateImageHash = { targetTopicId, candidateHash, excludeQId ->
                            viewModel.findDuplicateQuestionInTopic(
                                topicId = targetTopicId,
                                candidateHash = candidateHash,
                                excludeQuestionId = excludeQId
                            )
                        }
                    )
                }
            }

            is StudyVaultScreen.AiImportSetup -> {
                val setupSubject = activeSubject ?: subjects.firstOrNull { it.id == screen.subjectId }
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val paperFolders by viewModel.getPaperFoldersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val activeAiQueueCount by viewModel.activeAiQueueCount.collectAsStateWithLifecycle()
                val libraryPapers by viewModel.getPapersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                AiImportFlowScreen(
                    subjectId = screen.subjectId,
                    subject = setupSubject,
                    topics = topics,
                    initialTopicId = screen.targetTopicId,
                    aiSettings = aiSettings,
                    tesseractState = tesseractState,
                    activeQueueCount = activeAiQueueCount,
                    paperFolders = paperFolders,
                    libraryPapers = libraryPapers,
                    initialLibraryPaperId = screen.libraryPaperId,
                    initialPaperFolderId = selectedPaperFolders[screen.subjectId],
                    onCreatePaperFolder = { name, onCreated ->
                        viewModel.createPaperFolder(
                            subjectId = screen.subjectId,
                            name = name,
                            selectAfterCreate = true,
                            onCreated = onCreated
                        )
                    },
                    onBack = { viewModel.navigateBack() },
                    onAddNewTopic = { targetSubjectId, name, onAdded ->
                        viewModel.addTopic(targetSubjectId, name, onAdded = onAdded)
                    },
                    onAcceptPrivacyConsent = { viewModel.acceptAiPrivacyConsent() },
                    onMarkTesseractPromptHandled = { viewModel.markTesseractPromptHandled() },
                    onDownloadTesseractPack = { viewModel.downloadTesseractDefaultPack() },
                    onMarkNotificationPermissionAsked = { viewModel.markAiNotificationPermissionAsked() },
                    onStartJob = { sId, tId, prompt, drafts, cb ->
                        viewModel.startAiImportJob(sId, tId, prompt, drafts, emptyList(), null, cb)
                    },
                    onStartJobWithRequests = { sId, tId, prompt, requests, drafts, cb ->
                        viewModel.startAiImportJob(sId, tId, prompt, drafts, requests, null, cb)
                    },
                    onStartJobWithFullPaperSave = { sId, tId, prompt, requests, drafts, folderId, cb ->
                        viewModel.startAiImportJob(sId, tId, prompt, drafts, requests, folderId, cb)
                    },
                    onJobGenerated = { _ ->
                        viewModel.showAddedAiJobBanner(screen.subjectId)
                        viewModel.navigateBack()
                    }
                )
            }

            is StudyVaultScreen.AiJobs -> {
                val jobsSubject = activeSubject ?: subjects.firstOrNull { it.id == screen.subjectId }
                val jobs by viewModel.getAiJobsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val papersForSubject by viewModel.getAiPapersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val allResultsForSubject by viewModel.getAiAllResultsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val topics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val acceptProgress by viewModel.aiAcceptProgress.collectAsStateWithLifecycle()

                AiJobsScreen(
                    subjectName = jobsSubject?.name ?: "Subject",
                    jobs = jobs,
                    papersForSubject = papersForSubject,
                    resultsForSubject = allResultsForSubject,
                    topics = topics,
                    acceptProgress = acceptProgress,
                    showTesseractHint = aiSettings.tesseractHintVisible && !tesseractState.isAnyDownloaded,
                    onDismissTesseractHint = { viewModel.dismissTesseractHint() },
                    onBack = { viewModel.navigateBack() },
                    onNewAiJob = {
                        viewModel.navigateTo(StudyVaultScreen.AiImportSetup(subjectId = screen.subjectId))
                    },
                    onPauseJob = { viewModel.pauseAiJob(it) },
                    onResumeJob = { viewModel.resumeAiJob(it) },
                    onTryNowDailyPaused = { viewModel.tryDailyPausedAiJobsNow() },
                    onOpenSettings = {
                        viewModel.dismissTesseractHint()
                        viewModel.openSettingsAtAiImport()
                    },
                    onCancelJob = { viewModel.cancelAiJob(it) },
                    onReviewJobResults = { targetJobId ->
                        viewModel.navigateTo(
                            StudyVaultScreen.AiImportInbox(
                                subjectId = screen.subjectId,
                                jobId = targetJobId
                            )
                        )
                    },
                    onReviewQuestionResults = { targetJobId, questionLabel ->
                        viewModel.navigateTo(
                            StudyVaultScreen.AiImportInbox(
                                subjectId = screen.subjectId,
                                jobId = targetJobId,
                                questionLabelFilter = questionLabel
                            )
                        )
                    },
                    onSaveAllToTopics = { targetJobId, topicByLabel, join, onReport ->
                        viewModel.saveAllAiResultsToTopics(targetJobId, topicByLabel, join, onReport)
                    },
                    onAcceptAllHighConfidenceQuestion = { targetJobId, questionLabel, onReport ->
                        viewModel.acceptAllHighConfidenceAiResults(
                            subjectId = screen.subjectId,
                            jobId = targetJobId,
                            questionLabelFilter = questionLabel,
                            onReport = onReport
                        )
                    },
                    onRetryPaper = { viewModel.retryFailedAiPaper(it) },
                    onOpenFailedPaperPages = { paper ->
                        val jobTopicId = jobs.firstOrNull { it.id == paper.jobId }?.topicId
                            ?: topics.firstOrNull()?.id
                        viewModel.navigateTo(
                            StudyVaultScreen.ImportEngine(
                                subjectId = screen.subjectId,
                                targetTopicId = jobTopicId,
                                aiFailedPaperId = paper.id
                            )
                        )
                    },
                    onClearFinishedJob = { viewModel.clearAiJobToTrash(it, stopRunning = false) },
                    onStopAndClearJob = { viewModel.clearAiJobToTrash(it, stopRunning = true) },
                    onClearAllFinished = { viewModel.clearFinishedAiJobsToTrash(screen.subjectId) }
                )

                val promptFolders by viewModel.getPaperFoldersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                FullPaperSavePrompt(
                    jobs = jobs,
                    papers = papersForSubject,
                    results = allResultsForSubject,
                    folders = promptFolders,
                    busy = acceptProgress.isRunning,
                    onCreateFolder = { name, onCreated ->
                        viewModel.createPaperFolder(screen.subjectId, name, false, onCreated)
                    },
                    onSave = { jobId, paperIds, folderId, onDone ->
                        viewModel.saveAiJobPapersAsFullPapers(jobId, paperIds, folderId, onDone)
                    }
                )
            }

            is StudyVaultScreen.AiImportInbox -> {
                val inboxSubject = activeSubject ?: subjects.firstOrNull { it.id == screen.subjectId }
                val targetJobId = screen.jobId
                val jobEntity by (if (targetJobId != null) {
                    viewModel.getAiJobById(targetJobId)
                } else {
                    kotlinx.coroutines.flow.flowOf(null)
                }).collectAsStateWithLifecycle(initialValue = null)

                val rawPendingResults by (if (targetJobId != null) {
                    viewModel.getAiPendingResultsForJob(targetJobId)
                } else {
                    viewModel.getAiPendingResultsForSubject(screen.subjectId)
                }).collectAsStateWithLifecycle(initialValue = emptyList())

                val rawDismissedResults by (if (targetJobId != null) {
                    viewModel.getAiDismissedResultsForJob(targetJobId)
                } else {
                    viewModel.getAiDismissedResultsForSubject(screen.subjectId)
                }).collectAsStateWithLifecycle(initialValue = emptyList())

                val pendingResults = remember(rawPendingResults, screen.questionLabelFilter) {
                    val filter = screen.questionLabelFilter
                    if (filter.isNullOrBlank()) {
                        rawPendingResults
                    } else {
                        rawPendingResults.filter {
                            com.example.data.ai.AiQuestionFinder.matchesRequestedResult(it, filter)
                        }
                    }
                }
                val dismissedResults = remember(rawDismissedResults, screen.questionLabelFilter) {
                    val filter = screen.questionLabelFilter
                    if (filter.isNullOrBlank()) {
                        rawDismissedResults
                    } else {
                        rawDismissedResults.filter {
                            com.example.data.ai.AiQuestionFinder.matchesRequestedResult(it, filter)
                        }
                    }
                }

                val papersList by (if (targetJobId != null) {
                    viewModel.getAiPapersForJob(targetJobId)
                } else {
                    viewModel.getAiPapersForSubject(screen.subjectId)
                }).collectAsStateWithLifecycle(initialValue = emptyList())

                val papersById = remember(papersList) { papersList.associateBy { it.id } }

                val inboxTopics by viewModel.getTopicsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val topicNameSubtitle = remember(inboxTopics, jobEntity, pendingResults) {
                    val targetTopicId = jobEntity?.topicId ?: pendingResults.firstOrNull()?.topicId
                    inboxTopics.firstOrNull { it.id == targetTopicId }?.name
                }

                val acceptProgress by viewModel.aiAcceptProgress.collectAsStateWithLifecycle()

                AiImportInboxScreen(
                    subjectName = inboxSubject?.name ?: "Subject",
                    jobPromptSubtitle = screen.questionLabelFilter?.takeIf { it.isNotBlank() } ?: jobEntity?.promptText,
                    topicNameSubtitle = topicNameSubtitle,
                    pendingResults = pendingResults,
                    dismissedResults = dismissedResults,
                    papersById = papersById,
                    acceptProgress = acceptProgress,
                    onEnsureLowResPreview = { resId, forMemo ->
                        viewModel.ensureAiResultLowResPreview(resId, forMemo)
                    },
                    onAddReferencePage = { resId, pageNum ->
                        viewModel.addAiReferencePageToResult(resId, pageNum)
                    },
                    onBack = { viewModel.navigateBack() },
                    onAcceptResult = { resId, allowDup, onOutcome ->
                        viewModel.acceptAiResult(resId, allowDup, onOutcome)
                    },
                    onAcceptAllHighConfidence = { onReport ->
                        viewModel.acceptAllHighConfidenceAiResults(
                            subjectId = screen.subjectId,
                            jobId = targetJobId,
                            questionLabelFilter = screen.questionLabelFilter,
                            onReport = onReport
                        )
                    },
                    onReviewResult = { res ->
                        viewModel.navigateTo(
                            StudyVaultScreen.ImportEngine(
                                subjectId = res.subjectId,
                                targetTopicId = res.topicId,
                                aiReviewResultId = res.id
                            )
                        )
                    },
                    onDismissResult = { viewModel.dismissAiResult(it) },
                    onRestoreResult = { viewModel.restoreAiResult(it) },
                    onDeleteDismissedForever = { viewModel.deleteDismissedAiResult(it) },
                    onClearAllDismissed = { viewModel.clearAllDismissedAiResults(screen.subjectId, targetJobId) }
                )

                val promptJobs by viewModel.getAiJobsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val promptResults by viewModel.getAiAllResultsForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val promptFolders by viewModel.getPaperFoldersForSubject(screen.subjectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                FullPaperSavePrompt(
                    jobs = promptJobs.filter { targetJobId == null || it.id == targetJobId },
                    papers = papersList,
                    results = promptResults,
                    folders = promptFolders,
                    busy = acceptProgress.isRunning,
                    onCreateFolder = { name, onCreated ->
                        viewModel.createPaperFolder(screen.subjectId, name, false, onCreated)
                    },
                    onSave = { jobId, paperIds, folderId, onDone ->
                        viewModel.saveAiJobPapersAsFullPapers(jobId, paperIds, folderId, onDone)
                    }
                )
            }
                }
                }

                val bottomClearance = when (currentScreen) {
                    is StudyVaultScreen.Home,
                    is StudyVaultScreen.PracticeProblems,
                    is StudyVaultScreen.Papers,
                    is StudyVaultScreen.AddPaper,
                    is StudyVaultScreen.Notes,
                    is StudyVaultScreen.NoteEditor,
                    is StudyVaultScreen.PaperViewer,
                    is StudyVaultScreen.PdfNoteViewer,
                    is StudyVaultScreen.QuestionViewer,
                    is StudyVaultScreen.ExportPdf,
                    is StudyVaultScreen.ReferenceSheets,
                    is StudyVaultScreen.ImportEngine -> 84.dp
                    else -> 16.dp
                }

                GlobalTrashPromptHost(
                    prompt = trashPromptState,
                    showOpenTrashAction = currentScreen !is StudyVaultScreen.Trash,
                    bottomClearance = bottomClearance,
                    onUndo = { viewModel.undoTrashPrompt() },
                    onOpenTrash = {
                        viewModel.dismissTrashPrompt()
                        if (currentScreen !is StudyVaultScreen.Trash) {
                            viewModel.navigateTo(StudyVaultScreen.Trash)
                        }
                    },
                    onDismiss = { viewModel.dismissTrashPrompt() },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlobalTrashPromptHost(
    prompt: TrashPromptState?,
    showOpenTrashAction: Boolean,
    bottomClearance: androidx.compose.ui.unit.Dp,
    onUndo: () -> Unit,
    onOpenTrash: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(prompt?.version) {
        if (prompt != null) {
            delay(6000L)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = prompt != null,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = bottomClearance)
    ) {
        if (prompt != null) {
            androidx.compose.runtime.key(prompt.version) {
                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        if (value == SwipeToDismissBoxValue.StartToEnd ||
                            value == SwipeToDismissBoxValue.EndToStart
                        ) {
                            onDismiss()
                            true
                        } else {
                            false
                        }
                    }
                )

                SwipeToDismissBox(
                    state = dismissState,
                    backgroundContent = {},
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF192725),
                        shadowElevation = 8.dp,
                        tonalElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("global_trash_prompt_bar")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.DeleteOutline,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = prompt.message,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onUndo,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("global_trash_undo_button")
                            ) {
                                Text(
                                    text = "Undo",
                                    color = Color(0xFF4FD1C5),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                            if (showOpenTrashAction) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF243835),
                                    border = BorderStroke(1.dp, Color(0xFF3E5955)),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(onClick = onOpenTrash)
                                        .testTag("global_trash_open_button")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "Open Trash",
                                            color = Color(0xFFF59E0B),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
