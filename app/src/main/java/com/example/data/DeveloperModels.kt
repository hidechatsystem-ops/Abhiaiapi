package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val API_KEY_PREFIX = "abhi_live_"
const val MAX_ACTIVE_API_KEYS = 10
const val DEFAULT_RATE_LIMIT_PER_MINUTE = 30
const val API_ENDPOINT_CHAT_COMPLETIONS = "/api/v1/chat/completions"
const val MAX_API_MESSAGE_LENGTH = 4000

enum class ApiKeyStatus(val wireValue: String) {
    ACTIVE("ACTIVE"),
    REVOKED("REVOKED");

    companion object {
        fun fromWire(raw: String?): ApiKeyStatus =
            entries.firstOrNull { it.wireValue == raw } ?: REVOKED
    }
}

@Keep
@IgnoreExtraProperties
data class ApiKeyRecord(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val name: String = "",
    val description: String = "",
    val keyPrefix: String = API_KEY_PREFIX,
    val maskedKey: String = "",
    val keyHash: String = "",
    val status: String = ApiKeyStatus.ACTIVE.wireValue,
    val totalRequests: Long = 0L,
    val requestsToday: Long = 0L,
    val lastUsedDateKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val lastUsedAt: Timestamp? = null,
    val revokedAt: Timestamp? = null,
) {
    val parsedStatus: ApiKeyStatus get() = ApiKeyStatus.fromWire(status)
    val active: Boolean get() = parsedStatus == ApiKeyStatus.ACTIVE
}

@Keep
@IgnoreExtraProperties
data class ApiKeyLimitRecord(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val keyId: String = "",
    val windowStartMs: Long = 0L,
    val requestCount: Long = 0L,
    val limitPerMinute: Long = DEFAULT_RATE_LIMIT_PER_MINUTE.toLong(),
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ApiUsageRecord(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val keyId: String = "",
    val keyName: String = "",
    val endpoint: String = API_ENDPOINT_CHAT_COMPLETIONS,
    val statusCode: Long = 0L,
    val success: Boolean = false,
    val latencyMs: Long = 0L,
    val dateKey: String = "",
    val sourceCount: Long = 0L,
    val errorCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudKnowledgeDoc(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val title: String = "",
    val topic: String = "",
    val question: String = "",
    val content: String = "",
    val sourceName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DeveloperSettings(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val rateLimitPerMinute: Long = DEFAULT_RATE_LIMIT_PER_MINUTE.toLong(),
    val useCloudKnowledge: Boolean = true,
    val useLocalKnowledge: Boolean = true,
    val customApiBaseUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class GeneratedApiKey(
    val recordId: String,
    val name: String,
    val maskedKey: String,
    /**
     * Raw secret returned strictly once in memory after creation/regeneration.
     * NEVER stored in Firestore, SharedPreferences, Room, or logs.
     */
    val rawSecretOnce: String,
)

data class DashboardOverviewStats(
    val totalKeys: Int = 0,
    val activeKeys: Int = 0,
    val revokedKeys: Int = 0,
    val totalRequests: Long = 0L,
    val requestsToday: Long = 0L,
    val lastUsedAtMs: Long? = null,
)

data class ApiPlaygroundResult(
    val statusCode: Int,
    val success: Boolean,
    val latencyMs: Long,
    val answer: String?,
    val conversationId: String?,
    val sources: List<String>,
    val errorMessage: String?,
    val rawJson: String,
    val remainingInWindow: Int? = null,
)

sealed interface DeveloperDataState<out T> {
    data object Loading : DeveloperDataState<Nothing>
    data class Success<T>(val data: T) : DeveloperDataState<T>
    data class Error(val message: String) : DeveloperDataState<Nothing>
}
