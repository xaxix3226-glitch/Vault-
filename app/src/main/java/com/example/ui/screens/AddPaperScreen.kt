package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.util.InsufficientStorageException
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.StorageManager
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.ui.components.YearWheelStepper
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.LightTeal
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.SuccessGreen
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPaperScreen(
    subject: SubjectEntity?,
    timerPreferences: TimerPreferences = TimerPreferences(),
    onBack: () -> Unit,
    onImportPaper: (
        paperUri: Uri,
        memoUri: Uri?,
        name: String,
        paperYear: Int?,
        paperType: String?,
        totalMarks: Int,
        compressPdf: Boolean,
        onProgress: (String) -> Unit,
        onResult: (Result<Long>) -> Unit
    ) -> Unit,
    onSavedSuccess: (Long) -> Unit
) {
    val context = LocalContext.current
    val subjectName = subject?.name ?: "Subject"

    var selectedPaperUriStr by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPaperDisplayName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPaperSize by rememberSaveable { mutableStateOf(0L) }

    var selectedMemoUriStr by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMemoDisplayName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMemoSize by rememberSaveable { mutableStateOf(0L) }

    var paperName by rememberSaveable { mutableStateOf("") }
    var nameEditedManually by rememberSaveable { mutableStateOf(false) }

    val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR).coerceIn(2020, 2030) }
    val recentYears = remember(currentYear) { (0..4).map { currentYear - it } }

    var selectedYear by rememberSaveable { mutableStateOf<Int?>(currentYear) }
    var showYearWheel by rememberSaveable { mutableStateOf(false) }
    var selectedPaperType by rememberSaveable { mutableStateOf<String?>("1") }
    var totalMarks by rememberSaveable { mutableIntStateOf(150) }
    var compressPdf by rememberSaveable { mutableStateOf(false) }

    var isSaving by remember { mutableStateOf(false) }
    var progressMessage by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = !isSaving) { onBack() }

    val paperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedPaperUriStr = uri.toString()
            val display = NoteAttachmentManager.resolvePdfDisplayName(context, uri)
            selectedPaperDisplayName = display
            selectedPaperSize = StorageManager.estimateUriSizeBytes(context, listOf(uri))
            if (!nameEditedManually || paperName.isBlank()) {
                paperName = display.removeSuffix(".pdf").removeSuffix(".PDF")
            }
            errorMessage = null
        }
    }

    val memoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedMemoUriStr = uri.toString()
            selectedMemoDisplayName = NoteAttachmentManager.resolvePdfDisplayName(context, uri)
            selectedMemoSize = StorageManager.estimateUriSizeBytes(context, listOf(uri))
            errorMessage = null
        }
    }

    val allowedSeconds = remember(totalMarks, timerPreferences.minutesPerMarkTenths) {
        (TimerSettings.calculateTotalDurationMs(
            marks = totalMarks.coerceIn(1, 500),
            minutesPerMarkTenths = timerPreferences.minutesPerMarkTenths
        ) / 1000L).toInt()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Add a paper",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = subjectName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { if (!isSaving) onBack() },
                        enabled = !isSaving,
                        modifier = Modifier.testTag("add_paper_back_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = "Back to papers"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("add_paper_top_bar")
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isSaving) {
                        Text(
                            text = progressMessage.ifBlank { "Saving paper..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = DeepTeal,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        LinearProgressIndicator(
                            color = DeepTeal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        )
                    }

                    Button(
                        onClick = {
                            val paperUri = selectedPaperUriStr?.let { Uri.parse(it) } ?: return@Button
                            val memoUri = selectedMemoUriStr?.let { Uri.parse(it) }
                            isSaving = true
                            errorMessage = null
                            progressMessage = "Preparing PDF..."
                            onImportPaper(
                                paperUri,
                                memoUri,
                                paperName.trim(),
                                selectedYear,
                                selectedPaperType,
                                totalMarks,
                                compressPdf,
                                { msg -> progressMessage = msg },
                                { result ->
                                    isSaving = false
                                    result.onSuccess { paperId ->
                                        Toast.makeText(context, "Paper saved", Toast.LENGTH_SHORT).show()
                                        onSavedSuccess(paperId)
                                    }.onFailure { err ->
                                        if (err !is InsufficientStorageException) {
                                            errorMessage = err.localizedMessage ?: "Failed to import paper PDF."
                                        }
                                    }
                                }
                            )
                        },
                        enabled = selectedPaperUriStr != null && !isSaving,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("save_paper_button")
                    ) {
                        Text(
                            text = if (isSaving) "Saving..." else "Save paper",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.Error,
                                contentDescription = null,
                                tint = DangerRed,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                // 1. Question Paper PDF picker
                PdfFilePickerCard(
                    title = "Question paper (PDF)",
                    requiredBadge = "Required",
                    selectedFileName = selectedPaperDisplayName,
                    selectedSizeBytes = selectedPaperSize,
                    isAdded = selectedPaperUriStr != null,
                    enabled = !isSaving,
                    onPickClick = { paperPickerLauncher.launch(arrayOf("application/pdf")) },
                    onClearClick = null,
                    modifier = Modifier.testTag("pick_paper_pdf_button")
                )

                // 2. Memo PDF picker (optional)
                PdfFilePickerCard(
                    title = "Memo (optional PDF)",
                    requiredBadge = null,
                    selectedFileName = selectedMemoDisplayName,
                    selectedSizeBytes = selectedMemoSize,
                    isAdded = selectedMemoUriStr != null,
                    enabled = !isSaving,
                    onPickClick = { memoPickerLauncher.launch(arrayOf("application/pdf")) },
                    onClearClick = if (selectedMemoUriStr != null) {
                        {
                            selectedMemoUriStr = null
                            selectedMemoDisplayName = null
                            selectedMemoSize = 0L
                        }
                    } else null,
                    modifier = Modifier.testTag("pick_memo_pdf_button")
                )

                // 3. Compress PDF option
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Compress paper PDF",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Saves storage; keeps original safely in Trash.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = compressPdf,
                            onCheckedChange = { if (!isSaving) compressPdf = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = DeepTeal),
                            modifier = Modifier.testTag("compress_paper_switch")
                        )
                    }
                }

                // 4. Name input
                OutlinedTextField(
                    value = paperName,
                    onValueChange = {
                        paperName = it
                        nameEditedManually = true
                    },
                    label = { Text("Name") },
                    placeholder = { Text("e.g. 2024 Nov Final Paper 1") },
                    singleLine = true,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paper_name_input")
                )

                // 5. Year & Paper Type selectors (zero typing)
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Year",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = { showYearWheel = !showYearWheel }
                            ) {
                                Text(
                                    text = if (showYearWheel) "Hide wheel" else "Other years",
                                    color = DeepTeal,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            recentYears.forEach { yr ->
                                val isSel = selectedYear == yr
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedYear = if (isSel) null else yr },
                                    label = { Text("$yr", fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = LightTeal,
                                        selectedLabelColor = DeepTeal
                                    )
                                )
                            }
                        }

                        if (showYearWheel) {
                            YearWheelStepper(
                                year = selectedYear ?: currentYear,
                                onYearChange = { selectedYear = it },
                                compact = true
                            )
                        }

                        Text(
                            text = "Paper",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuestionEntity.PAPER_TYPE_OPTIONS.forEach { option ->
                                val isSel = selectedPaperType == option
                                val label = if (option == "Other") "Other" else "Paper $option"
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedPaperType = if (isSel) null else option },
                                    label = { Text(label, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = LightTeal,
                                        selectedLabelColor = DeepTeal
                                    )
                                )
                            }
                        }
                    }
                }

                // 6. Total marks stepper (zero typing)
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Total marks",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { totalMarks = (totalMarks - 5).coerceAtLeast(1) },
                                    enabled = !isSaving && totalMarks > 1,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("-5", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { totalMarks = (totalMarks - 1).coerceAtLeast(1) },
                                    enabled = !isSaving && totalMarks > 1,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("-1", fontWeight = FontWeight.Bold)
                                }
                            }

                            Text(
                                text = "$totalMarks",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = DeepTeal,
                                modifier = Modifier.testTag("paper_total_marks_value")
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { totalMarks = (totalMarks + 1).coerceAtMost(500) },
                                    enabled = !isSaving && totalMarks < 500,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("+1", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { totalMarks = (totalMarks + 5).coerceAtMost(500) },
                                    enabled = !isSaving && totalMarks < 500,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("+5", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(50, 75, 100, 150, 200).forEach { preset ->
                                val isSel = totalMarks == preset
                                FilterChip(
                                    selected = isSel,
                                    onClick = { totalMarks = preset },
                                    label = { Text("$preset", fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = LightTeal,
                                        selectedLabelColor = DeepTeal
                                    )
                                )
                            }
                        }
                    }
                }

                // 7. Calculated exam time preview box
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = LightAmber,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paper_calculated_time_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.Timer,
                            contentDescription = null,
                            tint = OnAmberText,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Exam timer: ${formatExamTimeCompact(allowedSeconds)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = OnAmberText
                            )
                            Text(
                                text = "$totalMarks marks × ${timerPreferences.formattedMinutesPerMark()} min per mark",
                                style = MaterialTheme.typography.bodySmall,
                                color = OnAmberText.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun PdfFilePickerCard(
    title: String,
    requiredBadge: String?,
    selectedFileName: String?,
    selectedSizeBytes: Long,
    isAdded: Boolean,
    enabled: Boolean,
    onPickClick: () -> Unit,
    onClearClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isAdded) DeepTeal.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onPickClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isAdded) LightSuccess else LightTeal,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isAdded) AppIcons.CheckCircle else AppIcons.Pdf,
                        contentDescription = null,
                        tint = if (isAdded) SuccessGreen else DeepTeal,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (requiredBadge != null && !isAdded) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LightAmber
                        ) {
                            Text(
                                text = requiredBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = OnAmberText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isAdded && !selectedFileName.isNullOrBlank()) {
                        val sizePart = if (selectedSizeBytes > 0L) " • ${StorageManager.formatBytes(selectedSizeBytes)}" else ""
                        "$selectedFileName$sizePart"
                    } else {
                        "Tap to choose a PDF file from your device"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (onClearClick != null) {
                IconButton(
                    onClick = onClearClick,
                    enabled = enabled
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "Clear selected memo PDF",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
