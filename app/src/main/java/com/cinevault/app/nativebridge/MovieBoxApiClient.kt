package com.cinevault.app.nativebridge

import android.util.Base64
import android.util.Log
import com.cinevault.app.domain.model.AudioDubOption
import com.cinevault.app.domain.model.EpisodeDetail
import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.model.SeasonInfo
import com.cinevault.app.domain.model.StreamInfo
import com.cinevault.app.domain.model.SubjectDetail
import com.cinevault.app.domain.model.Subtitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/**
 * Pure-Kotlin MovieBox BFF client with:
 * - Cancellable HTTP requests (eliminates search typing crashes / deadlocks)
 * - Real subject metadata (`/subject-api/get`: real `subjectType`, real `seasons`/`maxEp`, real `dubs`)
 * - Full localized dub discovery (Hindi, Tamil, Telugu, English, Original — both `dubs` array & sibling releases)
 * - Fast parallel full-length HD stream resolution (prioritizes true 1080p/720p streams, caches
 *   verified quality variants for instant in-player switching, and preserves proven DASH fallback).
 */
class MovieBoxApiClient {

    private data class SessionState(
        val token: String,
        val expiresAtSec: Long,
        val createdAtSec: Long
    ) {
        fun isValid(): Boolean {
            if (token.isBlank()) return false
            val nowSec = System.currentTimeMillis() / 1000L
            return if (expiresAtSec > 0L) {
                nowSec + 60L < expiresAtSec
            } else {
                nowSec < createdAtSec + 7L * 24L * 3600L
            }
        }
    }

    private data class CandidateStream(
        val info: StreamInfo,
        val resolutionScore: Int,
        val matchesTargetQuality: Boolean,
        val isDirectMp4OrHls: Boolean,
        val durationSeconds: Int,
        val isPreviewLimited: Boolean,
        val sizeBytes: Long = 0L
    )

    private data class CachedQualityEntry(
        val streamsByRes: Map<Int, StreamInfo>,
        val cachedAtMs: Long
    )

    private val sessionMutex = Mutex()
    @Volatile
    private var session: SessionState? = null
    private val activeHostIndex = AtomicInteger(0)

    private val detailCache = ConcurrentHashMap<String, SubjectDetail>()
    private val detectorCache = ConcurrentHashMap<String, JSONArray>()
    private val detailPathCache = ConcurrentHashMap<String, String>()
    private val verifiedQualityCache = ConcurrentHashMap<String, CachedQualityEntry>()

    private val userAgent: String
    private val baseClientInfo: JSONObject
    private val spoofedIp: String

    init {
        val androidVersions = listOf(
            "11" to "RP1A.200720.011",
            "12" to "S1B.220414.015",
            "13" to "TQ2A.230405.003"
        )
        val devices = listOf(
            "23078RKD5C" to "Redmi",
            "22101316G" to "Redmi",
            "2201117TG" to "Redmi",
            "M2012K11AG" to "Redmi"
        )
        val versionCodes = listOf(50020118, 50020119, 50020120, 50020121)
        val android = androidVersions.random()
        val device = devices.random()
        val versionCode = versionCodes.random()
        val deviceId = randomHex(32)
        val gaid = UUID.randomUUID().toString()

        userAgent = "com.community.oneroom/$versionCode (Linux; U; Android ${android.first}; en_US; ${device.first}; Build/${android.second}; Cronet/135.0.7012.3)"
        baseClientInfo = JSONObject().apply {
            put("package_name", "com.community.oneroom")
            put("version_name", "4.0.01.0813.03")
            put("version_code", versionCode)
            put("os", "android")
            put("os_version", android.first)
            put("install_ch", "ps")
            put("device_id", deviceId)
            put("install_store", "ps")
            put("gaid", gaid)
            put("brand", device.second)
            put("model", device.first)
            put("system_language", "en")
            put("net", "NETWORK_WIFI")
            // Match India MCC/MNC (40401) & timezone so full-length regional & Hindi dub catalogs are served cleanly
            put("region", "IN")
            put("timezone", "Asia/Kolkata")
            put("sp_code", "40401")
            put("X-Play-Mode", "2")
        }
        val prefixes = listOf("103.241", "49.36", "117.195", "106.198", "122.162", "157.32", "182.70")
        spoofedIp = "${prefixes.random()}.${Random.nextInt(1, 254)}.${Random.nextInt(1, 254)}"
    }

    suspend fun search(query: String): List<Movie> = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val payload = JSONObject().apply {
            put("keyword", query.trim())
            put("page", 1)
            put("perPage", 20)
            put("subjectType", 0)
        }
        val data = postJson("/wefeed-mobile-bff/subject-api/search/v2", payload)
        parseSearchResults(data)
    }

    suspend fun getSubjectDetail(
        subjectId: String,
        fallbackTitle: String = ""
    ): SubjectDetail = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        detailCache[subjectId]?.let { cached ->
            if (cached.dubs.size > 1 || cached.seasons.isNotEmpty() || cached.overview.isNotBlank()) {
                return@withContext cached
            }
        }

        val primaryData = runCatching {
            getJson("/wefeed-mobile-bff/subject-api/get?subjectId=$subjectId")
        }.recoverCatching { err ->
            if (err is CancellationException) throw err
            getJson("/wefeed-mobile-bff/subject-api/detail?subjectId=$subjectId")
        }.getOrNull()

        val dataObj = primaryData ?: JSONObject()
        val subjectObj = dataObj.optJSONObject("subject") ?: dataObj

        val detailPath = subjectObj.optString("detailPath")
            .ifBlank { dataObj.optString("detailPath") }
            .trim()
        if (detailPath.isNotEmpty()) {
            detailPathCache[subjectId] = detailPath
        }

        // Cache direct resourceDetectors if present for full-length stream resolution
        val detectors = dataObj.optJSONArray("resourceDetectors")
            ?: dataObj.optJSONObject("resource")?.optJSONArray("resourceDetectors")
        if (detectors != null && detectors.length() > 0) {
            detectorCache[subjectId] = detectors
        }

        val title = subjectObj.optString("title")
            .ifBlank { subjectObj.optString("name") }
            .ifBlank { fallbackTitle }
        val year = extractYear(
            subjectObj.optString("releaseDate")
                .ifBlank { subjectObj.optString("year") }
        )
        val posterUrl = subjectObj.optJSONObject("cover")?.optString("url").orEmpty()
            .ifBlank { subjectObj.optString("coverUrl") }
            .ifBlank { subjectObj.optString("poster") }
        val overview = subjectObj.optString("description")
            .ifBlank { subjectObj.optString("overview") }
            .ifBlank { subjectObj.optString("intro") }
        val genre = subjectObj.optString("genre")
            .ifBlank { subjectObj.optString("genres") }
            .replace(",", " • ")
        val durationSec = subjectObj.optInt("duration", 0)
        val durationMin = if (durationSec > 300) durationSec / 60 else durationSec
        val rating = subjectObj.optString("imdbRatingValue").toDoubleOrNull()
            ?: subjectObj.optDouble("rating", 0.0).takeIf { !it.isNaN() }
            ?: 0.0

        val subjectType = subjectObj.optInt("subjectType", 0)
        val seasons = parseSeasons(dataObj)
        val isSeries = subjectType == 2 || seasons.any { it.episodeCount > 0 }

        // 1. Extract dubs from /subject-api/get payload
        val dubMap = LinkedHashMap<String, AudioDubOption>()
        parseDubsIntoMap(dataObj, dubMap)

        // 2. If dubs array was missing/single, try dedicated /subject-api/dub-info endpoint
        if (dubMap.size <= 1) {
            runCatching {
                val dubInfo = getJson("/wefeed-mobile-bff/subject-api/dub-info?subjectId=$subjectId")
                parseDubsIntoMap(dubInfo, dubMap)
            }.onFailure { if (it is CancellationException) throw it }
        }

        // Ensure current subjectId is represented cleanly
        val currentDetectedLang = detectLanguageFromTitle(title)
        if (!dubMap.containsKey(subjectId)) {
            dubMap[subjectId] = AudioDubOption(
                subjectId = subjectId,
                language = currentDetectedLang?.lowercase(Locale.US) ?: "orig",
                label = currentDetectedLang ?: "Original Audio",
                isOriginal = currentDetectedLang == null
            )
        }

        // 3. Also discover sibling dubbed releases (e.g., "Venom [Hindi]", "The Avengers [Hindi]")
        //    because MovieBox often stores Hindi/Tamil/Telugu dubs as separate sibling subjectIds!
        val hasHindi = dubMap.values.any { it.label.contains("Hindi", ignoreCase = true) }
        val baseTitle = stripLanguageTag(title)
        if (baseTitle.length >= 2 && (!hasHindi || dubMap.size <= 1)) {
            discoverSiblingDubs(
                baseTitle = baseTitle,
                currentSubjectId = subjectId,
                currentYear = year,
                dubMap = dubMap
            )
        }

        val sortedDubs = sortDubOptions(dubMap.values.toList(), subjectId)

        val detail = SubjectDetail(
            subjectId = subjectId,
            title = title,
            year = year,
            posterUrl = posterUrl,
            overview = overview,
            genre = genre,
            durationMinutes = durationMin,
            rating = rating,
            isSeries = isSeries,
            seasons = seasons,
            dubs = sortedDubs
        )
        detailCache[subjectId] = detail
        detail
    }

    fun getCachedAvailableQualities(subjectId: String, episode: String?): List<String> {
        val key = qualityCacheKey(subjectId, episode)
        val entry = verifiedQualityCache[key] ?: return emptyList()
        if (System.currentTimeMillis() - entry.cachedAtMs > QUALITY_CACHE_TTL_MS) return emptyList()
        return entry.streamsByRes.keys
            .filter { it >= 360 }
            .sortedDescending()
            .map { "${it}p" }
    }

    suspend fun getCachedStreamForQuality(
        subjectId: String,
        episode: String?,
        quality: String
    ): StreamInfo? = withContext(Dispatchers.IO) {
        val key = qualityCacheKey(subjectId, episode)
        val entry = verifiedQualityCache[key] ?: return@withContext null
        if (System.currentTimeMillis() - entry.cachedAtMs > QUALITY_CACHE_TTL_MS) return@withContext null
        val targetRes = quality.filter { it.isDigit() }.toIntOrNull() ?: 1080
        val candidate = entry.streamsByRes[targetRes]
            ?: entry.streamsByRes.entries.minByOrNull { kotlin.math.abs(it.key - targetRes) }?.value
            ?: return@withContext null
        // Verify candidate is still reachable (fast single 64KB probe)
        verifyPlayableFullLengthCandidate(
            info = candidate,
            primaryDurSec = 900,
            minRequiredBytesIfUnknownDuration = 40L * 1024L * 1024L
        )
    }

    /**
     * Checks if a resolved DASH stream is a 15-minute preview cap (~14:59 / 15:00).
     * Runs MovieBox's real full-length endpoints **in parallel** for fast startup, strictly
     * prioritizes the user's requested HD quality (`1080p` > `720p` > `480p`), verifies HTTP 200/206
     * playability + true full-length duration via MP4 `mvhd` / file size, and caches all discovered
     * quality tiers for instant in-player switching.
     *
     * Preserves working playback: if no full-length stream passes verification, returns
     * [primaryStream] untouched.
     */
    suspend fun upgradeIfPreviewStream(
        primaryStream: StreamInfo,
        subjectId: String,
        quality: String,
        episode: String?,
        expectedDurationMinutes: Int = 0,
        forcePreviewDetected: Boolean = false
    ): StreamInfo = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()

        val targetResNum = quality.filter { it.isDigit() }.toIntOrNull() ?: 1080
        val cacheKey = qualityCacheKey(subjectId, episode)

        // Instant hit: if we already resolved & verified full-length qualities for this title recently
        verifiedQualityCache[cacheKey]?.takeIf {
            System.currentTimeMillis() - it.cachedAtMs <= QUALITY_CACHE_TTL_MS
        }?.let { cached ->
            val exact = cached.streamsByRes[targetResNum]
            if (exact != null) {
                return@withContext exact
            }
        }

        if (!primaryStream.streamType.equals("dash", ignoreCase = true) && !forcePreviewDetected) {
            return@withContext primaryStream
        }

        val probedDurSec = if (primaryStream.streamType.equals("dash", ignoreCase = true)) {
            probeDashDurationSeconds(
                mpdUrl = primaryStream.streamUrl,
                cookie = primaryStream.cookies,
                headers = primaryStream.headers
            )
        } else {
            null
        }

        val primaryDurSec = probedDurSec ?: if (forcePreviewDetected) 900 else 0
        val shouldUpgrade = forcePreviewDetected ||
            (probedDurSec != null && isLikely15MinPreview(probedDurSec, expectedDurationMinutes))

        if (!shouldUpgrade) {
            return@withContext primaryStream
        }

        Log.w(TAG, "Detected 15-min preview cap (${primaryDurSec}s, forced=$forcePreviewDetected) for $subjectId; querying full-length HD mirrors in parallel")

        val (se, ep) = parseSeasonEpisode(episode)
        val isSeriesEpisode = se > 0 && ep > 0
        val targetRes = targetResNum.toString()
        val discoveredResourceIds = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
        val discoveredFailUrls = java.util.Collections.synchronizedSet(LinkedHashSet<String>().apply {
            add(primaryStream.streamUrl)
        })
        var activeSubtitles = primaryStream.subtitles

        // Run Sources 1, 2, 4, and 5 IN PARALLEL with tight timeouts for blazing-fast startup!
        val parallelCandidates = coroutineScope {
            val source1Deferred = async(Dispatchers.IO) {
                withTimeoutOrNull(4_000L) {
                    val path = if (isSeriesEpisode) {
                        "/wefeed-mobile-bff/subject-api/play-info/v2?subjectId=$subjectId&se=$se&ep=$ep&isVip=true"
                    } else {
                        "/wefeed-mobile-bff/subject-api/play-info/v2?subjectId=$subjectId&isVip=true"
                    }
                    runCatching {
                        val vipData = getJson(path, playModeOverride = "1")
                        if (activeSubtitles.isEmpty()) {
                            val parsedSubs = parseSubtitles(vipData)
                            if (parsedSubs.isNotEmpty()) activeSubtitles = parsedSubs
                        }
                        harvestResourceIdsAndFailUrls(vipData, discoveredResourceIds, discoveredFailUrls)
                        extractCandidatesFromPlayPayload(vipData, targetRes, activeSubtitles)
                    }.getOrElse { err ->
                        if (err is CancellationException) throw err
                        emptyList()
                    }
                } ?: emptyList()
            }

            val source2Deferred = async(Dispatchers.IO) {
                withTimeoutOrNull(4_000L) {
                    // Request resolution=0 so MovieBox returns ALL qualities (1080p, 720p, 480p) in one call
                    val resPath = "/wefeed-mobile-bff/subject-api/resource/v2?subjectId=$subjectId" +
                        "&se=$se&epFrom=$ep&epTo=$ep&page=1&perPage=20&resolution=0&isVip=true&pagerMode=0"
                    runCatching {
                        val resData = getJson(resPath, playModeOverride = "1")
                        harvestResourceIdsAndFailUrls(resData, discoveredResourceIds, discoveredFailUrls)
                        val out = mutableListOf<CandidateStream>()
                        out += extractCandidatesFromPlayPayload(resData, targetRes, activeSubtitles)
                        val resList = resData.optJSONArray("list")
                            ?: resData.optJSONArray("resources")
                            ?: resData.optJSONArray("items")
                        if (resList != null && resList.length() > 0) {
                            out += extractCandidatesFromDetectors(resList, targetRes, activeSubtitles)
                        }
                        out
                    }.getOrElse { err ->
                        if (err is CancellationException) throw err
                        emptyList()
                    }
                } ?: emptyList()
            }

            val source4Deferred = async(Dispatchers.IO) {
                val cachedDet = detectorCache[subjectId]
                if (cachedDet != null && cachedDet.length() > 0) {
                    extractCandidatesFromDetectors(cachedDet, targetRes, activeSubtitles)
                } else {
                    withTimeoutOrNull(3_500L) {
                        runCatching {
                            val detData = getJson("/wefeed-mobile-bff/subject-api/get?subjectId=$subjectId")
                            val dp = detData.optJSONObject("subject")?.optString("detailPath").orEmpty()
                                .ifBlank { detData.optString("detailPath") }
                            if (dp.isNotBlank()) detailPathCache[subjectId] = dp
                            val arr = detData.optJSONArray("resourceDetectors")
                                ?: detData.optJSONObject("resource")?.optJSONArray("resourceDetectors")
                            if (arr != null && arr.length() > 0) {
                                detectorCache[subjectId] = arr
                                extractCandidatesFromDetectors(arr, targetRes, activeSubtitles)
                            } else {
                                emptyList()
                            }
                        }.getOrElse { err ->
                            if (err is CancellationException) throw err
                            emptyList()
                        }
                    } ?: emptyList()
                }
            }

            val source5Deferred = async(Dispatchers.IO) {
                withTimeoutOrNull(4_500L) {
                    runCatching {
                        fetchH5WebCandidatesParallel(
                            subjectId = subjectId,
                            se = se,
                            ep = ep,
                            isSeriesEpisode = isSeriesEpisode,
                            targetRes = targetRes,
                            existingSubtitles = activeSubtitles
                        )
                    }.getOrElse { err ->
                        if (err is CancellationException) throw err
                        emptyList()
                    }
                } ?: emptyList()
            }

            awaitAll(source1Deferred, source2Deferred, source4Deferred, source5Deferred).flatten()
        }

        val candidates = parallelCandidates.toMutableList()

        // Only query Source 3 (/resource-position/v2 failover) if we don't already have a target HD candidate
        val alreadyHasTargetHd = candidates.any {
            !it.isPreviewLimited &&
                it.matchesTargetQuality &&
                it.info.streamUrl != primaryStream.streamUrl &&
                !isDeprecationNoticeUrl(it.info.streamUrl)
        }
        if (!alreadyHasTargetHd) {
            val failUrlForQuery = java.net.URLEncoder.encode(
                discoveredFailUrls.firstOrNull { !it.endsWith("index.mpd") } ?: primaryStream.streamUrl,
                "UTF-8"
            )
            val rids = discoveredResourceIds.take(2).ifEmpty { listOf("") }
            val failoverCandidates = coroutineScope {
                rids.map { rid ->
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(3_500L) {
                            runCatching {
                                val posPath = buildString {
                                    append("/wefeed-mobile-bff/subject-api/resource-position/v2?subjectId=").append(subjectId)
                                    append("&se=").append(se)
                                    append("&ep=").append(ep)
                                    if (rid.isNotBlank()) append("&resourceId=").append(rid)
                                    append("&failUrl=").append(failUrlForQuery)
                                    append("&failCode=404&resourceNum=0&isVip=true")
                                }
                                val posData = getJson(posPath, playModeOverride = "1")
                                buildList {
                                    addAll(extractCandidatesFromPlayPayload(posData, targetRes, activeSubtitles))
                                    extractSingleObjectCandidate(posData, targetRes, activeSubtitles)?.let { add(it) }
                                }
                            }.getOrElse { err ->
                                if (err is CancellationException) throw err
                                emptyList()
                            }
                        } ?: emptyList()
                    }
                }.awaitAll().flatten()
            }
            candidates += failoverCandidates
        }

        // Sort strictly by requested quality & highest true HD resolution FIRST (never pick 544p over 1080p!)
        val minRequiredBytes = if (isSeriesEpisode) 55L * 1024L * 1024L else 180L * 1024L * 1024L
        val filtered = candidates
            .distinctBy { it.info.streamUrl }
            .filter { cand ->
                cand.info.streamUrl != primaryStream.streamUrl &&
                    !isDeprecationNoticeUrl(cand.info.streamUrl) &&
                    (cand.durationSeconds == 0 || cand.durationSeconds > primaryDurSec + 120)
            }
            .sortedWith(
                compareByDescending<CandidateStream> { !it.isPreviewLimited }
                    .thenByDescending { it.matchesTargetQuality }
                    .thenByDescending { it.resolutionScore }
                    .thenByDescending { it.sizeBytes }
                    .thenByDescending { it.durationSeconds > primaryDurSec + 120 }
            )

        // Probe the top candidates in small parallel batches while preserving exact HD priority order
        val bestVerifiedByRes = LinkedHashMap<Int, StreamInfo>()
        var chosenStream: StreamInfo? = null
        val batchSize = 3
        var offset = 0
        while (offset < filtered.size && chosenStream == null) {
            currentCoroutineContext().ensureActive()
            val batch = filtered.subList(offset, minOf(offset + batchSize, filtered.size))
            val results = coroutineScope {
                batch.map { cand ->
                    async(Dispatchers.IO) {
                        val verified = verifyPlayableFullLengthCandidate(
                            info = cand.info,
                            primaryDurSec = primaryDurSec.coerceAtLeast(900),
                            minRequiredBytesIfUnknownDuration = minRequiredBytes,
                            knownFullDuration = cand.durationSeconds > primaryDurSec + 120
                        )
                        cand to verified
                    }
                }.awaitAll()
            }
            for ((cand, verified) in results) {
                if (verified != null) {
                    val bucket = normalizeStandardResolutionBucket(cand.resolutionScore)
                    if (bucket > 0 && !bestVerifiedByRes.containsKey(bucket)) {
                        bestVerifiedByRes[bucket] = verified
                    }
                    if (chosenStream == null) {
                        chosenStream = verified
                    }
                }
            }
            offset += batchSize
        }

        // Also cache remaining distinct resolution tiers (with verified headers template) so player quality menu lists them
        if (chosenStream != null) {
            val verifiedHeaders = chosenStream.headers
            for (cand in filtered) {
                val bucket = normalizeStandardResolutionBucket(cand.resolutionScore)
                if (bucket >= 360 && !bestVerifiedByRes.containsKey(bucket)) {
                    val templatedHeaders = if (cand.info.streamType.equals("dash", ignoreCase = true)) {
                        cand.info.headers
                    } else {
                        verifiedHeaders.ifEmpty { cand.info.headers }
                    }
                    bestVerifiedByRes[bucket] = cand.info.copy(headers = templatedHeaders)
                }
            }
            if (bestVerifiedByRes.isNotEmpty()) {
                verifiedQualityCache[cacheKey] = CachedQualityEntry(
                    streamsByRes = bestVerifiedByRes,
                    cachedAtMs = System.currentTimeMillis()
                )
            }
            Log.i(TAG, "Upgraded $subjectId from ${primaryDurSec}s preview to verified full-length ${chosenStream.streamType} (qualities=${bestVerifiedByRes.keys}): ${chosenStream.streamUrl}")
            return@withContext chosenStream
        }

        // No verified full-length alternative found — preserve the working primary DASH stream!
        primaryStream
    }

    suspend fun resolveStream(
        subjectId: String,
        quality: String,
        episode: String?,
        expectedDurationMinutes: Int = 0
    ): StreamInfo = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val dashFirst = resolveDashOnly(subjectId, quality, episode)
        upgradeIfPreviewStream(
            primaryStream = dashFirst,
            subjectId = subjectId,
            quality = quality,
            episode = episode,
            expectedDurationMinutes = expectedDurationMinutes
        )
    }

    suspend fun resolveDashOnly(
        subjectId: String,
        quality: String,
        episode: String?
    ): StreamInfo = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val (se, ep) = parseSeasonEpisode(episode)
        val targetRes = quality.filter { it.isDigit() }
        val isSeriesEpisode = se > 0 && ep > 0

        val playV2Path = if (isSeriesEpisode) {
            "/wefeed-mobile-bff/subject-api/play-info/v2?subjectId=$subjectId&se=$se&ep=$ep&isVip=true"
        } else {
            "/wefeed-mobile-bff/subject-api/play-info/v2?subjectId=$subjectId&isVip=true"
        }

        val data = getJson(playV2Path)
        val subtitles = parseSubtitles(data)
        parseWorkingDashFirst(data, targetRes, subtitles)
            ?: throw IllegalStateException("No playable stream found for subject $subjectId")
    }

    /**
     * Exact mirror of the proven Rust `parse_stream_info`: prefers `signCookie`-decoded DASH
     * manifest first, falling back to non-deprecation raw URL only if no DASH policy exists.
     */
    private fun parseWorkingDashFirst(
        data: JSONObject,
        targetRes: String,
        subtitles: List<Subtitle>
    ): StreamInfo? {
        val streams = data.optJSONArray("streams") ?: return null
        val dataSignCookie = data.optString("signCookie")
        var fallback: StreamInfo? = null

        for (i in 0 until streams.length()) {
            val stream = streams.optJSONObject(i) ?: continue
            val signCookie = stream.optString("signCookie")
            val streamCookie = stream.optString("cookie").ifBlank { stream.optString("cookies") }
            val cleanCookie = normalizeCookieHeader(listOf(signCookie, streamCookie, dataSignCookie))
            val rawUrl = stream.optString("url")

            val playableUrl = resolveDashManifestFromPolicy(cleanCookie)
                ?: resolveDashManifestFromPolicy(signCookie)
                ?: rawUrl.takeIf { it.startsWith("http") && !isDeprecationNoticeUrl(it) }
                ?: continue

            val streamType = detectStreamType(playableUrl, stream.optString("format"))
            val headers = if (streamType == "dash") {
                mapOf(
                    "Referer" to STREAM_REFERER,
                    "User-Agent" to userAgent
                )
            } else {
                mapOf("User-Agent" to userAgent)
            }
            val info = StreamInfo(
                streamUrl = playableUrl,
                streamType = streamType,
                cookies = cleanCookie,
                headers = headers,
                subtitles = subtitles,
                expiresAt = 0L
            )
            val resolutions = stream.optString("resolutions")
                .ifBlank { data.optString("displayResolutions") }
            if (targetRes.isNotBlank() && resolutions.split(',').any { it.trim() == targetRes }) {
                return info
            }
            if (fallback == null) {
                fallback = info
            }
        }
        return fallback
    }

    /**
     * Queries MovieBox's Web/H5 BFF (`/wefeed-h5-bff/web/subject/download` & `/play`) across
     * all H5 hosts IN PARALLEL for fast HD MP4 discovery.
     */
    private suspend fun fetchH5WebCandidatesParallel(
        subjectId: String,
        se: Int,
        ep: Int,
        isSeriesEpisode: Boolean,
        targetRes: String,
        existingSubtitles: List<Subtitle>
    ): List<CandidateStream> = coroutineScope {
        val detailPath = detailPathCache[subjectId].orEmpty()
        val detailType = if (isSeriesEpisode) "/tv/detail" else "/movie/detail"
        val webReferer = if (detailPath.isNotBlank()) {
            "https://fmoviesunblocked.net/spa/videoPlayPage/movies/$detailPath?id=$subjectId&type=$detailType"
        } else {
            "https://h5.aoneroom.com/"
        }

        val paths = listOf(
            "/wefeed-h5-bff/web/subject/download?subjectId=$subjectId&se=$se&ep=$ep",
            "/wefeed-h5-bff/web/subject/play?subjectId=$subjectId&se=$se&ep=$ep"
        )

        val tasks = H5_HOST_POOL.flatMap { host ->
            paths.map { path ->
                async(Dispatchers.IO) {
                    val data = runCatching {
                        getH5WebJson(host + path, webReferer)
                    }.getOrNull() ?: return@async emptyList<CandidateStream>()

                    val subs = existingSubtitles.ifEmpty {
                        parseH5Captions(data).ifEmpty { parseSubtitles(data) }
                    }
                    val h5Headers = mapOf(
                        "Referer" to webReferer,
                        "Origin" to "https://h5.aoneroom.com",
                        "User-Agent" to WEB_USER_AGENT
                    )
                    val arrays = listOfNotNull(
                        data.optJSONArray("downloads"),
                        data.optJSONArray("streams"),
                        data.optJSONArray("list")
                    )
                    val found = mutableListOf<CandidateStream>()
                    for (arr in arrays) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            val url = item.optString("url")
                                .ifBlank { item.optString("downloadUrl") }
                                .ifBlank { item.optString("playUrl") }
                                .trim()
                            if (!url.startsWith("http") || isDeprecationNoticeUrl(url)) continue
                            val resScore = extractResolutionScore(item, url)
                            val durSec = item.optInt("duration", 0)
                            val sizeBytes = extractSizeBytes(item)
                            val sType = detectStreamType(url, item.optString("format", "mp4"))
                            val targetInt = targetRes.toIntOrNull() ?: 1080
                            found.add(
                                CandidateStream(
                                    info = StreamInfo(
                                        streamUrl = url,
                                        streamType = sType,
                                        cookies = "",
                                        headers = h5Headers,
                                        subtitles = subs,
                                        expiresAt = 0L
                                    ),
                                    resolutionScore = resScore,
                                    matchesTargetQuality = matchesResolutionTarget(resScore, targetInt),
                                    isDirectMp4OrHls = sType != "dash",
                                    durationSeconds = durSec,
                                    isPreviewLimited = false,
                                    sizeBytes = sizeBytes
                                )
                            )
                        }
                    }
                    found
                }
            }
        }
        tasks.awaitAll().flatten()
    }

    private fun getH5WebJson(fullUrl: String, referer: String): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 3500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", WEB_USER_AGENT)
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Referer", referer)
                setRequestProperty("Origin", "https://h5.aoneroom.com")
                setRequestProperty("X-Client-Info", """{"timezone":"Asia/Kolkata"}""")
                setRequestProperty("x-forwarded-for", spoofedIp)
            }
            if (conn.responseCode !in 200..299) return null
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (raw.isBlank()) return null
            val root = JSONObject(raw)
            root.optJSONObject("data") ?: root
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseH5Captions(data: JSONObject): List<Subtitle> {
        val arr = data.optJSONArray("captions") ?: return emptyList()
        val seen = HashSet<String>()
        val subs = mutableListOf<Subtitle>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val url = item.optString("url").trim()
            if (url.isEmpty() || !seen.add(url)) continue
            val lang = item.optString("lanName").trim()
                .ifBlank { item.optString("lan").trim() }
                .ifBlank { "Unknown" }
            subs.add(Subtitle(lang = lang, url = url))
        }
        return subs
    }

    private fun harvestResourceIdsAndFailUrls(
        data: JSONObject,
        resourceIds: MutableSet<String>,
        failUrls: MutableSet<String>
    ) {
        val arrays = listOfNotNull(
            data.optJSONArray("streams"),
            data.optJSONArray("resources"),
            data.optJSONArray("list"),
            data.optJSONArray("items")
        )
        for (arr in arrays) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rid = obj.optString("resourceId")
                    .ifBlank { obj.optString("resId") }
                    .ifBlank { obj.optString("id") }
                    .trim()
                if (rid.isNotEmpty()) resourceIds.add(rid)
                val url = obj.optString("url").trim()
                if (url.startsWith("http")) failUrls.add(url)
            }
        }
        val topRid = data.optString("resourceId").ifBlank { data.optString("resId") }.trim()
        if (topRid.isNotEmpty()) resourceIds.add(topRid)
    }

    private fun extractSingleObjectCandidate(
        data: JSONObject,
        targetRes: String,
        subtitles: List<Subtitle>
    ): CandidateStream? {
        val rawUrl = data.optString("url")
            .ifBlank { data.optString("playUrl") }
            .ifBlank { data.optString("downloadUrl") }
            .trim()
        val signCookie = data.optString("signCookie")
        val cookie = normalizeCookieHeader(listOf(signCookie, data.optString("cookie")))
        val resolvedUrl = rawUrl.takeIf { it.startsWith("http") && !isDeprecationNoticeUrl(it) }
            ?: resolveDashManifestFromPolicy(cookie)
            ?: return null
        val sType = detectStreamType(resolvedUrl, data.optString("format", "mp4"))
        val resScore = extractResolutionScore(data, resolvedUrl)
        val targetInt = targetRes.toIntOrNull() ?: 1080
        val headers = if (sType == "dash") {
            mapOf("Referer" to STREAM_REFERER, "User-Agent" to userAgent)
        } else {
            mapOf("User-Agent" to userAgent)
        }
        return CandidateStream(
            info = StreamInfo(
                streamUrl = resolvedUrl,
                streamType = sType,
                cookies = cookie,
                headers = headers,
                subtitles = subtitles,
                expiresAt = 0L
            ),
            resolutionScore = resScore,
            matchesTargetQuality = matchesResolutionTarget(resScore, targetInt),
            isDirectMp4OrHls = sType != "dash",
            durationSeconds = data.optInt("duration", 0),
            isPreviewLimited = false,
            sizeBytes = extractSizeBytes(data)
        )
    }

    /**
     * Verifies a candidate stream is genuinely playable by ExoPlayer (HTTP 200/206) AND longer
     * than the 15-min preview cap. Returns a [StreamInfo] locked to the EXACT headers that passed,
     * or `null` if rejected.
     */
    private fun verifyPlayableFullLengthCandidate(
        info: StreamInfo,
        primaryDurSec: Int,
        minRequiredBytesIfUnknownDuration: Long,
        knownFullDuration: Boolean = false
    ): StreamInfo? {
        if (info.streamType.equals("dash", ignoreCase = true)) {
            val dur = probeDashDurationSeconds(info.streamUrl, info.cookies, info.headers) ?: return null
            return if (dur > primaryDurSec + 120) info else null
        }

        // Build header variants to test: for direct MP4s, try stripped-Referer FIRST to bypass CDN 403/429
        val noRefererHeaders = info.headers.filterKeys { !it.equals("Referer", ignoreCase = true) }
            .ifEmpty { mapOf("User-Agent" to userAgent) }
        val headerVariants = buildList {
            if (!info.streamType.equals("hls", ignoreCase = true)) {
                add(noRefererHeaders)
            }
            if (info.headers.isNotEmpty() && info.headers != noRefererHeaders) {
                add(info.headers)
            }
            val webRefHeaders = mapOf(
                "User-Agent" to WEB_USER_AGENT,
                "Referer" to "https://h5.aoneroom.com/"
            )
            if (webRefHeaders != info.headers) {
                add(webRefHeaders)
            }
        }

        for (candidateHeaders in headerVariants) {
            val probeResult = probeDirectMediaCandidate(
                url = info.streamUrl,
                streamType = info.streamType,
                cookie = info.cookies,
                headers = candidateHeaders,
                skipTailProbeIfLarge = knownFullDuration || minRequiredBytesIfUnknownDuration > 0L
            ) ?: continue

            if (info.streamType.equals("hls", ignoreCase = true)) {
                return info.copy(headers = candidateHeaders)
            }

            // 1. If we extracted exact MP4 duration from `mvhd` atom, enforce strictly > 15-min preview!
            val mp4Dur = probeResult.durationSeconds
            if (mp4Dur != null && mp4Dur > 0) {
                if (mp4Dur > primaryDurSec + 120) {
                    return info.copy(headers = candidateHeaders)
                }
                // Confirmed short / 15-min preview MP4 — reject this URL completely!
                return null
            }

            // 2. Fallback if `mvhd` wasn't in head window: accept if known full duration or full-length file size
            if (knownFullDuration && probeResult.totalBytes >= 45L * 1024L * 1024L) {
                return info.copy(headers = candidateHeaders)
            }
            if (probeResult.totalBytes >= minRequiredBytesIfUnknownDuration) {
                return info.copy(headers = candidateHeaders)
            }
        }
        return null
    }

    private data class DirectProbeResult(
        val totalBytes: Long,
        val durationSeconds: Int?
    )

    private fun probeDirectMediaCandidate(
        url: String,
        streamType: String,
        cookie: String,
        headers: Map<String, String>,
        skipTailProbeIfLarge: Boolean
    ): DirectProbeResult? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 3500
                instanceFollowRedirects = true
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (cookie.isNotBlank()) {
                    setRequestProperty("Cookie", cookie)
                }
                if (!streamType.equals("hls", ignoreCase = true)) {
                    setRequestProperty("Range", "bytes=0-65535")
                }
            }
            val code = conn.responseCode
            if (code !in setOf(200, 206)) return null
            val contentType = conn.contentType.orEmpty().lowercase(Locale.US)
            if (contentType.contains("text/html") || contentType.contains("application/json")) return null

            if (streamType.equals("hls", ignoreCase = true)) {
                val ok = contentType.contains("mpegurl") || url.contains(".m3u8", ignoreCase = true)
                return if (ok) DirectProbeResult(0L, null) else null
            }

            val totalBytes = conn.getHeaderField("Content-Range")
                ?.substringAfter('/', "")
                ?.trim()
                ?.toLongOrNull()
                ?: conn.contentLengthLong

            // Reject tiny stub/error/21-sec deprecation files right away (< 25 MB)
            if (totalBytes in 1L until (25L * 1024L * 1024L)) {
                return null
            }

            val headBytes = readBoundedBytes(conn, 65536)
            var durationSec = parseMp4MvhdDurationSeconds(headBytes)

            // Only perform an extra tail Range request if file size is ambiguous (< 350 MB) and mvhd wasn't at start
            val needsTailProbe = durationSec == null &&
                totalBytes > 131_072L &&
                (!skipTailProbeIfLarge || totalBytes < 350L * 1024L * 1024L)
            if (needsTailProbe) {
                val tailStart = totalBytes - 65536L
                val tailBytes = fetchRangeBytes(url, cookie, headers, tailStart, totalBytes - 1L)
                if (tailBytes != null) {
                    durationSec = parseMp4MvhdDurationSeconds(tailBytes)
                }
            }

            DirectProbeResult(totalBytes = totalBytes, durationSeconds = durationSec)
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchRangeBytes(
        url: String,
        cookie: String,
        headers: Map<String, String>,
        startByte: Long,
        endByte: Long
    ): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 3000
                instanceFollowRedirects = true
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
                setRequestProperty("Range", "bytes=$startByte-$endByte")
            }
            if (conn.responseCode !in setOf(200, 206)) return null
            readBoundedBytes(conn, 65536)
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun readBoundedBytes(conn: HttpURLConnection, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        conn.inputStream.use { input ->
            var remaining = maxBytes
            while (remaining > 0) {
                val read = input.read(buf, 0, minOf(buf.size, remaining))
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
        }
        return out.toByteArray()
    }

    /**
     * Parses the ISO BMFF `mvhd` box inside an MP4 header/footer buffer to determine the exact
     * duration in seconds without downloading the video.
     */
    private fun parseMp4MvhdDurationSeconds(bytes: ByteArray): Int? {
        if (bytes.size < 32) return null
        for (i in 0..(bytes.size - 28)) {
            if (bytes[i] == 'm'.code.toByte() &&
                bytes[i + 1] == 'v'.code.toByte() &&
                bytes[i + 2] == 'h'.code.toByte() &&
                bytes[i + 3] == 'd'.code.toByte()
            ) {
                val version = bytes[i + 4].toInt() and 0xFF
                return if (version == 0 && i + 24 <= bytes.size) {
                    val timescale = readUInt32BE(bytes, i + 16)
                    val duration = readUInt32BE(bytes, i + 20)
                    if (timescale > 0L && duration > 0L) (duration / timescale).toInt() else null
                } else if (version == 1 && i + 36 <= bytes.size) {
                    val timescale = readUInt32BE(bytes, i + 24)
                    val duration = readUInt64BE(bytes, i + 28)
                    if (timescale > 0L && duration > 0L) (duration / timescale).toInt() else null
                } else {
                    null
                }
            }
        }
        return null
    }

    private fun readUInt32BE(b: ByteArray, offset: Int): Long {
        return ((b[offset].toLong() and 0xFF) shl 24) or
            ((b[offset + 1].toLong() and 0xFF) shl 16) or
            ((b[offset + 2].toLong() and 0xFF) shl 8) or
            (b[offset + 3].toLong() and 0xFF)
    }

    private fun readUInt64BE(b: ByteArray, offset: Int): Long {
        return (readUInt32BE(b, offset) shl 32) or readUInt32BE(b, offset + 4)
    }

    private suspend fun discoverSiblingDubs(
        baseTitle: String,
        currentSubjectId: String,
        currentYear: Int,
        dubMap: LinkedHashMap<String, AudioDubOption>
    ) {
        val normalizedBase = normalizeTitleForCompare(baseTitle)
        if (normalizedBase.length < 2) return

        val queries = linkedSetOf(baseTitle, "$baseTitle Hindi")
        for (q in queries) {
            currentCoroutineContext().ensureActive()
            val results = runCatching { search(q) }.getOrElse { err ->
                if (err is CancellationException) throw err
                emptyList()
            }
            for (item in results) {
                if (item.id == currentSubjectId || dubMap.containsKey(item.id)) continue
                val itemBase = normalizeTitleForCompare(stripLanguageTag(item.title))
                if (itemBase != normalizedBase) continue
                if (currentYear > 0 && item.year > 0 && kotlin.math.abs(currentYear - item.year) > 2) continue

                val detectedLang = detectLanguageFromTitle(item.title) ?: continue
                val alreadyHasLang = dubMap.values.any { it.label.equals(detectedLang, ignoreCase = true) }
                if (!alreadyHasLang) {
                    dubMap[item.id] = AudioDubOption(
                        subjectId = item.id,
                        language = detectedLang.lowercase(Locale.US),
                        label = detectedLang,
                        isOriginal = false
                    )
                }
            }
        }
    }

    private fun extractCandidatesFromPlayPayload(
        data: JSONObject,
        targetRes: String,
        subtitles: List<Subtitle>
    ): List<CandidateStream> {
        val results = mutableListOf<CandidateStream>()
        val dataSignCookie = data.optString("signCookie")
        val payloadLimited = data.optBoolean("limited", false) ||
            data.optInt("limited", 0) == 1 ||
            data.optBoolean("isPreview", false)
        val targetInt = targetRes.toIntOrNull() ?: 1080

        val streamArrays = listOfNotNull(
            data.optJSONArray("streams"),
            data.optJSONArray("downloads"),
            data.optJSONArray("resources"),
            data.optJSONArray("list")
        )

        for (arr in streamArrays) {
            for (i in 0 until arr.length()) {
                val stream = arr.optJSONObject(i) ?: continue
                val signCookie = stream.optString("signCookie")
                val streamCookie = stream.optString("cookie").ifBlank { stream.optString("cookies") }
                val cleanCookie = normalizeCookieHeader(listOf(signCookie, streamCookie, dataSignCookie))
                val rawUrl = stream.optString("url")
                    .ifBlank { stream.optString("playUrl") }
                    .ifBlank { stream.optString("downloadUrl") }
                val formatHint = stream.optString("format")
                val streamDurationSec = stream.optInt("duration", 0)
                val sizeBytes = extractSizeBytes(stream)
                val streamLimited = payloadLimited ||
                    stream.optBoolean("limited", false) ||
                    stream.optInt("limited", 0) == 1

                val resScore = extractResolutionScore(stream, rawUrl)
                    .takeIf { it > 0 }
                    ?: parseMaxResolution(data.optString("displayResolutions"))
                val resListStr = stream.optString("resolutions")
                    .ifBlank { stream.optString("resolution") }
                    .ifBlank { data.optString("displayResolutions") }
                val matchesTarget = matchesResolutionTarget(resScore, targetInt) ||
                    (targetRes.isNotBlank() && resListStr.split(',').any { it.trim() == targetRes })

                if (rawUrl.startsWith("http") && !isDeprecationNoticeUrl(rawUrl)) {
                    val sType = detectStreamType(rawUrl, formatHint)
                    val headers = if (sType == "dash") {
                        mapOf("Referer" to STREAM_REFERER, "User-Agent" to userAgent)
                    } else {
                        mapOf("User-Agent" to userAgent)
                    }
                    results.add(
                        CandidateStream(
                            info = StreamInfo(
                                streamUrl = rawUrl,
                                streamType = sType,
                                cookies = cleanCookie,
                                headers = headers,
                                subtitles = subtitles,
                                expiresAt = 0L
                            ),
                            resolutionScore = resScore,
                            matchesTargetQuality = matchesTarget,
                            isDirectMp4OrHls = sType != "dash",
                            durationSeconds = streamDurationSec,
                            isPreviewLimited = streamLimited,
                            sizeBytes = sizeBytes
                        )
                    )
                }

                val dashUrl = resolveDashManifestFromPolicy(cleanCookie)
                    ?: resolveDashManifestFromPolicy(signCookie)
                if (dashUrl != null && dashUrl != rawUrl) {
                    results.add(
                        CandidateStream(
                            info = StreamInfo(
                                streamUrl = dashUrl,
                                streamType = "dash",
                                cookies = cleanCookie,
                                headers = mapOf(
                                    "Referer" to STREAM_REFERER,
                                    "User-Agent" to userAgent
                                ),
                                subtitles = subtitles,
                                expiresAt = 0L
                            ),
                            resolutionScore = resScore,
                            matchesTargetQuality = matchesTarget,
                            isDirectMp4OrHls = false,
                            durationSeconds = streamDurationSec,
                            isPreviewLimited = streamLimited,
                            sizeBytes = sizeBytes
                        )
                    )
                }
            }
        }
        return results
    }

    private fun extractCandidatesFromDetectors(
        detectors: JSONArray,
        targetRes: String,
        subtitles: List<Subtitle>
    ): List<CandidateStream> {
        val results = mutableListOf<CandidateStream>()
        val targetInt = targetRes.toIntOrNull() ?: 1080
        for (i in 0 until detectors.length()) {
            val det = detectors.optJSONObject(i) ?: continue
            val url = det.optString("url")
                .ifBlank { det.optString("playUrl") }
                .ifBlank { det.optString("downloadUrl") }
            if (!url.startsWith("http") || isDeprecationNoticeUrl(url)) continue
            val signCookie = det.optString("signCookie")
            val cookie = normalizeCookieHeader(listOf(signCookie, det.optString("cookie")))
            val formatHint = det.optString("format", "mp4")
            val sType = detectStreamType(url, formatHint)
            val headers = if (sType == "dash") {
                mapOf("Referer" to STREAM_REFERER, "User-Agent" to userAgent)
            } else {
                // Direct MP4 detectors must NOT include DASH Referer (avoids HTTP 403/429)
                mapOf("User-Agent" to userAgent)
            }
            val resScore = extractResolutionScore(det, url)
            val durationSec = det.optInt("duration", 0)
            val sizeBytes = extractSizeBytes(det)
            results.add(
                CandidateStream(
                    info = StreamInfo(
                        streamUrl = url,
                        streamType = sType,
                        cookies = cookie,
                        headers = headers,
                        subtitles = subtitles,
                        expiresAt = 0L
                    ),
                    resolutionScore = resScore,
                    matchesTargetQuality = matchesResolutionTarget(resScore, targetInt),
                    isDirectMp4OrHls = sType != "dash",
                    durationSeconds = durationSec,
                    isPreviewLimited = false,
                    sizeBytes = sizeBytes
                )
            )
        }
        return results
    }

    private fun extractResolutionScore(obj: JSONObject, url: String): Int {
        // 1. Explicit numeric/string resolution & quality fields
        val candidates = listOf(
            obj.optInt("resolution", 0),
            obj.optInt("height", 0),
            parseMaxResolution(obj.optString("resolution")),
            parseMaxResolution(obj.optString("resolutions")),
            parseMaxResolution(obj.optString("quality")),
            parseMaxResolution(obj.optString("definition")),
            parseMaxResolution(obj.optString("label")),
            parseMaxResolution(obj.optString("name"))
        ).filter { it in 240..4320 }
        val maxExplicit = candidates.maxOrNull() ?: 0
        if (maxExplicit > 0) return normalizeStandardResolutionBucket(maxExplicit)

        // 2. Width-based inference for CinemaScope (1920x800 -> 1080, 1280x544 -> 720)
        val width = obj.optInt("width", 0)
        if (width >= 3800) return 2160
        if (width >= 2500) return 1440
        if (width >= 1800) return 1080
        if (width >= 1200) return 720
        if (width >= 800) return 480

        // 3. URL token inference (e.g. /1080p/, _1080., -720p.mp4)
        val urlMatch = Regex("""(?:^|[^0-9])(2160|1440|1080|720|480|360)p?(?:[^0-9]|$)""", RegexOption.IGNORE_CASE)
            .find(url)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (urlMatch != null) return urlMatch

        return 0
    }

    private fun extractSizeBytes(obj: JSONObject): Long {
        val raw = obj.optLong("size", 0L)
            .takeIf { it > 0L }
            ?: obj.optLong("fileSize", 0L).takeIf { it > 0L }
            ?: obj.optString("size").toLongOrNull()
            ?: obj.optString("fileSize").toLongOrNull()
            ?: 0L
        return raw.coerceAtLeast(0L)
    }

    private fun normalizeStandardResolutionBucket(res: Int): Int = when {
        res >= 2000 -> 2160
        res >= 1400 -> 1440
        res >= 960 -> 1080
        res >= 660 -> 720
        res >= 440 -> 480
        res >= 300 -> 360
        else -> 0
    }

    private fun matchesResolutionTarget(resScore: Int, targetInt: Int): Boolean {
        if (resScore <= 0 || targetInt <= 0) return false
        return normalizeStandardResolutionBucket(resScore) == normalizeStandardResolutionBucket(targetInt)
    }

    private fun qualityCacheKey(subjectId: String, episode: String?): String =
        "$subjectId|${episode.orEmpty().trim()}"

    private fun isLikely15MinPreview(durationSec: Int, expectedDurationMinutes: Int): Boolean {
        if (durationSec <= 0) return false
        if (durationSec <= 45) return true
        if (durationSec in 885..915) {
            return expectedDurationMinutes == 0 || expectedDurationMinutes >= 20
        }
        if (expectedDurationMinutes >= 40 && durationSec < 1200) {
            return true
        }
        return false
    }

    private fun probeDashDurationSeconds(
        mpdUrl: String,
        cookie: String,
        headers: Map<String, String>
    ): Int? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(mpdUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3500
                readTimeout = 4500
                instanceFollowRedirects = true
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (cookie.isNotBlank()) {
                    setRequestProperty("Cookie", cookie)
                }
            }
            if (conn.responseCode !in 200..299) return null
            val snippet = conn.inputStream.bufferedReader().use { reader ->
                val buf = CharArray(65536)
                val sb = StringBuilder()
                var totalRead = 0
                while (totalRead < 65536) {
                    val count = reader.read(buf, 0, minOf(buf.size, 65536 - totalRead))
                    if (count <= 0) break
                    sb.append(buf, 0, count)
                    totalRead += count
                }
                sb.toString()
            }
            // 1. Standard mediaPresentationDuration="PT..."
            Regex("""mediaPresentationDuration\s*=\s*["']PT([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(snippet)
                ?.groupValues?.getOrNull(1)
                ?.let { return parseIso8601DurationSeconds(it) }

            // 2. Fallback: <Period ... duration="PT...">
            Regex("""<Period[^>]*\bduration\s*=\s*["']PT([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(snippet)
                ?.groupValues?.getOrNull(1)
                ?.let { return parseIso8601DurationSeconds(it) }

            // 3. Fallback: sum <S d="..." r="..."/> inside first <SegmentTimeline>
            val timescale = Regex("""<SegmentTemplate[^>]*\btimescale\s*=\s*["'](\d+)["']""", RegexOption.IGNORE_CASE)
                .find(snippet)
                ?.groupValues?.getOrNull(1)
                ?.toDoubleOrNull()
            val timelineBlock = Regex("""<SegmentTimeline>(.*?)</SegmentTimeline>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(snippet)
                ?.groupValues?.getOrNull(1)
            if (timescale != null && timescale > 0.0 && timelineBlock != null) {
                var ticks = 0.0
                Regex("""<S\b([^>]*)/?>""", RegexOption.IGNORE_CASE).findAll(timelineBlock).forEach { sMatch ->
                    val attrs = sMatch.groupValues[1]
                    val d = Regex("""\bd\s*=\s*["'](\d+)["']""").find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
                    val r = Regex("""\br\s*=\s*["'](\d+)["']""").find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    ticks += d * (r + 1)
                }
                if (ticks > 0.0) return (ticks / timescale).toInt()
            }
            null
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseIso8601DurationSeconds(isoPart: String): Int {
        var total = 0.0
        Regex("""(\d+(?:\.\d+)?)([HMS])""", RegexOption.IGNORE_CASE).findAll(isoPart).forEach { m ->
            val value = m.groupValues[1].toDoubleOrNull() ?: 0.0
            when (m.groupValues[2].uppercase(Locale.US)) {
                "H" -> total += value * 3600.0
                "M" -> total += value * 60.0
                "S" -> total += value
            }
        }
        return total.toInt()
    }

    private fun parseSearchResults(payload: JSONObject): List<Movie> {
        val dataObj = payload.optJSONObject("data") ?: payload
        val unique = LinkedHashMap<String, Movie>()

        fun ingestArray(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val id = s.optString("subjectId").ifBlank { s.optString("id") }.trim()
                if (id.isEmpty() || unique.containsKey(id)) continue
                val title = s.optString("title").ifBlank { s.optString("name") }.ifBlank { "Unknown" }
                val year = extractYear(
                    s.optString("releaseDate")
                        .ifBlank { s.optString("year") }
                        .ifBlank { s.optString("releaseInfo") }
                )
                val posterUrl = s.optJSONObject("cover")?.optString("url").orEmpty()
                    .ifBlank { s.optString("coverUrl") }
                    .ifBlank { s.optString("poster") }
                    .ifBlank { s.optString("pic") }
                val genre = s.optString("genre").replace(",", " • ")
                val overview = s.optString("description")
                val durationSec = s.optInt("duration", 0)
                val durationMin = if (durationSec > 300) durationSec / 60 else durationSec
                val rating = s.optString("imdbRatingValue").toDoubleOrNull() ?: 0.0

                unique[id] = Movie(
                    id = id,
                    title = title,
                    year = year,
                    posterUrl = posterUrl,
                    overview = overview,
                    genre = genre,
                    durationMinutes = durationMin,
                    rating = rating
                )
            }
        }

        val resultsArr = dataObj.optJSONArray("results")
        if (resultsArr != null) {
            for (i in 0 until resultsArr.length()) {
                val bucket = resultsArr.optJSONObject(i) ?: continue
                ingestArray(bucket.optJSONArray("subjects"))
            }
        }
        ingestArray(dataObj.optJSONArray("list"))
        ingestArray(dataObj.optJSONArray("items"))

        return unique.values.toList()
    }

    private fun parseSeasons(dataObj: JSONObject): List<SeasonInfo> {
        val arr = dataObj.optJSONObject("resource")?.optJSONArray("seasons")
            ?: dataObj.optJSONArray("seasons")
            ?: dataObj.optJSONObject("subject")?.optJSONArray("seasons")
            ?: return emptyList()

        val seasons = mutableListOf<SeasonInfo>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val se = item.optInt("se", 0).takeIf { it > 0 }
                ?: item.optInt("season", 0)
            if (se <= 0) continue

            val maxEp = maxOf(
                item.optInt("maxEp", 0),
                item.optInt("epCount", 0),
                item.optInt("totalEp", 0)
            )
            val allEpStr = item.optString("allEp")
            val allEpMax = if (allEpStr.isNotBlank()) {
                allEpStr.split(',').mapNotNull { it.trim().toIntOrNull() }.maxOrNull() ?: 0
            } else {
                0
            }
            val episodesArr = item.optJSONArray("episodes")
            val parsedEpisodes = mutableListOf<EpisodeDetail>()
            if (episodesArr != null) {
                for (j in 0 until episodesArr.length()) {
                    val epObj = episodesArr.optJSONObject(j) ?: continue
                    val epNum = epObj.optInt("ep", 0).takeIf { it > 0 }
                        ?: epObj.optInt("episode", j + 1)
                    parsedEpisodes.add(
                        EpisodeDetail(
                            episodeNumber = epNum,
                            title = epObj.optString("title").ifBlank { epObj.optString("name") },
                            durationSeconds = epObj.optInt("duration", 0)
                        )
                    )
                }
            }

            val epCount = maxOf(maxEp, allEpMax, parsedEpisodes.size)
            if (epCount > 0) {
                seasons.add(
                    SeasonInfo(
                        seasonNumber = se,
                        episodeCount = epCount,
                        episodes = parsedEpisodes
                    )
                )
            }
        }
        return seasons.sortedBy { it.seasonNumber }
    }

    private fun parseDubsIntoMap(
        dataObj: JSONObject,
        out: LinkedHashMap<String, AudioDubOption>
    ) {
        val arrays = listOfNotNull(
            dataObj.optJSONArray("dubs"),
            dataObj.optJSONObject("subject")?.optJSONArray("dubs"),
            dataObj.optJSONObject("resource")?.optJSONArray("dubs"),
            dataObj.optJSONArray("list")
        )
        for (arr in arrays) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val sid = item.optString("subjectId").ifBlank { item.optString("id") }.trim()
                if (sid.isEmpty() || out.containsKey(sid)) continue

                val rawLabel = item.optString("lanName")
                    .ifBlank { item.optString("language") }
                    .ifBlank { item.optString("name") }
                    .ifBlank { detectLanguageFromTitle(item.optString("title")).orEmpty() }
                    .trim()
                val rawCode = item.optString("lanCode")
                    .ifBlank { item.optString("lan") }
                    .trim()
                val readableLabel = normalizeLanguageLabel(rawLabel, rawCode)
                val isOrig = readableLabel.equals("Original Audio", ignoreCase = true) ||
                    rawCode.equals("orig", ignoreCase = true)

                out[sid] = AudioDubOption(
                    subjectId = sid,
                    language = rawCode.ifBlank { readableLabel.lowercase(Locale.US) },
                    label = readableLabel,
                    isOriginal = isOrig
                )
            }
        }
    }

    private fun sortDubOptions(
        dubs: List<AudioDubOption>,
        currentSubjectId: String
    ): List<AudioDubOption> {
        fun priority(opt: AudioDubOption): Int = when {
            opt.subjectId == currentSubjectId && opt.isOriginal -> 0
            opt.label.contains("Hindi", ignoreCase = true) -> 1
            opt.isOriginal || opt.label.contains("Original", ignoreCase = true) -> 2
            opt.label.contains("English", ignoreCase = true) -> 3
            opt.label.contains("Tamil", ignoreCase = true) -> 4
            opt.label.contains("Telugu", ignoreCase = true) -> 5
            else -> 10
        }
        return dubs.sortedWith(compareBy<AudioDubOption>({ priority(it) }, { it.label }))
    }

    private fun parseSubtitles(data: JSONObject): List<Subtitle> {
        val captions = data.optJSONArray("extCaptions") ?: return emptyList()
        val seen = HashSet<String>()
        val subs = mutableListOf<Subtitle>()
        for (i in 0 until captions.length()) {
            val cap = captions.optJSONObject(i) ?: continue
            val url = cap.optString("url").trim()
            if (url.isEmpty() || url.contains("aa348f2541d13ffe") || !seen.add(url)) continue
            val lang = cap.optString("lanName").trim()
                .ifBlank { cap.optString("lan").trim() }
                .ifBlank { "Unknown" }
            subs.add(Subtitle(lang = lang, url = url))
        }
        return subs
    }

    private suspend fun getJson(
        pathAndQuery: String,
        playModeOverride: String? = null
    ): JSONObject = requestJson("GET", pathAndQuery, null, playModeOverride)

    private suspend fun postJson(
        pathAndQuery: String,
        body: JSONObject
    ): JSONObject = requestJson("POST", pathAndQuery, body.toString(), null)

    private suspend fun requestJson(
        method: String,
        pathAndQuery: String,
        body: String?,
        playModeOverride: String?
    ): JSONObject {
        val token = ensureSession()
        return try {
            requestHosts(method, pathAndQuery, body, token, playModeOverride)
        } catch (err: Throwable) {
            if (err is CancellationException) throw err
            session = null
            val freshToken = ensureSession()
            requestHosts(method, pathAndQuery, body, freshToken, playModeOverride)
        }
    }

    private suspend fun ensureSession(): String {
        session?.takeIf { it.isValid() }?.let { return it.token }
        return sessionMutex.withLock {
            session?.takeIf { it.isValid() }?.let { return@withLock it.token }
            val resp = requestHosts(
                method = "POST",
                pathAndQuery = "/wefeed-mobile-bff/user-api/visitor-login",
                body = "{}",
                authToken = null,
                playModeOverride = null
            )
            val token = resp.optString("token").trim()
            if (token.isEmpty()) {
                throw IllegalStateException("Visitor login missing token")
            }
            val expSec = parseJwtExpSec(token)
            val created = System.currentTimeMillis() / 1000L
            session = SessionState(token = token, expiresAtSec = expSec, createdAtSec = created)
            token
        }
    }

    private suspend fun requestHosts(
        method: String,
        pathAndQuery: String,
        body: String?,
        authToken: String?,
        playModeOverride: String?
    ): JSONObject {
        val startIdx = activeHostIndex.get()
        var lastError: Throwable? = null

        for (attempt in HOST_POOL.indices) {
            currentCoroutineContext().ensureActive()
            if (attempt > 0) {
                delay(50L)
            }
            val idx = (startIdx + attempt) % HOST_POOL.size
            val fullUrl = HOST_POOL[idx] + pathAndQuery
            var conn: HttpURLConnection? = null
            try {
                val headers = buildSignedHeaders(method, fullUrl, body, authToken, playModeOverride)
                conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 4500
                    readTimeout = 10000
                    useCaches = false
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                    if (body != null) {
                        doOutput = true
                        outputStream.use { os -> os.write(body.toByteArray(Charsets.UTF_8)) }
                    }
                }

                val code = conn.responseCode
                conn.getHeaderField("x-user")?.let { absorbXUser(it) }

                if (code in RETRY_STATUS_CODES) {
                    activeHostIndex.set((idx + 1) % HOST_POOL.size)
                    lastError = IllegalStateException("HTTP $code from $fullUrl")
                    continue
                }

                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val rawText = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()

                if (code !in 200..299) {
                    lastError = IllegalStateException("HTTP $code: ${rawText.take(200)}")
                    continue
                }

                activeHostIndex.set(idx)
                val root = JSONObject(rawText)
                return root.optJSONObject("data") ?: root
            } catch (err: Throwable) {
                if (err is CancellationException) throw err
                activeHostIndex.set((idx + 1) % HOST_POOL.size)
                lastError = err
            } finally {
                conn?.disconnect()
            }
        }
        throw lastError ?: IllegalStateException("All MovieBox hosts exhausted")
    }

    private fun absorbXUser(xUserHeader: String) {
        runCatching {
            val obj = JSONObject(xUserHeader)
            val token = obj.optString("token").trim()
            if (token.isNotEmpty()) {
                val expSec = parseJwtExpSec(token)
                session = SessionState(token, expSec, System.currentTimeMillis() / 1000L)
            }
        }
    }

    private fun buildSignedHeaders(
        method: String,
        fullUrl: String,
        body: String?,
        authToken: String?,
        playModeOverride: String?
    ): Map<String, String> {
        val ts = System.currentTimeMillis()
        val accept = "application/json"
        val contentType = "application/json"

        val clientToken = generateXClientToken(ts)
        val signature = generateXTrSignature(method, accept, contentType, fullUrl, body, ts)
        val buildTag = generateXClientBuild(ts)

        val ci = JSONObject(baseClientInfo.toString()).apply {
            put("X-Client-Build", buildTag)
            if (playModeOverride != null) {
                put("X-Play-Mode", playModeOverride)
            }
        }.toString()

        val map = LinkedHashMap<String, String>()
        map["User-Agent"] = userAgent
        map["Accept"] = accept
        map["Content-Type"] = contentType
        map["Connection"] = "keep-alive"
        map["x-client-token"] = clientToken
        map["x-tr-signature"] = signature
        map["x-client-build"] = buildTag
        map["x-client-info"] = ci
        map["x-client-status"] = "0"
        map["x-forwarded-for"] = spoofedIp
        if (!authToken.isNullOrBlank()) {
            map["Authorization"] = "Bearer $authToken"
        }
        return map
    }

    private fun generateXClientToken(ts: Long): String {
        val tsStr = ts.toString()
        val reversed = tsStr.reversed()
        return "$tsStr,${md5Hex(reversed.toByteArray(Charsets.UTF_8))}"
    }

    private fun generateXClientBuild(ts: Long): String {
        val randPart = Random.nextInt(0, 1000)
        val stamp = String.format(Locale.US, "%d%03d000%d", ts / 1000L, ts % 1000L, randPart)
        val hash = md5Hex("${STOCK_CERT_SHA256}oneroom$stamp".toByteArray(Charsets.UTF_8))
        return "$stamp.$hash"
    }

    private fun generateXTrSignature(
        method: String,
        accept: String,
        contentType: String,
        fullUrl: String,
        body: String?,
        ts: Long
    ): String {
        val parsed = URL(fullUrl)
        val path = parsed.path
        val sortedQuery = sortedQueryString(parsed.query)
        val canonicalUrl = if (sortedQuery.isEmpty()) path else "$path?$sortedQuery"

        val bodyBytes = body?.toByteArray(Charsets.UTF_8)
        val bodyLen = bodyBytes?.size?.toString() ?: ""
        val bodyHash = if (bodyBytes != null) {
            val truncated = if (bodyBytes.size > SIGNATURE_BODY_MAX_BYTES) {
                bodyBytes.copyOfRange(0, SIGNATURE_BODY_MAX_BYTES)
            } else {
                bodyBytes
            }
            md5Hex(truncated)
        } else {
            ""
        }

        val canonical = "${method.uppercase(Locale.US)}\n$accept\n$contentType\n$bodyLen\n$ts\n$bodyHash\n$canonicalUrl"
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(DEFAULT_SECRET_BYTES, "HmacMD5"))
        val sigBytes = mac.doFinal(canonical.toByteArray(Charsets.UTF_8))
        val sigB64 = Base64.encodeToString(sigBytes, Base64.NO_WRAP)
        return "$ts|2|$sigB64"
    }

    private fun sortedQueryString(rawQuery: String?): String {
        if (rawQuery.isNullOrBlank()) return ""
        val map = sortedMapOf<String, MutableList<String>>()
        rawQuery.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) URLDecoder.decode(pair.substring(0, idx), "UTF-8") else URLDecoder.decode(pair, "UTF-8")
            val value = if (idx >= 0) URLDecoder.decode(pair.substring(idx + 1), "UTF-8") else ""
            map.getOrPut(key) { mutableListOf() }.add(value)
        }
        return map.entries.flatMap { (k, values) -> values.map { v -> "$k=$v" } }.joinToString("&")
    }

    private fun md5Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("MD5").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun parseJwtExpSec(token: String): Long {
        return runCatching {
            val parts = token.split('.')
            if (parts.size < 2) return 0L
            val decoded = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            JSONObject(String(decoded, Charsets.UTF_8)).optLong("exp", 0L)
        }.getOrDefault(0L)
    }

    private fun normalizeCookieHeader(sources: List<String>): String {
        val seen = LinkedHashSet<String>()
        for (src in sources) {
            src.split(';', '\n').forEach { part ->
                val trimmed = part.trim()
                if (trimmed.isNotEmpty()) seen.add(trimmed)
            }
        }
        return seen.joinToString("; ")
    }

    private fun resolveDashManifestFromPolicy(signCookie: String): String? {
        for (part in signCookie.split(';')) {
            val trimmed = part.trim()
            val idx = trimmed.indexOf("urlprefix=")
            if (idx >= 0) {
                val prefixPart = trimmed.substring(idx + "urlprefix=".length)
                val b64Token = prefixPart.substringBefore(':').trim()
                val decoded = decodeBase64Flexible(b64Token)
                if (decoded != null) {
                    val mpd = toDashMpd(decoded)
                    if (mpd != null) return mpd
                }
            }
            if (trimmed.startsWith("CloudFront-Policy=")) {
                val rawPolicy = trimmed.removePrefix("CloudFront-Policy=").trim()
                val normalized = rawPolicy.replace('-', '+').replace('_', '=').replace('~', '/')
                val decoded = decodeBase64Flexible(normalized) ?: continue
                val resource = runCatching {
                    JSONObject(decoded)
                        .optJSONArray("Statement")
                        ?.optJSONObject(0)
                        ?.optString("Resource")
                }.getOrNull() ?: continue
                val mpd = toDashMpd(resource)
                if (mpd != null) return mpd
            }
        }
        return null
    }

    private fun decodeBase64Flexible(input: String): String? {
        return runCatching {
            val normalized = input.replace('-', '+').replace('_', '/')
            val pad = (4 - normalized.length % 4) % 4
            val padded = normalized + "=".repeat(pad)
            String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun toDashMpd(urlStr: String): String? {
        val base = urlStr.trimEnd('*', '/')
        return if ((base.startsWith("http://") || base.startsWith("https://")) && base.contains("/dash/")) {
            "$base/index.mpd"
        } else {
            null
        }
    }

    private fun detectStreamType(url: String, formatHint: String): String {
        val lowerUrl = url.lowercase(Locale.US)
        val lowerFmt = formatHint.lowercase(Locale.US)
        return when {
            lowerUrl.contains(".mpd") || lowerUrl.contains("/dash/") || lowerFmt.contains("dash") -> "dash"
            lowerUrl.contains(".m3u8") || lowerUrl.contains("/hls/") || lowerFmt.contains("hls") -> "hls"
            else -> "mp4"
        }
    }

    private fun isDeprecationNoticeUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("1c7de0bd3393702d9191801f15f88f8d") ||
            lower.contains("9a0461bc39da389663bf3dbb17091d3f") ||
            lower.contains("b164fbfb4347792950bdfbfb563d39d9") ||
            lower.contains("/notice.mp4") ||
            (lower.contains("macdn.aoneroom.com") && lower.contains("/other/"))
    }

    private fun parseSeasonEpisode(episode: String?): Pair<Int, Int> {
        val raw = episode?.trim().orEmpty()
        if (raw.isEmpty()) return 0 to 0
        val sep = when {
            raw.contains('x', ignoreCase = true) -> 'x'
            raw.contains(':') -> ':'
            else -> null
        }
        if (sep != null) {
            val parts = raw.split(sep, limit = 2)
            val se = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 1
            val ep = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 1
            return se to ep
        }
        raw.toIntOrNull()?.let { return 1 to it }
        return 0 to 0
    }

    private fun parseMaxResolution(resolutions: String): Int {
        return Regex("""\d{3,4}""").findAll(resolutions)
            .mapNotNull { it.value.toIntOrNull() }
            .maxOrNull() ?: 0
    }

    private fun extractYear(raw: String): Int {
        return Regex("""\b(19|20)\d{2}\b""").find(raw)?.value?.toIntOrNull() ?: 0
    }

    private fun detectLanguageFromTitle(title: String): String? {
        val lower = title.lowercase(Locale.US)
        val known = listOf(
            "hindi" to "Hindi",
            "tamil" to "Tamil",
            "telugu" to "Telugu",
            "malayalam" to "Malayalam",
            "kannada" to "Kannada",
            "bengali" to "Bengali",
            "punjabi" to "Punjabi",
            "marathi" to "Marathi",
            "urdu" to "Urdu",
            "english" to "English",
            "spanish" to "Spanish",
            "french" to "French",
            "arabic" to "Arabic",
            "korean" to "Korean",
            "japanese" to "Japanese",
            "indonesian" to "Indonesian",
            "tagalog" to "Tagalog",
            "dual audio" to "Dual Audio"
        )
        for ((token, label) in known) {
            if (Regex("""[\[\(\-–—|]\s*$token(\s+dub(bed)?)?\s*[\]\)]?|\b$token\s+dub(bed)?\b""", RegexOption.IGNORE_CASE).containsMatchIn(lower)) {
                return label
            }
        }
        return null
    }

    private fun stripLanguageTag(title: String): String {
        return title
            .replace(Regex("""\s*[\[\(][^\]\)]*(hindi|tamil|telugu|malayalam|kannada|bengali|punjabi|marathi|urdu|english|spanish|french|arabic|dub|dual audio)[^\]\)]*[\]\)]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[-–—|]\s*(hindi|tamil|telugu|dubbed).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun normalizeTitleForCompare(title: String): String {
        return title
            .lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9]"""), "")
    }

    private fun normalizeLanguageLabel(rawLabel: String, rawCode: String): String {
        if (rawLabel.isNotBlank() && !rawLabel.equals("und", ignoreCase = true)) {
            if (rawLabel.equals("orig", ignoreCase = true) || rawLabel.equals("original", ignoreCase = true)) {
                return "Original Audio"
            }
            return rawLabel.replaceFirstChar { it.uppercase() }
        }
        return when (rawCode.lowercase(Locale.US)) {
            "hi", "hin" -> "Hindi"
            "en", "eng" -> "English"
            "ta", "tam" -> "Tamil"
            "te", "tel" -> "Telugu"
            "ml", "mal" -> "Malayalam"
            "kn", "kan" -> "Kannada"
            "bn", "ben" -> "Bengali"
            "es", "spa" -> "Spanish"
            "fr", "fre" -> "French"
            "ar", "ara" -> "Arabic"
            "ja", "jpn" -> "Japanese"
            "ko", "kor" -> "Korean"
            else -> "Original Audio"
        }
    }

    private fun randomHex(len: Int): String {
        val chars = "0123456789abcdef"
        return buildString(len) {
            repeat(len) { append(chars[Random.nextInt(chars.length)]) }
        }
    }

    companion object {
        private const val TAG = "MovieBoxApiClient"
        private const val STREAM_REFERER = "https://sportslive.wine"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val SIGNATURE_BODY_MAX_BYTES = 102_400
        private const val QUALITY_CACHE_TTL_MS = 10L * 60L * 1000L
        private const val STOCK_CERT_SHA256 =
            "03d4b741632d136bc23e2de4c6adcdb7712f1980b619c183221801730bbd0410"

        private val DEFAULT_SECRET_BYTES = byteArrayOf(
            0xef.toByte(), 0xa8.toByte(), 0x91.toByte(), 0x97.toByte(), 0x4e, 0xec.toByte(),
            0xd3.toByte(), 0x14, 0x8d.toByte(), 0xf6.toByte(), 0x3a, 0xa6.toByte(),
            0x11, 0x60, 0x2d, 0xef.toByte(), 0xd1.toByte(), 0x01, 0x25, 0x9b.toByte(),
            0xa5.toByte(), 0x21, 0x02, 0x2c, 0x57, 0xae.toByte(), 0x05, 0x66,
            0xbd.toByte(), 0x8e.toByte()
        )

        private val HOST_POOL = listOf(
            "https://api.moviebox.ph",
            "https://api6.aoneroom.com",
            "https://api5.aoneroom.com",
            "https://api4.aoneroom.com",
            "https://api4sg.aoneroom.com",
            "https://api3.aoneroom.com",
            "https://api6sg.aoneroom.com",
            "https://api.inmoviebox.com"
        )

        private val H5_HOST_POOL = listOf(
            "https://h5-api.aoneroom.com",
            "https://h5.aoneroom.com",
            "https://moviebox.ph"
        )

        private val RETRY_STATUS_CODES = setOf(403, 406, 407, 429, 500, 502, 503, 504)
    }
}
