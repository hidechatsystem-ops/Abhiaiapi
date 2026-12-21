package com.example.ui.screens.developer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ApiKeyRecord
import com.example.data.DeveloperDataState
import com.example.ui.theme.GlowLilac
import com.example.ui.theme.NeonBorderPurple
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.SignalErrorDark
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MyApiKeysSection(
    keysState: DeveloperDataState<List<ApiKeyRecord>>,
    busyKeyId: String?,
    onCreateNewKey: () -> Unit,
    onRevokeKey: (ApiKeyRecord) -> Unit,
    onRegenerateKey: (ApiKeyRecord) -> Unit,
    onViewUsage: (ApiKeyRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingRevoke by remember { mutableStateOf<ApiKeyRecord?>(null) }
    var pendingRegenerate by remember { mutableStateOf<ApiKeyRecord?>(null) }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "My API Keys",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Button(
                onClick = onCreateNewKey,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple, contentColor = Color.White),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("my_keys_create_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("New Key")
            }
        }

        when (keysState) {
            is DeveloperDataState.Loading -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                ) {
                    CircularProgressIndicator(color = NeonPurple)
                }
            }

            is DeveloperDataState.Error -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = keysState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            is DeveloperDataState.Success -> {
                if (keysState.data.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, NeonBorderPurple.copy(alpha = 0.5f), RoundedCornerShape(20.dp)),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = GlowLilac,
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = "No API keys created yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Generate your first abhi_live_ key to connect apps or test in the Playground.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    keysState.data.forEach { key ->
                        ApiKeyCard(
                            keyRecord = key,
                            isBusy = busyKeyId == key.id,
                            onRevoke = { pendingRevoke = key },
                            onRegenerate = { pendingRegenerate = key },
                            onViewUsage = { onViewUsage(key) },
                        )
                    }
                }
            }
        }
    }

    pendingRevoke?.let { key ->
        AlertDialog(
            onDismissRequest = { pendingRevoke = null },
            title = { Text("Revoke \"${key.name}\"?") },
            text = {
                Text("This action is permanent. The key will immediately stop working for all API requests.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRevokeKey(key)
                        pendingRevoke = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalErrorDark, contentColor = Color.Black),
                ) { Text("Revoke Key") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRevoke = null }) { Text("Cancel") }
            },
        )
    }

    pendingRegenerate?.let { key ->
        AlertDialog(
            onDismissRequest = { pendingRegenerate = null },
            title = { Text("Regenerate \"${key.name}\"?") },
            text = {
                Text("The existing key will be immediately revoked and a brand-new abhi_live_ secret will be shown once.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRegenerateKey(key)
                        pendingRegenerate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPurple, contentColor = Color.White),
                ) { Text("Regenerate") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRegenerate = null }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApiKeyCard(
    keyRecord: ApiKeyRecord,
    isBusy: Boolean,
    onRevoke: () -> Unit,
    onRegenerate: () -> Unit,
    onViewUsage: () -> Unit,
) {
    val statusColor = if (keyRecord.active) OnlineGreen else SignalErrorDark
    val statusLabel = if (keyRecord.active) "Active" else "Revoked"

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (keyRecord.active) NeonBorderPurple.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(18.dp),
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = keyRecord.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (keyRecord.description.isNotBlank()) {
                        Text(
                            text = keyRecord.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(statusColor.copy(alpha = 0.16f))
                        .border(1.dp, statusColor.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                    )
                }
            }

            Text(
                text = keyRecord.maskedKey,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = GlowLilac,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MetaItem("Created", formatShortDate(keyRecord.createdAt?.toDate()?.time))
                MetaItem("Requests", keyRecord.totalRequests.toString())
                MetaItem("Last Used", formatShortDate(keyRecord.lastUsedAt?.toDate()?.time))
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onViewUsage,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Rounded.BarChart, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Usage")
                }

                OutlinedButton(
                    onClick = onRegenerate,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Rounded.Autorenew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Regenerate")
                }

                if (keyRecord.active) {
                    OutlinedButton(
                        onClick = onRevoke,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Block, contentDescription = null, tint = SignalErrorDark, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Revoke", color = SignalErrorDark)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaItem(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

internal fun formatShortDate(epochMs: Long?): String {
    if (epochMs == null || epochMs <= 0L) return "Never"
    val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.US)
    return fmt.format(Date(epochMs))
}
