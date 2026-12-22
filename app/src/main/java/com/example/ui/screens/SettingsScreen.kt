package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Info
import com.example.BuildConfig
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiSettingsState
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.ScannedPageReaderMode
import com.example.data.ai.TesseractDownloadUiState
import com.example.data.ai.TesseractLanguage
import com.example.data.util.AppThemeMode
import com.example.data.util.BackupPrefsState
import com.example.data.util.BackupRestoreMode
import com.example.data.util.CompressionQuality
import com.example.data.util.CrashRecoveryManager
import com.example.data.util.DoneMarkerDuration
import com.example.data.util.PaperDisplayMode
import com.example.data.util.StorageManager
import com.example.data.util.StorageSummary
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.ui.components.AiImportSettingsCard
import com.example.ui.components.AiKeyTestUiState
import com.example.ui.components.BackupDialog
import com.example.ui.components.rememberBackupRestoreController
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    storageSummary: StorageSummary,
    compressionQuality: CompressionQuality,
    timerPreferences: TimerPreferences = TimerPreferences(),
    trashItemCount: Int = 0,
    archivedSubjectCount: Int = 0,
    appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    paperDisplayMode: PaperDisplayMode = PaperDisplayMode.NORMAL,
    backupPrefs: BackupPrefsState = BackupPrefsState(),
    onSelectAppThemeMode: (AppThemeMode) -> Unit = {},
    onSelectPaperDisplayMode: (PaperDisplayMode) -> Unit = {},
    onStepMinutesPerMark: (Int) -> Unit = {},
    onSetTimerSound: (Boolean) -> Unit = {},
    onSetTimerVibration: (Boolean) -> Unit = {},
    onSetShowTimerOnQuestions: (Boolean) -> Unit = {},
    onSelectDoneMarkerDuration: (DoneMarkerDuration) -> Unit = {},
    onRefreshStorage: () -> Unit,
    onBack: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onOpenTrash: () -> Unit = {},
    onOpenArchived: () -> Unit = {},
    onExportBackup: (Uri, (Result<Int>) -> Unit) -> Unit,
    onImportBackup: (Uri, (Result<Int>) -> Unit) -> Unit,
    onImportBackupWithMode: (Uri, BackupRestoreMode, (String, Float?) -> Unit, (Result<Int>) -> Unit) -> Unit = { uri, _, _, cb ->
        onImportBackup(uri, cb)
    },
    onToggleAutoBackup: (Boolean) -> Unit = {},
    onSelectBackupFolder: (Uri) -> Unit = {},
    onRunBackupToFolder: ((Result<Int>) -> Unit) -> Unit = {},
    onMarkUninstallWarningShown: () -> Unit = {},
    aiSettings: AiSettingsState = AiSettingsState(),
    initialAiKeyText: String = "",
    aiKeyTestState: AiKeyTestUiState = AiKeyTestUiState.Idle,
    focusAiImport: Boolean = false,
    onConsumeFocusAiImport: () -> Unit = {},
    onSaveAiKey: (String) -> Unit = {},
    onTestAiKey: (String) -> Unit = {},
    onSelectAiModel: (GeminiModelOption) -> Unit = {},
    onToggleAiWifiOnly: (Boolean) -> Unit = {},
    onToggleAiCutAutomatically: (Boolean) -> Unit = {},
    onToggleAiTrimEmptySpaceAutomatically: (Boolean) -> Unit = {},
    tesseractState: TesseractDownloadUiState = TesseractDownloadUiState(),
    onSelectAiReaderMode: (ScannedPageReaderMode) -> Unit = {},
    onDownloadTesseractLang: (TesseractLanguage) -> Unit = {},
    onCancelTesseractDownload: (TesseractLanguage) -> Unit = {},
    onRemoveTesseractLang: (TesseractLanguage) -> Unit = {},
    onAddExtraQuestionWord: (String) -> Boolean = { false },
    onRemoveExtraQuestionWord: (String) -> Unit = {},
    onRemoveAiKey: () -> Unit = {},
    onDismissAiModelNotice: () -> Unit = {}
) {
    var showAiImportScreen by remember { mutableStateOf(focusAiImport) }
    BackHandler {
        if (showAiImportScreen) {
            showAiImportScreen = false
        } else {
            onBack()
        }
    }

    val context = LocalContext.current
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        onRefreshStorage()
    }

    LaunchedEffect(focusAiImport) {
        if (focusAiImport) {
            showAiImportScreen = true
            onConsumeFocusAiImport()
        }
    }

    var showBackupDialog by remember { mutableStateOf(false) }
    var showDoneDurationDialog by remember { mutableStateOf(false) }
    var isBackingUpOrRestoring by remember { mutableStateOf(false) }
    var backupFeedback by remember { mutableStateOf<String?>(null) }

    val restoreController = rememberBackupRestoreController(
        defaultMode = BackupRestoreMode.ADD_TO_EXISTING,
        onImportBackupWithMode = onImportBackupWithMode,
        onRestoreStatusMessage = { msg, _ -> backupFeedback = msg }
    )

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onSelectBackupFolder(treeUri)
            onMarkUninstallWarningShown()
            backupFeedback = "Backup folder updated."
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            isBackingUpOrRestoring = true
            backupFeedback = "Exporting backup..."
            onExportBackup(uri) { result ->
                isBackingUpOrRestoring = false
                result.fold(
                    onSuccess = { count ->
                        onMarkUninstallWarningShown()
                        backupFeedback = "Backup complete ($count items saved)."
                    },
                    onFailure = { err ->
                        backupFeedback = "Backup failed: ${err.localizedMessage}"
                    }
                )
            }
        }
    }

    if (showAiImportScreen) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "AI import",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Settings",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { showAiImportScreen = false },
                            modifier = Modifier.testTag("settings_ai_import_back_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.Back,
                                contentDescription = "Back to Settings"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                AiImportSettingsCard(
                    aiSettings = aiSettings,
                    initialKeyText = initialAiKeyText,
                    keyTestState = aiKeyTestState,
                    tesseractState = tesseractState,
                    onSaveKey = onSaveAiKey,
                    onTestKey = onTestAiKey,
                    onSelectModel = onSelectAiModel,
                    onToggleWifiOnly = onToggleAiWifiOnly,
                    onToggleCutAutomatically = onToggleAiCutAutomatically,
                    onToggleTrimEmptySpaceAutomatically = onToggleAiTrimEmptySpaceAutomatically,
                    onSelectReaderMode = onSelectAiReaderMode,
                    onDownloadTesseractLang = onDownloadTesseractLang,
                    onCancelTesseractDownload = onCancelTesseractDownload,
                    onRemoveTesseractLang = onRemoveTesseractLang,
                    onAddExtraQuestionWord = onAddExtraQuestionWord,
                    onRemoveExtraQuestionWord = onRemoveExtraQuestionWord,
                    onRemoveKey = onRemoveAiKey,
                    onDismissModelSwitchedNotice = onDismissAiModelNotice
                )
            }
        }
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Home"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("settings_top_bar")
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Storage Row
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenStorageSettings() }
                        .testTag("settings_storage_row"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Storage",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val unlinkedSuffix = if (storageSummary.recoveredFiles.isNotEmpty()) {
                                " • ${storageSummary.recoveredFiles.size} unlinked"
                            } else {
                                ""
                            }
                            Text(
                                text = "${StorageManager.formatBytes(storageSummary.totalBytes)} used • Quality: ${compressionQuality.label}$unlinkedSuffix",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Open Storage Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Trash Row (Settings > Trash)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenTrash() }
                        .testTag("settings_trash_row"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DangerRed.copy(alpha = 0.1f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = DangerRed
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Trash",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (trashItemCount == 0) {
                                    "Empty • Deleted items stay here safely"
                                } else {
                                    "$trashItemCount ${if (trashItemCount == 1) "item" else "items"} • Tap to restore or delete forever"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Open Trash",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Archived Subjects Row (Settings > Archived)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenArchived() }
                        .testTag("settings_archived_row"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Archive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Archived",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (archivedSubjectCount == 0) {
                                    "No archived subjects"
                                } else {
                                    "$archivedSubjectCount ${if (archivedSubjectCount == 1) "subject" else "subjects"} hidden from Home"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Open Archived Subjects",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Settings > Appearance (Theme & Night Reading Paper Display)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_appearance_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DarkMode,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Appearance",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "App theme and night reading paper display",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text(
                            text = "App theme",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AppThemeMode.entries.forEach { mode ->
                                val selected = appThemeMode == mode
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectAppThemeMode(mode) }
                                        .testTag("theme_mode_${mode.name}")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        Text(
                            text = "Paper display (question & memo viewer)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PaperDisplayMode.entries.forEach { mode ->
                                val selected = paperDisplayMode == mode
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectPaperDisplayMode(mode) }
                                        .testTag("paper_mode_${mode.name}")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = "${paperDisplayMode.description} Applied at display time only; stored paper images never change.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("paper_mode_description")
                        )
                    }
                }
            }

            // Settings > Backup Card (Automatic backup + folder + Back up now + Restore + Last backup)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_backup_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(WarmAmber.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderZip,
                                    contentDescription = null,
                                    tint = WarmAmber
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Backup",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = backupPrefs.formattedLastBackup(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DeepTeal,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("settings_last_backup_text")
                                )
                            }
                            TextButton(
                                onClick = { showBackupDialog = true },
                                modifier = Modifier.testTag("settings_backup_row")
                            ) {
                                Text("Details", color = DeepTeal, fontWeight = FontWeight.Bold)
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        TimerSwitchRow(
                            title = "Automatic backup",
                            subtitle = "Every 7 days or 10 new questions (keeps last 3 archives)",
                            checked = backupPrefs.autoBackupEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && backupPrefs.folderUri.isNullOrBlank()) {
                                    onToggleAutoBackup(true)
                                    folderPickerLauncher.launch(null)
                                } else {
                                    onToggleAutoBackup(enabled)
                                }
                                onMarkUninstallWarningShown()
                            },
                            testTag = "settings_auto_backup_switch"
                        )

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { folderPickerLauncher.launch(null) }
                                .testTag("settings_pick_backup_folder")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Backup folder",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = backupPrefs.folderDisplayName ?: "Tap to choose backup folder",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (backupPrefs.folderDisplayName != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = "Tip: choose Google Drive or another cloud-synced folder so backups survive losing or switching your phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (isBackingUpOrRestoring) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(color = DeepTeal, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = backupFeedback ?: "Working...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DeepTeal
                                )
                            }
                        } else if (backupFeedback != null) {
                            Text(
                                text = backupFeedback ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = DeepTeal,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (!backupPrefs.folderUri.isNullOrBlank()) {
                                        isBackingUpOrRestoring = true
                                        backupFeedback = "Backing up..."
                                        onRunBackupToFolder { res ->
                                            isBackingUpOrRestoring = false
                                            res.fold(
                                                onSuccess = { count ->
                                                    onMarkUninstallWarningShown()
                                                    backupFeedback = "Saved backup ($count items)."
                                                    Toast.makeText(context, "Backup complete!", Toast.LENGTH_SHORT).show()
                                                },
                                                onFailure = { err ->
                                                    backupFeedback = "Backup failed: ${err.localizedMessage}"
                                                }
                                            )
                                        }
                                    } else {
                                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                                        exportLauncher.launch("studyvault_backup_$stamp.zip")
                                    }
                                },
                                enabled = !isBackingUpOrRestoring,
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("settings_backup_now_button")
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Back up now", fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = {
                                    restoreController.launchRestorePicker()
                                },
                                enabled = !isBackingUpOrRestoring && !restoreController.isBusy,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("settings_restore_backup_button")
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Restore", color = DeepTeal, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Practice Settings Card (Settings > Practice)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_practice_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(TealContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = AppIcons.CheckCircle,
                                    contentDescription = null,
                                    tint = DeepTeal
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Practice",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Topic question progress and Done markers",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showDoneDurationDialog = true }
                                .padding(horizontal = 4.dp, vertical = 6.dp)
                                .testTag("settings_done_duration_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Done marker lasts",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Older marks stop counting without being deleted",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = LightTeal
                                ) {
                                    Text(
                                        text = timerPreferences.doneMarkerDuration.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepTeal,
                                        modifier = Modifier
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                            .testTag("settings_done_duration_value")
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "Choose how long Done markers last",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Timer Settings Card (Settings > Timer)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_timer_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(TealContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = DeepTeal
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Timer",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Floating countdown settings on question viewer",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Minutes per mark stepper (0.5 to 3.0 in steps of 0.1)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Minutes per mark",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "0.5 to 3.0 min/mark (default 1.2)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    IconButton(
                                        onClick = { onStepMinutesPerMark(-1) },
                                        enabled = timerPreferences.minutesPerMarkTenths > TimerSettings.MIN_MINUTES_PER_MARK_TENTHS,
                                        modifier = Modifier.testTag("timer_setting_dec_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Remove,
                                            contentDescription = "Decrease minutes per mark",
                                            tint = if (timerPreferences.minutesPerMarkTenths > TimerSettings.MIN_MINUTES_PER_MARK_TENTHS) {
                                                DeepTeal
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            }
                                        )
                                    }
                                }

                                Text(
                                    text = timerPreferences.formattedMinutesPerMark(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepTeal,
                                    modifier = Modifier
                                        .padding(horizontal = 14.dp)
                                        .testTag("timer_setting_mpm_value")
                                )

                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    IconButton(
                                        onClick = { onStepMinutesPerMark(1) },
                                        enabled = timerPreferences.minutesPerMarkTenths < TimerSettings.MAX_MINUTES_PER_MARK_TENTHS,
                                        modifier = Modifier.testTag("timer_setting_inc_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = "Increase minutes per mark",
                                            tint = if (timerPreferences.minutesPerMarkTenths < TimerSettings.MAX_MINUTES_PER_MARK_TENTHS) {
                                                DeepTeal
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        TimerSwitchRow(
                            title = "Sound",
                            subtitle = "Play a chime when the timer finishes",
                            checked = timerPreferences.soundEnabled,
                            onCheckedChange = onSetTimerSound,
                            testTag = "timer_setting_sound_switch"
                        )

                        TimerSwitchRow(
                            title = "Vibration",
                            subtitle = "Gentle pulse vibration when time is up",
                            checked = timerPreferences.vibrationEnabled,
                            onCheckedChange = onSetTimerVibration,
                            testTag = "timer_setting_vibration_switch"
                        )

                        TimerSwitchRow(
                            title = "Show timer on questions",
                            subtitle = "Display the floating timer pill in the Question Viewer",
                            checked = timerPreferences.showTimerOnQuestions,
                            onCheckedChange = onSetShowTimerOnQuestions,
                            testTag = "timer_setting_show_switch"
                        )
                    }
                }
            }

            // Settings > AI import (opens dedicated AI import settings view)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { showAiImportScreen = true }
                        .testTag("settings_ai_import_row"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(LightTeal),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.AiSparkle,
                                contentDescription = null,
                                tint = DeepTeal
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI import",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (aiSettings.hasApiKey) {
                                    "Gemini key saved (${aiSettings.maskedKeyHint})"
                                } else {
                                    "Gemini key, model, and import options"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (aiSettings.hasApiKey) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (aiSettings.hasApiKey) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                        Icon(
                            imageVector = AppIcons.ChevronRight,
                            contentDescription = "Open AI import settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Settings > About & Offline Guarantee
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_about_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "About StudyVault",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • Offline study vault",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("settings_about_version")
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Everything in StudyVault works 100% offline except optional Import with AI when you choose to run it with your own Gemini key. All papers, memos, and notes stay in private app storage until you export or share them.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = AiKeyStoreManager.TERMS_PERMISSION_TEXT,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val intent = CrashRecoveryManager.buildFeedbackEmailIntent(context)
                                runCatching { context.startActivity(intent) }.onFailure {
                                    Toast.makeText(
                                        context,
                                        "No email app found. You can write to ${CrashRecoveryManager.SUPPORT_EMAIL}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_send_feedback_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Feedback,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Send feedback", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (showBackupDialog) {
        BackupDialog(
            backupPrefs = backupPrefs,
            onDismiss = { showBackupDialog = false },
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onImportBackupWithMode = onImportBackupWithMode,
            onToggleAutoBackup = onToggleAutoBackup,
            onSelectBackupFolder = onSelectBackupFolder,
            onRunBackupToFolder = onRunBackupToFolder,
            onMarkUninstallWarningShown = onMarkUninstallWarningShown
        )
    }

    if (showDoneDurationDialog) {
        AlertDialog(
            onDismissRequest = { showDoneDurationDialog = false },
            title = {
                Text(
                    text = "Done marker lasts",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Marks older than this pause counting towards Done chips and topic totals. Nothing is deleted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    DoneMarkerDuration.entries.forEach { option ->
                        val selected = timerPreferences.doneMarkerDuration == option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectDoneMarkerDuration(option)
                                    showDoneDurationDialog = false
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("done_duration_option_${option.name}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    onSelectDoneMarkerDuration(option)
                                    showDoneDurationDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = DeepTeal)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showDoneDurationDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close", color = DeepTeal, fontWeight = FontWeight.SemiBold)
                }
            },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.testTag("done_duration_picker_dialog")
        )
    }
}

@Composable
private fun TimerSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = DeepTeal
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
