package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.ExamQuestionParser
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.MathTextStrandRenderer
import com.example.data.util.SavedTextDraft
import com.example.data.util.StorageManager
import com.example.data.util.StorageSettings
import com.example.data.util.TextDraftManager
import com.example.data.util.TextNormalizationUtils
import com.example.data.util.TextPreviewError
import com.example.ui.components.DestinationSelectorDialog
import com.example.ui.components.MathTextEditorPanel
import com.example.ui.components.TextEditorPaneMode
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.LightTeal
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.launch

private enum class SplitSaveChoice {
    KEEP_AS_ONE,
    SEPARATE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextQuestionEditorScreen(
    subjectId: Long,
    subject: SubjectEntity?,
    topics: List<TopicEntity>,
    initialTopicId: Long? = null,
    editQuestion: QuestionEntity? = null,
    addAnswerOnlyQuestion: QuestionEntity? = null,
    onBack: () -> Unit,
    onAddNewTopic: (subjectId: Long, name: String, onAdded: (Long) -> Unit) -> Unit,
    onSaveNewTextQuestion: suspend (
        subjectId: Long,
        topicId: Long,
        questionImagePath: String,
        answerImagePath: String?,
        sourceText: String,
        answerSourceText: String?
    ) -> Result<Long>,
    onUpdateTextQuestion: suspend (
        questionId: Long,
        newQuestionImagePath: String,
        newAnswerImagePath: String?,
        newSourceText: String,
        newAnswerSourceText: String?
    ) -> Result<Unit>,
    onAttachTextAnswer: suspend (
        questionId: Long,
        newAnswerImagePath: String,
        newAnswerSourceText: String
    ) -> Result<Unit>,
    onLowStorage: (LowStorageCheckResult) -> Unit,
    onCheckDuplicateText: (suspend (topicId: Long, rawSourceText: String, excludeQuestionId: Long?) -> QuestionEntity?)? = null,
    onCheckDuplicateImageHash: (suspend (topicId: Long, candidateHash: String, excludeQuestionId: Long?) -> QuestionEntity?)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val isAddAnswerOnly = addAnswerOnlyQuestion != null
    val isEditExisting = editQuestion != null && !isAddAnswerOnly

    var selectedTopicId by rememberSaveable {
        mutableStateOf(
            editQuestion?.topicId
                ?: addAnswerOnlyQuestion?.topicId
                ?: initialTopicId
                ?: topics.firstOrNull()?.id
                ?: 0L
        )
    }

    LaunchedEffect(topics, initialTopicId) {
        if (selectedTopicId <= 0L && topics.isNotEmpty()) {
            selectedTopicId = initialTopicId?.takeIf { id -> topics.any { it.id == id } }
                ?: topics.first().id
        }
    }

    val currentTopicName = remember(topics, selectedTopicId) {
        topics.firstOrNull { it.id == selectedTopicId }?.name ?: "Topic"
    }

    val draftKey = remember(selectedTopicId, editQuestion?.id, addAnswerOnlyQuestion?.id) {
        when {
            addAnswerOnlyQuestion != null -> TextDraftManager.keyForAddAnswer(addAnswerOnlyQuestion.id)
            editQuestion != null -> TextDraftManager.keyForEditQuestion(editQuestion.id)
            else -> TextDraftManager.keyForNewQuestion(selectedTopicId)
        }
    }

    var questionField by remember { mutableStateOf(TextFieldValue("")) }
    var answerField by remember { mutableStateOf(TextFieldValue("")) }
    var baselineQuestionText by remember { mutableStateOf("") }
    var baselineAnswerText by remember { mutableStateOf("") }
    var autoDetectMath by rememberSaveable { mutableStateOf(true) }
    var joinBrokenLines by rememberSaveable { mutableStateOf(true) }
    var showAsPlainText by rememberSaveable { mutableStateOf(false) }
    var headerRowEnabled by rememberSaveable { mutableStateOf(false) }
    var initializedForKey by remember { mutableStateOf<String?>(null) }
    var historyResetCounter by remember { mutableIntStateOf(0) }

    var questionPreviewErrors by remember { mutableStateOf<List<TextPreviewError>>(emptyList()) }
    var answerPreviewErrors by remember { mutableStateOf<List<TextPreviewError>>(emptyList()) }

    val questionParsedDoc = remember(questionField.text, showAsPlainText, isAddAnswerOnly) {
        if (isAddAnswerOnly || showAsPlainText || questionField.text.isBlank()) null
        else ExamQuestionParser.parseExamDocument(questionField.text)
    }
    val answerParsedDoc = remember(answerField.text, showAsPlainText) {
        if (showAsPlainText || answerField.text.isBlank()) null
        else ExamQuestionParser.parseExamDocument(answerField.text)
    }
    val referenceQuestionForMismatch = if (isAddAnswerOnly) {
        addAnswerOnlyQuestion?.sourceText.orEmpty()
    } else {
        questionField.text
    }
    val answerMismatchNotices = remember(referenceQuestionForMismatch, answerField.text, showAsPlainText) {
        if (showAsPlainText || referenceQuestionForMismatch.isBlank() || answerField.text.isBlank()) {
            emptyList()
        } else {
            ExamQuestionParser.checkAnswerNumberMismatch(referenceQuestionForMismatch, answerField.text)
        }
    }

    LaunchedEffect(draftKey, editQuestion?.id, addAnswerOnlyQuestion?.id) {
        if (initializedForKey == draftKey) return@LaunchedEffect
        val savedDraft = TextDraftManager.loadDraft(context, draftKey)
        when {
            isAddAnswerOnly -> {
                val origA = addAnswerOnlyQuestion?.answerSourceText.orEmpty()
                val initAns = savedDraft?.answerText ?: origA
                answerField = TextFieldValue(initAns, TextRange(initAns.length))
                baselineAnswerText = origA
            }
            isEditExisting -> {
                val origQ = editQuestion?.sourceText.orEmpty()
                val origA = editQuestion?.answerSourceText.orEmpty()
                val initQ = savedDraft?.questionText ?: origQ
                val initA = savedDraft?.answerText ?: origA
                questionField = TextFieldValue(initQ, TextRange(initQ.length))
                answerField = TextFieldValue(initA, TextRange(initA.length))
                baselineQuestionText = origQ
                baselineAnswerText = origA
            }
            else -> {
                val initQ = savedDraft?.questionText.orEmpty()
                val initA = savedDraft?.answerText.orEmpty()
                questionField = TextFieldValue(initQ, TextRange(initQ.length))
                answerField = TextFieldValue(initA, TextRange(initA.length))
                baselineQuestionText = ""
                baselineAnswerText = ""
            }
        }
        autoDetectMath = savedDraft?.autoDetectMath ?: true
        joinBrokenLines = savedDraft?.joinBrokenLines ?: true
        showAsPlainText = savedDraft?.showAsPlainText ?: false
        headerRowEnabled = savedDraft?.headerRowEnabled ?: false
        initializedForKey = draftKey
        historyResetCounter++
    }

    fun persistCurrentDraft() {
        if (initializedForKey == draftKey) {
            TextDraftManager.saveDraft(
                context = context,
                key = draftKey,
                draft = SavedTextDraft(
                    questionText = questionField.text,
                    answerText = answerField.text,
                    autoDetectMath = autoDetectMath,
                    joinBrokenLines = joinBrokenLines,
                    showAsPlainText = showAsPlainText,
                    headerRowEnabled = headerRowEnabled
                )
            )
        }
    }

    // Persist draft automatically on every edit AND on ON_PAUSE so rotation/backgrounding never loses text
    LaunchedEffect(
        initializedForKey,
        questionField.text,
        answerField.text,
        autoDetectMath,
        joinBrokenLines,
        showAsPlainText,
        headerRowEnabled
    ) {
        persistCurrentDraft()
    }

    DisposableEffect(lifecycleOwner, draftKey, initializedForKey) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                persistCurrentDraft()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            persistCurrentDraft()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var selectedTab by rememberSaveable(isAddAnswerOnly) {
        mutableIntStateOf(if (isAddAnswerOnly) 1 else 0)
    }
    var questionModeName by rememberSaveable { mutableStateOf(TextEditorPaneMode.EDIT.name) }
    var answerModeName by rememberSaveable { mutableStateOf(TextEditorPaneMode.EDIT.name) }
    val questionMode = remember(questionModeName) {
        runCatching { TextEditorPaneMode.valueOf(questionModeName) }.getOrDefault(TextEditorPaneMode.EDIT)
    }
    val answerMode = remember(answerModeName) {
        runCatching { TextEditorPaneMode.valueOf(answerModeName) }.getOrDefault(TextEditorPaneMode.EDIT)
    }

    var isSaving by remember { mutableStateOf(false) }
    var saveProgress by remember { mutableFloatStateOf(0f) }
    var saveStatusText by remember { mutableStateOf("") }
    var saveEtaSeconds by remember { mutableStateOf<Int?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var savedTopicInfo by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var showTopicPickerDialog by remember { mutableStateOf(false) }
    var showLeaveDraftDialog by remember { mutableStateOf(false) }
    var pendingErrorsConfirmList by remember { mutableStateOf<List<TextPreviewError>?>(null) }
    var pendingSplitQuestionCount by remember { mutableStateOf<Int?>(null) }
    var chosenSplitChoice by remember { mutableStateOf<SplitSaveChoice?>(null) }
    var showDuplicateConfirmDialog by remember { mutableStateOf(false) }

    val hasUnsavedChanges = if (isAddAnswerOnly) {
        answerField.text != baselineAnswerText && answerField.text.isNotBlank()
    } else {
        (questionField.text != baselineQuestionText || answerField.text != baselineAnswerText) &&
            (questionField.text.isNotBlank() || answerField.text.isNotBlank())
    }

    fun requestLeaveEditor() {
        if (isSaving) return
        if (hasUnsavedChanges) {
            showLeaveDraftDialog = true
        } else {
            onBack()
        }
    }

    BackHandler(enabled = !isSaving) { requestLeaveEditor() }

    val canSave = if (isAddAnswerOnly) {
        answerField.text.isNotBlank() &&
            answerField.text.length <= TextNormalizationUtils.MAX_TEXT_PAGE_CHARS &&
            !isSaving
    } else {
        questionField.text.isNotBlank() &&
            questionField.text.length <= TextNormalizationUtils.MAX_TEXT_PAGE_CHARS &&
            answerField.text.length <= TextNormalizationUtils.MAX_TEXT_PAGE_CHARS &&
            selectedTopicId > 0L &&
            !isSaving
    }

    fun collectAllSaveErrors(): List<TextPreviewError> {
        val list = mutableListOf<TextPreviewError>()
        if (!isAddAnswerOnly && questionField.text.isNotBlank()) {
            val preQ = TextNormalizationUtils.precheckStructuralErrors(
                rawText = questionField.text,
                autoDetectMath = autoDetectMath,
                showAsPlainText = showAsPlainText
            )
            list.addAll(
                (preQ + questionPreviewErrors).map {
                    it.copy(message = "Question: ${it.message}")
                }
            )
        }
        if (answerField.text.isNotBlank()) {
            val preA = TextNormalizationUtils.precheckStructuralErrors(
                rawText = answerField.text,
                autoDetectMath = autoDetectMath,
                showAsPlainText = showAsPlainText
            )
            list.addAll(
                (preA + answerPreviewErrors).map {
                    it.copy(message = "Answer: ${it.message}")
                }
            )
        }
        return list.distinctBy { "${it.kind}|${it.line}|${it.message}" }
    }

    fun executeSaveInternal(
        bypassErrorCheck: Boolean,
        bypassDuplicateCheck: Boolean,
        explicitSplitChoice: SplitSaveChoice? = chosenSplitChoice
    ) {
        if (isSaving) return

        // Enforce 20,000-character limit and non-empty rule
        if (!isAddAnswerOnly && questionField.text.isBlank()) {
            errorMessage = "Please type or paste a question before saving."
            return
        }
        if (isAddAnswerOnly && answerField.text.isBlank()) {
            errorMessage = "Please type or paste an answer before saving."
            return
        }
        if (questionField.text.length > TextNormalizationUtils.MAX_TEXT_PAGE_CHARS ||
            answerField.text.length > TextNormalizationUtils.MAX_TEXT_PAGE_CHARS
        ) {
            errorMessage = "Each page is limited to ${TextNormalizationUtils.MAX_TEXT_PAGE_CHARS} characters."
            return
        }

        if (!bypassErrorCheck) {
            val errs = collectAllSaveErrors()
            if (errs.isNotEmpty()) {
                pendingErrorsConfirmList = errs
                return
            }
        }

        // Check if multiple main questions were pasted when creating a new question
        val splitSections = if (!isAddAnswerOnly && !isEditExisting) {
            ExamQuestionParser.splitMainQuestions(questionField.text)
        } else {
            emptyList()
        }
        if (!isAddAnswerOnly && !isEditExisting && splitSections.size >= 2 && explicitSplitChoice == null) {
            pendingSplitQuestionCount = splitSections.size
            return
        }

        val spaceCheck = StorageManager.checkFreeSpace(context, 6L * 1024L * 1024L)
        if (!spaceCheck.hasEnoughSpace) {
            onLowStorage(spaceCheck)
            return
        }

        isSaving = true
        saveProgress = 0.05f
        saveEtaSeconds = null
        errorMessage = null

        scope.launch {
            val stagedPathsToCleanupOnAbort = mutableListOf<String>()
            try {
                val vaultDir = StorageManager.getVaultDir(context)
                val webpQuality = StorageSettings.getQuality(context).webpQuality

                if (isAddAnswerOnly && addAnswerOnlyQuestion != null) {
                    saveStatusText = "Rendering answer page..."
                    val aRender = MathTextStrandRenderer.renderTextToWebP(
                        context = context,
                        rawText = answerField.text,
                        autoDetectMath = autoDetectMath,
                        targetDir = vaultDir,
                        prefix = "text_a",
                        quality = webpQuality,
                        showAsPlainText = showAsPlainText,
                        headerRowEnabled = headerRowEnabled,
                        isAnswerPage = true,
                        onProgress = { frac, label, eta ->
                            saveProgress = frac
                            saveStatusText = label
                            saveEtaSeconds = eta
                        }
                    ).getOrElse { throw it }
                    stagedPathsToCleanupOnAbort.add(aRender.filePath)

                    saveStatusText = "Saving answer..."
                    saveProgress = 0.98f
                    onAttachTextAnswer(
                        addAnswerOnlyQuestion.id,
                        aRender.filePath,
                        answerField.text
                    ).getOrElse { throw it }

                    stagedPathsToCleanupOnAbort.clear()
                    TextDraftManager.clearDraft(context, draftKey)
                    isSaving = false
                    Toast.makeText(context, "Answer saved", Toast.LENGTH_SHORT).show()
                    onBack()
                } else if (!isEditExisting && splitSections.size >= 2 && explicitSplitChoice == SplitSaveChoice.SEPARATE) {
                    // Check whole-question duplicates for each split main question before rendering
                    if (!bypassDuplicateCheck && onCheckDuplicateText != null) {
                        val anyTextDup = splitSections.any { sec ->
                            onCheckDuplicateText.invoke(selectedTopicId, sec.rawSourceSlice, null) != null
                        }
                        if (anyTextDup) {
                            isSaving = false
                            showDuplicateConfirmDialog = true
                            return@launch
                        }
                    }

                    val partitionedAnswers = ExamQuestionParser.partitionAnswerForSplitQuestions(
                        questionSections = splitSections,
                        rawAnswerText = answerField.text
                    )
                    val totalItems = splitSections.size
                    data class PreparedSplitItem(
                        val qPath: String,
                        val aPath: String?,
                        val qSource: String,
                        val aSource: String?
                    )
                    val prepared = mutableListOf<PreparedSplitItem>()

                    for (idx in splitSections.indices) {
                        val sec = splitSections[idx]
                        val ansSlice = partitionedAnswers.getOrNull(idx)?.takeIf { it.isNotBlank() }
                        saveStatusText = "Rendering question ${idx + 1} of $totalItems..."
                        val qRender = MathTextStrandRenderer.renderTextToWebP(
                            context = context,
                            rawText = sec.rawSourceSlice,
                            autoDetectMath = autoDetectMath,
                            targetDir = vaultDir,
                            prefix = "text_q",
                            quality = webpQuality,
                            showAsPlainText = showAsPlainText,
                            headerRowEnabled = headerRowEnabled,
                            isAnswerPage = false,
                            onProgress = { frac, _, eta ->
                                saveProgress = ((idx + frac * (if (ansSlice != null) 0.55f else 1f)) / totalItems.toFloat())
                                    .coerceIn(0.05f, 0.94f)
                                saveEtaSeconds = eta
                            }
                        ).getOrElse { throw it }
                        stagedPathsToCleanupOnAbort.add(qRender.filePath)

                        if (!bypassDuplicateCheck && onCheckDuplicateImageHash != null) {
                            val imgDup = onCheckDuplicateImageHash.invoke(selectedTopicId, qRender.sha256Hash, null)
                            if (imgDup != null) {
                                stagedPathsToCleanupOnAbort.forEach { p -> runCatching { java.io.File(p).delete() } }
                                stagedPathsToCleanupOnAbort.clear()
                                isSaving = false
                                showDuplicateConfirmDialog = true
                                return@launch
                            }
                        }

                        val aRender = if (ansSlice != null) {
                            saveStatusText = "Rendering answer ${idx + 1} of $totalItems..."
                            MathTextStrandRenderer.renderTextToWebP(
                                context = context,
                                rawText = ansSlice,
                                autoDetectMath = autoDetectMath,
                                targetDir = vaultDir,
                                prefix = "text_a",
                                quality = webpQuality,
                                showAsPlainText = showAsPlainText,
                                headerRowEnabled = headerRowEnabled,
                                isAnswerPage = true,
                                onProgress = { frac, _, eta ->
                                    saveProgress = ((idx + 0.55f + frac * 0.45f) / totalItems.toFloat())
                                        .coerceIn(0.05f, 0.94f)
                                    saveEtaSeconds = eta
                                }
                            ).getOrElse { throw it }.also {
                                stagedPathsToCleanupOnAbort.add(it.filePath)
                            }
                        } else null

                        prepared.add(
                            PreparedSplitItem(
                                qPath = qRender.filePath,
                                aPath = aRender?.filePath,
                                qSource = sec.rawSourceSlice,
                                aSource = ansSlice
                            )
                        )
                    }

                    saveStatusText = "Saving $totalItems questions to $currentTopicName..."
                    saveProgress = 0.97f
                    for (item in prepared) {
                        onSaveNewTextQuestion(
                            subjectId,
                            selectedTopicId,
                            item.qPath,
                            item.aPath,
                            item.qSource,
                            item.aSource
                        ).getOrElse { throw it }
                    }

                    stagedPathsToCleanupOnAbort.clear()
                    chosenSplitChoice = null
                    TextDraftManager.clearDraft(context, draftKey)
                    isSaving = false
                    savedTopicInfo = currentTopicName to totalItems
                } else {
                    // Single question (or Keep as one) / Edit existing
                    if (!bypassDuplicateCheck && onCheckDuplicateText != null) {
                        val dup = onCheckDuplicateText.invoke(selectedTopicId, questionField.text, editQuestion?.id)
                        if (dup != null) {
                            isSaving = false
                            showDuplicateConfirmDialog = true
                            return@launch
                        }
                    }

                    val hasAnswer = answerField.text.isNotBlank()
                    saveStatusText = "Rendering question page..."
                    val qRender = MathTextStrandRenderer.renderTextToWebP(
                        context = context,
                        rawText = questionField.text,
                        autoDetectMath = autoDetectMath,
                        targetDir = vaultDir,
                        prefix = "text_q",
                        quality = webpQuality,
                        showAsPlainText = showAsPlainText,
                        headerRowEnabled = headerRowEnabled,
                        isAnswerPage = false,
                        onProgress = { frac, label, eta ->
                            saveProgress = if (hasAnswer) frac * 0.55f else frac
                            saveStatusText = label
                            saveEtaSeconds = eta
                        }
                    ).getOrElse { throw it }
                    stagedPathsToCleanupOnAbort.add(qRender.filePath)

                    if (!bypassDuplicateCheck && onCheckDuplicateImageHash != null) {
                        val imgDup = onCheckDuplicateImageHash.invoke(selectedTopicId, qRender.sha256Hash, editQuestion?.id)
                        if (imgDup != null) {
                            stagedPathsToCleanupOnAbort.forEach { p -> runCatching { java.io.File(p).delete() } }
                            stagedPathsToCleanupOnAbort.clear()
                            isSaving = false
                            showDuplicateConfirmDialog = true
                            return@launch
                        }
                    }

                    val aRender = if (hasAnswer) {
                        saveStatusText = "Rendering answer page..."
                        MathTextStrandRenderer.renderTextToWebP(
                            context = context,
                            rawText = answerField.text,
                            autoDetectMath = autoDetectMath,
                            targetDir = vaultDir,
                            prefix = "text_a",
                            quality = webpQuality,
                            showAsPlainText = showAsPlainText,
                            headerRowEnabled = headerRowEnabled,
                            isAnswerPage = true,
                            onProgress = { frac, label, eta ->
                                saveProgress = 0.55f + frac * 0.42f
                                saveStatusText = label
                                saveEtaSeconds = eta
                            }
                        ).getOrElse { throw it }.also {
                            stagedPathsToCleanupOnAbort.add(it.filePath)
                        }
                    } else null

                    saveStatusText = "Saving to $currentTopicName..."
                    saveProgress = 0.98f
                    if (isEditExisting && editQuestion != null) {
                        onUpdateTextQuestion(
                            editQuestion.id,
                            qRender.filePath,
                            aRender?.filePath,
                            questionField.text,
                            answerField.text.takeIf { it.isNotBlank() }
                        ).getOrElse { throw it }

                        stagedPathsToCleanupOnAbort.clear()
                        chosenSplitChoice = null
                        TextDraftManager.clearDraft(context, draftKey)
                        isSaving = false
                        Toast.makeText(context, "Saved changes", Toast.LENGTH_SHORT).show()
                        onBack()
                    } else {
                        onSaveNewTextQuestion(
                            subjectId,
                            selectedTopicId,
                            qRender.filePath,
                            aRender?.filePath,
                            questionField.text,
                            answerField.text.takeIf { it.isNotBlank() }
                        ).getOrElse { throw it }

                        stagedPathsToCleanupOnAbort.clear()
                        chosenSplitChoice = null
                        TextDraftManager.clearDraft(context, draftKey)
                        isSaving = false
                        savedTopicInfo = currentTopicName to 1
                    }
                }
            } catch (t: Throwable) {
                stagedPathsToCleanupOnAbort.forEach { p -> runCatching { java.io.File(p).delete() } }
                isSaving = false
                errorMessage = t.localizedMessage ?: "Failed to render or save question."
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = when {
                                    isAddAnswerOnly -> "Add answer"
                                    isEditExisting -> "Edit text"
                                    else -> "Type or paste"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            val subline = buildString {
                                if (!isAddAnswerOnly && selectedTopicId > 0L) {
                                    append("Saving to: ")
                                    append(subject?.name ?: "Subject")
                                    append(" · ")
                                    append(currentTopicName)
                                } else {
                                    append(subject?.name ?: "Subject")
                                }
                            }
                            Text(
                                text = subline,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { requestLeaveEditor() },
                            enabled = !isSaving,
                            modifier = Modifier.testTag("text_editor_back_button")
                        ) {
                            Icon(AppIcons.Back, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (!isAddAnswerOnly && !isEditExisting) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = LightTeal,
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .heightIn(min = 40.dp)
                                    .clickable(enabled = !isSaving) { showTopicPickerDialog = true }
                                    .testTag("text_editor_topic_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Folder,
                                        contentDescription = "Change topic",
                                        tint = DeepTeal,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = currentTopicName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepTeal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )

                if (!isAddAnswerOnly) {
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = DeepTeal,
                        indicator = { tabPositions ->
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                color = DeepTeal
                            )
                        }
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = {
                                Text(
                                    text = "Question",
                                    fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier.testTag("text_tab_question")
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = {
                                Text(
                                    text = if (answerField.text.isNotBlank()) "Answer (Added)" else "Answer (Optional)",
                                    fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier.testTag("text_tab_answer")
                        )
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isSaving) {
                        LinearProgressIndicator(
                            progress = { saveProgress.coerceIn(0f, 1f) },
                            color = DeepTeal,
                            trackColor = LightTeal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                    }
                    if (!errorMessage.isNullOrBlank()) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Button(
                        onClick = {
                            chosenSplitChoice = null
                            executeSaveInternal(bypassErrorCheck = false, bypassDuplicateCheck = false, explicitSplitChoice = null)
                        },
                        enabled = canSave,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("save_text_question_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            val etaPart = saveEtaSeconds?.let { " (~${it}s left)" }.orEmpty()
                            Text(
                                text = (saveStatusText.ifBlank { "Rendering..." }) + etaPart,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Icon(
                                imageVector = AppIcons.Done,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isAddAnswerOnly -> "Save answer"
                                    isEditExisting -> "Save changes"
                                    else -> "Save to $currentTopicName"
                                },
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (selectedTab == 0 && !isAddAnswerOnly) {
                MathTextEditorPanel(
                    value = questionField,
                    onValueChange = { questionField = it },
                    autoDetectMath = autoDetectMath,
                    onAutoDetectMathChange = { autoDetectMath = it },
                    mode = questionMode,
                    onModeChange = { questionModeName = it.name },
                    placeholderText = "Type or paste the question...\n\nExample:\nQUESTION 1\n1.1 Solve for x: 5x^2 + 2 = -9x\n1.2 Simplify \\frac{x^2 - 4}{x - 2}",
                    joinBrokenLines = joinBrokenLines,
                    onJoinBrokenLinesChange = { joinBrokenLines = it },
                    showAsPlainText = showAsPlainText,
                    onShowAsPlainTextChange = { showAsPlainText = it },
                    headerRowEnabled = headerRowEnabled,
                    onHeaderRowEnabledChange = { headerRowEnabled = it },
                    numberingNotices = questionParsedDoc?.numberingNotices.orEmpty(),
                    answerMismatchNotices = emptyList(),
                    isAnswerTab = false,
                    onErrorsChanged = { questionPreviewErrors = it },
                    historyResetKey = "q_${draftKey}_$historyResetCounter"
                )
            } else {
                MathTextEditorPanel(
                    value = answerField,
                    onValueChange = { answerField = it },
                    autoDetectMath = autoDetectMath,
                    onAutoDetectMathChange = { autoDetectMath = it },
                    mode = answerMode,
                    onModeChange = { answerModeName = it.name },
                    placeholderText = if (isAddAnswerOnly) {
                        "Type or paste the memo / worked solution..."
                    } else {
                        "Optional: Type or paste the memo / worked solution (you can also add it later)..."
                    },
                    joinBrokenLines = joinBrokenLines,
                    onJoinBrokenLinesChange = { joinBrokenLines = it },
                    showAsPlainText = showAsPlainText,
                    onShowAsPlainTextChange = { showAsPlainText = it },
                    headerRowEnabled = headerRowEnabled,
                    onHeaderRowEnabledChange = { headerRowEnabled = it },
                    numberingNotices = answerParsedDoc?.numberingNotices.orEmpty(),
                    answerMismatchNotices = answerMismatchNotices,
                    isAnswerTab = true,
                    onErrorsChanged = { answerPreviewErrors = it },
                    historyResetKey = "a_${draftKey}_$historyResetCounter"
                )
            }
        }
    }

    // Confirm unsaved changes dialog defaulting to Keep draft
    if (showLeaveDraftDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDraftDialog = false },
            icon = { Icon(AppIcons.Edit, contentDescription = null, tint = DeepTeal) },
            title = { Text("Keep draft or discard?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Your typed text has not been saved yet. Keep it as a draft for when you come back, or discard your unsaved changes?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        persistCurrentDraft()
                        showLeaveDraftDialog = false
                        Toast.makeText(context, "Draft saved", Toast.LENGTH_SHORT).show()
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("keep_draft_button")
                ) {
                    Text("Keep draft", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        TextDraftManager.clearDraft(context, draftKey)
                        showLeaveDraftDialog = false
                        onBack()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("discard_draft_button")
                ) {
                    Text("Discard", color = DangerRed, fontWeight = FontWeight.SemiBold)
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // Save with errors confirmation
    pendingErrorsConfirmList?.let { errList ->
        AlertDialog(
            onDismissRequest = { pendingErrorsConfirmList = null },
            icon = { Icon(AppIcons.Warning, contentDescription = null, tint = WarmAmber) },
            title = { Text("Save with errors?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Some formulas or symbols had problems and will show as plain text if saved:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    errList.take(4).forEach { err ->
                        Text(
                            text = "• ${err.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DangerRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (errList.size > 4) {
                        Text(
                            text = "• And ${errList.size - 4} more...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingErrorsConfirmList = null
                        executeSaveInternal(bypassErrorCheck = true, bypassDuplicateCheck = false)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_save_with_errors_button")
                ) {
                    Text("Save anyway", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingErrorsConfirmList = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Review")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // Multiple main questions detected prompt (Save separately vs Keep as one)
    pendingSplitQuestionCount?.let { detectedCount ->
        AlertDialog(
            onDismissRequest = { pendingSplitQuestionCount = null },
            icon = { Icon(AppIcons.ListBullets, contentDescription = null, tint = DeepTeal) },
            title = {
                Text(
                    text = "Found $detectedCount questions. Save each as its own question?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Each main question (with its stem and sub-parts together) can be saved as its own question in \"$currentTopicName\", or kept together on one page.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingSplitQuestionCount = null
                        chosenSplitChoice = SplitSaveChoice.SEPARATE
                        executeSaveInternal(
                            bypassErrorCheck = true,
                            bypassDuplicateCheck = false,
                            explicitSplitChoice = SplitSaveChoice.SEPARATE
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_save_separately_button")
                ) {
                    Text("Save separately", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        pendingSplitQuestionCount = null
                        chosenSplitChoice = SplitSaveChoice.KEEP_AS_ONE
                        executeSaveInternal(
                            bypassErrorCheck = true,
                            bypassDuplicateCheck = false,
                            explicitSplitChoice = SplitSaveChoice.KEEP_AS_ONE
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_keep_as_one_button")
                ) {
                    Text("Keep as one", fontWeight = FontWeight.SemiBold)
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // Duplicate question warning
    if (showDuplicateConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDuplicateConfirmDialog = false },
            icon = { Icon(AppIcons.Warning, contentDescription = null, tint = WarmAmber) },
            title = { Text("Already saved. Save anyway?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "This question is already in \"$currentTopicName\". Save another copy?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDuplicateConfirmDialog = false
                        executeSaveInternal(bypassErrorCheck = true, bypassDuplicateCheck = true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_save_duplicate_text_button")
                ) {
                    Text("Save anyway", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDuplicateConfirmDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    savedTopicInfo?.let { (topicLabel, savedCount) ->
        AlertDialog(
            onDismissRequest = {
                savedTopicInfo = null
                onBack()
            },
            icon = {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LightSuccess,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            },
            title = {
                Text(
                    text = if (savedCount > 1) {
                        "Saved $savedCount questions to $topicLabel"
                    } else {
                        "Saved to $topicLabel"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (savedCount > 1) {
                        "Your $savedCount questions are saved in order at the end of $topicLabel. Would you like to add more or go back?"
                    } else {
                        "Your question is saved at the end of $topicLabel. Would you like to add another question or go back?"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        savedTopicInfo = null
                        questionField = TextFieldValue("")
                        answerField = TextFieldValue("")
                        baselineQuestionText = ""
                        baselineAnswerText = ""
                        questionPreviewErrors = emptyList()
                        answerPreviewErrors = emptyList()
                        chosenSplitChoice = null
                        selectedTab = 0
                        questionModeName = TextEditorPaneMode.EDIT.name
                        answerModeName = TextEditorPaneMode.EDIT.name
                        historyResetCounter++
                        TextDraftManager.clearDraft(context, draftKey)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("text_editor_add_another_button")
                ) {
                    Text("Add another", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        savedTopicInfo = null
                        onBack()
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("text_editor_done_button")
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (showTopicPickerDialog) {
        DestinationSelectorDialog(
            currentSubject = subject,
            topicsForSubject = topics,
            selectedTopicId = selectedTopicId.takeIf { it > 0L },
            onTopicSelected = { selectedTopicId = it },
            onAddNewTopic = { name, onCreated ->
                onAddNewTopic(subjectId, name) { createdId ->
                    selectedTopicId = createdId
                    onCreated(createdId)
                }
            },
            onConfirm = { pickedId ->
                selectedTopicId = pickedId
                showTopicPickerDialog = false
            },
            onDismiss = { showTopicPickerDialog = false }
        )
    }
}
