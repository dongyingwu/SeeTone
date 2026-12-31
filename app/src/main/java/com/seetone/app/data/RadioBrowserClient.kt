package com.seetone.app.data

import com.seetone.app.model.RadioStationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class RadioStationResult(
    val stationUuid: String,
    val name: String,
    val streamUrl: String,
    val codec: String,
    val bitrate: Int,
    val country: String,
    val countryCode: String,
    val tags: String,
    val isHls: Boolean,
    val clickCount: Int = 0
) {
    fun toConfig(): RadioStationConfig = RadioStationConfig(
        stationUuid = stationUuid,
        streamUrl = streamUrl,
        codec = codec,
        bitrate = bitrate,
        country = countryCode.ifBlank { country },
        tags = tags,
        isHls = isHls
    )

    val subtitleBadge: String
        get() = buildList {
            if (codec.isNotBlank()) add(codec.uppercase(Locale.ROOT))
            if (bitrate > 0) add("${bitrate}k")
            if (countryCode.isNotBlank()) add(countryCode)
            else if (country.isNotBlank()) add(country)
            if (isHls) add("HLS")
        }.joinToString(" · ")
}

/**
 * Queries the public Radio Browser directory (no API key required) with multiple mirror fallbacks.
 * Includes smart keyword / CJK-bigram fallback and relevance ranking so queries like "上海戏曲"
 * surface "上海戏剧曲艺广播" alongside other matching Shanghai and opera stations.
 */
object RadioBrowserClient {

    private val SERVERS = listOf(
        "https://de1.api.radio-browser.info",
        "https://fi1.api.radio-browser.info",
        "https://at1.api.radio-browser.info"
    )

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000
    private const val FALLBACK_THRESHOLD = 5
    private const val FALLBACK_TERM_LIMIT = 60

    suspend fun searchStations(query: String, limit: Int = 25): Result<List<RadioStationResult>> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

            val collected = LinkedHashMap<String, RadioStationResult>()
            val exactResult = fetchQuery(
                params = mapOf(
                    "name" to trimmed,
                    "hidebroken" to "true",
                    "order" to "clickcount",
                    "reverse" to "true",
                    "limit" to limit.toString()
                )
            )

            var lastError: Throwable? = exactResult.exceptionOrNull()
            exactResult.getOrNull()?.forEach { collected.putIfAbsent(it.streamUrl, it) }

            // When exact substring search returns too few hits, expand into keyword/CJK-bigram
            // searches across both station names and tags, then rank by match quality.
            if (collected.size < FALLBACK_THRESHOLD) {
                val terms = buildFallbackTerms(trimmed)
                val extras = coroutineScope {
                    terms.flatMap { term ->
                        listOf(
                            async {
                                fetchQuery(
                                    params = mapOf(
                                        "name" to term,
                                        "hidebroken" to "true",
                                        "order" to "clickcount",
                                        "reverse" to "true",
                                        "limit" to FALLBACK_TERM_LIMIT.toString()
                                    )
                                )
                            },
                            async {
                                fetchQuery(
                                    params = mapOf(
                                        "tag" to term,
                                        "hidebroken" to "true",
                                        "order" to "clickcount",
                                        "reverse" to "true",
                                        "limit" to "25"
                                    )
                                )
                            }
                        )
                    }.awaitAll()
                }
                for (res in extras) {
                    res.fold(
                        onSuccess = { list ->
                            list.forEach { collected.putIfAbsent(it.streamUrl, it) }
                        },
                        onFailure = { err ->
                            if (lastError == null) lastError = err
                        }
                    )
                }
            }

            if (collected.isEmpty() && lastError != null) {
                return@withContext Result.failure(lastError!!)
            }

            val ranked = rankStations(trimmed, collected.values.toList()).take(limit)
            Result.success(ranked)
        }

    private fun fetchQuery(params: Map<String, String>): Result<List<RadioStationResult>> {
        val qs = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val path = "/json/stations/search?$qs"

        var lastError: Throwable? = null
        for (base in SERVERS) {
            try {
                val conn = (URL("$base$path").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("User-Agent", "SeeTone/1.0")
                    setRequestProperty("Accept", "application/json")
                }
                val body = try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IOException("HTTP $code: ${conn.responseMessage}")
                    }
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally {
                    conn.disconnect()
                }
                return Result.success(parseStationsJson(body))
            } catch (e: Exception) {
                lastError = e
            }
        }
        return Result.failure(lastError ?: IOException("Radio directory unavailable"))
    }

    /**
     * Splits a query into useful fallback search terms:
     * - Whitespace-separated words (length >= 2 for ASCII)
     * - For contiguous CJK runs of length >= 3, non-overlapping 2-char chunks (e.g. "上海戏曲" -> ["上海", "戏曲"])
     *   plus a tail bigram when odd-length (e.g. "上海戏" -> ["上海", "海戏"]).
     */
    internal fun buildFallbackTerms(query: String): List<String> {
        val terms = linkedSetOf<String>()
        val rawTokens = query.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }

        for (token in rawTokens) {
            if (containsCjk(token)) {
                var i = 0
                while (i < token.length) {
                    val start = i
                    val isCjk = isCjkChar(token[i])
                    while (i < token.length && isCjkChar(token[i]) == isCjk) i++
                    val run = token.substring(start, i)
                    if (isCjk) {
                        if (run.length >= 2) {
                            // Add non-overlapping bigrams first (e.g. "上海", "戏曲")
                            var idx = 0
                            while (idx + 2 <= run.length) {
                                terms.add(run.substring(idx, idx + 2))
                                idx += 2
                            }
                            // If odd length, include the trailing bigram too
                            if (run.length % 2 == 1 && run.length >= 3) {
                                terms.add(run.substring(run.length - 2))
                            }
                        } else {
                            terms.add(run)
                        }
                    } else if (run.length >= 2) {
                        terms.add(run)
                    }
                }
            } else if (token.length >= 2) {
                terms.add(token)
            }
        }

        // Exclude exact full query if it's already the only thing searched
        val fullLower = query.trim().lowercase(Locale.ROOT)
        val filtered = terms.filter { it.lowercase(Locale.ROOT) != fullLower }
        return (if (filtered.isNotEmpty()) filtered else terms.toList()).take(6)
    }

    /**
     * Ranks candidate stations by relevance to [query]:
     * 1. Exact full-query substring in station name
     * 2. All query characters appearing in order in station name (matches "上海戏曲" -> "上海戏剧曲艺广播")
     * 3. Term overlap in name & tags + unique character coverage
     * 4. Popularity tie-breaker (clickCount)
     */
    internal fun rankStations(
        query: String,
        candidates: List<RadioStationResult>
    ): List<RadioStationResult> {
        val normQuery = query.trim().lowercase(Locale.ROOT)
        val compactQuery = normQuery.filterNot { it.isWhitespace() }
        val terms = buildFallbackTerms(query).map { it.lowercase(Locale.ROOT) }
        val uniqueQueryChars = compactQuery.toSet()

        return candidates.sortedByDescending { station ->
            scoreStation(station, normQuery, compactQuery, terms, uniqueQueryChars)
        }
    }

    private fun scoreStation(
        station: RadioStationResult,
        normQuery: String,
        compactQuery: String,
        terms: List<String>,
        uniqueQueryChars: Set<Char>
    ): Double {
        val nameLower = station.name.lowercase(Locale.ROOT)
        val tagsLower = station.tags.lowercase(Locale.ROOT)
        var score = 0.0

        if (normQuery.isNotEmpty() && nameLower.contains(normQuery)) {
            score += 1000.0
        }
        if (compactQuery.length >= 2 && isSubsequence(compactQuery, nameLower)) {
            score += 400.0
        }

        if (uniqueQueryChars.isNotEmpty()) {
            val combined = nameLower + tagsLower
            val matchedChars = uniqueQueryChars.count { it in combined }
            score += (matchedChars.toDouble() / uniqueQueryChars.size.toDouble()) * 250.0
        }

        for (term in terms) {
            if (nameLower.contains(term)) {
                score += 120.0
            } else if (tagsLower.contains(term)) {
                score += 50.0
            }
        }

        // Gentle popularity tie-breaker (caps well below a single keyword match)
        score += kotlin.math.ln1p(station.clickCount.coerceAtLeast(0).toDouble()).coerceAtMost(20.0)
        return score
    }

    private fun isSubsequence(needle: String, haystack: String): Boolean {
        var ni = 0
        var hi = 0
        while (ni < needle.length && hi < haystack.length) {
            if (needle[ni] == haystack[hi]) ni++
            hi++
        }
        return ni == needle.length
    }

    private fun containsCjk(s: String): Boolean = s.any(::isCjkChar)

    private fun isCjkChar(c: Char): Boolean {
        val block = Character.UnicodeBlock.of(c)
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
            block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_B ||
            block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS ||
            block == Character.UnicodeBlock.HIRAGANA ||
            block == Character.UnicodeBlock.KATAKANA ||
            block == Character.UnicodeBlock.HANGUL_SYLLABLES
    }

    internal fun parseStationsJson(json: String): List<RadioStationResult> {
        val arr = JSONArray(json)
        val seenUrls = hashSetOf<String>()
        val results = mutableListOf<RadioStationResult>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            val resolved = obj.optString("url_resolved").trim()
            val url = resolved.ifEmpty { obj.optString("url").trim() }
            if (name.isEmpty() || url.isEmpty()) continue
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            if (!seenUrls.add(url)) continue

            val isHls = obj.optInt("hls", 0) == 1 || url.lowercase(Locale.ROOT).contains(".m3u8")
            results.add(
                RadioStationResult(
                    stationUuid = obj.optString("stationuuid", url),
                    name = name,
                    streamUrl = url,
                    codec = obj.optString("codec", "").trim(),
                    bitrate = obj.optInt("bitrate", 0).coerceAtLeast(0),
                    country = obj.optString("country", "").trim(),
                    countryCode = obj.optString("countrycode", "").trim(),
                    tags = obj.optString("tags", "").trim(),
                    isHls = isHls,
                    clickCount = obj.optInt("clickcount", 0).coerceAtLeast(0)
                )
            )
        }
        return results
    }
}
