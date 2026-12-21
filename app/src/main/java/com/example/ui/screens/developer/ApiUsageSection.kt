package com.example.ui.screens.developer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ApiKeyRecord
import com.example.data.ApiUsageRecord
import com.example.data.DeveloperDataState
import com.example.ui.theme.GlowLilac
import com.example.ui.theme.NeonBorderPurple
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.SignalErrorDark
import com.example.ui.theme.WarningAmber

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApiUsageSection(
    usageState: DeveloperDataState<List<ApiUsageRecord>>,
    keys: List<ApiKeyRecord>,
    selectedKeyId: String?,
    onSelectKeyFilter: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = "API Usage",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Live telemetry from Firestore. Message prompts and raw API secrets are never logged.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (keys.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = selectedKeyId == null,
                    onClick = { onSelectKeyFilter(null) },
                    label = { Text("All Keys") },
                )
                keys.forEach { key ->
                    FilterChip(
                        selected = selectedKeyId == key.id,
                        onClick = { onSelectKeyFilter(key.id) },
                        label = { Text(key.name.take(18)) },
                    )
                }
            }
        }

        when (usageState) {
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
                        text = usageState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            is DeveloperDataState.Success -> {
                val filtered = if (selectedKeyId == null) {
                    usageState.data
                } else {
                    usageState.data.filter { it.keyId == selectedKeyId }
                }
                if (filtered.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, NeonBorderPurple.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Text(
                                text = "No API requests recorded yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Send a test request in the API Playground with a valid abhi_live_ key to record real usage.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    val okCount = filtered.count { it.success }
                    val avgLatency = if (filtered.isNotEmpty()) filtered.map { it.latencyMs }.average().toLong() else 0L
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        UsageSummaryPill("Requests", filtered.size.toString(), Modifier.weight(1f))
                        UsageSummaryPill("Succeeded", okCount.toString(), Modifier.weight(1f))
                        UsageSummaryPill("Avg Latency", "${avgLatency}ms", Modifier.weight(1f))
                    }

                    filtered.forEach { entry ->
                        UsageRowCard(entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageSummaryPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.border(1.dp, NeonBorderPurple.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = GlowLilac)
        }
    }
}

@Composable
private fun UsageRowCard(entry: ApiUsageRecord) {
    val badgeColor = when (entry.statusCode.toInt()) {
        in 200..299 -> OnlineGreen
        429 -> WarningAmber
        else -> SignalErrorDark
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(badgeColor.copy(alpha = 0.16f))
                    .border(1.dp, badgeColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = entry.statusCode.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.Bold,
                    color = badgeColor,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.keyName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${entry.endpoint} • ${entry.latencyMs}ms • ${entry.sourceCount} sources",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (entry.errorCode.isNotBlank()) {
                    Text(
                        text = entry.errorCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                    )
                }
            }
            Text(
                text = formatShortDate(entry.createdAt?.toDate()?.time),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
