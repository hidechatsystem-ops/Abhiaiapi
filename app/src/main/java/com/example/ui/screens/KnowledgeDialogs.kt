package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFolderUpload
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.KnowledgeAnalyzer
import com.example.data.KnowledgeEntryEntity
import com.example.data.KnowledgeEntryType
import com.example.data.KnowledgeFileEntity
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricMagenta
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonPurple

@Composable
fun KnowledgeActionsSheetContent(
    onUploadFolder: () -> Unit,
    onUploadFiles: () -> Unit,
    onPasteImport: () -> Unit,
    onAddManualEntry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Knowledge Center",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Add documents, folders, or Q&A pairs for ABHI AI to index and cite.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))

        ActionOptionRow(
            icon = Icons.Outlined.DriveFolderUpload,
            title = stringResource(R.string.kb_upload_folder),
            subtitle = "Recursively import PDF, TXT, DOCX, JSON & CSV",
            accent = NeonPurple,
            testTag = "action_upload_folder",
            onClick = onUploadFolder
        )
        ActionOptionRow(
            icon = Icons.Outlined.UploadFile,
            title = stringResource(R.string.kb_upload_files),
            subtitle = "Select multiple documents at once",
            accent = ElectricMagenta,
            testTag = "action_upload_files",
            onClick = onUploadFiles
        )
        ActionOptionRow(
            icon = Icons.Outlined.Description,
            title = stringResource(R.string.kb_import_paste),
            subtitle = "Paste Q:/A: blocks, 'Q | A' lines, or JSON array",
            accent = ElectricCyan,
            testTag = "action_paste_import",
            onClick = onPasteImport
        )
        ActionOptionRow(
            icon = Icons.Outlined.PostAdd,
            title = stringResource(R.string.kb_add_entry),
            subtitle = "Create a single fact or custom answer",
            accent = MaterialTheme.colorScheme.primary,
            testTag = "action_add_manual",
            onClick = onAddManualEntry
        )
    }
}

@Composable
private fun ActionOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun PasteImportDialog(
    onDismiss: () -> Unit,
    onImport: (rawText: String, topic: String, sourceLabel: String) -> Unit,
) {
    var rawText by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf("Imported") }
    var sourceLabel by rememberSaveable { mutableStateOf("Pasted Q&A") }

    val parsedCount by remember(rawText) {
        derivedStateOf {
            KnowledgeAnalyzer.parsePastedKnowledge(rawText, topic).size
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.kb_import_paste)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Paste Q: / A: blocks, 'Question | Answer' lines, or a JSON array.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = topic,
                        onValueChange = { topic = it },
                        label = { Text("Topic") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sourceLabel,
                        onValueChange = { sourceLabel = it },
                        label = { Text("Source") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    placeholder = {
                        Text(
                            "Q: Office hours?\nA: 9 AM to 6 PM IST.\n\nSupport | support@example.com",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    minLines = 6,
                    maxLines = 10,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_import_input")
                )
                if (rawText.isNotBlank()) {
                    Surface(
                        color = if (parsedCount > 0) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (parsedCount > 0) "Detected $parsedCount Q&A pair(s) ready to import"
                            else "No Q&A pairs detected yet",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (parsedCount > 0) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(rawText, topic, sourceLabel) },
                enabled = parsedCount > 0,
                modifier = Modifier.testTag("paste_import_confirm_button")
            ) {
                Text(stringResource(R.string.kb_import))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.kb_cancel))
            }
        }
    )
}

@Composable
fun KnowledgeEntryDialog(
    existing: KnowledgeEntryEntity?,
    onDismiss: () -> Unit,
    onSave: (question: String, answer: String, topic: String, entryType: String) -> Unit,
) {
    var question by rememberSaveable { mutableStateOf(existing?.questionOrTopic.orEmpty()) }
    var answer by rememberSaveable { mutableStateOf(existing?.answerOrFact.orEmpty()) }
    var topic by rememberSaveable { mutableStateOf(existing?.topic ?: "General") }
    var entryType by rememberSaveable { mutableStateOf(existing?.entryType ?: KnowledgeEntryType.FACT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (existing == null) R.string.kb_add_entry else R.string.kb_edit_entry
                )
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = entryType == KnowledgeEntryType.FACT,
                        onClick = { entryType = KnowledgeEntryType.FACT },
                        label = { Text("Fact") }
                    )
                    FilterChip(
                        selected = entryType == KnowledgeEntryType.QA,
                        onClick = { entryType = KnowledgeEntryType.QA },
                        label = { Text("Q&A") }
                    )
                }
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    label = { Text(stringResource(R.string.kb_topic_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text(stringResource(R.string.kb_question_label)) },
                    placeholder = { Text("e.g., Abhishek Kumar kya karte hain?") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("kb_dialog_question_input")
                )
                OutlinedTextField(
                    value = answer,
                    onValueChange = { answer = it },
                    label = { Text(stringResource(R.string.kb_answer_label)) },
                    placeholder = { Text("Exact fact or reply ABHI AI should use") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("kb_dialog_answer_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(question, answer, topic, entryType) },
                enabled = question.isNotBlank() && answer.isNotBlank(),
                modifier = Modifier.testTag("kb_dialog_save_button")
            ) {
                Text(stringResource(R.string.kb_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.kb_cancel))
            }
        }
    )
}

@Composable
fun FileTextPreviewDialog(
    file: KnowledgeFileEntity,
    onDismiss: () -> Unit,
    onReanalyze: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = NeonPurple,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Path: ${file.relativePath}\nHash: ${file.contentHash.take(12)}… • ${file.extractedCharCount} chars",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (file.topicSummary.isNotBlank()) {
                    Text(
                        text = "Topics: ${file.topicSummary}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (!file.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = file.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = file.extractedText.take(4000)
                            .ifBlank { "No extracted text preview available." },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onReanalyze()
                }
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.kb_reanalyze))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cd_close))
            }
        }
    )
}
