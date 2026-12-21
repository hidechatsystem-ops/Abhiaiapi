package com.example.data

import java.util.Locale
import kotlin.math.ln

data class RetrievedEntry(
    val entry: KnowledgeEntryEntity,
    val score: Double,
)

data class RetrievedChunk(
    val chunk: KnowledgeChunkEntity,
    val score: Double,
)

data class RetrievalResult(
    val matchedEntries: List<RetrievedEntry>,
    val matchedChunks: List<RetrievedChunk>,
    val sourceNames: List<String>,
) {
    val hasUploadedMatches: Boolean
        get() = matchedChunks.isNotEmpty() || matchedEntries.any { !it.entry.isBuiltIn }
}

object KnowledgeRetriever {

    private val STOP_WORDS = setOf(
        "the", "is", "are", "was", "were", "a", "an", "and", "or", "of", "to", "in", "on", "for",
        "with", "as", "by", "at", "from", "that", "this", "it", "be", "have", "has", "had", "not",
        "but", "what", "which", "who", "whom", "how", "why", "when", "where", "can", "will", "would",
        "should", "could", "do", "does", "did", "me", "my", "you", "your", "our", "we", "they",
        "kya", "hai", "hain", "ko", "ka", "ki", "ke", "se", "par", "mein", "aur", "ya", "bhi",
        "tha", "the", "thi", "kar", "karo", "karta", "karti", "batao", "mera", "meri", "mere",
        "tumhara", "tumhari", "tum", "aap", "mujhe", "ye", "wo", "iska", "uska", "ke liye",
        "है", "हैं", "का", "की", "के", "को", "में", "से", "पर", "और", "या", "क्या", "कौन", "कैसे"
    )

    // Matches Unicode letters/digits including Devanagari script
    private val TOKEN_REGEX = Regex("[\\p{L}\\p{M}\\p{N}]{2,}")

    fun tokenize(text: String): List<String> {
        return TOKEN_REGEX.findAll(text.lowercase(Locale.ROOT))
            .map { it.value }
            .filter { it !in STOP_WORDS }
            .toList()
    }

    fun tokenizeUnique(text: String): Set<String> = tokenize(text).toSet()

    fun normalizedFingerprint(question: String, answer: String): String {
        val combined = "${question.lowercase(Locale.ROOT)} ${answer.lowercase(Locale.ROOT)}"
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        return KnowledgeFileManager.sha256Text(combined)
    }

    fun isNearDuplicate(
        candidateQuestion: String,
        candidateAnswer: String,
        existing: List<KnowledgeEntryEntity>,
        threshold: Double = 0.72,
    ): Boolean {
        val candidateFp = normalizedFingerprint(candidateQuestion, candidateAnswer)
        val candidateTokens = tokenizeUnique("$candidateQuestion $candidateAnswer")
        if (candidateTokens.isEmpty()) return false

        for (item in existing) {
            if (item.contentFingerprint.isNotEmpty() && item.contentFingerprint == candidateFp) {
                return true
            }
            val existingTokens = tokenizeUnique("${item.questionOrTopic} ${item.answerOrFact}")
            if (existingTokens.isEmpty()) continue
            val intersection = candidateTokens.intersect(existingTokens).size.toDouble()
            val union = candidateTokens.union(existingTokens).size.toDouble()
            if (union > 0 && (intersection / union) >= threshold) {
                return true
            }
        }
        return false
    }

    fun chunkDocument(
        fileId: Long,
        sourceFileName: String,
        text: String,
        maxChunkChars: Int = 900,
        overlapChars: Int = 140,
    ): List<KnowledgeChunkEntity> {
        if (text.isBlank()) return emptyList()
        val paragraphs = text.split(Regex("\\n\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = mutableListOf<KnowledgeChunkEntity>()
        val buffer = StringBuilder()
        var currentHeading = sourceFileName.substringBeforeLast('.')

        fun flushBuffer() {
            val content = buffer.toString().trim()
            if (content.length >= 20) {
                chunks.add(
                    KnowledgeChunkEntity(
                        fileId = fileId,
                        sourceFileName = sourceFileName,
                        chunkIndex = chunks.size,
                        heading = currentHeading,
                        content = content,
                        tokens = tokenizeUnique(content).joinToString(" "),
                    )
                )
            }
        }

        for (para in paragraphs) {
            val looksLikeHeading = para.length in 3..80 && !para.contains('.') && para.lines().size == 1
            if (looksLikeHeading && buffer.isEmpty()) {
                currentHeading = para
            }

            if (buffer.isNotEmpty() && buffer.length + para.length + 2 > maxChunkChars) {
                flushBuffer()
                val tail = buffer.toString().takeLast(overlapChars)
                buffer.setLength(0)
                if (tail.isNotBlank()) buffer.append(tail).append("\n")
                if (looksLikeHeading) currentHeading = para
            }

            if (para.length > maxChunkChars) {
                var start = 0
                while (start < para.length) {
                    val end = (start + maxChunkChars).coerceAtMost(para.length)
                    val slice = para.substring(start, end).trim()
                    if (slice.length >= 20) {
                        chunks.add(
                            KnowledgeChunkEntity(
                                fileId = fileId,
                                sourceFileName = sourceFileName,
                                chunkIndex = chunks.size,
                                heading = currentHeading,
                                content = slice,
                                tokens = tokenizeUnique(slice).joinToString(" "),
                            )
                        )
                    }
                    if (end >= para.length) break
                    start = (end - overlapChars).coerceAtLeast(start + 1)
                }
            } else {
                if (buffer.isNotEmpty()) buffer.append("\n\n")
                buffer.append(para)
            }
        }

        if (buffer.isNotEmpty()) flushBuffer()
        return chunks
    }

    fun retrieve(
        query: String,
        entries: List<KnowledgeEntryEntity>,
        chunks: List<KnowledgeChunkEntity>,
        maxEntries: Int = 8,
        maxChunks: Int = 5,
    ): RetrievalResult {
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        val queryTokens = tokenizeUnique(cleanQuery)
        val enabledEntries = entries.filter { it.isEnabled && !it.isDuplicate }

        // Build document frequency map across chunks + entries for IDF weighting
        val totalDocs = (enabledEntries.size + chunks.size).coerceAtLeast(1)
        val dfMap = mutableMapOf<String, Int>()
        enabledEntries.forEach { entry ->
            val docTokens = tokenizeUnique("${entry.questionOrTopic} ${entry.answerOrFact} ${entry.topic} ${entry.keywords}")
            docTokens.forEach { dfMap[it] = (dfMap[it] ?: 0) + 1 }
        }
        chunks.forEach { chunk ->
            val docTokens = chunk.tokens.split(' ').filter { it.isNotBlank() }.toSet()
            docTokens.forEach { dfMap[it] = (dfMap[it] ?: 0) + 1 }
        }

        fun idf(token: String): Double {
            val df = dfMap[token] ?: 0
            return ln((totalDocs + 1.0) / (df + 1.0)) + 1.0
        }

        val scoredEntries = enabledEntries.mapNotNull { entry ->
            val hayQ = entry.questionOrTopic.lowercase(Locale.ROOT)
            val hayA = entry.answerOrFact.lowercase(Locale.ROOT)
            val hayTopic = entry.topic.lowercase(Locale.ROOT)
            val hayAll = "$hayQ $hayA $hayTopic ${entry.keywords.lowercase(Locale.ROOT)}"

            var score = 0.0
            if (cleanQuery.length >= 4 && hayAll.contains(cleanQuery)) score += 6.0

            val entryTokens = tokenizeUnique(hayAll)
            for (qt in queryTokens) {
                if (qt in entryTokens) {
                    val weight = idf(qt)
                    score += weight * if (hayQ.contains(qt)) 1.8 else 1.1
                } else if (qt.length >= 4 && entryTokens.any { it.startsWith(qt) || qt.startsWith(it) }) {
                    score += idf(qt) * 0.55
                }
            }

            // Slight boost for built-in core identity rules when relevant
            if (entry.isBuiltIn && score > 0.0) score += 0.5
            if (score > 0.9) RetrievedEntry(entry, score) else null
        }.sortedByDescending { it.score }.take(maxEntries)

        val scoredChunks = chunks.mapNotNull { chunk ->
            val hay = chunk.content.lowercase(Locale.ROOT)
            val chunkTokens = chunk.tokens.split(' ').filter { it.isNotBlank() }.toSet()
            var score = 0.0
            if (cleanQuery.length >= 4 && hay.contains(cleanQuery)) score += 5.0
            for (qt in queryTokens) {
                if (qt in chunkTokens) {
                    score += idf(qt) * 1.2
                } else if (qt.length >= 4 && chunkTokens.any { it.startsWith(qt) || qt.startsWith(it) }) {
                    score += idf(qt) * 0.5
                }
            }
            if (score > 1.2) RetrievedChunk(chunk, score) else null
        }.sortedByDescending { it.score }.take(maxChunks)

        // Ensure core persona entries are always visible if query asks identity/creator
        val finalEntries = scoredEntries.toMutableList()
        val existingIds = finalEntries.map { it.entry.id }.toSet()
        enabledEntries.filter { it.isBuiltIn && it.id !in existingIds }.forEach { core ->
            if (finalEntries.size < maxEntries + 4) {
                finalEntries.add(RetrievedEntry(core, 0.1))
            }
        }

        val sources = linkedSetOf<String>()
        scoredEntries.forEach { e ->
            val src = e.entry.sourceFileName?.takeIf { it.isNotBlank() }
            if (src != null) sources.add(src)
        }
        scoredChunks.forEach { c ->
            if (c.chunk.sourceFileName.isNotBlank()) sources.add(c.chunk.sourceFileName)
        }

        return RetrievalResult(
            matchedEntries = finalEntries,
            matchedChunks = scoredChunks,
            sourceNames = sources.toList()
        )
    }
}
