package id.shisen.app.util

import id.shisen.app.data.model.Anime
import kotlin.random.Random

object SurpriseAnimePicker {
    fun pick(
        candidates: List<Anime>,
        safeModeEnabled: Boolean,
        excludeSlugs: Set<String> = emptySet()
    ): Anime? {
        if (candidates.isEmpty()) return null
        val filtered = candidates.filter { a ->
            val safeOk = !safeModeEnabled || (!a.isAdult && !a.genres.any {
                it.equals("Hentai", true) || it.equals("Ecchi", true)
            })
            safeOk && a.slug !in excludeSlugs
        }
        val pool = filtered.ifEmpty {
            candidates.filter { !safeModeEnabled || !it.isAdult }
        }
        if (pool.isEmpty()) return null
        return pool[Random.nextInt(pool.size)]
    }
}
