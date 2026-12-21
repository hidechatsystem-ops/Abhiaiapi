package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.AbhiAiService
import com.example.ai.AbhiAnswerOptions
import com.example.data.API_ENDPOINT_CHAT_COMPLETIONS
import com.example.data.ApiKeyRecord
import com.example.data.ApiPlaygroundResult
import com.example.data.ApiUsageRecord
import com.example.data.CloudKnowledgeDoc
import com.example.data.DEFAULT_RATE_LIMIT_PER_MINUTE
import com.example.data.DashboardOverviewStats
import com.example.data.DeveloperDataState
import com.example.data.DeveloperRepository
import com.example.data.DeveloperSettings
import com.example.data.GeneratedApiKey
import com.example.data.KnowledgeChunkEntity
import com.example.data.KnowledgeEntryEntity
import com.example.data.MAX_API_MESSAGE_LENGTH
import com.example.data.PersonaConfigEntity
import com.example.data.extractFirestoreRootError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class DeveloperViewModel(
    private val userId: String,
    private val repository: DeveloperRepository,
    private val aiService: AbhiAiService = AbhiAiService(),
) : ViewModel() {

    val apiKeysState: StateFlow<DeveloperDataState<List<ApiKeyRecord>>> =
        repository.observeApiKeys()
            .map<List<ApiKeyRecord>, DeveloperDataState<List<ApiKeyRecord>>> {
                DeveloperDataState.Success(it)
            }
            .catch { error ->
                val root = extractFirestoreRootError(error) ?: throw error
                emit(DeveloperDataState.Error(root.message ?: "Failed to load API keys"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DeveloperDataState.Loading)

    val apiUsageState: StateFlow<DeveloperDataState<List<ApiUsageRecord>>> =
        repository.observeApiUsage(limit = 100L)
            .map<List<ApiUsageRecord>, DeveloperDataState<List<ApiUsageRecord>>> {
                DeveloperDataState.Success(it)
            }
            .catch { error ->
                val root = extractFirestoreRootError(error) ?: throw error
                emit(DeveloperDataState.Error(root.message ?: "Failed to load API usage"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DeveloperDataState.Loading)

    val cloudKnowledgeState: StateFlow<DeveloperDataState<List<CloudKnowledgeDoc>>> =
        repository.observeCloudKnowledge()
            .map<List<CloudKnowledgeDoc>, DeveloperDataState<List<CloudKnowledgeDoc>>> {
                DeveloperDataState.Success(it)
            }
            .catch { error ->
                val root = extractFirestoreRootError(error) ?: throw error
                emit(DeveloperDataState.Error(root.message ?: "Failed to load cloud knowledge"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DeveloperDataState.Loading)

    val settingsState: StateFlow<DeveloperSettings> =
        repository.observeDeveloperSettings()
            .catch { error ->
                extractFirestoreRootError(error) ?: throw error
                emit(DeveloperSettings(ownerUid = userId))
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000L),
                DeveloperSettings(ownerUid = userId),
            )

    val overviewStats: StateFlow<DashboardOverviewStats> = combine(
        apiKeysState,
        apiUsageState,
    ) { keysState, usageState ->
        val keys = (keysState as? DeveloperDataState.Success)?.data.orEmpty()
        val usage = (usageState as? DeveloperDataState.Success)?.data.orEmpty()
        val todayKey = repository.currentUtcDateKey()
        val activeCount = keys.count { it.active }
        val revokedCount = keys.count { !it.active }
        val totalRequests = keys.sumOf { it.totalRequests }
        val requestsToday = usage.count { it.dateKey == todayKey }.toLong()
            .coerceAtLeast(keys.filter { it.lastUsedDateKey == todayKey }.sumOf { it.requestsToday })
        val lastUsedMs = keys.mapNotNull { it.lastUsedAt?.toDate()?.time }.maxOrNull()
            ?: usage.mapNotNull { it.createdAt?.toDate()?.time }.maxOrNull()

        DashboardOverviewStats(
            totalKeys = keys.size,
            activeKeys = activeCount,
            revokedKeys = revokedCount,
            totalRequests = totalRequests,
            requestsToday = requestsToday,
            lastUsedAtMs = lastUsedMs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DashboardOverviewStats())

    private val _revealedKey = MutableStateFlow<GeneratedApiKey?>(null)
    val revealedKey: StateFlow<GeneratedApiKey?> = _revealedKey.asStateFlow()

    private val _isCreatingKey = MutableStateFlow(false)
    val isCreatingKey: StateFlow<Boolean> = _isCreatingKey.asStateFlow()

    private val _busyKeyId = MutableStateFlow<String?>(null)
    val busyKeyId: StateFlow<String?> = _busyKeyId.asStateFlow()

    private val _playgroundRunning = MutableStateFlow(false)
    val playgroundRunning: StateFlow<Boolean> = _playgroundRunning.asStateFlow()

    private val _playgroundPartialAnswer = MutableStateFlow("")
    val playgroundPartialAnswer: StateFlow<String> = _playgroundPartialAnswer.asStateFlow()

    private val _playgroundResult = MutableStateFlow<ApiPlaygroundResult?>(null)
    val playgroundResult: StateFlow<ApiPlaygroundResult?> = _playgroundResult.asStateFlow()

    private val _selectedUsageKeyFilter = MutableStateFlow<String?>(null)
    val selectedUsageKeyFilter: StateFlow<String?> = _selectedUsageKeyFilter.asStateFlow()

    private val _isSyncingKnowledge = MutableStateFlow(false)
    val isSyncingKnowledge: StateFlow<Boolean> = _isSyncingKnowledge.asStateFlow()

    private val _events = MutableSharedFlow<String>()
    val events = _events.asSharedFlow()

    fun setUsageKeyFilter(keyId: String?) {
        _selectedUsageKeyFilter.value = keyId
    }

    fun clearRevealedKey() {
        _revealedKey.value = null
    }

    fun createApiKey(name: String, description: String) {
        if (_isCreatingKey.value) return
        _isCreatingKey.value = true
        viewModelScope.launch {
            val result = repository.createApiKey(name = name, description = description)
            _isCreatingKey.value = false
            result.onSuccess { generated ->
                _revealedKey.value = generated
                _events.emit("API key created. Save it securely — it will only be shown once.")
            }.onFailure { err ->
                _events.emit(err.message ?: "Failed to create API key.")
            }
        }
    }

    fun revokeApiKey(key: ApiKeyRecord) {
        if (_busyKeyId.value != null) return
        _busyKeyId.value = key.id
        viewModelScope.launch {
            val result = repository.revokeApiKey(key.id)
            _busyKeyId.value = null
            result.onSuccess {
                _events.emit("Revoked \"${key.name}\". It can no longer authenticate requests.")
            }.onFailure { err ->
                _events.emit(err.message ?: "Failed to revoke API key.")
            }
        }
    }

    fun regenerateApiKey(key: ApiKeyRecord) {
        if (_busyKeyId.value != null) return
        _busyKeyId.value = key.id
        viewModelScope.launch {
            val result = repository.regenerateApiKey(key)
            _busyKeyId.value = null
            result.onSuccess { generated ->
                _revealedKey.value = generated
                _events.emit("Old key revoked and new key generated. Save it securely now.")
            }.onFailure { err ->
                _events.emit(err.message ?: "Failed to regenerate API key.")
            }
        }
    }

    fun syncLocalKnowledgeToCloud(localEntries: List<KnowledgeEntryEntity>) {
        if (_isSyncingKnowledge.value) return
        val enabledEntries = localEntries.filter { it.isEnabled && !it.isDuplicate }
        if (enabledEntries.isEmpty()) {
            viewModelScope.launch { _events.emit("No enabled local knowledge entries to sync.") }
            return
        }
        _isSyncingKnowledge.value = true
        viewModelScope.launch {
            val existingCloud = (cloudKnowledgeState.value as? DeveloperDataState.Success)?.data.orEmpty()
            val existingFingerprints = existingCloud.map {
                "${it.title.trim().lowercase()}|${it.content.trim().lowercase().take(120)}"
            }.toSet()
            var uploaded = 0
            for (entry in enabledEntries.take(25)) {
                val fp = "${entry.questionOrTopic.trim().lowercase()}|${entry.answerOrFact.trim().lowercase().take(120)}"
                if (fp in existingFingerprints) continue
                val res = repository.syncKnowledgeEntryToCloud(entry)
                if (res.isSuccess) uploaded++
            }
            _isSyncingKnowledge.value = false
            _events.emit(
                if (uploaded > 0) "Synced $uploaded entries to cloud abhiKnowledge."
                else "Cloud abhiKnowledge is already up to date."
            )
        }
    }

    fun deleteCloudKnowledgeDoc(doc: CloudKnowledgeDoc) {
        viewModelScope.launch {
            repository.deleteCloudKnowledge(doc.id).onSuccess {
                _events.emit("Removed \"${doc.title}\" from cloud knowledge.")
            }.onFailure { err ->
                _events.emit(err.message ?: "Failed to remove cloud knowledge document.")
            }
        }
    }

    fun saveDeveloperSettings(
        rateLimitPerMinute: Int,
        useCloudKnowledge: Boolean,
        useLocalKnowledge: Boolean,
        customApiBaseUrl: String,
    ) {
        viewModelScope.launch {
            repository.saveDeveloperSettings(
                rateLimitPerMinute = rateLimitPerMinute,
                useCloudKnowledge = useCloudKnowledge,
                useLocalKnowledge = useLocalKnowledge,
                customApiBaseUrl = customApiBaseUrl,
            ).onSuccess {
                _events.emit("API developer settings saved.")
            }.onFailure { err ->
                _events.emit(err.message ?: "Failed to save settings.")
            }
        }
    }

    fun executePlaygroundRequest(
        rawApiKey: String,
        message: String,
        conversationIdInput: String?,
        persona: PersonaConfigEntity,
        localEntries: List<KnowledgeEntryEntity>,
        localChunks: List<KnowledgeChunkEntity>,
    ) {
        if (_playgroundRunning.value) return
        val startMs = System.currentTimeMillis()
        _playgroundRunning.value = true
        _playgroundPartialAnswer.value = ""
        _playgroundResult.value = null

        viewModelScope.launch {
            try {
                val trimmedKey = rawApiKey.trim()
                val trimmedMsg = message.trim()
                val convId = conversationIdInput?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "conv_${UUID.randomUUID().toString().take(12)}"

                // 1. Validate message (HTTP 400)
                if (trimmedMsg.isEmpty()) {
                    emitErrorResult(400, startMs, "BAD_REQUEST", "Request body field 'message' cannot be empty.")
                    return@launch
                }
                if (trimmedMsg.length > MAX_API_MESSAGE_LENGTH) {
                    emitErrorResult(400, startMs, "MESSAGE_TOO_LONG", "Message exceeds $MAX_API_MESSAGE_LENGTH characters.")
                    return@launch
                }

                // 2. Authenticate API key via SHA-256 hash lookup (HTTP 401)
                if (trimmedKey.isEmpty()) {
                    emitErrorResult(401, startMs, "MISSING_API_KEY", "Provide Authorization Bearer key starting with abhi_live_.")
                    return@launch
                }
                val lookupResult = repository.findOwnedKeyByRawSecret(trimmedKey)
                val keyRecord = lookupResult.getOrElse { err ->
                    emitErrorResult(500, startMs, "KEY_LOOKUP_ERROR", err.message ?: "Unable to verify API key.")
                    return@launch
                }
                if (keyRecord == null) {
                    emitErrorResult(401, startMs, "INVALID_API_KEY", "API key not recognized for the signed-in account.")
                    return@launch
                }
                if (!keyRecord.active) {
                    val latency = System.currentTimeMillis() - startMs
                    repository.recordApiUsage(
                        key = keyRecord,
                        statusCode = 401,
                        success = false,
                        latencyMs = latency,
                        sourceCount = 0,
                        errorCode = "KEY_REVOKED",
                    )
                    emitErrorResult(401, startMs, "KEY_REVOKED", "This API key has been revoked and can no longer be used.")
                    return@launch
                }

                // 3. Enforce per-key rate limit atomically in Firestore (HTTP 429)
                val settings = settingsState.value
                val rateLimit = settings.rateLimitPerMinute.toInt().coerceIn(1, DEFAULT_RATE_LIMIT_PER_MINUTE)
                val limitCheck = repository.consumeRateLimitToken(keyRecord.id, rateLimit)
                val (allowed, remaining) = limitCheck.getOrElse { err ->
                    emitErrorResult(500, startMs, "RATE_LIMIT_ERROR", err.message ?: "Unable to verify rate limit.")
                    return@launch
                }
                if (!allowed) {
                    val latency = System.currentTimeMillis() - startMs
                    repository.recordApiUsage(
                        key = keyRecord,
                        statusCode = 429,
                        success = false,
                        latencyMs = latency,
                        sourceCount = 0,
                        errorCode = "RATE_LIMITED",
                    )
                    emitErrorResult(
                        statusCode = 429,
                        startMs = startMs,
                        errorCode = "RATE_LIMITED",
                        message = "Rate limit exceeded ($rateLimit requests per minute). Wait before retrying.",
                        remaining = 0,
                    )
                    return@launch
                }

                // 4. Invoke unified shared ABHI AI engine
                val cloudDocs = if (settings.useCloudKnowledge) {
                    (cloudKnowledgeState.value as? DeveloperDataState.Success)?.data
                        ?: repository.getCloudKnowledgeOnce()
                } else {
                    emptyList()
                }
                val entriesForEngine = if (settings.useLocalKnowledge) localEntries else emptyList()
                val chunksForEngine = if (settings.useLocalKnowledge) localChunks else emptyList()

                val reply = aiService.generateABHIAnswer(
                    message = trimmedMsg,
                    options = AbhiAnswerOptions(
                        persona = persona,
                        localEntries = entriesForEngine,
                        localChunks = chunksForEngine,
                        cloudKnowledge = cloudDocs,
                        channel = "api:$API_ENDPOINT_CHAT_COMPLETIONS",
                    ),
                    onChunk = { partial ->
                        _playgroundPartialAnswer.value = partial
                    },
                )

                val latency = System.currentTimeMillis() - startMs
                val finalAnswer = reply.text.trim()
                repository.recordApiUsage(
                    key = keyRecord,
                    statusCode = 200,
                    success = true,
                    latencyMs = latency,
                    sourceCount = reply.sources.size,
                )

                val json = JSONObject().apply {
                    put("success", true)
                    put("model", persona.name.ifBlank { "ABHI AI" })
                    put("answer", finalAnswer)
                    put("conversation_id", convId)
                    put("sources", JSONArray(reply.sources))
                }.toString(2)

                _playgroundResult.value = ApiPlaygroundResult(
                    statusCode = 200,
                    success = true,
                    latencyMs = latency,
                    answer = finalAnswer,
                    conversationId = convId,
                    sources = reply.sources,
                    errorMessage = null,
                    rawJson = json,
                    remainingInWindow = remaining,
                )
            } catch (e: TimeoutCancellationException) {
                emitErrorResult(504, startMs, "TIMEOUT", "ABHI AI request timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage?.trim().orEmpty()
                val display = if (msg.contains("serviceUsageConsumer", ignoreCase = true) ||
                    msg.contains("serviceusage.services.use", ignoreCase = true)
                ) {
                    "Firebase AI Logic permission error on project 124722238847. Grant roles/serviceusage.serviceUsageConsumer in Google Cloud IAM and retry."
                } else {
                    msg.ifEmpty { "Failed to generate ABHI AI response." }
                }
                emitErrorResult(500, startMs, "ENGINE_ERROR", display)
            } finally {
                _playgroundRunning.value = false
                _playgroundPartialAnswer.value = ""
            }
        }
    }

    private fun emitErrorResult(
        statusCode: Int,
        startMs: Long,
        errorCode: String,
        message: String,
        remaining: Int? = null,
    ) {
        val latency = System.currentTimeMillis() - startMs
        val json = JSONObject().apply {
            put("success", false)
            put("error", errorCode)
            put("message", message)
            put("status", statusCode)
        }.toString(2)
        _playgroundResult.value = ApiPlaygroundResult(
            statusCode = statusCode,
            success = false,
            latencyMs = latency,
            answer = null,
            conversationId = null,
            sources = emptyList(),
            errorMessage = message,
            rawJson = json,
            remainingInWindow = remaining,
        )
    }

    companion object {
        fun provideFactory(context: Context, userId: String): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return viewModelFactory {
                initializer {
                    DeveloperViewModel(
                        userId = userId,
                        repository = DeveloperRepository(appContext),
                    )
                }
            }
        }
    }
}
