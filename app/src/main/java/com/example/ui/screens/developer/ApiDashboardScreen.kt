package com.example.ui.screens.developer

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ApiKeyRecord
import com.example.data.ApiPlaygroundResult
import com.example.data.ApiUsageRecord
import com.example.data.CloudKnowledgeDoc
import com.example.data.DashboardOverviewStats
import com.example.data.DeveloperDataState
import com.example.data.DeveloperSettings
import com.example.data.GeneratedApiKey
import com.example.ui.components.GlowingKeyIcon
import com.example.ui.theme.GlowLilac
import com.example.ui.theme.NeonBorderPurple
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.SignalErrorDark

enum class DeveloperSection(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Rounded.Dashboard),
    CREATE("Create API Key", Icons.Rounded.Add),
    MY_KEYS("My API Keys", Icons.Rounded.Key),
    USAGE("API Usage", Icons.Rounded.BarChart),
    DOCS("API Docs", Icons.Rounded.Code),
    PLAYGROUND("Playground", Icons.Rounded.PlayArrow),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

@Composable
fun ApiDashboardScreen(
    userEmail: String?,
    stats: DashboardOverviewStats,
    keysState: DeveloperDataState<List<ApiKeyRecord>>,
    usageState: DeveloperDataState<List<ApiUsageRecord>>,
    cloudKnowledgeState: DeveloperDataState<List<CloudKnowledgeDoc>>,
    settings: DeveloperSettings,
    revealedKey: GeneratedApiKey?,
    isCreatingKey: Boolean,
    busyKeyId: String?,
    isSyncingKnowledge: Boolean,
    localEntryCount: Int,
    playgroundRunning: Boolean,
    playgroundPartialAnswer: String,
    playgroundResult: ApiPlaygroundResult?,
    selectedUsageKeyFilter: String?,
    onCreateKey: (String, String) -> Unit,
    onDismissRevealedKey: () -> Unit,
    onRevokeKey: (ApiKeyRecord) -> Unit,
    onRegenerateKey: (ApiKeyRecord) -> Unit,
    onSelectUsageFilter: (String?) -> Unit,
    onRunPlayground: (apiKey: String, message: String, conversationId: String?) -> Unit,
    onSaveSettings: (Int, Boolean, Boolean, String) -> Unit,
    onSyncLocalKnowledge: () -> Unit,
    onDeleteCloudDoc: (CloudKnowledgeDoc) -> Unit,
    onSignOut: () -> Unit,
    onSnackbarFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeSection by rememberSaveable { mutableStateOf(DeveloperSection.OVERVIEW) }
    var playgroundKeyInput by rememberSaveable { mutableStateOf("") }

    // Ensure one-time revealed key is cleared when leaving the Developer Dashboard
    DisposableEffect(Unit) {
        onDispose { onDismissRevealedKey() }
    }

    val keysList = (keysState as? DeveloperDataState.Success)?.data.orEmpty()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp),
        ) {
            // Header Banner
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(NeonPurple.copy(alpha = 0.85f), NeonBorderPurple, GlowLilac.copy(alpha = 0.4f))
                        ),
                        shape = RoundedCornerShape(22.dp),
                    ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(18.dp),
                ) {
                    GlowingKeyIcon(
                        selected = true,
                        contentDescription = "ABHI AI API Developer Platform",
                        containerSize = 52.dp,
                        iconSize = 26.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dev_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.dev_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = GlowLilac,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // 7-Section Switcher Bar
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                DeveloperSection.entries.forEach { section ->
                    val selected = activeSection == section
                    FilterChip(
                        selected = selected,
                        onClick = { activeSection = section },
                        leadingIcon = {
                            Icon(
                                imageVector = section.icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(section.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonPurple.copy(alpha = 0.24f),
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                            selectedLeadingIconColor = GlowLilac,
                        ),
                        modifier = Modifier.testTag("dev_section_${section.name.lowercase()}"),
                    )
                }
            }

            Crossfade(targetState = activeSection, label = "dev_section_fade") { section ->
                when (section) {
                    DeveloperSection.OVERVIEW -> OverviewSection(
                        stats = stats,
                        keysState = keysState,
                        onNavigate = { activeSection = it },
                    )

                    DeveloperSection.CREATE -> CreateApiKeySection(
                        activeKeyCount = stats.activeKeys,
                        isCreating = isCreatingKey,
                        revealedKey = revealedKey,
                        onCreateKey = onCreateKey,
                        onDismissRevealedKey = onDismissRevealedKey,
                        onUseKeyInPlayground = { raw ->
                            playgroundKeyInput = raw
                            onDismissRevealedKey()
                            activeSection = DeveloperSection.PLAYGROUND
                        },
                        onCopiedFeedback = onSnackbarFeedback,
                    )

                    DeveloperSection.MY_KEYS -> MyApiKeysSection(
                        keysState = keysState,
                        busyKeyId = busyKeyId,
                        onCreateNewKey = { activeSection = DeveloperSection.CREATE },
                        onRevokeKey = onRevokeKey,
                        onRegenerateKey = { key ->
                            onRegenerateKey(key)
                            activeSection = DeveloperSection.CREATE
                        },
                        onViewUsage = { key ->
                            onSelectUsageFilter(key.id)
                            activeSection = DeveloperSection.USAGE
                        },
                    )

                    DeveloperSection.USAGE -> ApiUsageSection(
                        usageState = usageState,
                        keys = keysList,
                        selectedKeyId = selectedUsageKeyFilter,
                        onSelectKeyFilter = onSelectUsageFilter,
                    )

                    DeveloperSection.DOCS -> ApiDocumentationSection(
                        customApiBaseUrl = settings.customApiBaseUrl,
                        onCopiedFeedback = onSnackbarFeedback,
                    )

                    DeveloperSection.PLAYGROUND -> ApiPlaygroundSection(
                        apiKeyInput = playgroundKeyInput,
                        onApiKeyInputChange = { playgroundKeyInput = it },
                        isRunning = playgroundRunning,
                        partialAnswer = playgroundPartialAnswer,
                        result = playgroundResult,
                        onRunRequest = onRunPlayground,
                        onCopiedFeedback = onSnackbarFeedback,
                    )

                    DeveloperSection.SETTINGS -> ApiSettingsSection(
                        userEmail = userEmail,
                        settings = settings,
                        cloudKnowledgeState = cloudKnowledgeState,
                        isSyncingKnowledge = isSyncingKnowledge,
                        localEntryCount = localEntryCount,
                        onSaveSettings = onSaveSettings,
                        onSyncLocalKnowledge = onSyncLocalKnowledge,
                        onDeleteCloudDoc = onDeleteCloudDoc,
                        onSignOut = onSignOut,
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OverviewSection(
    stats: DashboardOverviewStats,
    keysState: DeveloperDataState<List<ApiKeyRecord>>,
    onNavigate: (DeveloperSection) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "Live Platform Overview",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        if (keysState is DeveloperDataState.Error) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = keysState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard("Total API Keys", stats.totalKeys.toString(), GlowLilac, Modifier.weight(1f))
            StatCard("Active Keys", stats.activeKeys.toString(), OnlineGreen, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard("Revoked Keys", stats.revokedKeys.toString(), SignalErrorDark, Modifier.weight(1f))
            StatCard("Total Requests", stats.totalRequests.toString(), GlowLilac, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard("Requests Today", stats.requestsToday.toString(), NeonPurple, Modifier.weight(1f))
            StatCard("Last API Usage", formatShortDate(stats.lastUsedAtMs), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { onNavigate(DeveloperSection.CREATE) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple, contentColor = Color.White),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("overview_create_key_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Create Key")
            }
            OutlinedButton(
                onClick = { onNavigate(DeveloperSection.PLAYGROUND) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("overview_open_playground_button"),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Playground")
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.border(1.dp, NeonBorderPurple.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
        }
    }
}
