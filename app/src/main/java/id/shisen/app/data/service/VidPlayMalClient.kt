package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import java.util.Locale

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

        val collected = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        for (spec in DIRECT_MAL_ENDPOINTS) {
            // Jangan buang request untuk Dub jika Sub sudah berhasil didapat
            if (spec.category == "dub" && primary != null) continue
            val url = buildDirectMalUrl(spec.pattern, resolvedMalId, epNumber)
            val parsed = ZokoAnimeParser.parseEmbedUrl(
                embedUrl = url,
                referer = spec.referer,
                serverLabelOverride = spec.label
            ) ?: continue

            val tagged = parsed.copy(
                serverName = spec.label,
                tierLabel = spec.label
            )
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
            if (primary == null) {
                primary = tagged
                if (spec.category == "sub" && collected.size >= 2) break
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
