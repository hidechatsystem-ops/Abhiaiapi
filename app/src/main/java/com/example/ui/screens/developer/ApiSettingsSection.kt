package com.example.ui.screens.developer

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CloudKnowledgeDoc
import com.example.data.DEFAULT_RATE_LIMIT_PER_MINUTE
import com.example.data.DeveloperDataState
import com.example.data.DeveloperSettings
import com.example.ui.theme.GlowLilac
import com.example.ui.theme.NeonBorderPurple
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.SignalErrorDark

@Composable
fun ApiSettingsSection(
    userEmail: String?,
    settings: DeveloperSettings,
    cloudKnowledgeState: DeveloperDataState<List<CloudKnowledgeDoc>>,
    isSyncingKnowledge: Boolean,
    localEntryCount: Int,
    onSaveSettings: (rateLimit: Int, useCloud: Boolean, useLocal: Boolean, customBaseUrl: String) -> Unit,
    onSyncLocalKnowledge: () -> Unit,
    onDeleteCloudDoc: (CloudKnowledgeDoc) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var rateLimit by remember(settings.rateLimitPerMinute) {
        mutableFloatStateOf(settings.rateLimitPerMinute.toFloat().coerceIn(1f, DEFAULT_RATE_LIMIT_PER_MINUTE.toFloat()))
    }
    var useCloud by remember(settings.useCloudKnowledge) { mutableStateOf(settings.useCloudKnowledge) }
    var useLocal by remember(settings.useLocalKnowledge) { mutableStateOf(settings.useLocalKnowledge) }
    var baseUrl by remember(settings.customApiBaseUrl) { mutableStateOf(settings.customApiBaseUrl) }

    LaunchedEffect(settings.updatedAt) {
        rateLimit = settings.rateLimitPerMinute.toFloat().coerceIn(1f, DEFAULT_RATE_LIMIT_PER_MINUTE.toFloat())
        useCloud = settings.useCloudKnowledge
        useLocal = settings.useLocalKnowledge
        baseUrl = settings.customApiBaseUrl
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = "API Settings",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NeonBorderPurple.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(18.dp),
            ) {
                Text("Engine & Rate Limits", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Column {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Rate limit per key", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${rateLimit.toInt()} req / min",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = GlowLilac,
                        )
                    }
                    Slider(
                        value = rateLimit,
                        onValueChange = { rateLimit = it },
                        valueRange = 1f..DEFAULT_RATE_LIMIT_PER_MINUTE.toFloat(),
                        steps = DEFAULT_RATE_LIMIT_PER_MINUTE - 2,
                    )
                }

                SettingsToggleRow(
                    title = "Use Cloud Knowledge (abhiKnowledge)",
                    subtitle = "Include Firestore-synced docs in Chat & API engine",
                    checked = useCloud,
                    onCheckedChange = { useCloud = it },
                )

                SettingsToggleRow(
                    title = "Use Local Knowledge Center",
                    subtitle = "Include uploaded PDF/TXT/DOCX/JSON/CSV chunks",
                    checked = useLocal,
                    onCheckedChange = { useLocal = it },
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it.take(240) },
                    label = { Text("Deployed API Base URL (optional)") },
                    placeholder = { Text("https://your-service.example.com") },
                    supportingText = { Text("Used inside API Documentation snippets when you deploy an external endpoint.") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Button(
                    onClick = {
                        onSaveSettings(rateLimit.toInt(), useCloud, useLocal, baseUrl.trim())
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPurple, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_developer_settings_button"),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Settings")
                }
            }
        }

        // Cloud Knowledge Sync Panel
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NeonBorderPurple.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(18.dp),
            ) {
                Text("Cloud Knowledge Sync", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val cloudDocs = (cloudKnowledgeState as? DeveloperDataState.Success)?.data.orEmpty()
                Text(
                    text = "${cloudDocs.size} documents in Firestore abhiKnowledge • $localEntryCount entries on this device",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedButton(
                    onClick = onSyncLocalKnowledge,
                    enabled = !isSyncingKnowledge,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sync_cloud_knowledge_button"),
                ) {
                    if (isSyncingKnowledge) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Syncing…")
                    } else {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync Local Knowledge to Cloud")
                    }
                }

                cloudDocs.take(5).forEach { doc ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(doc.topic, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDeleteCloudDoc(doc) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete cloud doc", tint = SignalErrorDark)
                        }
                    }
                }
            }
        }

        // Account Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(16.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Signed-in Developer", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = userEmail ?: "Google Account",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("developer_sign_out_button"),
                ) {
                    Icon(Icons.Rounded.Logout, contentDescription = null, tint = SignalErrorDark, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.dev_sign_out), color = SignalErrorDark)
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
