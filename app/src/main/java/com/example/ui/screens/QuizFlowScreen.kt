package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.QuestionEntity
import com.example.ui.components.FullScreenZoomViewer
import com.example.ui.components.StrandImageDisplay
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizFlowScreen(
    questions: List<QuestionEntity>,
    isLoading: Boolean = false,
    onExit: () -> Unit,
    onQuizComplete: (score: Int, total: Int, missedQuestionIds: List<Long>) -> Unit
) {
    var showExitDialog by remember { mutableStateOf(false) }

    BackHandler { showExitDialog = true }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = DeepTeal)
        }
        return
    }

    if (questions.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No questions found for the selected topics.")
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onExit) { Text("Back") }
            }
        }
        return
    }

    val longListSaver = listSaver<List<Long>, Long>(save = { it }, restore = { it })
    var currentIndex by rememberSaveable { mutableIntStateOf(0) }
    var score by rememberSaveable { mutableIntStateOf(0) }
    var missedIds by rememberSaveable(stateSaver = longListSaver) { mutableStateOf(emptyList()) }
    var answerRevealed by rememberSaveable(currentIndex) { mutableStateOf(false) }

    // Full-screen zoom viewer state
    var zoomTarget by remember { mutableStateOf<Pair<File, String>?>(null) }

    val safeIndex = currentIndex.coerceIn(0, questions.size - 1)
    val currentQuestion = questions[safeIndex]
    val total = questions.size
    val progress = (safeIndex + 1) / total.toFloat()

    Scaffold(
        containerColor = Color.White,
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = currentQuestion.label ?: "Question ${safeIndex + 1} of $total",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${safeIndex + 1} of $total • Score: $score",
                                style = MaterialTheme.typography.bodySmall,
                                color = DeepTeal,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showExitDialog = true },
                            modifier = Modifier.testTag("quiz_exit_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Exit Quiz",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier.testTag("quiz_flow_top_bar")
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .testTag("quiz_progress_bar"),
                    color = DeepTeal,
                    trackColor = TealContainer
                )
            }
        },
        bottomBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (!answerRevealed) {
                        Button(
                            onClick = { answerRevealed = true },
                            colors = ButtonDefaults.buttonColors(containerColor = WarmAmber),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("reveal_answer_button")
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null, tint = Color.White)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Reveal Answer",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    } else {
                        // Two response buttons fixed at the bottom: "Missed it" & "Got it"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Button(
                                onClick = {
                                    val updatedMissed = missedIds + currentQuestion.id
                                    missedIds = updatedMissed
                                    if (safeIndex < total - 1) {
                                        currentIndex = safeIndex + 1
                                    } else {
                                        onQuizComplete(score, total, updatedMissed)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("quiz_missed_it_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, tint = Color.White)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Missed it",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }

                            Button(
                                onClick = {
                                    val updatedScore = score + 1
                                    score = updatedScore
                                    if (safeIndex < total - 1) {
                                        currentIndex = safeIndex + 1
                                    } else {
                                        onQuizComplete(updatedScore, total, missedIds)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("quiz_got_it_button")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Got it",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .testTag("quiz_scroll_container")
        ) {
            // Question strand fills screen width edge-to-edge
            val qFile = currentQuestion.questionImagePath?.let { File(it) }
            if (qFile != null && qFile.exists()) {
                StrandImageDisplay(
                    imageFile = qFile,
                    contentDescription = currentQuestion.label ?: "Quiz Question",
                    onClick = { zoomTarget = Pair(qFile, currentQuestion.label ?: "Quiz Question") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quiz_question_strand")
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(OffWhiteBackground)
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = currentQuestion.label ?: "Practice problem #${safeIndex + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Answer strand appears directly below the question strand in the same scroll after Reveal Answer
            AnimatedVisibility(
                visible = answerRevealed,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .testTag("quiz_solution_strand_container")
                ) {
                    HorizontalDivider(thickness = 2.dp, color = WarmAmber.copy(alpha = 0.7f))
                    val aFile = currentQuestion.answerImagePath?.let { File(it) }
                    if (aFile != null && aFile.exists()) {
                        StrandImageDisplay(
                            imageFile = aFile,
                            contentDescription = "Quiz Answer",
                            onClick = { zoomTarget = Pair(aFile, "Answer • ${currentQuestion.label ?: ""}") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quiz_answer_strand")
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(OffWhiteBackground)
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No image solution attached. Self-assess whether you got it right or missed it.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }

    // Full-screen zoom viewer on strand tap
    val activeZoom = zoomTarget
    if (activeZoom != null) {
        FullScreenZoomViewer(
            imageFile = activeZoom.first,
            contentDescription = activeZoom.second,
            onDismiss = { zoomTarget = null }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("Exit Quiz?") },
            text = { Text("Are you sure you want to exit? Your current quiz session will not be saved.") },
            confirmButton = {
                Button(
                    onClick = {
                        showExitDialog = false
                        onExit()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("confirm_exit_quiz_button")
                ) {
                    Text("Exit")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showExitDialog = false },
                    modifier = Modifier.testTag("cancel_exit_quiz_button")
                ) {
                    Text("Resume")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}
