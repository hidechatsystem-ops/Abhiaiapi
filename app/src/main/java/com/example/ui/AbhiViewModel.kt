package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AbhiAiService
import com.example.ai.KnowledgeAnalyzer
import com.example.data.AbhiDatabase
import com.example.data.AbhiRepository
import com.example.data.ConversationEntity
import com.example.data.ImageStorage
import com.example.data.KnowledgeEntryEntity
import com.example.data.KnowledgeEntryType
import com.example.data.KnowledgeFileEntity
import com.example.data.KnowledgeFileManager
import com.example.data.KnowledgeIngestionEngine
import com.example.data.KnowledgeRetriever
import com.example.data.MessageEntity
import com.example.data.CloudKnowledgeDoc
import com.example.data.PersonaConfigEntity
import com.example.data.UploadProgressSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private const val TAG = "AbhiViewModel"

sealed interface ChatStreamState {
    data object Idle : ChatStreamState
    data object Loading : ChatStreamState
    data class Streaming(val text: String) : ChatStreamState
    data class Error(val message: String, val retryPrompt: String) : ChatStreamState
}

sealed interface QuickCheckState {
    data object Idle : QuickCheckState
    data class Running(val question: String, val partialAnswer: String) : QuickCheckState
    data class Result(val question: String, val answer: String) : QuickCheckState
    data class Error(val question: String, val message: String) : QuickCheckState
}

data class PendingAttachment(
    val path: String,
    val bitmap: Bitmap,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AbhiViewModel(application: Application) : AndroidViewModel(application), TextToSpeech.OnInitListener {

    private val repository: AbhiRepository by lazy {
        val db = AbhiDatabase.getInstance(application)
        AbhiRepository(db.abhiDao())
    }
    private val aiService by lazy { AbhiAiService() }
    private val ingestionEngine by lazy {
        KnowledgeIngestionEngine(application, repository)
    }

    private val _activeConversationId = MutableStateFlow<Long?>(null)
    val activeConversationId: StateFlow<Long?> = _activeConversationId.asStateFlow()

    val conversations: StateFlow<List<ConversationEntity>> = repository.conversations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val knowledgeEntries: StateFlow<List<KnowledgeEntryEntity>> = repository.knowledgeEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val knowledgeFiles: StateFlow<List<KnowledgeFileEntity>> = repository.knowledgeFiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val chunkCount: StateFlow<Int> = repository.chunkCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val personaConfig: StateFlow<PersonaConfigEntity> = repository.personaConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PersonaConfigEntity.defaultConfig())

    val messages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { convId ->
            if (convId == null) flowOf(emptyList())
            else repository.observeMessages(convId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _streamState = MutableStateFlow<ChatStreamState>(ChatStreamState.Idle)
    val streamState: StateFlow<ChatStreamState> = _streamState.asStateFlow()

    private val _quickCheckState = MutableStateFlow<QuickCheckState>(QuickCheckState.Idle)
    val quickCheckState: StateFlow<QuickCheckState> = _quickCheckState.asStateFlow()

    private val _uploadProgress = MutableStateFlow(UploadProgressSnapshot())
    val uploadProgress: StateFlow<UploadProgressSnapshot> = _uploadProgress.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<PendingAttachment?>(null)
    val pendingAttachment: StateFlow<PendingAttachment?> = _pendingAttachment.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<Long?>(null)
    val speakingMessageId: StateFlow<Long?> = _speakingMessageId.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    @Volatile
    private var cloudKnowledgeSnapshot: List<CloudKnowledgeDoc> = emptyList()

    fun updateCloudKnowledgeSnapshot(docs: List<CloudKnowledgeDoc>) {
        cloudKnowledgeSnapshot = docs
    }

    private var activeGenerationJob: Job? = null
    private var activeQuickCheckJob: Job? = null
    private var activeIngestionJob: Job? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
        }
        try {
            tts = TextToSpeech(application, this)
        } catch (e: Exception) {
            Log.w(TAG, "TextToSpeech unavailable", e)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    _speakingMessageId.value = null
                }

                @Deprecated("Deprecated in API")
                override fun onError(utteranceId: String?) {
                    _speakingMessageId.value = null
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    _speakingMessageId.value = null
                }
            })
        }
    }

    fun toggleSpeak(messageId: Long, text: String) {
        val engine = tts ?: return
        if (!ttsReady) {
            viewModelScope.launch { _snackbarEvents.emit("Voice playback is initializing…") }
            return
        }
        if (_speakingMessageId.value == messageId) {
            engine.stop()
            _speakingMessageId.value = null
            return
        }
        engine.stop()
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val targetLocale = if (hasDevanagari) Locale("hi", "IN") else Locale("en", "IN")
        val langResult = engine.setLanguage(targetLocale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        val cleanText = text.replace(Regex("[*_`#]+"), "")
        _speakingMessageId.value = messageId
        engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            val saved = ImageStorage.saveScaledImage(getApplication(), uri)
            if (saved != null) {
                _pendingAttachment.value = PendingAttachment(path = saved.first, bitmap = saved.second)
            } else {
                _snackbarEvents.emit("Could not load the selected image.")
            }
        }
    }

    fun clearAttachment() {
        _pendingAttachment.value = null
    }

    fun startNewChat() {
        stopGeneration()
        _activeConversationId.value = null
        _streamState.value = ChatStreamState.Idle
        _pendingAttachment.value = null
    }

    fun selectConversation(conversationId: Long) {
        stopGeneration()
        _activeConversationId.value = conversationId
        _streamState.value = ChatStreamState.Idle
        _pendingAttachment.value = null
    }

    fun deleteConversation(conversationId: Long) {
        viewModelScope.launch {
            if (_activeConversationId.value == conversationId) {
                startNewChat()
            }
            repository.deleteConversation(conversationId)
        }
    }

    fun clearAllConversations() {
        viewModelScope.launch {
            startNewChat()
            repository.clearAllConversations()
            _snackbarEvents.emit("Chat history cleared")
        }
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        val current = _streamState.value
        if (current is ChatStreamState.Streaming && current.text.isNotBlank()) {
            val convId = _activeConversationId.value
            val partialText = current.text
            if (convId != null) {
                viewModelScope.launch {
                    repository.addMessage(convId, role = "model", content = partialText)
                }
            }
        }
        _streamState.value = ChatStreamState.Idle
    }

    fun dismissError() {
        if (_streamState.value is ChatStreamState.Error) {
            _streamState.value = ChatStreamState.Idle
        }
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val attachment = _pendingAttachment.value
        if (text.isEmpty() && attachment == null) return
        if (_streamState.value is ChatStreamState.Loading || _streamState.value is ChatStreamState.Streaming) {
            return
        }

        val prompt = text.ifBlank { "Please analyze this image." }
        _pendingAttachment.value = null
        _streamState.value = ChatStreamState.Loading

        activeGenerationJob = viewModelScope.launch {
            try {
                val convId = _activeConversationId.value ?: repository.createConversation(prompt).also {
                    _activeConversationId.value = it
                }

                val existingHistory = repository.getMessages(convId)
                    .takeLast(20)
                    .map { it.role to it.content }

                repository.addMessage(
                    conversationId = convId,
                    role = "user",
                    content = prompt,
                    imagePath = attachment?.path,
                )

                val allEntries = repository.getAllKnowledgeEntries()
                val allChunks = repository.getAllKnowledgeChunks()

                val replyResult = aiService.streamReply(
                    persona = personaConfig.value,
                    entries = allEntries,
                    chunks = allChunks,
                    cloudKnowledge = cloudKnowledgeSnapshot,
                    history = existingHistory,
                    userMessage = prompt,
                    attachedImage = attachment?.bitmap,
                    onChunk = { accumulated ->
                        _streamState.value = ChatStreamState.Streaming(accumulated)
                    }
                )

                if (replyResult.text.isNotBlank()) {
                    repository.addMessage(
                        conversationId = convId,
                        role = "model",
                        content = replyResult.text.trim(),
                        sources = replyResult.sources,
                    )
                    _streamState.value = ChatStreamState.Idle
                } else {
                    _streamState.value = ChatStreamState.Error(
                        message = "ABHI AI returned an empty response. Please try again.",
                        retryPrompt = prompt
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Streaming timed out after fallback attempt", e)
                _streamState.value = ChatStreamState.Error(
                    message = "Generation timed out. Please check your connection and try again.",
                    retryPrompt = prompt
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stream ABHI AI reply", e)
                _streamState.value = ChatStreamState.Error(
                    message = formatAiError(e, "Unable to reach ABHI AI right now."),
                    retryPrompt = prompt
                )
            } finally {
                activeGenerationJob = null
            }
        }
    }

    fun retryLastFailedPrompt() {
        val errorState = _streamState.value as? ChatStreamState.Error ?: return
        val prompt = errorState.retryPrompt
        _streamState.value = ChatStreamState.Loading

        activeGenerationJob = viewModelScope.launch {
            try {
                val convId = _activeConversationId.value ?: return@launch
                val messages = repository.getMessages(convId)
                val historyWithoutLatestPrompt = if (messages.lastOrNull()?.role == "user" &&
                    messages.lastOrNull()?.content == prompt
                ) {
                    messages.dropLast(1)
                } else {
                    messages
                }.takeLast(20).map { it.role to it.content }

                val replyResult = aiService.streamReply(
                    persona = personaConfig.value,
                    entries = repository.getAllKnowledgeEntries(),
                    chunks = repository.getAllKnowledgeChunks(),
                    cloudKnowledge = cloudKnowledgeSnapshot,
                    history = historyWithoutLatestPrompt,
                    userMessage = prompt,
                    onChunk = { accumulated ->
                        _streamState.value = ChatStreamState.Streaming(accumulated)
                    }
                )
                if (replyResult.text.isNotBlank()) {
                    repository.addMessage(
                        conversationId = convId,
                        role = "model",
                        content = replyResult.text.trim(),
                        sources = replyResult.sources,
                    )
                    _streamState.value = ChatStreamState.Idle
                } else {
                    _streamState.value = ChatStreamState.Error(
                        message = "ABHI AI returned an empty response.",
                        retryPrompt = prompt
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Retry timed out", e)
                _streamState.value = ChatStreamState.Error(
                    message = "Generation timed out. Please try again.",
                    retryPrompt = prompt
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Retry failed", e)
                _streamState.value = ChatStreamState.Error(
                    message = formatAiError(e, "Retry failed."),
                    retryPrompt = prompt
                )
            } finally {
                activeGenerationJob = null
            }
        }
    }

    fun runQuickPersonaCheck(question: String) {
        activeQuickCheckJob?.cancel()
        _quickCheckState.value = QuickCheckState.Running(question = question, partialAnswer = "")
        activeQuickCheckJob = viewModelScope.launch {
            try {
                val reply = aiService.runQuickCheck(
                    persona = personaConfig.value,
                    entries = repository.getAllKnowledgeEntries(),
                    chunks = repository.getAllKnowledgeChunks(),
                    question = question,
                    onChunk = { accumulated ->
                        _quickCheckState.value = QuickCheckState.Running(
                            question = question,
                            partialAnswer = accumulated
                        )
                    }
                )
                if (reply.isNotBlank()) {
                    _quickCheckState.value = QuickCheckState.Result(
                        question = question,
                        answer = reply.trim()
                    )
                } else {
                    _quickCheckState.value = QuickCheckState.Error(
                        question = question,
                        message = "Model returned an empty response."
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Quick check timed out", e)
                _quickCheckState.value = QuickCheckState.Error(
                    question = question,
                    message = "Request timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quick check failed", e)
                _quickCheckState.value = QuickCheckState.Error(
                    question = question,
                    message = formatAiError(e, "Quick check failed.")
                )
            }
        }
    }

    // Advanced Knowledge Center — Uploads, Folder Ingestion, Re-analysis, Bulk Paste Import
    fun uploadFolder(treeUri: Uri) {
        activeIngestionJob?.cancel()
        activeIngestionJob = viewModelScope.launch {
            _uploadProgress.value = UploadProgressSnapshot(
                isActive = true,
                totalFiles = 1,
                completedFiles = 0,
                currentFileName = "Scanning folder…",
                stageLabel = "Finding supported files"
            )
            val discovered = KnowledgeFileManager.discoverFilesFromTree(getApplication(), treeUri)
            val summary = ingestionEngine.ingestUploads(discovered) { snapshot ->
                _uploadProgress.value = snapshot
            }
            _snackbarEvents.emit(summary)
        }
    }

    fun uploadFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        activeIngestionJob?.cancel()
        activeIngestionJob = viewModelScope.launch {
            _uploadProgress.value = UploadProgressSnapshot(
                isActive = true,
                totalFiles = uris.size,
                completedFiles = 0,
                currentFileName = "Preparing files…",
                stageLabel = "Checking file types"
            )
            val discovered = KnowledgeFileManager.resolveSingleFileUris(getApplication(), uris)
            val summary = ingestionEngine.ingestUploads(discovered) { snapshot ->
                _uploadProgress.value = snapshot
            }
            _snackbarEvents.emit(summary)
        }
    }

    fun cancelUpload() {
        activeIngestionJob?.cancel()
        activeIngestionJob = null
        _uploadProgress.value = UploadProgressSnapshot(isActive = false)
        viewModelScope.launch {
            _snackbarEvents.emit("Upload cancelled")
        }
    }

    fun reanalyzeFile(file: KnowledgeFileEntity) {
        activeIngestionJob?.cancel()
        activeIngestionJob = viewModelScope.launch {
            val message = ingestionEngine.reanalyzeExistingFile(file) { snapshot ->
                _uploadProgress.value = snapshot
            }
            _snackbarEvents.emit(message)
        }
    }

    fun deleteKnowledgeFile(file: KnowledgeFileEntity) {
        viewModelScope.launch {
            repository.deleteKnowledgeFile(file)
            _snackbarEvents.emit("Removed ${file.displayName} and its indexed knowledge")
        }
    }

    fun importPastedKnowledge(rawText: String, defaultTopic: String, sourceLabel: String) {
        viewModelScope.launch {
            val parsed = KnowledgeAnalyzer.parsePastedKnowledge(
                raw = rawText,
                defaultTopic = defaultTopic.trim().ifBlank { "Imported" }
            )
            if (parsed.isEmpty()) {
                _snackbarEvents.emit("No Q&A pairs found. Use 'Q: ... / A: ...', 'Q | A', or JSON format.")
                return@launch
            }
            val existing = repository.getAllKnowledgeEntries().toMutableList()
            val toInsert = mutableListOf<KnowledgeEntryEntity>()
            var dupCount = 0
            val source = sourceLabel.trim().ifBlank { "Pasted Import" }
            for (pair in parsed) {
                val isDup = KnowledgeRetriever.isNearDuplicate(pair.question, pair.answer, existing)
                val entry = KnowledgeEntryEntity(
                    questionOrTopic = pair.question,
                    answerOrFact = pair.answer,
                    isEnabled = !isDup,
                    isBuiltIn = false,
                    topic = pair.topic,
                    entryType = KnowledgeEntryType.QA,
                    sourceFileName = source,
                    isDuplicate = isDup,
                    contentFingerprint = KnowledgeRetriever.normalizedFingerprint(pair.question, pair.answer),
                    keywords = KnowledgeRetriever.tokenizeUnique("${pair.question} ${pair.answer} ${pair.topic}")
                        .joinToString(" "),
                )
                if (isDup) dupCount++ else existing.add(entry)
                toInsert.add(entry)
            }
            repository.insertBulkEntries(toInsert)
            val addedCount = toInsert.size - dupCount
            val msg = if (dupCount > 0) {
                "Imported $addedCount Q&A entries ($dupCount flagged as duplicate)"
            } else {
                "Imported $addedCount Q&A entries to Knowledge Center"
            }
            _snackbarEvents.emit(msg)
        }
    }

    // Core Persona & Entry CRUD
    fun savePersona(name: String, creator: String, identity: String, instructions: String) {
        viewModelScope.launch {
            val current = personaConfig.value
            repository.savePersona(
                current.copy(
                    name = name.trim().ifBlank { PersonaConfigEntity.DEFAULT_NAME },
                    creator = creator.trim().ifBlank { PersonaConfigEntity.DEFAULT_CREATOR },
                    identity = identity.trim().ifBlank { PersonaConfigEntity.DEFAULT_IDENTITY },
                    instructions = instructions.trim().ifBlank { PersonaConfigEntity.DEFAULT_INSTRUCTIONS },
                )
            )
            _snackbarEvents.emit("Identity updated for ABHI AI")
        }
    }

    fun resetPersona() {
        viewModelScope.launch {
            repository.resetPersonaToDefault(personaConfig.value)
            _snackbarEvents.emit("Restored original ABHI AI identity")
        }
    }

    fun saveKnowledgeEntry(
        existing: KnowledgeEntryEntity?,
        question: String,
        answer: String,
        topic: String = "General",
        entryType: String = KnowledgeEntryType.FACT,
    ) {
        val cleanQ = question.trim()
        val cleanA = answer.trim()
        if (cleanQ.isEmpty() || cleanA.isEmpty()) return
        viewModelScope.launch {
            val existingList = repository.getAllKnowledgeEntries().filter { it.id != existing?.id }
            val isDup = existing == null && KnowledgeRetriever.isNearDuplicate(cleanQ, cleanA, existingList)
            val entry = existing?.copy(
                questionOrTopic = cleanQ,
                answerOrFact = cleanA,
                topic = topic.trim().ifBlank { "General" },
                entryType = entryType,
            ) ?: KnowledgeEntryEntity(
                questionOrTopic = cleanQ,
                answerOrFact = cleanA,
                isEnabled = true,
                isBuiltIn = false,
                topic = topic.trim().ifBlank { "General" },
                entryType = entryType,
                sourceFileName = "Manual Entry",
                isDuplicate = isDup,
            )
            repository.saveKnowledgeEntry(entry)
            _snackbarEvents.emit(
                when {
                    existing != null -> "Entry updated"
                    isDup -> "Added (similar entry detected — flagged as duplicate)"
                    else -> "Fact added to Knowledge Center"
                }
            )
        }
    }

    fun toggleKnowledgeEntry(entry: KnowledgeEntryEntity) {
        viewModelScope.launch {
            repository.toggleKnowledgeEntry(entry)
        }
    }

    fun deleteKnowledgeEntry(entry: KnowledgeEntryEntity) {
        viewModelScope.launch {
            repository.deleteKnowledgeEntry(entry)
            _snackbarEvents.emit("Entry deleted")
        }
    }

    fun updateLanguageHint(hint: String) {
        viewModelScope.launch {
            repository.savePersona(personaConfig.value.copy(languageHint = hint))
        }
    }

    fun updateFastMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.savePersona(personaConfig.value.copy(fastMode = enabled))
        }
    }

    fun updateThemeMode(mode: String) {
        viewModelScope.launch {
            repository.savePersona(personaConfig.value.copy(themeMode = mode))
        }
    }

    private fun formatAiError(e: Exception, fallback: String): String {
        val raw = e.localizedMessage?.trim().orEmpty()
        if (raw.contains("serviceUsageConsumer", ignoreCase = true) ||
            raw.contains("serviceusage.services.use", ignoreCase = true)
        ) {
            return "Firebase AI Logic permission error on project 124722238847. Grant the caller the Service Usage Consumer role (roles/serviceusage.serviceUsageConsumer) in Google Cloud IAM, wait a few minutes for propagation, and tap Retry.\n\nDetails: $raw"
        }
        return raw.ifEmpty { fallback }
    }

    override fun onCleared() {
        super.onCleared()
        activeGenerationJob?.cancel()
        activeQuickCheckJob?.cancel()
        activeIngestionJob?.cancel()
        tts?.stop()
        tts?.shutdown()
    }
}
