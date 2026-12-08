package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.StreamSource
import java.util.concurrent.ConcurrentHashMap

object StreamResolver {
    interface Callback {
        fun onSuccess(source: StreamSource)
        fun onError(t: Throwable)
    }

    private val failedHiAnimeKeys = ConcurrentHashMap.newKeySet<String>()

    fun resolve(anime: Anime, episode: Episode, callback: Callback) {
        Thread {
            try {
                val src = resolveSync(anime, episode.number)
                if (src != null) {
                    callback.onSuccess(src)
                } else {
                    callback.onError(IllegalStateException("Stream tidak ditemukan di semua sumber"))
                }
            } catch (t: Throwable) {
                callback.onError(t)
            }
        }.start()
    }

    fun resolveSync(anime: Anime, epNumber: Int): StreamSource? {
        // Check Archive preference (classic shows like Bakugan)
        if (InternetArchiveClient.shouldPreferRawArchiveOverAggregator(anime)) {
            InternetArchiveClient.resolveEpisode(anime, epNumber)?.let { return it }
        }

        // Tier 1: HiAnime (SUB strict first, negative cache protected)
        val key = "${anime.slug}_$epNumber"
        if (key !in failedHiAnimeKeys) {
            val hiSrc = HiAnimeClient.resolveEpisode(anime, epNumber, allowDubFallback = false)
            if (hiSrc != null) {
                return attachAniSkipIfNeeded(anime, epNumber, hiSrc)
            }
            failedHiAnimeKeys.add(key)
        }

        // Tier 1.5: HiAnimes.se direct MAL / REST mirrors
        HianimesSeClient.resolveEpisode(anime, epNumber)?.let {
            return attachAniSkipIfNeeded(anime, epNumber, it)
        }

        // Tier 2: AniChan HMAC/AES-GCM
        AniChanClient.resolveEpisode(anime, epNumber)?.let {
            return attachAniSkipIfNeeded(anime, epNumber, it)
        }

        // Tier 3: Otakudesu Indo Hardsub
        OtakudesuScraper.resolveEpisode(anime, epNumber)?.let {
            return attachAniSkipIfNeeded(anime, epNumber, it)
        }

        // Tier 4: Internet Archive
        InternetArchiveClient.resolveEpisode(anime, epNumber)?.let {
            return attachAniSkipIfNeeded(anime, epNumber, it)
        }

        // Tier 5: HiAnime DUB last resort
        HiAnimeClient.resolveEpisode(anime, epNumber, allowDubFallback = true)?.let {
            return attachAniSkipIfNeeded(anime, epNumber, it)
        }

        return null
    }

    private fun attachAniSkipIfNeeded(anime: Anime, epNumber: Int, src: StreamSource): StreamSource {
        if (src.introStartSec >= 0.0 && src.outroStartSec >= 0.0) return src
        if (anime.idMal <= 0) return src
        val skip = AniSkipClient.fetchSkipTimesSync(anime.idMal, epNumber)
        return src.copy(
            introStartSec = if (src.introStartSec >= 0.0) src.introStartSec else skip.introStartSec,
            introEndSec = if (src.introEndSec >= 0.0) src.introEndSec else skip.introEndSec,
            outroStartSec = if (src.outroStartSec >= 0.0) src.outroStartSec else skip.outroStartSec,
            outroEndSec = if (src.outroEndSec >= 0.0) src.outroEndSec else skip.outroEndSec
        )
    }

    fun clearNegativeCache() {
        failedHiAnimeKeys.clear()
    }
}
