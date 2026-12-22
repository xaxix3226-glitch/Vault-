package com.example.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.AiSettingsState
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.ScannedPageReaderMode
import com.example.data.ai.TesseractDownloadUiState
import com.example.data.ai.TesseractLanguage
import com.example.data.ai.TesseractOcrManager
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightDanger
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarmAmber

sealed interface AiKeyTestUiState {
    data object Idle : AiKeyTestUiState
    data object Testing : AiKeyTestUiState
    data class Success(val modelCount: Int) : AiKeyTestUiState
    data class Failure(val reason: String) : AiKeyTestUiState
}

private class MaskedTailVisualTransformation(private val visibleTail: Int = 4) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val masked = if (raw.length <= visibleTail + 2) {
            "•".repeat(raw.length)
        } else {
            "•".repeat((raw.length - visibleTail).coerceAtMost(12)) + raw.takeLast(visibleTail)
        }
        val origLen = raw.length
        val transLen = masked.length
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                return if (origLen == 0) 0 else (offset * transLen / origLen).coerceIn(0, transLen)
            }

            override fun transformedToOriginal(offset: Int): Int {
                return if (transLen == 0) 0 else (offset * origLen / transLen).coerceIn(0, origLen)
            }
        }
        return TransformedText(AnnotatedString(masked), mapping)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiImportSettingsCard(
    aiSettings: AiSettingsState,
    initialKeyText: String,
    keyTestState: AiKeyTestUiState,
    tesseractState: TesseractDownloadUiState = TesseractDownloadUiState(),
    onSaveKey: (String) -> Unit,
    onTestKey: (String) -> Unit,
    onSelectModel: (GeminiModelOption) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onToggleCutAutomatically: (Boolean) -> Unit = {},
    onToggleTrimEmptySpaceAutomatically: (Boolean) -> Unit = {},
    onSelectReaderMode: (ScannedPageReaderMode) -> Unit = {},
    onDownloadTesseractLang: (TesseractLanguage) -> Unit = {},
    onCancelTesseractDownload: (TesseractLanguage) -> Unit = {},
    onRemoveTesseractLang: (TesseractLanguage) -> Unit = {},
    onAddExtraQuestionWord: (String) -> Boolean = { false },
    onRemoveExtraQuestionWord: (String) -> Unit = {},
    onRemoveKey: () -> Unit,
    onDismissModelSwitchedNotice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var keyDraft by remember(initialKeyText) { mutableStateOf(initialKeyText) }
    var showKey by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    var extraWordDraft by remember { mutableStateOf("") }
    var extraWordError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(aiSettings.hasApiKey, initialKeyText) {
        if (!aiSettings.hasApiKey && initialKeyText.isEmpty() && keyDraft.isNotEmpty()) {
            keyDraft = ""
        }
    }

    val showKeyWorksBadge = keyTestState is AiKeyTestUiState.Success ||
        (keyTestState is AiKeyTestUiState.Idle &&
            aiSettings.hasApiKey &&
            aiSettings.availableModels.isNotEmpty() &&
            keyDraft.isNotBlank())

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_ai_import_card"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (aiSettings.modelSwitchedNotice != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = LightAmber,
                border = BorderStroke(1.dp, WarmAmber),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_model_switched_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppIcons.Info,
                        contentDescription = null,
                        tint = OnAmberText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = aiSettings.modelSwitchedNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnAmberText,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismissModelSwitchedNotice,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "Dismiss notice",
                            tint = OnAmberText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // GEMINI KEY section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "GEMINI KEY",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = {
                            keyDraft = it
                            onSaveKey(it)
                        },
                        placeholder = { Text("Paste your Gemini API key") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else MaskedTailVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = { showKey = !showKey },
                                modifier = Modifier.testTag("ai_key_visibility_toggle")
                            ) {
                                Icon(
                                    imageVector = if (showKey) AppIcons.VisibilityOff else AppIcons.Visibility,
                                    contentDescription = if (showKey) "Hide key" else "Show key"
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = DeepTeal,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            cursorColor = DeepTeal
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_key_input_field")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                                if (clipText.isNotEmpty()) {
                                    keyDraft = clipText
                                    onSaveKey(clipText)
                                } else {
                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ai_key_paste_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.Paste,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Paste",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Button(
                            onClick = { onTestKey(keyDraft) },
                            enabled = keyTestState !is AiKeyTestUiState.Testing && keyDraft.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ai_test_key_button")
                        ) {
                            if (keyTestState is AiKeyTestUiState.Testing) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Testing...", fontWeight = FontWeight.Bold)
                            } else {
                                Text("Test key", fontWeight = FontWeight.Bold)
                            }
                        }

                        if (showKeyWorksBadge) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = LightSuccess,
                                modifier = Modifier.testTag("ai_key_test_success")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Check,
                                        contentDescription = null,
                                        tint = SuccessGreen,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Key works",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = SuccessGreen
                                    )
                                }
                            }
                        }
                    }

                    if (keyTestState is AiKeyTestUiState.Failure) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = LightDanger,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_key_test_failure")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = AppIcons.Error,
                                    contentDescription = null,
                                    tint = DangerRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = keyTestState.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DangerRed
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                                    context.startActivity(intent)
                                }.onFailure {
                                    Toast.makeText(context, "Could not open browser.", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 2.dp, vertical = 6.dp)
                            .testTag("ai_get_free_key_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.OpenInNew,
                            contentDescription = null,
                            tint = DeepTeal,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Get a free key",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal
                        )
                    }

                    Text(
                        text = "1. Sign in with Google. 2. Press Create API key. 3. Copy it and paste it here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // MODEL section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "MODEL",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Box(modifier = Modifier.fillMaxWidth()) {
                val modelsAvailable = aiSettings.availableModels.isNotEmpty()
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(enabled = modelsAvailable) { modelMenuExpanded = true }
                        .testTag("ai_model_picker_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (modelsAvailable) {
                                    aiSettings.selectedModelDisplayName.ifBlank { aiSettings.selectedModelId }
                                } else {
                                    "Newest Flash model"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (modelsAvailable) {
                                    "Chosen from Google's list"
                                } else {
                                    "Test your key to load models from Google's list"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = AppIcons.ExpandMore,
                            contentDescription = "Choose Gemini model",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                DropdownMenu(
                    expanded = modelMenuExpanded,
                    onDismissRequest = { modelMenuExpanded = false }
                ) {
                    aiSettings.availableModels.forEach { model ->
                        val isSelected = model.id == aiSettings.selectedModelId
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = model.displayName,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) DeepTeal else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = model.id,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            onClick = {
                                onSelectModel(model)
                                modelMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        // OPTIONS section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "OPTIONS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Wi-Fi only",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Wait for Wi-Fi before sending",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = aiSettings.wifiOnly,
                            onCheckedChange = onToggleWifiOnly,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = DeepTeal
                            ),
                            modifier = Modifier.testTag("ai_wifi_only_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.Trim,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cut questions automatically",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "On: cut to the exact question. Off: whole pages, you trim.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = aiSettings.cutQuestionsAutomatically,
                            onCheckedChange = onToggleCutAutomatically,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = DeepTeal
                            ),
                            modifier = Modifier.testTag("ai_cut_automatically_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.Trim,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Trim empty space automatically",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Remove empty margins, headers, and footers from AI cuts",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = aiSettings.trimEmptySpaceAutomatically,
                            onCheckedChange = onToggleTrimEmptySpaceAutomatically,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = DeepTeal
                            ),
                            modifier = Modifier.testTag("ai_trim_empty_space_switch")
                        )
                    }
                }
            }
        }

        // READING SCANNED PAGES section
        val hasTesseractDownloaded = tesseractState.isAnyDownloaded
        val effectiveReaderMode = aiSettings.effectiveReaderMode(hasTesseractDownloaded)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "READING SCANNED PAGES",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_reading_scanned_pages_card")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Reading scanned pages",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
                    )
                    ScannedPageReaderMode.entries.forEachIndexed { idx, mode ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        val optionEnabled = mode == ScannedPageReaderMode.ML_KIT_ONLY || hasTesseractDownloaded
                        val modeTag = when (mode) {
                            ScannedPageReaderMode.ML_KIT_ONLY -> "ai_reader_mode_mlkit_only"
                            ScannedPageReaderMode.ML_KIT_THEN_TESSERACT -> "ai_reader_mode_mlkit_then_tesseract"
                            ScannedPageReaderMode.TESSERACT_ONLY -> "ai_reader_mode_tesseract_only"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(enabled = optionEnabled) { onSelectReaderMode(mode) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .alpha(if (optionEnabled) 1f else 0.45f)
                                .testTag(modeTag),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = effectiveReaderMode == mode,
                                onClick = if (optionEnabled) {
                                    { onSelectReaderMode(mode) }
                                } else null,
                                enabled = optionEnabled,
                                colors = RadioButtonDefaults.colors(selectedColor = DeepTeal)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (effectiveReaderMode == mode) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (!optionEnabled) {
                                    Text(
                                        text = "Download Tesseract first",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // TESSERACT DOWNLOAD section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "TESSERACT",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_tesseract_download_card")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Tesseract",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
                    )
                    TesseractLanguage.entries.forEachIndexed { idx, lang ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        val langState = tesseractState.stateFor(lang)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("tesseract_lang_row_${lang.code}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = lang.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val subtitleText = when {
                                        langState.isDownloaded -> {
                                            val sizeBytes = langState.downloadedBytes.takeIf { it > 0L } ?: lang.approxSizeBytes
                                            "Downloaded · ${TesseractOcrManager.formatBytes(sizeBytes)}"
                                        }
                                        langState.isDownloading -> {
                                            val totalLabel = TesseractOcrManager.formatBytes(
                                                langState.totalBytes.takeIf { it > 0L } ?: lang.approxSizeBytes
                                            )
                                            "${TesseractOcrManager.formatBytes(langState.bytesDownloaded)} / $totalLabel"
                                        }
                                        else -> "~${lang.approxSizeLabel}"
                                    }
                                    Text(
                                        text = subtitleText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (langState.errorMessage != null && !langState.isDownloading) {
                                        Text(
                                            text = langState.errorMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = DangerRed,
                                            modifier = Modifier.testTag("tesseract_error_${lang.code}")
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                when {
                                    langState.isDownloading -> {
                                        TextButton(
                                            onClick = { onCancelTesseractDownload(lang) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("tesseract_cancel_${lang.code}")
                                        ) {
                                            Text(
                                                text = "Cancel",
                                                color = DangerRed,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    langState.isDownloaded -> {
                                        OutlinedButton(
                                            onClick = { onRemoveTesseractLang(lang) },
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("tesseract_remove_${lang.code}")
                                        ) {
                                            Text(
                                                text = "Remove",
                                                color = DangerRed,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    else -> {
                                        Button(
                                            onClick = { onDownloadTesseractLang(lang) },
                                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("tesseract_download_${lang.code}")
                                        ) {
                                            Text(
                                                text = "Download",
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                            if (langState.isDownloading) {
                                val fraction = langState.progressFraction
                                if (fraction != null) {
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        color = DeepTeal,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp)
                                            .testTag("tesseract_progress_${lang.code}")
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = DeepTeal,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp)
                                            .testTag("tesseract_progress_${lang.code}")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // EXTRA QUESTION WORDS section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "EXTRA QUESTION WORDS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_extra_question_words_card")
            ) {
                fun submitExtraWord() {
                    val trimmed = extraWordDraft.trim()
                    val normalized = AiQuestionFinder.normalizeExtraQuestionWord(trimmed)
                    if (normalized == null) {
                        extraWordError = if (trimmed.any { it.isWhitespace() }) {
                            "Enter one word without spaces"
                        } else {
                            "Enter at least 3 letters"
                        }
                        return
                    }
                    val added = onAddExtraQuestionWord(normalized)
                    if (added) {
                        extraWordDraft = ""
                        extraWordError = null
                    } else {
                        extraWordError = "Already added"
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Extra question words",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Add words printed before question numbers in other languages. Used for papers and memos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = extraWordDraft,
                            onValueChange = {
                                extraWordDraft = it
                                if (extraWordError != null) extraWordError = null
                            },
                            singleLine = true,
                            placeholder = { Text("e.g. UMBUZO") },
                            isError = extraWordError != null,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitExtraWord() }),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DeepTeal,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ai_extra_question_word_input")
                        )
                        Button(
                            onClick = { submitExtraWord() },
                            enabled = extraWordDraft.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ai_extra_question_word_add_button")
                        ) {
                            Text("Add", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (extraWordError != null) {
                        Text(
                            text = extraWordError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = DangerRed,
                            modifier = Modifier.testTag("ai_extra_question_word_error")
                        )
                    }
                    if (aiSettings.extraQuestionWords.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            aiSettings.extraQuestionWords.forEach { word ->
                                InputChip(
                                    selected = false,
                                    onClick = { onRemoveExtraQuestionWord(word) },
                                    label = {
                                        Text(
                                            text = word,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = AppIcons.Close,
                                            contentDescription = "Remove $word",
                                            modifier = Modifier.size(InputChipDefaults.IconSize)
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_extra_word_chip_$word")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Amber privacy card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = LightAmber,
            border = BorderStroke(1.dp, WarmAmber),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = AppIcons.VerifiedUser,
                    contentDescription = null,
                    tint = Color(0xFF9A5B00),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = AiKeyStoreManager.PRIVACY_NOTICE_TEXT,
                    style = MaterialTheme.typography.bodySmall,
                    color = OnAmberText
                )
            }
        }

        if (aiSettings.hasApiKey) {
            TextButton(
                onClick = { showRemoveConfirm = true },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("ai_remove_key_button")
            ) {
                Text(
                    text = "Remove key",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = DangerRed
                )
            }
        }
    }

    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text("Remove Gemini key?", fontWeight = FontWeight.Bold) },
            text = { Text("Your saved key will be removed from this device. Downloaded papers and saved questions are not affected.") },
            confirmButton = {
                Button(
                    onClick = {
                        keyDraft = ""
                        onRemoveKey()
                        showRemoveConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Remove key", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
