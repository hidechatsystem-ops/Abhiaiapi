package com.example.ai

import android.util.Log
import com.example.data.KnowledgeEntryEntity
import com.example.data.KnowledgeEntryType
import com.example.data.KnowledgeRetriever
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "KnowledgeAnalyzer"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_ANALYSIS_INPUT_CHARS = 18_000

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")

data class AnalyzedKnowledgeOutput(
    val topics: List<String>,
    val summary: String,
    val entries: List<KnowledgeEntryEntity>,
    val duplicateCount: Int,
    val aiErrorNote: String? = null,
)

data class ImportedQaPair(
    val question: String,
    val answer: String,
    val topic: String = "Imported",
)

class KnowledgeAnalyzer {

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "Concise 1-2 sentence overview of the document"),
            "topics" to Schema.array(
                items = Schema.string(),
                description = "3 to 6 short topic tags describing the document"
            ),
            "facts" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "topic" to Schema.string(description = "Short topic category"),
                        "title" to Schema.string(description = "Searchable heading for the fact"),
                        "fact" to Schema.string(description = "Accurate factual statement extracted from the text"),
                        "snippet" to Schema.string(description = "Short exact excerpt from the source text"),
                    ),
                    optionalProperties = listOf("snippet")
                ),
                description = "Up to 8 accurate searchable facts strictly grounded in the text"
            ),
            "qaPairs" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "topic" to Schema.string(description = "Short topic category"),
                        "question" to Schema.string(description = "Useful natural question a user would ask"),
                        "answer" to Schema.string(description = "Accurate answer strictly grounded in the text"),
                        "snippet" to Schema.string(description = "Short exact excerpt from the source text"),
                    ),
                    optionalProperties = listOf("snippet")
                ),
                description = "Up to 8 helpful question-answer pairs strictly from the text"
            )
        )
    )

    private fun analysisConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = analysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = analysisConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = analysisConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransient(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || "permission" in msg || "serviceusage" in msg ||
                NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)
            ) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                listOf("unavailable", "overloaded", "high demand", "quota", "rate limit").any { it in msg }
        }
        return false
    }

    private suspend fun runWithFallback(prompt: String): String {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) {
                val sb = StringBuilder()
                primaryModel.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary analysis model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransient(e)) throw e
            Log.w(TAG, "Primary analysis model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) {
            val sb = StringBuilder()
            fallbackModel.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
    }

    suspend fun analyzeDocument(
        fileId: Long,
        fileName: String,
        extractedText: String,
        existingEntries: List<KnowledgeEntryEntity>,
    ): AnalyzedKnowledgeOutput {
        val sampleText = extractedText.take(MAX_ANALYSIS_INPUT_CHARS)
        val prompt = """
            Analyze the following document from "$fileName" and organize it into accurate, searchable knowledge entries and Q&A pairs.
            Rules:
            - Extract ONLY facts explicitly present in the document. NEVER invent details.
            - Keep the language faithful to the document (English, Hindi, or Hinglish).
            - Provide concise topics, clear facts, and practical user Q&A pairs.
            - Include short exact source snippets when available.

            DOCUMENT TEXT:
            $sampleText
        """.trimIndent()

        return try {
            val jsonString = runWithFallback(prompt)
            if (jsonString.isBlank()) {
                return AnalyzedKnowledgeOutput(
                    topics = emptyList(),
                    summary = "",
                    entries = emptyList(),
                    duplicateCount = 0,
                    aiErrorNote = "AI analysis returned an empty response. Document text is still indexed for search."
                )
            }

            val json = JSONObject(jsonString)
            val summary = json.optString("summary").trim()
            val topicsArr = json.optJSONArray("topics") ?: JSONArray()
            val topics = (0 until topicsArr.length())
                .mapNotNull { topicsArr.optString(it).trim().takeIf(String::isNotEmpty) }
                .distinct()

            val pool = existingEntries.toMutableList()
            val created = mutableListOf<KnowledgeEntryEntity>()
            var duplicateCount = 0

            if (summary.isNotBlank()) {
                val summaryTitle = "Overview: ${fileName.substringBeforeLast('.')}"
                val isDup = KnowledgeRetriever.isNearDuplicate(summaryTitle, summary, pool)
                val entity = KnowledgeEntryEntity(
                    questionOrTopic = summaryTitle,
                    answerOrFact = summary,
                    isEnabled = !isDup,
                    isBuiltIn = false,
                    topic = topics.firstOrNull() ?: "Overview",
                    entryType = KnowledgeEntryType.TOPIC_SUMMARY,
                    sourceFileId = fileId,
                    sourceFileName = fileName,
                    sourceSnippet = sampleText.take(180).trim(),
                    isDuplicate = isDup,
                    contentFingerprint = KnowledgeRetriever.normalizedFingerprint(summaryTitle, summary),
                    keywords = KnowledgeRetriever.tokenizeUnique("$summaryTitle $summary ${topics.joinToString(" ")}").joinToString(" "),
                )
                if (isDup) duplicateCount++ else pool.add(entity)
                created.add(entity)
            }

            val factsArr = json.optJSONArray("facts") ?: JSONArray()
            for (i in 0 until factsArr.length()) {
                val obj = factsArr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val fact = obj.optString("fact").trim()
                if (title.isEmpty() || fact.isEmpty()) continue
                val topic = obj.optString("topic").trim().ifEmpty { topics.firstOrNull() ?: "General" }
                val snippet = obj.optString("snippet").trim().takeIf { it.isNotEmpty() }
                val isDup = KnowledgeRetriever.isNearDuplicate(title, fact, pool)
                val entity = KnowledgeEntryEntity(
                    questionOrTopic = title,
                    answerOrFact = fact,
                    isEnabled = !isDup,
                    isBuiltIn = false,
                    topic = topic,
                    entryType = KnowledgeEntryType.FACT,
                    sourceFileId = fileId,
                    sourceFileName = fileName,
                    sourceSnippet = snippet,
                    isDuplicate = isDup,
                    contentFingerprint = KnowledgeRetriever.normalizedFingerprint(title, fact),
                    keywords = KnowledgeRetriever.tokenizeUnique("$title $fact $topic").joinToString(" "),
                )
                if (isDup) duplicateCount++ else pool.add(entity)
                created.add(entity)
            }

            val qaArr = json.optJSONArray("qaPairs") ?: JSONArray()
            for (i in 0 until qaArr.length()) {
                val obj = qaArr.optJSONObject(i) ?: continue
                val question = obj.optString("question").trim()
                val answer = obj.optString("answer").trim()
                if (question.isEmpty() || answer.isEmpty()) continue
                val topic = obj.optString("topic").trim().ifEmpty { topics.firstOrNull() ?: "Q&A" }
                val snippet = obj.optString("snippet").trim().takeIf { it.isNotEmpty() }
                val isDup = KnowledgeRetriever.isNearDuplicate(question, answer, pool)
                val entity = KnowledgeEntryEntity(
                    questionOrTopic = question,
                    answerOrFact = answer,
                    isEnabled = !isDup,
                    isBuiltIn = false,
                    topic = topic,
                    entryType = KnowledgeEntryType.QA,
                    sourceFileId = fileId,
                    sourceFileName = fileName,
                    sourceSnippet = snippet,
                    isDuplicate = isDup,
                    contentFingerprint = KnowledgeRetriever.normalizedFingerprint(question, answer),
                    keywords = KnowledgeRetriever.tokenizeUnique("$question $answer $topic").joinToString(" "),
                )
                if (isDup) duplicateCount++ else pool.add(entity)
                created.add(entity)
            }

            AnalyzedKnowledgeOutput(
                topics = topics,
                summary = summary,
                entries = created,
                duplicateCount = duplicateCount,
                aiErrorNote = null
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI analysis timed out for $fileName", e)
            AnalyzedKnowledgeOutput(
                topics = emptyList(),
                summary = "",
                entries = emptyList(),
                duplicateCount = 0,
                aiErrorNote = "AI analysis timed out; raw text is saved and searchable. Tap Re-analyze to retry."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI analysis failed for $fileName", e)
            AnalyzedKnowledgeOutput(
                topics = emptyList(),
                summary = "",
                entries = emptyList(),
                duplicateCount = 0,
                aiErrorNote = e.localizedMessage
                    ?: "AI analysis unavailable; raw document text is indexed locally. Tap Re-analyze later."
            )
        }
    }

    companion object {
        /**
         * Parses bulk pasted Q&A text supporting:
         * 1) JSON array: [{"question":"...","answer":"...","topic":"..."}]
         * 2) Q:/A: blocks
         * 3) Pipe-separated lines: Question | Answer
         */
        fun parsePastedKnowledge(raw: String, defaultTopic: String = "Imported"): List<ImportedQaPair> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return emptyList()

            // Try JSON array first
            if (trimmed.startsWith("[")) {
                try {
                    val arr = JSONArray(trimmed)
                    val parsed = mutableListOf<ImportedQaPair>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val q = obj.optString("question").ifBlank { obj.optString("q") }
                            .ifBlank { obj.optString("topic") }.trim()
                        val a = obj.optString("answer").ifBlank { obj.optString("a") }
                            .ifBlank { obj.optString("fact") }.trim()
                        val t = obj.optString("topic").trim().ifBlank { defaultTopic }
                        if (q.isNotEmpty() && a.isNotEmpty()) {
                            parsed.add(ImportedQaPair(q, a, t))
                        }
                    }
                    if (parsed.isNotEmpty()) return parsed
                } catch (_: Exception) {
                    // Fall through to text parsers
                }
            }

            // Try Q: / A: block format
            val qaRegex = Regex(
                "(?is)(?:^|\\n)\\s*(?:Q\\d*|Question|Sawal)\\s*[:\\-]\\s*(.+?)\\s*\\n\\s*(?:A\\d*|Answer|Jawab)\\s*[:\\-]\\s*(.+?)(?=\\n\\s*(?:Q\\d*|Question|Sawal)\\s*[:\\-]|\\z)"
            )
            val qaMatches = qaRegex.findAll(trimmed).mapNotNull { match ->
                val q = match.groupValues[1].trim()
                val a = match.groupValues[2].trim()
                if (q.isNotEmpty() && a.isNotEmpty()) ImportedQaPair(q, a, defaultTopic) else null
            }.toList()
            if (qaMatches.isNotEmpty()) return qaMatches

            // Try pipe-separated "Question | Answer" lines
            val pipeMatches = trimmed.lines().mapNotNull { line ->
                if (!line.contains("|")) return@mapNotNull null
                val parts = line.split("|", limit = 2)
                val q = parts.getOrNull(0)?.trim().orEmpty()
                val a = parts.getOrNull(1)?.trim().orEmpty()
                if (q.isNotEmpty() && a.isNotEmpty()) ImportedQaPair(q, a, defaultTopic) else null
            }
            return pipeMatches
        }
    }
}
