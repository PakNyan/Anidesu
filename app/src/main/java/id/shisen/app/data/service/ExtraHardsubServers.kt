package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamSource
import java.util.concurrent.ConcurrentHashMap

/**
 * 5 server stream Hardsub Sub Indo tambahan (selalu diurutkan di bagian bawah daftar stream):
 * Oploverz, Anoboy, NontonAnimeID, AnimeKompi, dan Winbu.
 */
object OploverzClient {
    private val MIRRORS = listOf("https://oploverz.org", "https://oploverz.asia", "https://oploverz.my")
    private val cache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveHtmlCatalogSite(
            serverLabel = "Oploverz",
            mirrors = MIRRORS,
            searchPathPattern = "%s/?s=%s",
            category = "id",
            isHardsub = true,
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object AnoboyClient {
    private val MIRRORS = listOf("https://anoboy.be", "https://anoboy.art", "https://anoboy.show")
    private val cache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveHtmlCatalogSite(
            serverLabel = "Anoboy",
            mirrors = MIRRORS,
            searchPathPattern = "%s/?s=%s",
            category = "id",
            isHardsub = true,
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object NontonAnimeIdClient {
    private val MIRRORS = listOf("https://nontonanimeid.boats", "https://nontonanimeid.info")
    private val cache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveHtmlCatalogSite(
            serverLabel = "NontonAnimeID",
            mirrors = MIRRORS,
            searchPathPattern = "%s/?s=%s",
            category = "id",
            isHardsub = true,
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object AnimeKompiClient {
    private val MIRRORS = listOf("https://animekompi.fun", "https://animekompi.net")
    private val cache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveHtmlCatalogSite(
            serverLabel = "AnimeKompi",
            mirrors = MIRRORS,
            searchPathPattern = "%s/?s=%s",
            category = "id",
            isHardsub = true,
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object WinbuClient {
    private val MIRRORS = listOf("https://winbu.tv", "https://winbu.net")
    private val cache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveHtmlCatalogSite(
            serverLabel = "Winbu",
            mirrors = MIRRORS,
            searchPathPattern = "%s/?s=%s",
            category = "id",
            isHardsub = true,
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}
