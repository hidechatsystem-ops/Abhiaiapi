package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOutUser
import com.example.data.DeveloperDataState
import com.example.ui.AbhiViewModel
import com.example.ui.ChatStreamState
import com.example.ui.DeveloperViewModel
import com.example.ui.PendingAttachment
import com.example.ui.QuickCheckState
import com.example.ui.components.GlowingKeyIcon
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.KnowledgeScreen
import com.example.ui.screens.developer.ApiDashboardScreen
import com.example.ui.theme.AbhiAiTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

enum class AbhiTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    CHAT(
        labelRes = R.string.nav_chat,
        selectedIcon = Icons.Rounded.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline,
        testTag = "nav_tab_chat"
    ),
    KNOWLEDGE(
        labelRes = R.string.nav_knowledge,
        selectedIcon = Icons.Rounded.MenuBook,
        unselectedIcon = Icons.Outlined.MenuBook,
        testTag = "nav_tab_knowledge"
    ),
    DEVELOPER(
        labelRes = R.string.nav_developer,
        selectedIcon = Icons.Rounded.Key,
        unselectedIcon = Icons.Rounded.Key,
        testTag = "nav_tab_developer"
    ),
    ABOUT(
        labelRes = R.string.nav_studio,
        selectedIcon = Icons.Rounded.Info,
        unselectedIcon = Icons.Outlined.Info,
        testTag = "nav_tab_about"
    ),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // REQUIRED: Configure Firebase App Check with launch intent before UI, ViewModels, or AI calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val viewModel: AbhiViewModel = viewModel()
            val persona by viewModel.personaConfig.collectAsStateWithLifecycle()

            val darkTheme = when (persona.themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> isSystemInDarkTheme()
            }

            AbhiAiTheme(darkTheme = darkTheme) {
                AbhiAiApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun AbhiAiApp(viewModel: AbhiViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentTab by rememberSaveable { mutableStateOf(AbhiTab.CHAT) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    val snackbarHostState = remember { SnackbarHostState() }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onUnauthenticated = {},
        )
    }

    val persona by viewModel.personaConfig.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val knowledgeEntries by viewModel.knowledgeEntries.collectAsStateWithLifecycle()
    val knowledgeFiles by viewModel.knowledgeFiles.collectAsStateWithLifecycle()
    val chunkCount by viewModel.chunkCount.collectAsStateWithLifecycle()
    val uploadProgress by viewModel.uploadProgress.collectAsStateWithLifecycle()
    val streamState by viewModel.streamState.collectAsStateWithLifecycle()
    val quickCheckState by viewModel.quickCheckState.collectAsStateWithLifecycle()
    val pendingAttachment by viewModel.pendingAttachment.collectAsStateWithLifecycle()
    val speakingMessageId by viewModel.speakingMessageId.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Back gesture from secondary tabs returns to Chat
    BackHandler(enabled = currentTab != AbhiTab.CHAT) {
        currentTab = AbhiTab.CHAT
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        if (useRail) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        AbhiTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    if (tab == AbhiTab.DEVELOPER) {
                                        GlowingKeyIcon(
                                            selected = selected,
                                            contentDescription = stringResource(tab.labelRes),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    }
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        TabContent(
                            currentTab = currentTab,
                            currentUserUid = currentUser?.uid,
                            currentUserEmail = currentUser?.email,
                            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                            onSignOut = {
                                signOutUser(credentialManager, scope) {
                                    viewModel.updateCloudKnowledgeSnapshot(emptyList())
                                    currentUser = null
                                }
                            },
                            onShowSnackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                            persona = persona,
                            conversations = conversations,
                            activeConversationId = activeConversationId,
                            messages = messages,
                            knowledgeEntries = knowledgeEntries,
                            knowledgeFiles = knowledgeFiles,
                            chunkCount = chunkCount,
                            uploadProgress = uploadProgress,
                            streamState = streamState,
                            quickCheckState = quickCheckState,
                            pendingAttachment = pendingAttachment,
                            speakingMessageId = speakingMessageId,
                            viewModel = viewModel
                        )
                    }
                }
            }
        } else {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.statusBars,
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        AbhiTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    if (tab == AbhiTab.DEVELOPER) {
                                        GlowingKeyIcon(
                                            selected = selected,
                                            contentDescription = stringResource(tab.labelRes),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    }
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    TabContent(
                        currentTab = currentTab,
                        currentUserUid = currentUser?.uid,
                        currentUserEmail = currentUser?.email,
                        onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                        onSignOut = {
                            signOutUser(credentialManager, scope) {
                                viewModel.updateCloudKnowledgeSnapshot(emptyList())
                                currentUser = null
                            }
                        },
                        onShowSnackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                        persona = persona,
                        conversations = conversations,
                        activeConversationId = activeConversationId,
                        messages = messages,
                        knowledgeEntries = knowledgeEntries,
                        knowledgeFiles = knowledgeFiles,
                        chunkCount = chunkCount,
                        uploadProgress = uploadProgress,
                        streamState = streamState,
                        quickCheckState = quickCheckState,
                        pendingAttachment = pendingAttachment,
                        speakingMessageId = speakingMessageId,
                        viewModel = viewModel
                    )
                }
            }
        }
    }
}

@Composable
private fun TabContent(
    currentTab: AbhiTab,
    currentUserUid: String?,
    currentUserEmail: String?,
    onAuthSuccess: () -> Unit,
    onSignOut: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    persona: com.example.data.PersonaConfigEntity,
    conversations: List<com.example.data.ConversationEntity>,
    activeConversationId: Long?,
    messages: List<com.example.data.MessageEntity>,
    knowledgeEntries: List<com.example.data.KnowledgeEntryEntity>,
    knowledgeFiles: List<com.example.data.KnowledgeFileEntity>,
    chunkCount: Int,
    uploadProgress: com.example.data.UploadProgressSnapshot,
    streamState: ChatStreamState,
    quickCheckState: QuickCheckState,
    pendingAttachment: PendingAttachment?,
    speakingMessageId: Long?,
    viewModel: AbhiViewModel
) {
    // Keep cloud knowledge synced into the shared chatbox engine whenever signed in
    if (currentUserUid != null) {
        val context = LocalContext.current
        key(currentUserUid) {
            val devViewModel: DeveloperViewModel = viewModel(
                key = currentUserUid,
                factory = DeveloperViewModel.provideFactory(context, currentUserUid),
            )
            val cloudKnowledgeState by devViewModel.cloudKnowledgeState.collectAsStateWithLifecycle()
            val devSettings by devViewModel.settingsState.collectAsStateWithLifecycle()

            LaunchedEffect(cloudKnowledgeState, devSettings.useCloudKnowledge) {
                val docs = if (devSettings.useCloudKnowledge) {
                    (cloudKnowledgeState as? DeveloperDataState.Success)?.data.orEmpty()
                } else {
                    emptyList()
                }
                viewModel.updateCloudKnowledgeSnapshot(docs)
            }

            LaunchedEffect(Unit) {
                devViewModel.events.collect { msg -> onShowSnackbar(msg) }
            }

            TabCrossfadeBody(
                currentTab = currentTab,
                currentUserEmail = currentUserEmail,
                devViewModel = devViewModel,
                onAuthSuccess = onAuthSuccess,
                onSignOut = onSignOut,
                onShowSnackbar = onShowSnackbar,
                persona = persona,
                conversations = conversations,
                activeConversationId = activeConversationId,
                messages = messages,
                knowledgeEntries = knowledgeEntries,
                knowledgeFiles = knowledgeFiles,
                chunkCount = chunkCount,
                uploadProgress = uploadProgress,
                streamState = streamState,
                quickCheckState = quickCheckState,
                pendingAttachment = pendingAttachment,
                speakingMessageId = speakingMessageId,
                viewModel = viewModel,
            )
        }
    } else {
        TabCrossfadeBody(
            currentTab = currentTab,
            currentUserEmail = null,
            devViewModel = null,
            onAuthSuccess = onAuthSuccess,
            onSignOut = onSignOut,
            onShowSnackbar = onShowSnackbar,
            persona = persona,
            conversations = conversations,
            activeConversationId = activeConversationId,
            messages = messages,
            knowledgeEntries = knowledgeEntries,
            knowledgeFiles = knowledgeFiles,
            chunkCount = chunkCount,
            uploadProgress = uploadProgress,
            streamState = streamState,
            quickCheckState = quickCheckState,
            pendingAttachment = pendingAttachment,
            speakingMessageId = speakingMessageId,
            viewModel = viewModel,
        )
    }
}

@Composable
private fun TabCrossfadeBody(
    currentTab: AbhiTab,
    currentUserEmail: String?,
    devViewModel: DeveloperViewModel?,
    onAuthSuccess: () -> Unit,
    onSignOut: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    persona: com.example.data.PersonaConfigEntity,
    conversations: List<com.example.data.ConversationEntity>,
    activeConversationId: Long?,
    messages: List<com.example.data.MessageEntity>,
    knowledgeEntries: List<com.example.data.KnowledgeEntryEntity>,
    knowledgeFiles: List<com.example.data.KnowledgeFileEntity>,
    chunkCount: Int,
    uploadProgress: com.example.data.UploadProgressSnapshot,
    streamState: ChatStreamState,
    quickCheckState: QuickCheckState,
    pendingAttachment: PendingAttachment?,
    speakingMessageId: Long?,
    viewModel: AbhiViewModel,
) {
    Crossfade(targetState = currentTab, label = "tab_crossfade") { tab ->
        when (tab) {
            AbhiTab.CHAT -> ChatScreen(
                persona = persona,
                messages = messages,
                conversations = conversations,
                activeConversationId = activeConversationId,
                streamState = streamState,
                pendingAttachment = pendingAttachment,
                speakingMessageId = speakingMessageId,
                onSend = viewModel::sendMessage,
                onStop = viewModel::stopGeneration,
                onRetry = viewModel::retryLastFailedPrompt,
                onDismissError = viewModel::dismissError,
                onNewChat = viewModel::startNewChat,
                onSelectConversation = viewModel::selectConversation,
                onDeleteConversation = viewModel::deleteConversation,
                onAttachImage = viewModel::attachImage,
                onClearAttachment = viewModel::clearAttachment,
                onToggleSpeak = viewModel::toggleSpeak,
            )

            AbhiTab.KNOWLEDGE -> KnowledgeScreen(
                persona = persona,
                entries = knowledgeEntries,
                files = knowledgeFiles,
                chunkCount = chunkCount,
                uploadProgress = uploadProgress,
                onUploadFolder = viewModel::uploadFolder,
                onUploadFiles = viewModel::uploadFiles,
                onCancelUpload = viewModel::cancelUpload,
                onReanalyzeFile = viewModel::reanalyzeFile,
                onDeleteFile = viewModel::deleteKnowledgeFile,
                onImportPastedKnowledge = viewModel::importPastedKnowledge,
                onSavePersona = viewModel::savePersona,
                onResetPersona = viewModel::resetPersona,
                onSaveEntry = viewModel::saveKnowledgeEntry,
                onToggleEntry = viewModel::toggleKnowledgeEntry,
                onDeleteEntry = viewModel::deleteKnowledgeEntry,
            )

            AbhiTab.DEVELOPER -> {
                if (devViewModel == null) {
                    AuthScreen(onAuthSuccess = onAuthSuccess)
                } else {
                    val stats by devViewModel.overviewStats.collectAsStateWithLifecycle()
                    val keysState by devViewModel.apiKeysState.collectAsStateWithLifecycle()
                    val usageState by devViewModel.apiUsageState.collectAsStateWithLifecycle()
                    val cloudState by devViewModel.cloudKnowledgeState.collectAsStateWithLifecycle()
                    val settings by devViewModel.settingsState.collectAsStateWithLifecycle()
                    val revealedKey by devViewModel.revealedKey.collectAsStateWithLifecycle()
                    val isCreating by devViewModel.isCreatingKey.collectAsStateWithLifecycle()
                    val busyKeyId by devViewModel.busyKeyId.collectAsStateWithLifecycle()
                    val isSyncing by devViewModel.isSyncingKnowledge.collectAsStateWithLifecycle()
                    val pgRunning by devViewModel.playgroundRunning.collectAsStateWithLifecycle()
                    val pgPartial by devViewModel.playgroundPartialAnswer.collectAsStateWithLifecycle()
                    val pgResult by devViewModel.playgroundResult.collectAsStateWithLifecycle()
                    val usageFilter by devViewModel.selectedUsageKeyFilter.collectAsStateWithLifecycle()
                    val context = LocalContext.current
                    val coroutineScope = rememberCoroutineScope()

                    ApiDashboardScreen(
                        userEmail = currentUserEmail,
                        stats = stats,
                        keysState = keysState,
                        usageState = usageState,
                        cloudKnowledgeState = cloudState,
                        settings = settings,
                        revealedKey = revealedKey,
                        isCreatingKey = isCreating,
                        busyKeyId = busyKeyId,
                        isSyncingKnowledge = isSyncing,
                        localEntryCount = knowledgeEntries.size,
                        playgroundRunning = pgRunning,
                        playgroundPartialAnswer = pgPartial,
                        playgroundResult = pgResult,
                        selectedUsageKeyFilter = usageFilter,
                        onCreateKey = devViewModel::createApiKey,
                        onDismissRevealedKey = devViewModel::clearRevealedKey,
                        onRevokeKey = devViewModel::revokeApiKey,
                        onRegenerateKey = devViewModel::regenerateApiKey,
                        onSelectUsageFilter = devViewModel::setUsageKeyFilter,
                        onRunPlayground = { apiKey, msg, convId ->
                            coroutineScope.launch {
                                val db = com.example.data.AbhiDatabase.getInstance(context)
                                val chunks = db.abhiDao().getAllKnowledgeChunks()
                                devViewModel.executePlaygroundRequest(
                                    rawApiKey = apiKey,
                                    message = msg,
                                    conversationIdInput = convId,
                                    persona = persona,
                                    localEntries = knowledgeEntries,
                                    localChunks = chunks,
                                )
                            }
                        },
                        onSaveSettings = devViewModel::saveDeveloperSettings,
                        onSyncLocalKnowledge = { devViewModel.syncLocalKnowledgeToCloud(knowledgeEntries) },
                        onDeleteCloudDoc = devViewModel::deleteCloudKnowledgeDoc,
                        onSignOut = onSignOut,
                        onSnackbarFeedback = onShowSnackbar,
                    )
                }
            }

            AbhiTab.ABOUT -> AboutScreen(
                persona = persona,
                activeFactsCount = knowledgeEntries.count { it.isEnabled },
                quickCheckState = quickCheckState,
                onRunQuickCheck = viewModel::runQuickPersonaCheck,
                onUpdateLanguageHint = viewModel::updateLanguageHint,
                onUpdateFastMode = viewModel::updateFastMode,
                onUpdateThemeMode = viewModel::updateThemeMode,
                onClearAllHistory = viewModel::clearAllConversations,
            )
        }
    }
}
