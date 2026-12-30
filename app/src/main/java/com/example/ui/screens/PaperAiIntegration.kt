package com.example.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.PaperFolderEntity
import com.example.ui.components.PaperFolderPickerSection

/** Lets the user pick papers already kept in Papers as sources for an AI import. */
@Composable
fun ChooseFromPapersDialog(
    papers: List<PaperEntity>,
    onDismiss: () -> Unit,
    onChosen: (List<PaperEntity>) -> Unit
) {
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose from Papers") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
            ) {
                if (papers.isEmpty()) {
                    Text("No papers saved for this subject yet.")
                } else {
                    val allSelected = selectedIds.size == papers.size
                    CheckRow(
                        checked = allSelected,
                        title = "Select all (${papers.size})",
                        subtitle = null,
                        onToggle = {
                            selectedIds = if (allSelected) emptySet() else papers.map { it.id }.toSet()
                        }
                    )
                }
                papers.forEach { paper ->
                    CheckRow(
                        checked = paper.id in selectedIds,
                        title = paper.name,
                        subtitle = paper.formattedPaperSubtitle() + if (paper.hasMemo()) " · memo" else " · no memo",
                        onToggle = {
                            selectedIds = if (paper.id in selectedIds) selectedIds - paper.id else selectedIds + paper.id
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedIds.isNotEmpty(),
                onClick = { onChosen(papers.filter { it.id in selectedIds }) }
            ) { Text(if (selectedIds.isEmpty()) "Add" else "Add ${selectedIds.size}") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CheckRow(checked: Boolean, title: String, subtitle: String?, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private data class PendingPrompt(
    val jobId: Long,
    val entries: List<AiImportPaperEntity>,
    val allKeys: List<String>
)

private const val PROMPT_PREFS = "studyvault_full_paper_prompt"

/**
 * Asks "Would you like to save it as a full paper?" for AI-imported papers that are not kept in
 * Papers yet: once when the job has finished reading, and again once questions from it are saved.
 * "Not now" is remembered separately for each of those two moments.
 */
@Composable
fun FullPaperSavePrompt(
    jobs: List<AiImportJobEntity>,
    papers: List<AiImportPaperEntity>,
    results: List<AiImportResultEntity>,
    folders: List<PaperFolderEntity>,
    busy: Boolean,
    onCreateFolder: (name: String, onCreated: (Long) -> Unit) -> Unit,
    onSave: (jobId: Long, paperIds: List<Long>, folderId: Long, onDone: (saved: Int) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PROMPT_PREFS, Context.MODE_PRIVATE) }
    var version by remember { mutableStateOf(0) }

    // Keys: "save:<paperId>" after questions were saved, "read:<paperId>" after reading finished.
    val pending: PendingPrompt? = remember(jobs, papers, results, version) {
        val liveJobs = jobs.filter { !it.isCancelled && it.deletedAt == null }.associateBy { it.id }
        val savedPaperIds = results
            .filter { it.status == AiImportResultEntity.STATUS_ACCEPTED }
            .mapTo(HashSet()) { it.paperItemId }
        papers
            .filter { !it.saveAsFullPaper && it.fullPaperSaveStatus == null && it.jobId in liveJobs }
            .mapNotNull { paper ->
                val phase = when {
                    paper.id in savedPaperIds -> "save"
                    liveJobs[paper.jobId]?.status == AiImportJobEntity.STATUS_COMPLETED &&
                        paper.status != AiImportPaperEntity.STATUS_FAILED -> "read"
                    else -> null
                } ?: return@mapNotNull null
                val key = "$phase:${paper.id}"
                if (prefs.getBoolean(key, false)) null else paper to key
            }
            .let { all ->
                val newestJob = all.maxOfOrNull { it.first.jobId } ?: return@let null
                PendingPrompt(
                    jobId = newestJob,
                    entries = all.filter { it.first.jobId == newestJob }.map { it.first },
                    allKeys = all.map { it.second }
                )
            }
    }

    if (busy || pending == null) return
    val jobId = pending.jobId
    val entries = pending.entries

    var unticked by remember(jobId) { mutableStateOf(emptySet<Long>()) }
    var folderId by remember(jobId) { mutableStateOf<Long?>(null) }
    val chosenFolder = folderId?.takeIf { id -> folders.any { it.id == id } }
    val chosenIds = entries.map { it.id }.filterNot { it in unticked }

    // Answers this dialog and any older jobs still waiting, so dialogs never pile up.
    fun markAnswered() {
        prefs.edit().apply { pending.allKeys.forEach { putBoolean(it, true) } }.apply()
        version++
    }

    AlertDialog(
        onDismissRequest = { markAnswered() },
        title = { Text("Would you like to save it as a full paper?") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Keep the whole paper, with its memo, in Papers so you can practise it later.",
                    style = MaterialTheme.typography.bodySmall
                )
                entries.forEach { paper ->
                    CheckRow(
                        checked = paper.id !in unticked,
                        title = paper.displayName,
                        subtitle = if (paper.memoPageCount > 0) "With memo" else "No memo",
                        onToggle = {
                            unticked = if (paper.id in unticked) unticked - paper.id else unticked + paper.id
                        }
                    )
                }
                PaperFolderPickerSection(
                    folders = folders,
                    selectedFolderId = chosenFolder,
                    onSelectFolder = { folderId = it },
                    onCreateFolder = onCreateFolder,
                    title = "Which folder?",
                    testTagPrefix = "ai_save_prompt_folder",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = chosenFolder != null && chosenIds.isNotEmpty(),
                onClick = {
                    val target = chosenFolder ?: return@TextButton
                    onSave(jobId, chosenIds, target) { saved ->
                        val message = if (saved == chosenIds.size) {
                            "Saved to Papers"
                        } else {
                            "Saved $saved of ${chosenIds.size}. The rest are already in Papers or couldn't be saved."
                        }
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                    // Unticked papers count as answered for this moment too.
                    markAnswered()
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = { markAnswered() }) { Text("Not now") }
        }
    )
}
