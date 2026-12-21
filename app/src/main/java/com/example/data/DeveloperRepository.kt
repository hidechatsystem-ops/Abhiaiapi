package com.example.data

import android.content.Context
import android.util.Base64
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class DeveloperRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth
    private val secureRandom = SecureRandom()

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google to use the ABHI AI Developer Platform.")

    fun currentUtcDateKey(nowMs: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        return formatter.format(Date(nowMs))
    }

    /**
     * Generates a cryptographically secure key prefixed with `abhi_live_`.
     * Raw secret is returned strictly in memory for one-time reveal and NEVER saved or logged.
     */
    private fun generateRawKeyMaterial(): Triple<String, String, String> {
        val randomBytes = ByteArray(24)
        secureRandom.nextBytes(randomBytes)
        val encoded = Base64.encodeToString(
            randomBytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val rawKey = "$API_KEY_PREFIX$encoded"
        val suffix = encoded.takeLast(4)
        val masked = "${API_KEY_PREFIX}••••$suffix"
        val hash = sha256Hex(rawKey)
        return Triple(rawKey, masked, hash)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun observeApiKeys(): Flow<List<ApiKeyRecord>> = flow {
        val uid = requireUserId()
        val path = "apiKeys"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerUid", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ApiKeyRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val root = extractFirestoreRootError(error) ?: throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw root
                }
        )
    }

    fun observeApiUsage(limit: Long = 100L): Flow<List<ApiUsageRecord>> = flow {
        val uid = requireUserId()
        val path = "apiUsage"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerUid", uid)
                .limit(limit)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ApiUsageRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val root = extractFirestoreRootError(error) ?: throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw root
                }
        )
    }

    fun observeCloudKnowledge(): Flow<List<CloudKnowledgeDoc>> = flow {
        val uid = requireUserId()
        val path = "abhiKnowledge"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerUid", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudKnowledgeDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val root = extractFirestoreRootError(error) ?: throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw root
                }
        )
    }

    fun observeDeveloperSettings(): Flow<DeveloperSettings> = flow {
        val uid = requireUserId()
        val path = "developerSettings/$uid"
        emitAll(
            db.collection("developerSettings").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        DeveloperSettings::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: DeveloperSettings(ownerUid = uid)
                }
                .catch { error ->
                    val root = extractFirestoreRootError(error) ?: throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(root, OperationType.GET, path)
                    }
                    throw root
                }
        )
    }

    suspend fun getCloudKnowledgeOnce(): List<CloudKnowledgeDoc> {
        val uid = auth.currentUser?.uid ?: return emptyList()
        return try {
            db.collection("abhiKnowledge")
                .whereEqualTo("ownerUid", uid)
                .get()
                .await()
                .toObjects(
                    CloudKnowledgeDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "abhiKnowledge")
            emptyList()
        }
    }

    suspend fun createApiKey(name: String, description: String): Result<GeneratedApiKey> {
        val cleanName = name.trim()
        val cleanDesc = description.trim().take(300)
        if (cleanName.isEmpty() || cleanName.length > 80) {
            return Result.failure(IllegalArgumentException("API Key name must be between 1 and 80 characters."))
        }
        var docPath = "apiKeys"
        return try {
            val uid = requireUserId()
            // Enforce max 10 active API keys per user
            val activeSnapshot = db.collection("apiKeys")
                .whereEqualTo("ownerUid", uid)
                .whereEqualTo("status", ApiKeyStatus.ACTIVE.wireValue)
                .get()
                .await()
            if (activeSnapshot.size() >= MAX_ACTIVE_API_KEYS) {
                return Result.failure(
                    IllegalStateException("Maximum limit reached: $MAX_ACTIVE_API_KEYS active API keys allowed. Revoke an unused key first.")
                )
            }

            val (rawKey, masked, hash) = generateRawKeyMaterial()
            val docRef = db.collection("apiKeys").document()
            docPath = docRef.path

            val payload = mapOf<String, Any>(
                "ownerUid" to uid,
                "name" to cleanName,
                "description" to cleanDesc,
                "keyPrefix" to API_KEY_PREFIX,
                "maskedKey" to masked,
                "keyHash" to hash,
                "status" to ApiKeyStatus.ACTIVE.wireValue,
                "totalRequests" to 0L,
                "requestsToday" to 0L,
                "lastUsedDateKey" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(
                GeneratedApiKey(
                    recordId = docRef.id,
                    name = cleanName,
                    maskedKey = masked,
                    rawSecretOnce = rawKey,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun revokeApiKey(keyId: String): Result<Unit> {
        val docPath = "apiKeys/$keyId"
        return try {
            requireUserId()
            require(keyId.isNotBlank()) { "Key ID is required." }
            db.collection("apiKeys").document(keyId)
                .update(
                    mapOf(
                        "status" to ApiKeyStatus.REVOKED.wireValue,
                        "revokedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun regenerateApiKey(oldKey: ApiKeyRecord): Result<GeneratedApiKey> {
        val docPath = "apiKeys/${oldKey.id}"
        return try {
            val uid = requireUserId()
            require(oldKey.id.isNotBlank()) { "Existing key ID is required." }
            val (rawKey, masked, hash) = generateRawKeyMaterial()
            val oldRef = db.collection("apiKeys").document(oldKey.id)
            val newRef = db.collection("apiKeys").document()

            val batch = db.batch()
            if (oldKey.active) {
                batch.update(
                    oldRef,
                    mapOf(
                        "status" to ApiKeyStatus.REVOKED.wireValue,
                        "revokedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            val newPayload = mapOf<String, Any>(
                "ownerUid" to uid,
                "name" to oldKey.name.trim().take(80).ifEmpty { "Regenerated Key" },
                "description" to oldKey.description.trim().take(300),
                "keyPrefix" to API_KEY_PREFIX,
                "maskedKey" to masked,
                "keyHash" to hash,
                "status" to ApiKeyStatus.ACTIVE.wireValue,
                "totalRequests" to 0L,
                "requestsToday" to 0L,
                "lastUsedDateKey" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            batch.set(newRef, newPayload)
            batch.commit().await()

            Result.success(
                GeneratedApiKey(
                    recordId = newRef.id,
                    name = oldKey.name,
                    maskedKey = masked,
                    rawSecretOnce = rawKey,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun findOwnedKeyByRawSecret(rawKey: String): Result<ApiKeyRecord?> {
        val trimmed = rawKey.trim()
        if (!trimmed.startsWith(API_KEY_PREFIX) || trimmed.length < API_KEY_PREFIX.length + 12) {
            return Result.success(null)
        }
        val path = "apiKeys"
        return try {
            val uid = requireUserId()
            val hash = sha256Hex(trimmed)
            val snap = db.collection(path)
                .whereEqualTo("ownerUid", uid)
                .whereEqualTo("keyHash", hash)
                .limit(1)
                .get()
                .await()
            val doc = snap.documents.firstOrNull()?.toObject(
                ApiKeyRecord::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(doc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically enforces the per-key sliding-window rate limit (default 30 req/min).
     * Returns Pair(allowed, remainingRequestsInWindow).
     */
    suspend fun consumeRateLimitToken(
        keyId: String,
        limitPerMinute: Int = DEFAULT_RATE_LIMIT_PER_MINUTE,
    ): Result<Pair<Boolean, Int>> {
        val clampedLimit = limitPerMinute.coerceIn(1, DEFAULT_RATE_LIMIT_PER_MINUTE)
        val path = "apiKeyLimits/$keyId"
        return try {
            val uid = requireUserId()
            val limitRef = db.collection("apiKeyLimits").document(keyId)
            val nowMs = System.currentTimeMillis()
            val windowMs = 60_000L

            val outcome = db.runTransaction { tx ->
                val snap = tx.get(limitRef)
                if (!snap.exists()) {
                    tx.set(
                        limitRef,
                        mapOf(
                            "ownerUid" to uid,
                            "keyId" to keyId,
                            "windowStartMs" to nowMs,
                            "requestCount" to 1L,
                            "limitPerMinute" to clampedLimit.toLong(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                    Pair(true, (clampedLimit - 1).coerceAtLeast(0))
                } else {
                    val prevStart = (snap.get("windowStartMs") as? Number)?.toLong() ?: 0L
                    val prevCount = (snap.get("requestCount") as? Number)?.toLong() ?: 0L
                    val windowExpired = (nowMs - prevStart) >= windowMs

                    if (windowExpired) {
                        tx.update(
                            limitRef,
                            mapOf(
                                "windowStartMs" to nowMs,
                                "requestCount" to 1L,
                                "limitPerMinute" to clampedLimit.toLong(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                        Pair(true, (clampedLimit - 1).coerceAtLeast(0))
                    } else if (prevCount >= clampedLimit) {
                        Pair(false, 0)
                    } else {
                        val nextCount = prevCount + 1L
                        tx.update(
                            limitRef,
                            mapOf(
                                "windowStartMs" to prevStart,
                                "requestCount" to nextCount,
                                "limitPerMinute" to clampedLimit.toLong(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                        Pair(true, (clampedLimit - nextCount.toInt()).coerceAtLeast(0))
                    }
                }
            }.await()
            Result.success(outcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Records an append-only API usage entry (no message PII, no raw secret)
     * and atomically updates the owning active key's live counters.
     */
    suspend fun recordApiUsage(
        key: ApiKeyRecord,
        statusCode: Int,
        success: Boolean,
        latencyMs: Long,
        sourceCount: Int,
        errorCode: String = "",
    ): Result<Unit> {
        val usageRef = db.collection("apiUsage").document()
        return try {
            val uid = requireUserId()
            val dateKey = currentUtcDateKey()
            val clampedLatency = latencyMs.coerceIn(0L, 300_000L)
            val clampedSources = sourceCount.coerceIn(0, 50).toLong()

            usageRef.set(
                mapOf(
                    "ownerUid" to uid,
                    "keyId" to key.id,
                    "keyName" to key.name.take(80).ifEmpty { "API Key" },
                    "endpoint" to API_ENDPOINT_CHAT_COMPLETIONS,
                    "statusCode" to statusCode.toLong(),
                    "success" to success,
                    "latencyMs" to clampedLatency,
                    "dateKey" to dateKey,
                    "sourceCount" to clampedSources,
                    "errorCode" to errorCode.take(80),
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            if (key.active) {
                val keyRef = db.collection("apiKeys").document(key.id)
                db.runTransaction { tx ->
                    val snap = tx.get(keyRef)
                    if (!snap.exists()) return@runTransaction
                    val currentStatus = snap.getString("status")
                    if (currentStatus != ApiKeyStatus.ACTIVE.wireValue) return@runTransaction
                    val currentTotal = (snap.get("totalRequests") as? Number)?.toLong() ?: 0L
                    val prevDateKey = snap.getString("lastUsedDateKey") ?: ""
                    val prevToday = (snap.get("requestsToday") as? Number)?.toLong() ?: 0L
                    val nextToday = if (prevDateKey == dateKey) prevToday + 1L else 1L

                    tx.update(
                        keyRef,
                        mapOf(
                            "totalRequests" to currentTotal + 1L,
                            "requestsToday" to nextToday,
                            "lastUsedDateKey" to dateKey,
                            "lastUsedAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }.await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, usageRef.path)
            Result.failure(e)
        }
    }

    suspend fun syncKnowledgeEntryToCloud(entry: KnowledgeEntryEntity): Result<Unit> {
        val docRef = db.collection("abhiKnowledge").document()
        return try {
            val uid = requireUserId()
            docRef.set(
                mapOf(
                    "ownerUid" to uid,
                    "title" to entry.questionOrTopic.trim().take(120).ifEmpty { "Knowledge Entry" },
                    "topic" to entry.topic.trim().take(80).ifEmpty { "General" },
                    "question" to entry.questionOrTopic.trim().take(500),
                    "content" to entry.answerOrFact.trim().take(10_000).ifEmpty { " " },
                    "sourceName" to (entry.sourceFileName ?: "Knowledge Center").take(160),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudKnowledge(docId: String): Result<Unit> {
        val path = "abhiKnowledge/$docId"
        return try {
            requireUserId()
            db.collection("abhiKnowledge").document(docId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveDeveloperSettings(
        rateLimitPerMinute: Int,
        useCloudKnowledge: Boolean,
        useLocalKnowledge: Boolean,
        customApiBaseUrl: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))
        val path = "developerSettings/$uid"
        return try {
            val ref = db.collection("developerSettings").document(uid)
            val snap = ref.get().await()
            val cleanUrl = customApiBaseUrl.trim().take(240)
            val clampedRate = rateLimitPerMinute.coerceIn(1, DEFAULT_RATE_LIMIT_PER_MINUTE).toLong()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "rateLimitPerMinute" to clampedRate,
                        "useCloudKnowledge" to useCloudKnowledge,
                        "useLocalKnowledge" to useLocalKnowledge,
                        "customApiBaseUrl" to cleanUrl,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "ownerUid" to uid,
                        "rateLimitPerMinute" to clampedRate,
                        "useCloudKnowledge" to useCloudKnowledge,
                        "useLocalKnowledge" to useLocalKnowledge,
                        "customApiBaseUrl" to cleanUrl,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val root = (e as? FirebaseFirestoreException) ?: e
            handleFirestoreError(root, OperationType.WRITE, path)
            Result.failure(root)
        }
    }
}
