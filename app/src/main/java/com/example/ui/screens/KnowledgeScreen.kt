package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.KnowledgeEntryEntity
import com.example.data.KnowledgeEntryType
import com.example.data.KnowledgeFileEntity
import com.example.data.KnowledgeFileManager
import com.example.data.KnowledgeFileStatus
import com.example.data.PersonaConfigEntity
import com.example.data.UploadProgressSnapshot
import com.example.ui.components.FileStatusPill
import com.example.ui.components.FileTypeBadge
import com.example.ui.components.GlowingPlusButton
import com.example.ui.components.NeonStatTile
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricMagenta
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.WarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeScreen(
    persona: PersonaConfigEntity,
    entries: List<KnowledgeEntryEntity>,
    files: List<KnowledgeFileEntity>,
    chunkCount: Int,
    uploadProgress: UploadProgressSnapshot,
    onUploadFolder: (Uri) -> Unit,
    onUploadFiles: (List<Uri>) -> Unit,
    onCancelUpload: () -> Unit,
    onReanalyzeFile: (KnowledgeFileEntity) -> Unit,
    onDeleteFile: (KnowledgeFileEntity) -> Unit,
    onImportPastedKnowledge: (String, String, String) -> Unit,
    onSavePersona: (String, String, String, String) -> Unit,
    onResetPersona: () -> Unit,
    onSaveEntry: (KnowledgeEntryEntity?, String, String, String, String) -> Unit,
    onToggleEntry: (KnowledgeEntryEntity) -> Unit,
    onDeleteEntry: (KnowledgeEntryEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSection by rememberSaveable { mutableStateOf("ENTRIES") } // ENTRIES or FILES
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFilter by rememberSaveable { mutableStateOf("ALL") }

    var showActionsSheet by rememberSaveable { mutableStateOf(false) }
    var showPasteDialog by rememberSaveable { mutableStateOf(false) }
    var showEntryDialog by rememberSaveable { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<KnowledgeEntryEntity?>(null) }
    var previewFile by remember { mutableStateOf<KnowledgeFileEntity?>(null) }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            selectedSection = "FILES"
            onUploadFolder(treeUri)
        }
    }

    val multiFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            selectedSection = "FILES"
            onUploadFiles(uris)
        }
    }

    val duplicateCount = remember(entries, files) {
        entries.count { it.isDuplicate } + files.count { it.status == KnowledgeFileStatus.DUPLICATE }
    }

    val dynamicTopics = remember(entries) {
        entries.map { it.topic.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(8)
    }

    val filteredEntries by remember(entries, searchQuery, activeFilter) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            entries.filter { entry ->
                val matchesFilter = when (activeFilter) {
                    "ALL" -> true
                    "CORE" -> entry.isBuiltIn
                    "QA" -> entry.entryType == KnowledgeEntryType.QA
                    "FACT" -> entry.entryType == KnowledgeEntryType.FACT
                    "DUP" -> entry.isDuplicate
                    else -> entry.topic.equals(activeFilter, ignoreCase = true)
                }
                val matchesSearch = q.isEmpty() ||
                    entry.questionOrTopic.lowercase().contains(q) ||
                    entry.answerOrFact.lowercase().contains(q) ||
                    entry.topic.lowercase().contains(q) ||
                    entry.sourceFileName.orEmpty().lowercase().contains(q)
                matchesFilter && matchesSearch
            }
        }
    }

    val filteredFiles by remember(files, searchQuery) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) files
            else files.filter {
                it.displayName.lowercase().contains(q) ||
                    it.folderName.lowercase().contains(q) ||
                    it.topicSummary.lowercase().contains(q)
            }
        }
    }

    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.background,
            NeonPurple.copy(alpha = 0.06f),
            MaterialTheme.colorScheme.background,
        )
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
        ) {
            // Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.kb_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.kb_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Stats Strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeonStatTile(
                        label = "Files",
                        value = files.count { it.status != KnowledgeFileStatus.DUPLICATE }.toString(),
                        accent = NeonPurple,
                        modifier = Modifier.weight(1f)
                    )
                    NeonStatTile(
                        label = "Entries",
                        value = entries.count { !it.isDuplicate }.toString(),
                        accent = ElectricMagenta,
                        modifier = Modifier.weight(1f)
                    )
                    NeonStatTile(
                        label = "Chunks",
                        value = chunkCount.toString(),
                        accent = ElectricCyan,
                        modifier = Modifier.weight(1f)
                    )
                    NeonStatTile(
                        label = "Dupes",
                        value = duplicateCount.toString(),
                        accent = WarningAmber,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Active Upload / Analysis Banner
            if (uploadProgress.isActive) {
                item {
                    UploadProgressBanner(
                        snapshot = uploadProgress,
                        onCancel = onCancelUpload
                    )
                }
            }

            // Segmented Switcher: Entries | Files
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SegmentButton(
                            label = "${stringResource(R.string.kb_tab_entries)} (${entries.size})",
                            selected = selectedSection == "ENTRIES",
                            testTag = "kb_segment_entries",
                            onClick = { selectedSection = "ENTRIES" },
                            modifier = Modifier.weight(1f)
                        )
                        SegmentButton(
                            label = "${stringResource(R.string.kb_tab_files)} (${files.size})",
                            selected = selectedSection == "FILES",
                            testTag = "kb_segment_files",
                            onClick = { selectedSection = "FILES" },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.kb_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("kb_search_input")
                )
            }

            if (selectedSection == "ENTRIES") {
                // Core Identity Editor Card
                item {
                    CorePersonaCard(
                        persona = persona,
                        onSave = onSavePersona,
                        onReset = onResetPersona
                    )
                }

                // Filter chips
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val fixed = listOf(
                            "ALL" to "All",
                            "CORE" to "Core",
                            "QA" to "Q&A",
                            "FACT" to "Facts",
                            "DUP" to "Duplicates",
                        )
                        fixed.forEach { (key, label) ->
                            FilterChip(
                                selected = activeFilter == key,
                                onClick = { activeFilter = key },
                                label = { Text(label) }
                            )
                        }
                        dynamicTopics.forEach { topic ->
                            if (fixed.none { it.second.equals(topic, true) }) {
                                FilterChip(
                                    selected = activeFilter.equals(topic, true),
                                    onClick = { activeFilter = topic },
                                    label = { Text(topic) }
                                )
                            }
                        }
                    }
                }

                if (filteredEntries.isEmpty()) {
                    item {
                        EmptyKnowledgePlaceholder(
                            icon = Icons.Outlined.MenuBook,
                            title = stringResource(R.string.kb_empty_title),
                            hint = stringResource(R.string.kb_empty_hint)
                        )
                    }
                } else {
                    items(filteredEntries, key = { "entry_${it.id}" }) { entry ->
                        KnowledgeEntryCard(
                            entry = entry,
                            onToggle = { onToggleEntry(entry) },
                            onEdit = {
                                editingEntry = entry
                                showEntryDialog = true
                            },
                            onDelete = { onDeleteEntry(entry) }
                        )
                    }
                }
            } else {
                // FILES tab
                if (filteredFiles.isEmpty()) {
                    item {
                        EmptyKnowledgePlaceholder(
                            icon = Icons.Outlined.FolderOpen,
                            title = stringResource(R.string.kb_empty_files_title),
                            hint = stringResource(R.string.kb_empty_files_hint)
                        )
                    }
                } else {
                    items(filteredFiles, key = { "file_${it.id}" }) { file ->
                        KnowledgeFileCard(
                            file = file,
                            onPreview = { previewFile = file },
                            onReanalyze = { onReanalyzeFile(file) },
                            onDelete = { onDeleteFile(file) }
                        )
                    }
                }
            }
        }

        // Signature Glowing Purple + Button
        GlowingPlusButton(
            onClick = { showActionsSheet = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 8.dp)
        )
    }

    if (showActionsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showActionsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            KnowledgeActionsSheetContent(
                onUploadFolder = {
                    showActionsSheet = false
                    folderLauncher.launch(null)
                },
                onUploadFiles = {
                    showActionsSheet = false
                    multiFileLauncher.launch(KnowledgeFileManager.SUPPORTED_MIME_TYPES)
                },
                onPasteImport = {
                    showActionsSheet = false
                    showPasteDialog = true
                },
                onAddManualEntry = {
                    showActionsSheet = false
                    editingEntry = null
                    showEntryDialog = true
                }
            )
        }
    }

    if (showPasteDialog) {
        PasteImportDialog(
            onDismiss = { showPasteDialog = false },
            onImport = { raw, topic, source ->
                showPasteDialog = false
                onImportPastedKnowledge(raw, topic, source)
            }
        )
    }

    if (showEntryDialog) {
        KnowledgeEntryDialog(
            existing = editingEntry,
            onDismiss = { showEntryDialog = false },
            onSave = { q, a, t, type ->
                onSaveEntry(editingEntry, q, a, t, type)
                showEntryDialog = false
            }
        )
    }

    previewFile?.let { file ->
        FileTextPreviewDialog(
            file = file,
            onDismiss = { previewFile = null },
            onReanalyze = { onReanalyzeFile(file) }
        )
    }
}

@Composable
private fun SegmentButton(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        shape = RoundedCornerShape(14.dp),
        border = if (selected) BorderStroke(1.dp, NeonPurple.copy(alpha = 0.55f)) else null,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun UploadProgressBanner(
    snapshot: UploadProgressSnapshot,
    onCancel: () -> Unit,
) {
    val progress = if (snapshot.totalFiles > 0) {
        ((snapshot.completedFiles.toFloat() + 0.35f) / snapshot.totalFiles.toFloat()).coerceIn(0.08f, 0.98f)
    } else 0.25f

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${snapshot.stageLabel} (${snapshot.completedFiles + 1}/${snapshot.totalFiles})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = snapshot.currentFileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                color = NeonPurple,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
        }
    }
}

@Composable
private fun CorePersonaCard(
    persona: PersonaConfigEntity,
    onSave: (String, String, String, String) -> Unit,
    onReset: () -> Unit,
) {
    var name by rememberSaveable(persona.name) { mutableStateOf(persona.name) }
    var creator by rememberSaveable(persona.creator) { mutableStateOf(persona.creator) }
    var identity by rememberSaveable(persona.identity) { mutableStateOf(persona.identity) }
    var instructions by rememberSaveable(persona.instructions) { mutableStateOf(persona.instructions) }
    var expanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(persona.name, persona.creator, persona.identity, persona.instructions) {
        name = persona.name
        creator = persona.creator
        identity = persona.identity
        instructions = persona.instructions
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = NeonPurple,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.kb_persona_section),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${persona.name} • Created by ${persona.creator}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("toggle_persona_editor_button")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand"
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.kb_name_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("persona_name_input")
                    )
                    OutlinedTextField(
                        value = creator,
                        onValueChange = { creator = it },
                        label = { Text(stringResource(R.string.kb_creator_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("persona_creator_input")
                    )
                    OutlinedTextField(
                        value = identity,
                        onValueChange = { identity = it },
                        label = { Text(stringResource(R.string.kb_identity_label)) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("persona_identity_input")
                    )
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = { instructions = it },
                        label = { Text(stringResource(R.string.kb_instructions_label)) },
                        minLines = 4,
                        maxLines = 8,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("persona_instructions_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onReset,
                            modifier = Modifier.weight(1f).testTag("reset_persona_button")
                        ) {
                            Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.kb_reset_persona))
                        }
                        Button(
                            onClick = {
                                onSave(name, creator, identity, instructions)
                                expanded = false
                            },
                            modifier = Modifier.weight(1f).testTag("save_persona_button")
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.kb_save_persona))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KnowledgeEntryCard(
    entry: KnowledgeEntryEntity,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = if (entry.isEnabled) MaterialTheme.colorScheme.surface
        else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                entry.isDuplicate -> WarningAmber.copy(alpha = 0.45f)
                entry.isEnabled -> MaterialTheme.colorScheme.outlineVariant
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (entry.isBuiltIn) {
                        MicroBadge("CORE", NeonPurple)
                    } else if (entry.isDuplicate) {
                        MicroBadge("DUPE", WarningAmber)
                    } else if (entry.entryType == KnowledgeEntryType.QA) {
                        MicroBadge("Q&A", ElectricCyan)
                    } else if (entry.entryType == KnowledgeEntryType.TOPIC_SUMMARY) {
                        MicroBadge("SUMMARY", ElectricMagenta)
                    }
                    MicroBadge(entry.topic, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = entry.isEnabled,
                    onCheckedChange = { onToggle() },
                    modifier = Modifier.testTag("toggle_kb_${entry.id}")
                )
            }

            Text(
                text = entry.questionOrTopic,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (entry.isEnabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = entry.answerOrFact,
                style = MaterialTheme.typography.bodyMedium,
                color = if (entry.isEnabled) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
            if (!entry.sourceSnippet.isNullOrBlank()) {
                Text(
                    text = "“${entry.sourceSnippet}”",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.sourceFileName?.let { "Source: $it" } ?: "Knowledge Base",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_kb_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.kb_edit_entry),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_kb_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.kb_delete),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun KnowledgeFileCard(
    file: KnowledgeFileEntity,
    onPreview: () -> Unit,
    onReanalyze: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FileTypeBadge(extension = file.fileExtension)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.displayName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${file.folderName} • ${formatBytes(file.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FileStatusPill(status = file.status)
            }

            if (file.progress in 1..99) {
                LinearProgressIndicator(
                    progress = { file.progress / 100f },
                    color = NeonPurple,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }

            if (file.topicSummary.isNotBlank()) {
                Text(
                    text = "Topics: ${file.topicSummary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "${file.entryCount} entries • ${file.extractedCharCount} chars" +
                    if (file.duplicateCount > 0) " • ${file.duplicateCount} dupes skipped" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!file.errorMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = file.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmber,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onPreview) {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = stringResource(R.string.kb_preview_text),
                        tint = ElectricCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (file.status != KnowledgeFileStatus.DUPLICATE) {
                    IconButton(onClick = onReanalyze) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.kb_reanalyze),
                            tint = NeonPurple,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.kb_delete),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MicroBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun EmptyKnowledgePlaceholder(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    hint: String,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 36.dp, horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = NeonPurple.copy(alpha = 0.8f),
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}
