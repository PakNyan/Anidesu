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
        "Action", "Adventure", "Comedy", "Drama", "Ecchi", "Fantasy", "Hentai", "Horror",
        "Mahou Shoujo", "Mecha", "Music", "Mystery", "Psychological", "Romance",
        "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Thriller"
    )

    val POPULAR_STUDIOS = listOf(
        "MAPPA", "ufotable", "Kyoto Animation", "Wit Studio", "A-1 Pictures", "Madhouse",
        "Bones", "CloverWorks", "Toei Animation", "Sunrise", "Shaft", "Trigger",
        "Production I.G", "J.C.Staff", "Doga Kobo", "P.A. Works", "White Fox",
        "David Production", "Science SARU", "CoMix Wave Films", "Studio Bind",
        "Pink Pineapple", "Bunnywalker", "T-Rex", "PoRO", "Mary Jane", "Queen Bee"
    )

    private val ADULT_STUDIOS = setOf(
        "Pink Pineapple", "Bunnywalker", "T-Rex", "PoRO", "Mary Jane", "Queen Bee"
    )

    fun visibleOfficialGenres(safeMode: Boolean): List<String> =
        if (safeMode) OFFICIAL_GENRES.filterNot { it.equals("Hentai", true) || it.equals("Ecchi", true) }
        else OFFICIAL_GENRES

    fun visiblePopularStudios(safeMode: Boolean): List<String> =
        if (safeMode) POPULAR_STUDIOS.filterNot { it in ADULT_STUDIOS } else POPULAR_STUDIOS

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
        type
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
        studios { edges { isMain node { name isAnimationStudio } } }
        nextAiringEpisode { episode airingAt }
        streamingEpisodes { title }
    """

    internal fun currentSeasonAndYear(
        cal: Calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta"))
    ): Pair<String, Int> {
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

    internal fun previousSeasonAndYear(
        cal: Calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta"))
    ): Pair<String, Int> {
        val (curSeason, curYear) = currentSeasonAndYear(cal)
        return when (curSeason) {
            "WINTER" -> "FALL" to (curYear - 1)
            "SPRING" -> "WINTER" to curYear
            "SUMMER" -> "SPRING" to curYear
            else -> "SUMMER" to curYear
        }
    }

    private fun formatSeasonLabel(season: String, year: Int): String =
        "${season.lowercase(Locale.US).replaceFirstChar { it.uppercase() }} $year"

    fun getCurrentSeasonLabel(): String {
        val (s, y) = currentSeasonAndYear()
        return formatSeasonLabel(s, y)
    }

    fun getPreviousSeasonLabel(): String {
        val (s, y) = previousSeasonAndYear()
        return formatSeasonLabel(s, y)
    }

    private fun executeGraphQl(query: String, variables: JSONObject, dedupKey: String? = null): JSONObject? {
        if (!HttpClientProvider.isNetworkAvailable()) return null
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

        val raw = runCatching {
            if (dedupKey != null) {
                NetworkTwin.executeDedup("anilist:$dedupKey", loader)
            } else {
                loader()
            }
        }.getOrNull() ?: return null

        return runCatching { JSONObject(raw) }.getOrNull()
    }

    fun fetchHomeData(safeMode: Boolean): Map<String, List<Anime>> {
        val (season, year) = currentSeasonAndYear()
        val adultFilter = if (safeMode) ", isAdult: false" else ""
        val extraNsfwPages = if (!safeMode) {
            """
              ecchi: Page(page: 1, perPage: 16) {
                media(type: ANIME, genre_in: ["Ecchi"], sort: POPULARITY_DESC) { $MEDIA_FIELDS }
              }
              hentai: Page(page: 1, perPage: 16) {
                media(type: ANIME, genre_in: ["Hentai"], isAdult: true, sort: POPULARITY_DESC) { $MEDIA_FIELDS }
              }
            """.trimIndent()
        } else ""
        val q = """
            query (${'$'}season: MediaSeason, ${'$'}year: Int) {
              trending: Page(page: 1, perPage: 16) {
                media(type: ANIME, sort: TRENDING_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              latestAnime: Page(page: 1, perPage: 16) {
                media(type: ANIME, format_in: [TV, TV_SHORT, ONA, OVA], status_in: [RELEASING, FINISHED], sort: [START_DATE_DESC, POPULARITY_DESC]$adultFilter) { $MEDIA_FIELDS }
              }
              latestMovies: Page(page: 1, perPage: 12) {
                media(type: ANIME, format: MOVIE, status_in: [RELEASING, FINISHED], sort: [START_DATE_DESC, POPULARITY_DESC]$adultFilter) { $MEDIA_FIELDS }
              }
              seasonal: Page(page: 1, perPage: 16) {
                media(type: ANIME, format_in: [TV, TV_SHORT, ONA, OVA], season: ${'$'}season, seasonYear: ${'$'}year, sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              popular: Page(page: 1, perPage: 16) {
                media(type: ANIME, format_not: MOVIE, sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              topRated: Page(page: 1, perPage: 16) {
                media(type: ANIME, sort: SCORE_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              $extraNsfwPages
            }
        """.trimIndent()
        val vars = JSONObject().apply {
            put("season", season)
            put("year", year)
        }
        val root = executeGraphQl(q, vars, "home_v2:$season:$year:$safeMode") ?: return emptyMap()
        val data = root.optJSONObject("data") ?: return emptyMap()
        return parseHomeDataJson(data, safeMode)
    }

    internal fun parseHomeDataJson(data: JSONObject, safeMode: Boolean): Map<String, List<Anime>> {
        fun parseSection(name: String): List<Anime> {
            val arr = data.optJSONObject(name)?.optJSONArray("media") ?: return emptyList()
            return parseMediaArray(arr, safeMode)
        }

        val latestAnime = parseSection("latestAnime")
            .filterNot { it.format.equals("MOVIE", true) }
        val latestMovies = (parseSection("latestMovies").ifEmpty { parseSection("movies") })
            .filter { it.format.equals("MOVIE", true) }

        val out = linkedMapOf(
            "trending" to parseSection("trending"),
            "latestAnime" to latestAnime,
            "latestMovies" to latestMovies,
            "seasonal" to parseSection("seasonal").filterNot { it.format.equals("MOVIE", true) },
            "popular" to parseSection("popular").filterNot { it.format.equals("MOVIE", true) },
            "topRated" to parseSection("topRated"),
            "movies" to latestMovies
        )
        if (!safeMode) {
            out["ecchi"] = parseSection("ecchi")
            out["hentai"] = parseSection("hentai")
        }
        return out
    }

    fun fetchOngoingThreeLane(safeMode: Boolean, page: Int = 1): Map<String, List<Anime>> {
        val (season, year) = currentSeasonAndYear()
        val (prevSeason, prevYear) = previousSeasonAndYear()
        val adultFilter = if (safeMode) ", isAdult: false" else ""
        val q = """
            query (${'$'}season: MediaSeason, ${'$'}year: Int, ${'$'}prevSeason: MediaSeason, ${'$'}prevYear: Int, ${'$'}page: Int) {
              currentSeason: Page(page: ${'$'}page, perPage: 24) {
                media(type: ANIME, format_not: MOVIE, season: ${'$'}season, seasonYear: ${'$'}year, status_in: [RELEASING, FINISHED], sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              previousSeason: Page(page: ${'$'}page, perPage: 24) {
                media(type: ANIME, format_not: MOVIE, season: ${'$'}prevSeason, seasonYear: ${'$'}prevYear, status_in: [RELEASING, FINISHED], sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
              longRunning: Page(page: ${'$'}page, perPage: 24) {
                media(type: ANIME, format_in: [TV, ONA], status: RELEASING, sort: POPULARITY_DESC$adultFilter) { $MEDIA_FIELDS }
              }
            }
        """.trimIndent()
        val vars = JSONObject().apply {
            put("season", season)
            put("year", year)
            put("prevSeason", prevSeason)
            put("prevYear", prevYear)
            put("page", page)
        }
        val root = executeGraphQl(q, vars, "ongoing_v2:$season:$year:$prevSeason:$prevYear:$page:$safeMode")
            ?: return emptyMap()
        val data = root.optJSONObject("data") ?: return emptyMap()
        return parseOngoingThreeLaneJson(data, safeMode)
    }

    internal fun parseOngoingThreeLaneJson(data: JSONObject, safeMode: Boolean): Map<String, List<Anime>> {
        val currentRaw = parseMediaArray(data.optJSONObject("currentSeason")?.optJSONArray("media"), safeMode)
        val currentReleasing = currentRaw.filter { it.status.equals("RELEASING", true) }
        val currentSeason = if (currentReleasing.size >= 4) currentReleasing else currentRaw
        val currentIds = currentSeason.map { it.anilistId }.toSet()

        val prevRaw = parseMediaArray(data.optJSONObject("previousSeason")?.optJSONArray("media"), safeMode)
            .filterNot { it.anilistId in currentIds }
        val previousSeason = prevRaw.sortedBy { if (it.status.equals("RELEASING", true)) 0 else 1 }
        val excludedIds = currentIds + previousSeason.map { it.anilistId }

        val longRunning = parseMediaArray(data.optJSONObject("longRunning")?.optJSONArray("media"), safeMode)
            .filterNot { it.anilistId in excludedIds }

        return mapOf(
            "currentSeason" to currentSeason,
            "previousSeason" to previousSeason,
            "longRunning" to longRunning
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
                if (safeMode && (anime.isAdult || anime.genres.any { it.equals("Hentai", true) || it.equals("Ecchi", true) })) continue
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
        studio: String? = null,
        format: String? = null,
        status: String? = null,
        season: String? = null,
        year: Int? = null,
        sort: String = "POPULARITY_DESC",
        page: Int = 1,
        perPage: Int = 24,
        safeMode: Boolean = false
    ): CatalogResult {
        val cleanStudio = studio?.trim().orEmpty()
        if (cleanStudio.isNotBlank()) {
            return fetchCatalogByStudio(
                studioName = cleanStudio,
                query = query,
                genres = buildList {
                    if (!genre.isNullOrBlank()) add(genre.trim())
                    genres.forEach { if (it.isNotBlank() && it !in this) add(it.trim()) }
                },
                format = format,
                status = status,
                season = season,
                year = year,
                sort = sort,
                page = page,
                perPage = perPage,
                safeMode = safeMode
            )
        }

        val officialSet = OFFICIAL_GENRES.map { it.lowercase(Locale.US) }.toSet()
        val combined = buildList {
            if (!genre.isNullOrBlank()) add(genre.trim())
            genres.forEach { if (it.isNotBlank() && it !in this) add(it.trim()) }
        }
        val genreFilter = combined.filter { it.lowercase(Locale.US) in officialSet }
        val tagFilter = combined.filter { it.lowercase(Locale.US) !in officialSet }

        val cleanQuery = query?.trim().orEmpty()
        val vars = JSONObject().apply {
            put("page", page)
            put("perPage", perPage)
            put("sort", JSONArray().apply { put(sort) })
            if (cleanQuery.isNotBlank()) put("search", cleanQuery)
            if (genreFilter.isNotEmpty()) put("genre_in", JSONArray(genreFilter))
            if (tagFilter.isNotEmpty()) put("tag_in", JSONArray(tagFilter))
            if (!format.isNullOrBlank() && format != "ALL") put("format", format)
            if (!status.isNullOrBlank() && status != "ALL") put("status", status)
            if (!season.isNullOrBlank() && season != "ALL") put("season", season)
            if (year != null && year > 0) put("seasonYear", year)
        }

        val adultFilter = if (safeMode) ", isAdult: false" else ""
        val studioClause = if (cleanQuery.length >= 2) {
            """
              studioMatches: Page(page: 1, perPage: 3) {
                studios(search: ${'$'}search, sort: SEARCH_MATCH) {
                  id
                  name
                  media(sort: ${'$'}sort, page: ${'$'}page, perPage: ${'$'}perPage) {
                    pageInfo { hasNextPage currentPage lastPage }
                    nodes { $MEDIA_FIELDS }
                  }
                }
              }
            """.trimIndent()
        } else ""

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
              $studioClause
            }
        """.trimIndent()

        val root = executeGraphQl(gql, vars) ?: return CatalogResult()
        val data = root.optJSONObject("data") ?: return CatalogResult()
        val pageObj = data.optJSONObject("Page") ?: return CatalogResult()
        val pi = pageObj.optJSONObject("pageInfo")
        val titleList = parseMediaArray(pageObj.optJSONArray("media"), safeMode)

        if (cleanQuery.length >= 2) {
            val studioArray = data.optJSONObject("studioMatches")?.optJSONArray("studios")
            val studioCombined = parseMatchingStudiosMedia(
                studioArray = studioArray,
                searchQuery = cleanQuery,
                titleResultCount = titleList.size,
                genres = combined,
                format = format,
                status = status,
                season = season,
                year = year,
                safeMode = safeMode
            )
            if (studioCombined.items.isNotEmpty()) {
                val merged = (studioCombined.items + titleList).distinctBy { it.anilistId.takeIf { id -> id > 0 } ?: it.slug }
                return CatalogResult(
                    items = merged,
                    hasNextPage = (pi?.optBoolean("hasNextPage", false) == true) || studioCombined.hasNextPage,
                    currentPage = maxOf(pi?.optInt("currentPage", page) ?: page, studioCombined.currentPage),
                    totalPages = maxOf(pi?.optInt("lastPage", page) ?: page, studioCombined.totalPages)
                )
            }
        }

        return CatalogResult(
            items = titleList,
            hasNextPage = pi?.optBoolean("hasNextPage", false) == true,
            currentPage = pi?.optInt("currentPage", page) ?: page,
            totalPages = pi?.optInt("lastPage", page) ?: page
        )
    }

    private fun fetchCatalogByStudio(
        studioName: String,
        query: String? = null,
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
        val adultFilter = if (safeMode) ", isAdult: false" else ""
        val studioSort = when (sort) {
            "SCORE_DESC", "TRENDING_DESC", "START_DATE_DESC", "START_DATE", "FAVOURITES_DESC", "TITLE_ROMAJI", "POPULARITY_DESC" -> sort
            else -> "POPULARITY_DESC"
        }
        val gql = """
            query (${'$'}studio: String, ${'$'}page: Int, ${'$'}perPage: Int, ${'$'}sort: [MediaSort]) {
              Page(page: 1, perPage: 5) {
                studios(search: ${'$'}studio, sort: SEARCH_MATCH) {
                  id
                  name
                  media(sort: ${'$'}sort, page: ${'$'}page, perPage: ${'$'}perPage) {
                    pageInfo { hasNextPage currentPage lastPage }
                    nodes { $MEDIA_FIELDS }
                  }
                }
              }
            }
        """.trimIndent()
        val vars = JSONObject().apply {
            put("studio", studioName)
            put("page", page)
            put("perPage", perPage)
            put("sort", JSONArray().apply { put(studioSort) })
        }
        val root = executeGraphQl(gql, vars) ?: return CatalogResult()
        val studiosArr = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("studios") ?: return CatalogResult()
        val parsed = parseMatchingStudiosMedia(
            studioArray = studiosArr,
            searchQuery = studioName,
            titleResultCount = 0,
            genres = genres,
            format = format,
            status = status,
            season = season,
            year = year,
            safeMode = safeMode,
            strictStudioMode = true
        )
        val cleanQ = query?.trim().orEmpty()
        val finalItems = if (cleanQ.isNotBlank()) {
            parsed.items.filter { a ->
                a.allSearchTitles().any { it.contains(cleanQ, ignoreCase = true) } ||
                    a.studio.contains(cleanQ, ignoreCase = true)
            }
        } else parsed.items
        return parsed.copy(items = finalItems)
    }

    private fun parseMatchingStudiosMedia(
        studioArray: JSONArray?,
        searchQuery: String,
        titleResultCount: Int,
        genres: List<String>,
        format: String?,
        status: String?,
        season: String?,
        year: Int?,
        safeMode: Boolean,
        strictStudioMode: Boolean = false
    ): CatalogResult {
        if (studioArray == null || studioArray.length() == 0) return CatalogResult()
        val qLower = searchQuery.trim().lowercase(Locale.US)
        val collected = ArrayList<Anime>()
        var hasNext = false
        var currentPage = 1
        var totalPages = 1

        for (i in 0 until studioArray.length()) {
            val stObj = studioArray.optJSONObject(i) ?: continue
            val stName = stObj.optString("name", "").trim()
            val stLower = stName.lowercase(Locale.US)
            val isDirectStudioMatch = stLower.contains(qLower) || qLower.contains(stLower)
            if (!strictStudioMode && !isDirectStudioMatch && titleResultCount > 2) continue

            val mediaConn = stObj.optJSONObject("media") ?: continue
            val pi = mediaConn.optJSONObject("pageInfo")
            if (pi?.optBoolean("hasNextPage", false) == true) hasNext = true
            currentPage = maxOf(currentPage, pi?.optInt("currentPage", 1) ?: 1)
            totalPages = maxOf(totalPages, pi?.optInt("lastPage", 1) ?: 1)

            val nodes = mediaConn.optJSONArray("nodes")
            val parsedList = parseMediaArray(nodes, safeMode)
            for (anime in parsedList) {
                if (anime.studio.isBlank() && stName.isNotBlank()) {
                    anime.studio = stName
                }
                if (matchesCatalogFilters(anime, genres, format, status, season, year)) {
                    collected.add(anime)
                }
            }
            if (strictStudioMode && isDirectStudioMatch && collected.isNotEmpty()) {
                break
            }
        }
        return CatalogResult(
            items = collected.distinctBy { it.anilistId.takeIf { id -> id > 0 } ?: it.slug },
            hasNextPage = hasNext,
            currentPage = currentPage,
            totalPages = totalPages
        )
    }

    private fun matchesCatalogFilters(
        anime: Anime,
        genres: List<String>,
        format: String?,
        status: String?,
        season: String?,
        year: Int?
    ): Boolean {
        if (!format.isNullOrBlank() && format != "ALL" && !anime.format.equals(format, ignoreCase = true)) return false
        if (!status.isNullOrBlank() && status != "ALL" && !anime.status.equals(status, ignoreCase = true)) return false
        if (!season.isNullOrBlank() && season != "ALL" && !anime.season.equals(season, ignoreCase = true)) return false
        if (year != null && year > 0 && anime.seasonYear != year) return false
        if (genres.isNotEmpty()) {
            val animeGenres = anime.genres.map { it.lowercase(Locale.US) }.toSet()
            if (genres.any { g -> g.lowercase(Locale.US) !in animeGenres && !anime.synopsis.contains(g, ignoreCase = true) }) {
                return false
            }
        }
        return true
    }

    fun fetchRelationsAndDetails(
        anilistId: Int,
        fallbackTitle: String? = null,
        safeMode: Boolean = false,
        preferredFormat: String? = null
    ): Pair<Anime?, RelationsResult> {
        val byId = anilistId > 0
        val cleanFormat = preferredFormat?.takeIf { it.isNotBlank() && it != "ALL" }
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
        } else if (cleanFormat != null) {
            """
            query (${'$'}search: String, ${'$'}format: MediaFormat) {
              Media(search: ${'$'}search, type: ANIME, format: ${'$'}format) {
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
            if (byId) {
                put("id", anilistId)
            } else {
                put("search", fallbackTitle ?: "")
                if (cleanFormat != null) put("format", cleanFormat)
            }
        }
        val cacheKey = if (byId) "rel:$anilistId" else "rel:${fallbackTitle.orEmpty()}:${cleanFormat.orEmpty()}"
        val root = executeGraphQl(q, vars, cacheKey)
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
                if (safeMode && (relAnime.isAdult || relAnime.genres.any { it.equals("Hentai", true) || it.equals("Ecchi", true) })) continue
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
            val obj = arr.optJSONObject(i) ?: continue
            if (!obj.optString("type", "ANIME").equals("ANIME", true)) continue
            val a = parseMediaNode(obj) ?: continue
            if (safeMode && (a.isAdult || a.genres.any { it.equals("Hentai", true) || it.equals("Ecchi", true) })) continue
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
        val displayTitle = romaji.ifBlank { nativeTitle.ifBlank { english } }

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

        val isMovie = format.equals("MOVIE", true)
        val normalizedTotalEps = if (isMovie) 1 else totalEps
        val releasedCount = when {
            isMovie -> 1
            status.equals("RELEASING", true) && nextEp > 1 -> nextEp - 1
            status.equals("RELEASING", true) && streamingCount > 0 -> streamingCount
            totalEps > 0 && !status.equals("RELEASING", true) -> totalEps
            streamingCount > 0 -> streamingCount
            totalEps > 0 -> totalEps
            else -> 0
        }
        val epsCounter = when {
            isMovie -> "1 Ep"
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

        val studio = extractStudioName(m.optJSONObject("studios"))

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
            totalEpisodes = normalizedTotalEps,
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

    private fun extractStudioName(studiosObj: JSONObject?): String {
        if (studiosObj == null) return ""
        val edges = studiosObj.optJSONArray("edges")
        if (edges != null && edges.length() > 0) {
            val mainAnim = ArrayList<String>()
            val mainAny = ArrayList<String>()
            val fallbackAny = ArrayList<String>()
            for (i in 0 until edges.length()) {
                val e = edges.optJSONObject(i) ?: continue
                val isMain = e.optBoolean("isMain", false)
                val node = e.optJSONObject("node") ?: continue
                val name = node.optString("name", "").takeIf { it.isNotBlank() && it != "null" } ?: continue
                val isAnim = node.optBoolean("isAnimationStudio", true)
                if (isMain && isAnim) mainAnim.add(name)
                if (isMain) mainAny.add(name)
                if (isAnim) fallbackAny.add(name)
            }
            val chosen = mainAnim.ifEmpty { mainAny }.ifEmpty { fallbackAny }
            if (chosen.isNotEmpty()) return chosen.distinct().take(2).joinToString(", ")
        }
        return studiosObj.optJSONArray("nodes")
            ?.optJSONObject(0)
            ?.optString("name", "")
            ?.takeIf { it.isNotBlank() && it != "null" }
            .orEmpty()
    }
}
