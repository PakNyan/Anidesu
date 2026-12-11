package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.CatalogResult
import id.shisen.app.data.model.RelationsResult
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.network.NetworkTwin
import id.shisen.app.util.TitleMatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

object AniListClient {
    private const val ENDPOINT = "https://graphql.anilist.co"
    private val JSON_MT = "application/json; charset=utf-8".toMediaType()

    val OFFICIAL_GENRES = listOf(
        "Action", "Adventure", "Comedy", "Drama", "Ecchi", "Fantasy", "Horror",
        "Mahou Shoujo", "Mecha", "Music", "Mystery", "Psychological", "Romance",
        "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Thriller"
    )

    val POPULAR_TAGS = listOf(
        "Isekai", "Reincarnation", "Time Travel", "Martial Arts", "Swordplay", "Magic",
        "School", "Super Power", "Vampire", "Demons", "Cyberpunk", "Post-Apocalyptic",
        "Space", "Military", "Historical", "Samurai", "Ninja", "Mythology", "Dragons",
        "Survival", "Battle Royale", "Revenge", "Tragedy", "Gore", "Parody",
        "Coming of Age", "Work", "Food", "Video Games", "Virtual World", "Idol",
        "Music", "Otaku Culture", "Harem", "Reverse Harem", "Love Triangle",
        "Shounen", "Shoujo", "Seinen", "Josei", "Male Protagonist", "Female Protagonist",
        "Anti-Hero", "Ensemble Cast", "Overpowered Main Character", "Detective", "Crime",
        "Police", "Conspiracy", "Cultivation", "Wuxia", "Xianxia", "Dungeon",
        "Monster Girl", "Archery", "Boxing", "Basketball", "Football", "Volleyball",
        "Racing", "Mecha", "Super Robot", "Real Robot", "Urban Fantasy", "Dark Fantasy",
        "High Fantasy", "Ghost", "Youkai", "Memory Manipulation", "Body Swapping",
        "Found Family", "Iyashikei", "CGDCT", "Maid", "Butler", "Villainess"
    )

    val ALL_DISCOVER_FILTERS = OFFICIAL_GENRES + POPULAR_TAGS.filterNot { it in OFFICIAL_GENRES }

    private const val MEDIA_FIELDS = """
        id
        idMal
        title { romaji english native }
        synonyms
        coverImage { extraLarge large }
        bannerImage
        trailer { id site thumbnail }
        averageScore
        format
        status
        episodes
        duration
        season
        seasonYear
        startDate { year }
        source
        countryOfOrigin
        isAdult
        genres
        description(asHtml: false)
        studios(isMain: true) { nodes { name } }
        nextAiringEpisode { episode airingAt }
        streamingEpisodes { title }
    """

    private fun currentSeasonAndYear(): Pair<String, Int> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta"))
        val month = cal.get(Calendar.MONTH)
        val year = cal.get(Calendar.YEAR)
        val season = when (month) {
            Calendar.JANUARY, Calendar.FEBRUARY, Calendar.MARCH -> "WINTER"
            Calendar.APRIL, Calendar.MAY, Calendar.JUNE -> "SPRING"
            Calendar.JULY, Calendar.AUGUST, Calendar.SEPTEMBER -> "SUMMER"
            else -> "FALL"
        }
        return season to year
    }

    fun getCurrentSeasonLabel(): String {
        val (s, y) = currentSeasonAndYear()
        return "${s.lowercase().replaceFirstChar { it.uppercase() }} $y"
    }

    private fun executeGraphQl(query: String, variables: JSONObject, dedupKey: String? = null): JSONObject? {
        val payload = JSONObject().apply {
            put("query", query)
            put("variables", variables)
        }.toString()

        val loader: () -> String? = {
            val client = HttpClientProvider.getClient().newBuilder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url(ENDPOINT)
                .post(payload.toRequestBody(JSON_MT))
                .header("Accept", "application/json")
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }

        val raw = if (dedupKey != null) {
            NetworkTwin.executeDedup("anilist:$dedupKey", loader)
        } else {
            loader()
        } ?: return null

        return runCatching { JSONObject(raw) }.getOrNull()
    }

    fun fetchHomeData(safeMode: Boolean): Map<String, List<Anime>> {
        val (season, year) = currentSeasonAndYear()
        val adultFilter = if (safeMode) ", isAdult: false" else ""
        val q = """
            query (${'$'}season: MediaSeason, ${'$'}year: Int) {
              trending: Page(page: 1, perPage: 16) {
                media(type: ANIME, sort: TRENDING_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              seasonal: Page(page: 1, perPage: 16) {
                media(type: ANIME, season: ${'$'}season, seasonYear: ${'$'}year, sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              popular: Page(page: 1, perPage: 16) {
                media(type: ANIME, sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              topRated: Page(page: 1, perPage: 16) {
                media(type: ANIME, sort: SCORE_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              movies: Page(page: 1, perPage: 12) {
                media(type: ANIME, format: MOVIE, sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
            }
        """.trimIndent()
        val vars = JSONObject().apply {
            put("season", season)
            put("year", year)
        }
        val root = executeGraphQl(q, vars, "home:$season:$year:$safeMode") ?: return emptyMap()
        val data = root.optJSONObject("data") ?: return emptyMap()

        fun parseSection(name: String): List<Anime> {
            val arr = data.optJSONObject(name)?.optJSONArray("media") ?: return emptyList()
            return parseMediaArray(arr, safeMode)
        }

        return mapOf(
            "trending" to parseSection("trending"),
            "seasonal" to parseSection("seasonal"),
            "popular" to parseSection("popular"),
            "topRated" to parseSection("topRated"),
            "movies" to parseSection("movies")
        )
    }

    fun fetchOngoingThreeLane(safeMode: Boolean, page: Int = 1): Map<String, List<Anime>> {
        val (season, year) = currentSeasonAndYear()
        val adultFilter = if (safeMode) ", isAdult: false" else ""
        val q = """
            query (${'$'}season: MediaSeason, ${'$'}year: Int, ${'$'}page: Int) {
              seasonal: Page(page: ${'$'}page, perPage: 20) {
                media(type: ANIME, status: RELEASING, season: ${'$'}season, seasonYear: ${'$'}year, sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              longRunning: Page(page: ${'$'}page, perPage: 20) {
                media(type: ANIME, status: RELEASING, sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              upcoming: Page(page: ${'$'}page, perPage: 16) {
                media(type: ANIME, status: NOT_YET_RELEASED, sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
            }
        """.trimIndent()
        val vars = JSONObject().apply {
            put("season", season)
            put("year", year)
            put("page", page)
        }
        val root = executeGraphQl(q, vars, "ongoing:$season:$year:$page:$safeMode") ?: return emptyMap()
        val data = root.optJSONObject("data") ?: return emptyMap()
        val seasonal = parseMediaArray(data.optJSONObject("seasonal")?.optJSONArray("media"), safeMode)
        val seasonalIds = seasonal.map { it.anilistId }.toSet()
        val longRunning = parseMediaArray(data.optJSONObject("longRunning")?.optJSONArray("media"), safeMode)
            .filterNot { it.anilistId in seasonalIds }
        val upcoming = parseMediaArray(data.optJSONObject("upcoming")?.optJSONArray("media"), safeMode)
        return mapOf(
            "seasonal" to seasonal,
            "longRunning" to longRunning,
            "upcoming" to upcoming
        )
    }

    fun fetchWeeklyScheduleWib(safeMode: Boolean): Map<Int, List<Anime>> {
        val wibTz = TimeZone.getTimeZone("Asia/Jakarta")
        val cal = Calendar.getInstance(wibTz).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val dow = get(Calendar.DAY_OF_WEEK)
            val diffToMonday = if (dow == Calendar.SUNDAY) -6 else Calendar.MONDAY - dow
            add(Calendar.DAY_OF_MONTH, diffToMonday)
        }
        val startSec = cal.timeInMillis / 1000L
        val endSec = startSec + 7L * 86_400L - 1L

        val result = linkedMapOf<Int, MutableList<Anime>>()
        for (d in 1..7) result[d] = mutableListOf()

        for (page in 1..3) {
            val q = """
                query (${'$'}start: Int, ${'$'}end: Int, ${'$'}page: Int) {
                  Page(page: ${'$'}page, perPage: 50) {
                    pageInfo { hasNextPage }
                    airingSchedules(airingAt_greater: ${'$'}start, airingAt_lesser: ${'$'}end, sort: TIME) {
                      airingAt
                      episode
                      media { $MEDIA_FIELDS }
                    }
                  }
                }
            """.trimIndent()
            val vars = JSONObject().apply {
                put("start", startSec)
                put("end", endSec)
                put("page", page)
            }
            val root = executeGraphQl(q, vars, "schedule:$startSec:$page:$safeMode") ?: break
            val pageObj = root.optJSONObject("data")?.optJSONObject("Page") ?: break
            val schedules = pageObj.optJSONArray("airingSchedules") ?: break
            for (i in 0 until schedules.length()) {
                val item = schedules.optJSONObject(i) ?: continue
                val media = item.optJSONObject("media") ?: continue
                if (!media.optString("type", "ANIME").equals("ANIME", true)) continue
                val anime = parseMediaNode(media) ?: continue
                if (safeMode && (anime.isAdult || anime.genres.any { it.equals("Hentai", true) })) continue
                val airingAtSec = item.optLong("airingAt", 0L)
                val epNum = item.optInt("episode", 0)
                if (airingAtSec > 0) {
                    val itemCal = Calendar.getInstance(wibTz).apply { timeInMillis = airingAtSec * 1000L }
                    val dow = itemCal.get(Calendar.DAY_OF_WEEK)
                    val dayIdx = when (dow) {
                        Calendar.MONDAY -> 1
                        Calendar.TUESDAY -> 2
                        Calendar.WEDNESDAY -> 3
                        Calendar.THURSDAY -> 4
                        Calendar.FRIDAY -> 5
                        Calendar.SATURDAY -> 6
                        else -> 7
                    }
                    val hh = itemCal.get(Calendar.HOUR_OF_DAY)
                    val mm = itemCal.get(Calendar.MINUTE)
                    anime.airingScheduleTime = String.format(Locale.US, "%02d:%02d WIB • Ep %d", hh, mm, epNum)
                    anime.nextAiringEpisode = epNum
                    anime.nextAiringAt = airingAtSec
                    result[dayIdx]?.add(anime)
                }
            }
            val hasNext = pageObj.optJSONObject("pageInfo")?.optBoolean("hasNextPage", false) == true
            if (!hasNext) break
        }
        return result
    }

    fun fetchCatalog(
        query: String? = null,
        genre: String? = null,
        genres: List<String> = emptyList(),
        format: String? = null,
        status: String? = null,
        season: String? = null,
        year: Int? = null,
        sort: String = "POPULARITY_DESC",
        page: Int = 1,
        perPage: Int = 24,
        safeMode: Boolean = false
    ): CatalogResult {
        val officialSet = OFFICIAL_GENRES.map { it.lowercase(Locale.US) }.toSet()
        val combined = buildList {
            if (!genre.isNullOrBlank()) add(genre.trim())
            genres.forEach { if (it.isNotBlank() && it !in this) add(it.trim()) }
        }
        val genreFilter = combined.filter { it.lowercase(Locale.US) in officialSet }
        val tagFilter = combined.filter { it.lowercase(Locale.US) !in officialSet }

        val vars = JSONObject().apply {
            put("page", page)
            put("perPage", perPage)
            put("sort", JSONArray().apply { put(sort) })
            if (!query.isNullOrBlank()) put("search", query.trim())
            if (genreFilter.isNotEmpty()) put("genre_in", JSONArray(genreFilter))
            if (tagFilter.isNotEmpty()) put("tag_in", JSONArray(tagFilter))
            if (!format.isNullOrBlank() && format != "ALL") put("format", format)
            if (!status.isNullOrBlank() && status != "ALL") put("status", status)
            if (!season.isNullOrBlank() && season != "ALL") put("season", season)
            if (year != null && year > 0) put("seasonYear", year)
        }

        val adultFilter = if (safeMode) ", isAdult: false" else ""
        val gql = """
            query (
              ${'$'}page: Int, ${'$'}perPage: Int, ${'$'}sort: [MediaSort],
              ${'$'}search: String, ${'$'}genre_in: [String], ${'$'}tag_in: [String],
              ${'$'}format: MediaFormat, ${'$'}status: MediaStatus,
              ${'$'}season: MediaSeason, ${'$'}seasonYear: Int
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { hasNextPage currentPage lastPage }
                media(
                  type: ANIME,
                  sort: ${'$'}sort,
                  search: ${'$'}search,
                  genre_in: ${'$'}genre_in,
                  tag_in: ${'$'}tag_in,
                  format: ${'$'}format,
                  status: ${'$'}status,
                  season: ${'$'}season,
                  seasonYear: ${'$'}seasonYear$adultFilter
                ) { $MEDIA_FIELDS }
              }
            }
        """.trimIndent()

        val root = executeGraphQl(gql, vars) ?: return CatalogResult()
        val pageObj = root.optJSONObject("data")?.optJSONObject("Page") ?: return CatalogResult()
        val pi = pageObj.optJSONObject("pageInfo")
        val list = parseMediaArray(pageObj.optJSONArray("media"), safeMode)
        return CatalogResult(
            items = list,
            hasNextPage = pi?.optBoolean("hasNextPage", false) == true,
            currentPage = pi?.optInt("currentPage", page) ?: page,
            totalPages = pi?.optInt("lastPage", page) ?: page
        )
    }

    fun fetchRelationsAndDetails(anilistId: Int, fallbackTitle: String? = null, safeMode: Boolean = false): Pair<Anime?, RelationsResult> {
        val byId = anilistId > 0
        val q = if (byId) {
            """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                $MEDIA_FIELDS
                relations {
                  edges {
                    relationType
                    node { $MEDIA_FIELDS }
                  }
                }
              }
            }
            """.trimIndent()
        } else {
            """
            query (${'$'}search: String) {
              Media(search: ${'$'}search, type: ANIME) {
                $MEDIA_FIELDS
                relations {
                  edges {
                    relationType
                    node { $MEDIA_FIELDS }
                  }
                }
              }
            }
            """.trimIndent()
        }
        val vars = JSONObject().apply {
            if (byId) put("id", anilistId) else put("search", fallbackTitle ?: "")
        }
        val root = executeGraphQl(q, vars, if (byId) "rel:$anilistId" else "rel:${fallbackTitle.orEmpty()}")
            ?: return null to RelationsResult()
        val media = root.optJSONObject("data")?.optJSONObject("Media") ?: return null to RelationsResult()
        val mainAnime = parseMediaNode(media)
        val edges = media.optJSONObject("relations")?.optJSONArray("edges")
        val seasons = ArrayList<Anime>()
        val movies = ArrayList<Anime>()
        val others = ArrayList<Anime>()
        val allRelated = ArrayList<Anime>()
        if (edges != null) {
            for (i in 0 until edges.length()) {
                val edge = edges.optJSONObject(i) ?: continue
                val relType = edge.optString("relationType", "")
                val node = edge.optJSONObject("node") ?: continue
                if (!node.optString("type", "ANIME").equals("ANIME", true)) continue
                val relAnime = parseMediaNode(node) ?: continue
                if (safeMode && (relAnime.isAdult || relAnime.genres.any { it.equals("Hentai", true) })) continue
                relAnime.relationType = relType
                allRelated.add(relAnime)
                when {
                    relAnime.format.equals("MOVIE", true) -> movies.add(relAnime)
                    relType in setOf("PREQUEL", "SEQUEL", "PARENT", "SIDE_STORY", "SPIN_OFF", "ALTERNATIVE") -> {
                        if (relAnime.format.equals("TV", true) || relAnime.format.equals("TV_SHORT", true) ||
                            relAnime.format.equals("ONA", true) || relAnime.format.equals("OVA", true)
                        ) {
                            seasons.add(relAnime)
                        } else {
                            others.add(relAnime)
                        }
                    }
                    else -> others.add(relAnime)
                }
            }
        }
        return mainAnime to RelationsResult(seasons, movies, others, allRelated)
    }

    private fun parseMediaArray(arr: JSONArray?, safeMode: Boolean): List<Anime> {
        if (arr == null) return emptyList()
        val list = ArrayList<Anime>(arr.length())
        for (i in 0 until arr.length()) {
            val a = parseMediaNode(arr.optJSONObject(i)) ?: continue
            if (safeMode && (a.isAdult || a.genres.any { it.equals("Hentai", true) })) continue
            list.add(a)
        }
        return list
    }

    fun parseMediaNode(m: JSONObject?): Anime? {
        if (m == null) return null
        val id = m.optInt("id", 0)
        if (id <= 0) return null
        val idMal = m.optInt("idMal", 0)
        val tObj = m.optJSONObject("title")
        val romaji = tObj?.optString("romaji", "").orEmpty().takeIf { it != "null" }.orEmpty()
        val english = tObj?.optString("english", "").orEmpty().takeIf { it != "null" }.orEmpty()
        val nativeTitle = tObj?.optString("native", "").orEmpty().takeIf { it != "null" }.orEmpty()
        val displayTitle = english.ifBlank { romaji.ifBlank { nativeTitle } }

        val synonyms = ArrayList<String>()
        m.optJSONArray("synonyms")?.let { synArr ->
            for (i in 0 until synArr.length()) {
                val s = synArr.optString(i, "")
                if (s.isNotBlank() && s != "null") synonyms.add(s)
            }
        }

        val coverObj = m.optJSONObject("coverImage")
        val poster = coverObj?.optString("extraLarge", "").orEmpty()
            .ifBlank { coverObj?.optString("large", "").orEmpty() }
        val banner = m.optString("bannerImage", "").takeIf { it != "null" }.orEmpty()
        val trailerThumb = m.optJSONObject("trailer")?.optString("thumbnail", "")
            ?.takeIf { it != "null" }.orEmpty()

        val rawScore = m.optInt("averageScore", 0)
        val score = if (rawScore > 0) rawScore / 10.0 else 0.0
        val format = m.optString("format", "TV").takeIf { it != "null" } ?: "TV"
        val status = m.optString("status", "").takeIf { it != "null" }.orEmpty()
        val totalEps = m.optInt("episodes", 0)
        val nextEpObj = m.optJSONObject("nextAiringEpisode")
        val nextEp = nextEpObj?.optInt("episode", 0) ?: 0
        val nextAt = nextEpObj?.optLong("airingAt", 0L) ?: 0L
        val streamingCount = m.optJSONArray("streamingEpisodes")?.length() ?: 0

        val releasedCount = when {
            nextEp > 1 -> nextEp - 1
            streamingCount > 0 -> streamingCount
            totalEps > 0 -> totalEps
            else -> 0
        }
        val epsCounter = when {
            status.equals("RELEASING", true) && nextEp > 1 && totalEps > 0 -> "${nextEp - 1}/$totalEps"
            status.equals("RELEASING", true) && nextEp > 1 -> "Ep ${nextEp - 1}"
            totalEps > 0 -> "$totalEps Ep"
            releasedCount > 0 -> "$releasedCount Ep"
            else -> "?"
        }

        val genres = ArrayList<String>()
        m.optJSONArray("genres")?.let { gArr ->
            for (i in 0 until gArr.length()) {
                val g = gArr.optString(i, "")
                if (g.isNotBlank()) genres.add(g)
            }
        }

        val studio = m.optJSONObject("studios")?.optJSONArray("nodes")
            ?.optJSONObject(0)?.optString("name", "").orEmpty()

        val rawDesc = m.optString("description", "").takeIf { it != "null" }.orEmpty()
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .trim()

        val slug = "${TitleMatcher.slugify(romaji.ifBlank { displayTitle })}-$id"
        return Anime(
            id = id,
            anilistId = id,
            idMal = idMal,
            slug = slug,
            title = displayTitle,
            romajiTitle = romaji,
            englishTitle = english,
            nativeTitle = nativeTitle,
            synonyms = synonyms,
            poster = poster,
            bannerImage = banner,
            trailerThumbnail = trailerThumb,
            score = score,
            format = format,
            status = status,
            synopsis = rawDesc,
            epsCounter = epsCounter,
            totalEpisodes = totalEps,
            nextAiringEpisode = nextEp,
            nextAiringAt = nextAt,
            genres = genres,
            studio = studio,
            season = m.optString("season", "").takeIf { it != "null" }.orEmpty(),
            seasonYear = m.optInt("seasonYear", 0).takeIf { it > 0 }
                ?: m.optJSONObject("startDate")?.optInt("year", 0)
                ?: 0,
            duration = m.optInt("duration", 24).takeIf { it > 0 } ?: 24,
            source = m.optString("source", "").takeIf { it != "null" }.orEmpty(),
            countryOfOrigin = m.optString("countryOfOrigin", "JP").takeIf { it != "null" } ?: "JP",
            isAdult = m.optBoolean("isAdult", false),
            streamingEpisodesCount = streamingCount
        )
    }
}
