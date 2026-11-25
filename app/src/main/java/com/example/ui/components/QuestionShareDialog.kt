package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.QuestionEntity
import com.example.data.util.InsufficientStorageException
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.QuestionShareManager
import com.example.data.util.QuestionShareOption
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun QuestionShareDialog(
    question: QuestionEntity,
    onLowStorage: (LowStorageCheckResult) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isPreparingPdf by remember { mutableStateOf(false) }

    val hasQuestionImage = remember(question.questionImagePath) {
        !question.questionImagePath.isNullOrBlank() && File(question.questionImagePath).exists()
    }
    val hasAnswerImage = remember(question.answerImagePath) {
        !question.answerImagePath.isNullOrBlank() && File(question.answerImagePath).exists()
    }
    val displayTitle = question.label?.takeIf { it.isNotBlank() } ?: "Question"

    fun shareRawImage(path: String?, title: String) {
        if (path.isNullOrBlank()) return
        val res = QuestionShareManager.buildRawImageShareIntent(context, path, title)
        res.onSuccess { intent ->
            onDismiss()
            runCatching { context.startActivity(intent) }.onFailure {
                Toast.makeText(context, "No app available to share image.", Toast.LENGTH_SHORT).show()
            }
        }.onFailure { err ->
            Toast.makeText(context, err.localizedMessage ?: "Unable to share image.", Toast.LENGTH_LONG).show()
        }
    }

    fun shareAsPdf() {
        if (isPreparingPdf) return
        isPreparingPdf = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val pdfFile = QuestionShareManager.generateQuestionsPdf(
                    context = context,
                    questions = listOf(question),
                    titleHint = displayTitle
                ).getOrElse { return@withContext Result.failure(it) }
                QuestionShareManager.buildPdfShareIntent(
                    context = context,
                    pdfFile = pdfFile,
                    chooserTitle = "Share $displayTitle PDF"
                )
            }
            isPreparingPdf = false
            res.onSuccess { intent ->
                onDismiss()
                runCatching { context.startActivity(intent) }.onFailure {
                    Toast.makeText(context, "No app available to share PDF.", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                if (err is InsufficientStorageException) {
                    onDismiss()
                    onLowStorage(err.checkResult)
                } else {
                    Toast.makeText(context, err.localizedMessage ?: "Could not create PDF.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isPreparingPdf) onDismiss() },
        title = {
            Column {
                Text(
                    text = "Share \"$displayTitle\"",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Original quality • stored files are never recompressed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("question_share_options"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isPreparingPdf) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = DeepTeal,
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Preparing PDF...", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (hasQuestionImage) {
                    ShareOptionCard(
                        option = QuestionShareOption.QUESTION_IMAGE,
                        icon = Icons.Default.Image,
                        tint = DeepTeal,
                        enabled = !isPreparingPdf,
                        testTag = "share_option_question_image",
                        onClick = { shareRawImage(question.questionImagePath, "Share Question") }
                    )
                }

                if (hasAnswerImage) {
                    ShareOptionCard(
                        option = QuestionShareOption.ANSWER_IMAGE,
                        icon = Icons.Default.CheckCircle,
                        tint = MaterialTheme.colorScheme.secondary,
                        enabled = !isPreparingPdf,
                        testTag = "share_option_answer_image",
                        onClick = { shareRawImage(question.answerImagePath, "Share Answer") }
                    )
                }

                if (hasQuestionImage || hasAnswerImage) {
                    ShareOptionCard(
                        option = QuestionShareOption.BOTH_AS_PDF,
                        icon = Icons.Default.PictureAsPdf,
                        tint = DangerRed,
                        enabled = !isPreparingPdf,
                        testTag = "share_option_pdf",
                        onClick = { shareAsPdf() }
                    )
                } else {
                    Text(
                        text = "No saved question or answer images are available to share for this item.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            OutlinedButton(
                onClick = { if (!isPreparingPdf) onDismiss() },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
private fun ShareOptionCard(
    option: QuestionShareOption,
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) { onClick() }
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = tint.copy(alpha = 0.14f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = option.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
