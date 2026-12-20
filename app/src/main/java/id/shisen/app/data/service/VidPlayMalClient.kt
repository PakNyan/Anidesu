package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Klien khusus Server HLS VidPlay (Direct MAL) yang memetakan langsung MAL ID + nomor episode
 * ke mirror VidPlay/VidTube/Zoko HLS dengan multi-subtitle dan timestamp OP/ED.
 */
object VidPlayMalClient {
    private data class EndpointSpec(
        val label: String,
        val pattern: String,
        val referer: String,
        val category: String
    )

    private val DIRECT_MAL_ENDPOINTS = listOf(
        EndpointSpec(
            label = "VidPlay · Direct MAL (Sub)",
            pattern = "https://vidtube.site/stream/mal/%d/%d/sub",
            referer = "https://vidtube.site/",
            category = "sub"
        ),
        EndpointSpec(
            label = "VidPlay · Mirror One (Direct MAL)",
            pattern = "https://vidtube.one/stream/mal/%d/%d/sub",
            referer = "https://vidtube.one/",
            category = "sub"
        ),
        EndpointSpec(
            label = "VidPlay · Online (Direct MAL)",
            pattern = "https://vidplay.online/stream/mal/%d/%d/sub",
            referer = "https://vidplay.online/",
            category = "sub"
        ),
        EndpointSpec(
            label = "VidPlay · Zoko (Direct MAL)",
            pattern = "https://zokoanime.video/stream/mal/%d/%d/sub",
            referer = "https://zokoanime.video/",
            category = "sub"
        ),
        EndpointSpec(
            label = "VidPlay · Direct MAL (Dub)",
            pattern = "https://vidtube.site/stream/mal/%d/%d/dub",
            referer = "https://vidtube.site/",
            category = "dub"
        )
    )

    fun buildDirectMalUrl(pattern: String, malId: Int, epNumber: Int): String =
        String.format(Locale.US, pattern, malId, epNumber.coerceAtLeast(1))

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val resolvedMalId = resolveMalIdIfMissing(anime)
        if (resolvedMalId <= 0) return null

        val subSpecs = DIRECT_MAL_ENDPOINTS.filter { it.category == "sub" }
        val collected = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        val pool = Executors.newFixedThreadPool(subSpecs.size)
        try {
            val ecs = ExecutorCompletionService<Pair<EndpointSpec, StreamSource?>>(pool)
            subSpecs.forEach { spec ->
                ecs.submit(Callable {
                    val url = buildDirectMalUrl(spec.pattern, resolvedMalId, epNumber)
                    val parsed = ZokoAnimeParser.parseEmbedUrl(
                        embedUrl = url,
                        referer = spec.referer,
                        serverLabelOverride = spec.label
                    )
                    spec to parsed
                })
            }
            val deadline = System.currentTimeMillis() + 3200L
            for (i in subSpecs.indices) {
                val rem = (deadline - System.currentTimeMillis()).coerceAtLeast(80L)
                val fut = ecs.poll(rem, TimeUnit.MILLISECONDS) ?: break
                val (spec, parsed) = runCatching { fut.get() }.getOrNull() ?: continue
                if (parsed == null) continue
                val tagged = parsed.copy(serverName = spec.label, tierLabel = spec.label)
                collected.add(
                    StreamServerOption(
                        name = spec.label,
                        url = tagged.url,
                        quality = tagged.quality,
                        category = spec.category,
                        headers = tagged.headers,
                        isHls = tagged.isHls,
                        isWebEmbed = false
                    )
                )
                if (primary == null) primary = tagged
                if (collected.size >= 2) break
            }
        } finally {
            pool.shutdownNow()
        }

        if (primary == null) {
            val dubSpec = DIRECT_MAL_ENDPOINTS.firstOrNull { it.category == "dub" }
            if (dubSpec != null) {
                val url = buildDirectMalUrl(dubSpec.pattern, resolvedMalId, epNumber)
                ZokoAnimeParser.parseEmbedUrl(url, dubSpec.referer, dubSpec.label)?.let { parsed ->
                    val tagged = parsed.copy(serverName = dubSpec.label, tierLabel = dubSpec.label)
                    collected.add(
                        StreamServerOption(
                            name = dubSpec.label,
                            url = tagged.url,
                            quality = tagged.quality,
                            category = dubSpec.category,
                            headers = tagged.headers,
                            isHls = tagged.isHls,
                            isWebEmbed = false
                        )
                    )
                    primary = tagged
                }
            }
        }

        return primary?.copy(alternateServers = collected.distinctBy { it.url })
    }

    private fun resolveMalIdIfMissing(anime: Anime): Int {
        if (anime.idMal > 0) return anime.idMal
        val aid = anime.anilistId.takeIf { it > 0 } ?: anime.id
        if (aid <= 0 && anime.displayTitle().isBlank()) return 0
        return runCatching {
            val (detailed, _) = AniListClient.fetchRelationsAndDetails(
                anilistId = aid,
                fallbackTitle = anime.displayTitle(),
                preferredFormat = anime.format.takeIf { aid <= 0 && it.isNotBlank() }
            )
            detailed?.idMal ?: 0
        }.getOrDefault(0)
    }
}
