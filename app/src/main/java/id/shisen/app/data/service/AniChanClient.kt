package id.shisen.app.data.service

import android.net.Uri
import android.util.Base64
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.PlaybackDataHolder
import id.shisen.app.util.TitleMatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object AniChanClient {
    private const val BASE_URL = "https://anichan.to"
    private val JSON_MT = "application/json; charset=utf-8".toMediaType()

    // Keys from backend_reference/backend/api/anichan.py (dynamically refreshed if rotated)
    @Volatile private var activeK = "f7312859"
    @Volatile private var activeOB64 = "dF+YyX8ksuoyznJHUVeHE1yRdVJVwZM4/FEnWRi2Wbg="
    @Volatile private var activeBB64 = "Mh83TJtN3J8ZDnKT35ASzU31AL5zurEGSAsX9scP4Lk="

    private val SERVER_PRIORITY = listOf("anikoto", "megaplay_hd1", "megaplay_hd2", "aniwatchtv", "echovideo")

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        val aid = resolveAnilistId(client, anime) ?: return null
        PlaybackDataHolder.putAniChanId(anime.slug, aid.toString())

        val (tokenN, cookieHeader) = createSession(client, aid) ?: return null

        val allServers = ArrayList<JSONObject>()
        val fastSub = fetchWatchServers(client, aid, epNumber, "sub", "fast", tokenN, cookieHeader)
        for (i in 0 until fastSub.length()) {
            fastSub.optJSONObject(i)?.let { obj ->
                obj.put("_cat", "sub")
                allServers.add(obj)
            }
        }
        if (allServers.size < 2) {
            val restSub = fetchWatchServers(client, aid, epNumber, "sub", "rest", tokenN, cookieHeader)
            for (i in 0 until restSub.length()) {
                restSub.optJSONObject(i)?.let { obj ->
                    obj.put("_cat", "sub")
                    allServers.add(obj)
                }
            }
        }
        if (allServers.isEmpty()) {
            val dubFast = fetchWatchServers(client, aid, epNumber, "dub", "fast", tokenN, cookieHeader)
            for (i in 0 until dubFast.length()) {
                dubFast.optJSONObject(i)?.let { obj ->
                    obj.put("_cat", "dub")
                    allServers.add(obj)
                }
            }
        }
        if (allServers.isEmpty()) return null

        val sorted = allServers.sortedBy { obj ->
            val name = obj.optString("name", "").lowercase()
            val catScore = if (obj.optString("_cat") == "dub") 20 else 0
            val typeScore = if (obj.optString("type").equals("hls", true)) 0 else 10
            val pIdx = SERVER_PRIORITY.indexOfFirst { name.contains(it) }.let { if (it >= 0) it else 9 }
            catScore + typeScore + pIdx
        }

        val options = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        for (srv in sorted) {
            val rawName = srv.optString("name", "Server")
            val srvType = srv.optString("type", "").lowercase()
            val cat = srv.optString("_cat", "sub")
            val rawStream = srv.optString("stream", "")
            if (!rawStream.startsWith("http")) continue

            val isMega = rawName.contains("megaplay", true) || rawStream.contains("megaplay", true)
            val niceName = rawName.replace("_", " ").replaceFirstChar { it.uppercase() } +
                (if (isMega) " (Alternatif Terakhir)" else "") +
                (if (cat == "dub") " (Dub)" else "")

            val (unwrappedUrl, unwrappedRef) = unwrapProxyUrl(rawStream)
            val isDirectHls = srvType == "hls" || unwrappedUrl.contains(".m3u8", true)
            val hdrs = if (unwrappedRef.isNotBlank()) {
                mapOf("Referer" to unwrappedRef)
            } else {
                mapOf("Referer" to "$BASE_URL/", "Origin" to BASE_URL)
            }

            if (isDirectHls) {
                val subs = parseSubtitles(srv.optJSONArray("subtitles"))
                val intro = srv.optJSONObject("intro")
                val outro = srv.optJSONObject("outro")
                options.add(
                    StreamServerOption(
                        name = "AniChan · $niceName",
                        url = unwrappedUrl,
                        quality = "HD",
                        category = cat,
                        headers = hdrs,
                        isHls = true,
                        isWebEmbed = false
                    )
                )
                if (primary == null && !isMega) {
                    primary = StreamSource(
                        url = unwrappedUrl,
                        isHls = true,
                        quality = "HD",
                        serverName = "AniChan · $niceName",
                        headers = hdrs,
                        subtitles = subs,
                        introStartSec = intro?.optDouble("start", -1.0) ?: -1.0,
                        introEndSec = intro?.optDouble("end", -1.0) ?: -1.0,
                        outroStartSec = outro?.optDouble("start", -1.0) ?: -1.0,
                        outroEndSec = outro?.optDouble("end", -1.0) ?: -1.0,
                        tierLabel = "AniChan · $niceName"
                    )
                }
            }
        }

        val unique = options.distinctBy { it.url }
        return primary?.copy(alternateServers = unique)
    }

    private fun resolveAnilistId(client: okhttp3.OkHttpClient, anime: Anime): Int? {
        if (anime.anilistId > 0) return anime.anilistId
        anime.slug.substringAfterLast('-').toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        PlaybackDataHolder.getAniChanId(anime.slug)?.toIntOrNull()?.let { if (it > 0) return it }
        val titles = anime.allSearchTitles()
        val queries = TitleMatcher.buildCleanSearchQueries(titles).take(2)
        for (q in queries) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val req = Request.Builder()
                .url("$BASE_URL/api/suggest?q=$encoded")
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", "$BASE_URL/")
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val obj = JSONObject(resp.body!!.string())
                    val results = obj.optJSONArray("results") ?: return@use
                    val cands = ArrayList<id.shisen.app.util.MatchCandidate>()
                    val candIds = ArrayList<Int>()
                    for (i in 0 until results.length()) {
                        val r = results.optJSONObject(i) ?: continue
                        val id = r.optInt("id", 0)
                        val title = r.optString("title", "")
                        val english = r.optString("english", "")
                        val romaji = r.optString("romaji", "")
                        val format = r.optString("format", "")
                        val primary = title.ifBlank { english.ifBlank { romaji } }
                        if (id > 0 && primary.isNotBlank()) {
                            cands.add(
                                MatchCandidate(
                                    primaryTitle = primary,
                                    alternateTitles = listOfNotNull(
                                        english.takeIf { it.isNotBlank() },
                                        romaji.takeIf { it.isNotBlank() }
                                    ),
                                    format = format
                                )
                            )
                            candIds.add(id)
                        }
                    }
                    val idx = TitleMatcher.findBestAnimeMatchIndex(titles, anime.format, cands, minScore = 0.55)
                    if (idx >= 0) return candIds[idx]
                }
            }
        }
        // Fallback: AniList GraphQL (matching backend_reference/api/anichan.py)
        for (q in queries) {
            runCatching {
                val res = AniListClient.fetchCatalog(query = q, page = 1, safeMode = false)
                val items = res.items
                if (items.isNotEmpty()) {
                    val cands = items.map { item ->
                        MatchCandidate(
                            primaryTitle = item.displayTitle(),
                            alternateTitles = item.allSearchTitles(),
                            format = item.format
                        )
                    }
                    val idx = TitleMatcher.findBestAnimeMatchIndex(titles, anime.format, cands, minScore = 0.55)
                    if (idx >= 0 && items[idx].anilistId > 0) return items[idx].anilistId
                }
            }
        }
        return null
    }

    private fun createSession(client: okhttp3.OkHttpClient, aid: Int): Pair<String, String>? {
        for (attempt in 0..1) {
            val sessReq = Request.Builder()
                .url("$BASE_URL/api/watch/session")
                .post("{\"token\":\"\"}".toRequestBody(JSON_MT))
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", "$BASE_URL/anime/$aid")
                .header("Origin", BASE_URL)
                .build()
            val result = runCatching {
                client.newCall(sessReq).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use null
                    val cookies = resp.headers("Set-Cookie").joinToString("; ") { it.substringBefore(';') }
                    val sJson = JSONObject(resp.body!!.string())
                    val n = sJson.optString("n", "")
                    if (n.isNotBlank()) n to cookies else null
                }
            }.getOrNull()
            if (result != null) return result
            if (attempt == 0) refreshKeysFromChunks(client)
        }
        return null
    }

    private fun fetchWatchServers(
        client: okhttp3.OkHttpClient,
        aid: Int,
        ep: Int,
        category: String,
        tier: String,
        tokenN: String,
        cookieHeader: String
    ): JSONArray {
        val url = "$BASE_URL/api/watch/servers?anilistId=$aid&ep=$ep&category=$category&tier=$tier"
        for (attempt in 0..1) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", "$BASE_URL/anime/$aid")
                .header("Origin", BASE_URL)
                .header("X-Wk", activeK)
                .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
                .build()
            val res = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 403 && attempt == 0) {
                        refreshKeysFromChunks(client)
                        return@use null
                    }
                    if (!resp.isSuccessful || resp.body == null) return@use JSONArray()
                    val obj = JSONObject(resp.body!!.string())
                    if (obj.optInt("v", 0) == 1 && obj.has("i") && obj.has("d")) {
                        val dec = decryptPayloadV1(obj.optString("i"), obj.optString("d"), tokenN)
                        if (dec != null) {
                            return@use JSONObject(dec).optJSONArray("servers") ?: JSONArray()
                        } else if (attempt == 0) {
                            refreshKeysFromChunks(client)
                            return@use null
                        }
                    }
                    obj.optJSONArray("servers") ?: JSONArray()
                }
            }.getOrNull()
            if (res != null) return res
        }
        return JSONArray()
    }

    private fun decryptPayloadV1(ivB64: String, dataB64: String, tokenN: String): String? {
        return runCatching {
            val oBytes = Base64.decode(activeOB64, Base64.DEFAULT)
            val bBytes = Base64.decode(activeBB64, Base64.DEFAULT)
            val hmacKey = ByteArray(oBytes.size) { i -> (oBytes[i].toInt() xor bBytes[i % bBytes.size].toInt()).toByte() }
            val mac = Mac.getInstance("HmacSHA256").apply {
                init(SecretKeySpec(hmacKey, "HmacSHA256"))
            }
            val aesKeyBytes = mac.doFinal(tokenN.toByteArray(StandardCharsets.UTF_8))
            val iv = Base64.decode(ivB64, Base64.DEFAULT)
            val cipherBytes = Base64.decode(dataB64, Base64.DEFAULT)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKeyBytes, "AES"), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun refreshKeysFromChunks(client: okhttp3.OkHttpClient) {
        runCatching {
            val htmlReq = Request.Builder().url("$BASE_URL/").header("User-Agent", HttpClientProvider.USER_AGENT).build()
            val html = client.newCall(htmlReq).execute().use { it.body?.string().orEmpty() }
            val chunks = Regex("/_next/static/chunks/[^\"'\\s]+\\.js").findAll(html).map { it.value }.distinct().take(16)
            for (path in chunks) {
                val jsReq = Request.Builder().url("$BASE_URL$path").header("User-Agent", HttpClientProvider.USER_AGENT).build()
                val js = client.newCall(jsReq).execute().use { it.body?.string().orEmpty() }
                if (!js.contains("watch/servers")) continue
                // Pattern 1 from anichan.py: k="hex8",O="b64_44",b="b64_44"
                val directMatch = Regex("""([a-zA-Z0-9_$]+)="([0-9a-f]{8})",([a-zA-Z0-9_$]+)="([A-Za-z0-9+/=]{44})",([a-zA-Z0-9_$]+)="([A-Za-z0-9+/=]{44})"""").find(js)
                if (directMatch != null) {
                    activeK = directMatch.groupValues[2]
                    activeOB64 = directMatch.groupValues[4]
                    activeBB64 = directMatch.groupValues[6]
                    return
                }
                // Pattern 2 fallback: atob("...")
                val kMatch = Regex("\"([0-9a-f]{8})\"").find(js)
                val b64s = Regex("atob\\(\"([A-Za-z0-9+/=]{40,48})\"\\)").findAll(js).map { it.groupValues[1] }.toList()
                if (kMatch != null && b64s.size >= 2) {
                    activeK = kMatch.groupValues[1]
                    activeOB64 = b64s[0]
                    activeBB64 = b64s[1]
                    return
                }
            }
        }
    }

    private fun unwrapProxyUrl(streamUrl: String): Pair<String, String> {
        return runCatching {
            val uri = Uri.parse(streamUrl)
            val upstream = uri.getQueryParameter("url").orEmpty()
            val ref = uri.getQueryParameter("ref").orEmpty()
            if (upstream.startsWith("http")) upstream to ref else streamUrl to ""
        }.getOrDefault(streamUrl to "")
    }

    private fun parseSubtitles(arr: JSONArray?): List<SubtitleTrack> {
        val subs = ArrayList<SubtitleTrack>()
        if (arr == null) return subs
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val url = s.optString("url", s.optString("file", ""))
            val label = s.optString("label", s.optString("lang", ""))
            if (url.startsWith("http")) {
                subs.add(
                    SubtitleTrack(
                        url = url,
                        lang = if (label.contains("Indones", true) || label.equals("id", true)) "id" else if (label.contains("Eng", true)) "en" else label,
                        label = label,
                        isDefault = s.optBoolean("default", false)
                    )
                )
            }
        }
        return subs
    }
}
