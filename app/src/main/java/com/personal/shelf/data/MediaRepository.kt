package com.personal.shelf.data

import com.personal.shelf.data.remote.IgdbClient
import com.personal.shelf.data.remote.IgdbGame
import com.personal.shelf.data.remote.IgdbInvolvedCompany
import com.personal.shelf.data.remote.OmdbApi
import com.personal.shelf.data.remote.TmdbApi
import com.personal.shelf.data.remote.TmdbDetail
import com.personal.shelf.data.remote.TmdbItem
import com.personal.shelf.data.remote.bestLogoUrl
import com.personal.shelf.data.remote.igdbImage
import com.personal.shelf.data.remote.igdbLogo
import com.personal.shelf.data.remote.tmdbImage
import com.personal.shelf.model.ExternalRating
import com.personal.shelf.model.FactLinks
import com.personal.shelf.model.MediaDetail
import com.personal.shelf.model.MediaExtras
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.PersonDetail
import com.personal.shelf.model.PersonRef
import com.personal.shelf.model.PersonSource
import com.personal.shelf.model.PlatformRef
import com.personal.shelf.model.ReleaseInfo
import com.personal.shelf.model.SeasonInfo
import com.personal.shelf.model.formatDate
import com.personal.shelf.model.parseDate
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

class MissingKeyException(service: String, key: String) :
    IllegalStateException("$service isn't set up. Add $key to local.properties and rebuild.")

/** [complete] is false while some sources are still loading; their results are added as they arrive. */
data class SearchResult(val items: List<MediaSummary>, val problems: List<String>, val complete: Boolean = true)

/**
 * One row of the Discover tab. Rows load independently so a slow source doesn't hold up the rest.
 * [types] decides which Discover tabs show the row; rows with [inAll] false only appear in their
 * type's tab (and are only downloaded once that tab is opened).
 */
class DiscoverRow(
    val id: String,
    val title: String,
    val types: Set<MediaType>,
    val inAll: Boolean = true,
    internal val load: suspend () -> List<MediaSummary>,
)

/** Talks to TMDB and IGDB and maps everything to one shared model. */
class MediaRepository(
    private val tmdb: TmdbApi?,
    private val igdb: IgdbClient?,
    private val cache: DiskCache,
    /** Optional: other sites' scores. Null without an OMDb key, and then they're simply not shown. */
    private val omdb: OmdbApi? = null,
    private val omdbKey: String = "",
) {
    private fun requireTmdb() = tmdb ?: throw MissingKeyException("Movies & series (TMDB)", "TMDB_API_KEY")
    private fun requireIgdb() = igdb ?: throw MissingKeyException("Games (IGDB)", "IGDB_CLIENT_ID and IGDB_CLIENT_SECRET")

    private val region: String? = Locale.getDefault().country.takeIf { it.length == 2 }

    // ---------------- Recently seen titles ----------------

    /**
     * Titles that recently appeared in a list (search, Discover, related...). When one is opened,
     * its details page can show the poster and title instantly while the rest loads.
     */
    private val seen = object : LinkedHashMap<String, MediaSummary>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaSummary>?) = size > 600
    }

    private fun <T : Collection<MediaSummary>> T.remember(): T = also { list ->
        synchronized(seen) { list.forEach { seen[it.key] = it } }
    }

    fun knownSummary(key: String): MediaSummary? = synchronized(seen) { seen[key] }

    /** Every title seen recently, for instant search suggestions without a network request. */
    fun recentlySeen(): List<MediaSummary> = synchronized(seen) { seen.values.toList() }

    // ---------------- Search ----------------

    /**
     * Searches only the sources for [type] (all of them when null), so a Games search never waits
     * for TMDB. Emits a result each time one of the sources answers, so fast sources show up first.
     */
    fun search(query: String, type: MediaType? = null): Flow<SearchResult> = channelFlow {
        val sources = buildList<Pair<String, suspend () -> List<MediaSummary>>> {
            when (type) {
                null -> add("Movies & series" to { requireTmdb().search(query, false).results.mapNotNull { it.toSummary() } })
                MediaType.MOVIE -> add("Movies" to {
                    requireTmdb().searchMovies(query, false).results.mapNotNull { it.toSummary(MediaType.MOVIE) }
                })
                MediaType.SERIES -> add("Series" to {
                    requireTmdb().searchSeries(query, false).results.mapNotNull { it.toSummary(MediaType.SERIES) }
                })
                MediaType.GAME -> Unit
            }
            if (type == null || type == MediaType.GAME) add("Games" to { searchGames(query) })
        }
        val done = mutableMapOf<String, Result<List<MediaSummary>>>()
        val lock = Mutex()
        sources.forEach { (name, load) ->
            launch {
                val result = runCatching { load().remember() }
                lock.withLock {
                    done[name] = result
                    // Keep the source order stable (movies & series, then games) whatever order they finish in.
                    val finished = sources.mapNotNull { (n, _) -> done[n]?.let { n to it } }
                    send(
                        SearchResult(
                            items = finished.flatMap { it.second.getOrNull().orEmpty() },
                            problems = finished.mapNotNull { (n, r) ->
                                r.exceptionOrNull()?.let { e ->
                                    if (e is MissingKeyException) e.message else "$n: ${e.message ?: "couldn't load"}"
                                }
                            },
                            complete = done.size == sources.size,
                        )
                    )
                }
            }
        }
    }

    /**
     * IGDB's `search` only matches whole words, so "zeld" finds nothing. A second, parallel query
     * matches the name containing what was typed (most-rated first) and fills in below the real hits.
     */
    private suspend fun searchGames(query: String): List<MediaSummary> = coroutineScope {
        val client = requireIgdb()
        val q = query.replace("\"", "")
        val partial = async {
            runCatching {
                client.games(
                    "${IgdbClient.SUMMARY_FIELDS} where name ~ *\"$q\"* & version_parent = null; " +
                        "sort total_rating_count desc; limit 15;"
                )
            }.getOrDefault(emptyList())
        }
        val words = client.games("search \"$q\"; ${IgdbClient.SUMMARY_FIELDS} where version_parent = null; limit 20;")
        (words + partial.await()).distinctBy { it.id }.map { it.toSummary() }
    }

    // ---------------- Details ----------------

    private fun detailKey(type: MediaType, id: String) = "detail/${type.name}/$id"
    private fun extrasKey(type: MediaType, id: String) = "extras/${type.name}/$id"

    /** What this page showed last time, if anything (may be out of date). */
    suspend fun cachedDetail(type: MediaType, id: String): MediaDetail? =
        cache.read(detailKey(type, id), MediaDetail.serializer())?.value

    suspend fun cachedExtras(type: MediaType, id: String): MediaExtras? =
        cache.read(extrasKey(type, id), MediaExtras.serializer())?.value

    suspend fun detail(type: MediaType, id: String): MediaDetail {
        val d = when (type) {
            MediaType.MOVIE -> movieDetail(id)
            MediaType.SERIES -> seriesDetail(id)
            MediaType.GAME -> gameDetail(id)
        }
        cache.write(detailKey(type, id), MediaDetail.serializer(), d)
        return d
    }

    suspend fun extras(type: MediaType, id: String): MediaExtras {
        val e = when (type) {
            MediaType.MOVIE -> tmdbExtras(MediaType.MOVIE, requireTmdb().movie(id, "credits,recommendations,external_ids"))
            MediaType.SERIES -> tmdbExtras(MediaType.SERIES, requireTmdb().tv(id, "credits,recommendations,external_ids"))
            MediaType.GAME -> gameExtras(id)
        }
        e.related.remember()
        cache.write(extrasKey(type, id), MediaExtras.serializer(), e)
        return e
    }

    // Only the small base record plus videos (for the trailer). Credits and recommendations can be
    // large (a big movie's full crew list is hundreds of KB), so they come separately in extras().
    // The logo comes from its own small request, in parallel; a failure only means the text title stays.
    private suspend fun tmdbLogo(type: MediaType, id: String): String? {
        val api = tmdb ?: return null
        val lang = Locale.getDefault().language.ifBlank { "en" }
        val languages = listOf(lang, "en", "null").distinct().joinToString(",")
        return runCatching {
            (if (type == MediaType.MOVIE) api.movieImages(id, languages) else api.tvImages(id, languages)).bestLogoUrl(lang)
        }.getOrNull()
    }

    private suspend fun movieDetail(id: String): MediaDetail = coroutineScope {
        val logo = async { tmdbLogo(MediaType.MOVIE, id) }
        val d = requireTmdb().movie(id, "videos")
        MediaDetail(
            summary = d.toSummary(MediaType.MOVIE),
            overview = d.overview?.takeIf { it.isNotBlank() },
            backdropUrl = tmdbImage(d.backdropPath, "w780"),
            rating = d.voteAverage?.takeIf { (d.voteCount ?: 0) > 0 },
            ratingCount = d.voteCount,
            genres = d.genres.map { it.name },
            facts = listOfNotNull(
                formatDate(d.releaseDate)?.let { "Release" to it },
                d.runtime?.takeIf { it > 0 }?.let { "Runtime" to formatMinutes(it) },
                d.status?.let { "Status" to it },
                d.tagline?.takeIf { it.isNotBlank() }?.let { "Tagline" to it },
            ),
            trailerUrl = d.trailerUrl(),
            webUrl = "https://www.themoviedb.org/movie/${d.id}",
            webLabel = "TMDB",
            nextEpisodeDate = null,
            nextEpisodeLabel = null,
            logoUrl = logo.await(),
        )
    }

    private suspend fun seriesDetail(id: String): MediaDetail = coroutineScope {
        val logo = async { tmdbLogo(MediaType.SERIES, id) }
        val d = requireTmdb().tv(id, "videos")
        val next = d.nextEpisodeToAir
        MediaDetail(
            summary = d.toSummary(MediaType.SERIES),
            overview = d.overview?.takeIf { it.isNotBlank() },
            backdropUrl = tmdbImage(d.backdropPath, "w780"),
            rating = d.voteAverage?.takeIf { (d.voteCount ?: 0) > 0 },
            ratingCount = d.voteCount,
            genres = d.genres.map { it.name },
            facts = listOfNotNull(
                formatDate(d.firstAirDate)?.let { "First aired" to it },
                d.numberOfSeasons?.let { s ->
                    "Seasons" to "$s season${if (s == 1) "" else "s"}" +
                        (d.numberOfEpisodes?.let { " · $it episodes" } ?: "")
                },
                d.episodeRunTime.firstOrNull()?.let { "Episode length" to formatMinutes(it) },
                d.networks.takeIf { it.isNotEmpty() }?.let { "Network" to it.joinToString { n -> n.name } },
                d.status?.let { "Status" to it },
            ),
            trailerUrl = d.trailerUrl(),
            webUrl = "https://www.themoviedb.org/tv/${d.id}",
            webLabel = "TMDB",
            nextEpisodeDate = next?.airDate,
            nextEpisodeLabel = next?.let { episodeLabel(it.seasonNumber, it.episodeNumber, it.name) },
            seasons = d.seasons
                .filter { it.seasonNumber > 0 && it.episodeCount > 0 } // Season 0 is "Specials".
                .sortedBy { it.seasonNumber }
                .map { SeasonInfo(it.seasonNumber, it.episodeCount, it.name) },
            ongoing = next != null || d.status in ONGOING_STATUSES,
            logoUrl = logo.await(),
        )
    }

    /**
     * IMDb, Rotten Tomatoes and Metacritic scores from OMDb. A failure (no key, no IMDb id, OMDb down or
     * out of daily requests) just means no scores; it never stops the rest of the page.
     */
    private suspend fun externalRatings(imdbId: String?): List<ExternalRating> {
        val api = omdb ?: return emptyList()
        if (imdbId.isNullOrBlank()) return emptyList()
        val t = runCatching { api.title(imdbId, omdbKey) }.getOrNull() ?: return emptyList()
        if (t.response == "False") return emptyList()
        fun String?.real() = this?.takeIf { it.isNotBlank() && it != "N/A" }
        return listOfNotNull(
            t.imdbRating.real()?.let { ExternalRating("IMDb", it, t.imdbVotes.real(), "https://www.imdb.com/title/$imdbId/") },
            t.ratings.firstOrNull { it.source == "Rotten Tomatoes" }?.value.real()?.let { ExternalRating("Rotten Tomatoes", it) },
            t.metascore.real()?.let { ExternalRating("Metacritic", it) },
        )
    }

    private suspend fun tmdbExtras(type: MediaType, d: TmdbDetail): MediaExtras {
        val leads = if (type == MediaType.MOVIE) {
            d.credits?.crew.orEmpty().filter { it.job == "Director" }.map { it.toPerson("Director") }
        } else {
            d.createdBy.map { it.toPerson("Creator") }
        }
        val cast = d.credits?.cast.orEmpty().take(20).map { it.toPerson(it.character) }
        return MediaExtras(
            people = (leads + cast).distinctBy { it.id + it.role },
            peopleTitle = "Cast & crew",
            related = d.recommendations?.results.orEmpty().mapNotNull { it.toSummary(type) },
            relatedTitle = "You might also like",
            ratings = externalRatings(d.imdbId ?: d.externalIds?.imdbId),
        )
    }

    private suspend fun gameDetail(id: String): MediaDetail = coroutineScope {
        val client = requireIgdb()
        val artworksCall = async { runCatching { client.typedArtworks(id) }.getOrNull() }
        val g = client.games("${IgdbClient.DETAIL_FIELDS} where id = $id;").firstOrNull()
            ?: throw NoSuchElementException("Game not found")
        fun companies(role: String, pick: (IgdbInvolvedCompany) -> Boolean) = g.involvedCompanies
            .filter(pick)
            .mapNotNull { it.company }
            .filter { !it.name.isNullOrBlank() }
            .distinctBy { it.id }
            .map { PersonRef(it.id.toString(), it.name.orEmpty(), role, igdbLogo(it.logo?.imageId), PersonSource.IGDB_COMPANY) }
        val developers = companies("Developer") { it.developer }
        val publishers = companies("Publisher") { it.publisher }
        val typed = artworksCall.await()
        // A colour logo first, else any logo.
        val logos = typed.orEmpty().filter { it.isLogo }
        val logo = logos.firstOrNull { "colo" in it.kind } ?: logos.firstOrNull()
        // The banner avoids logo artworks (a giant cropped wordmark), preferring key art or a screenshot.
        val bannerArt = typed?.firstOrNull { !it.isLogo }?.imageId
            ?: g.artworks.firstOrNull { a -> logos.none { it.imageId == a.imageId } }?.imageId
        MediaDetail(
            summary = g.toSummary(),
            overview = g.summary ?: g.storyline,
            backdropUrl = igdbImage(
                bannerArt ?: g.screenshots.firstOrNull()?.imageId,
                "t_screenshot_big",
            ),
            rating = g.totalRating?.div(10.0),
            ratingCount = g.totalRatingCount,
            genres = g.genres.mapNotNull { it.name },
            facts = listOfNotNull(
                g.firstReleaseDate?.let { formatDate(epochToIso(it)) }?.let { "Release" to it },
            ),
            // Shown on the page as a family icon (PlayStation, Xbox...) with a short name.
            platforms = g.platforms.map { PlatformRef(it.abbreviation ?: it.name.orEmpty(), it.name) },
            trailerUrl = g.videos.firstOrNull()?.videoId?.let { "https://www.youtube.com/watch?v=$it" },
            webUrl = g.url,
            webLabel = "IGDB",
            nextEpisodeDate = null,
            nextEpisodeLabel = null,
            links = listOfNotNull(
                developers.takeIf { it.isNotEmpty() }?.let { FactLinks(if (it.size == 1) "Developer" else "Developers", it) },
                publishers.takeIf { it.isNotEmpty() }?.let { FactLinks(if (it.size == 1) "Publisher" else "Publishers", it) },
            ),
            logoUrl = igdbImage(logo?.imageId, "t_720p", "png"),
        )
    }

    private suspend fun gameExtras(id: String): MediaExtras = coroutineScope {
        val client = requireIgdb()
        val ttbCall = async { runCatching { client.timeToBeat(id) }.getOrNull() }
        val similar = client.games("${IgdbClient.SIMILAR_FIELDS} where id = $id;").firstOrNull()?.similarGames.orEmpty()
        val ttb = ttbCall.await()
        val timeToBeat = listOfNotNull(
            ttb?.normally?.takeIf { it > 0 }?.let { "Main ${hours(it)}" },
            ttb?.completely?.takeIf { it > 0 }?.let { "100% ${hours(it)}" },
        ).joinToString(" · ").takeIf { it.isNotEmpty() }
        MediaExtras(
            related = similar.map { it.toSummary() },
            relatedTitle = "Similar games",
            extraFacts = listOfNotNull(timeToBeat?.let { "Time to beat" to it }),
        )
    }

    // ---------------- People ----------------

    private fun personKey(source: PersonSource, id: String) = "person/${source.name}/$id"

    suspend fun cachedPerson(source: PersonSource, id: String): PersonDetail? =
        cache.read(personKey(source, id), PersonDetail.serializer())?.value?.also { it.works.remember() }

    suspend fun person(source: PersonSource, id: String): PersonDetail {
        val p = when (source) {
            PersonSource.TMDB -> tmdbPerson(id)
            PersonSource.IGDB_COMPANY -> igdbCompany(id)
        }
        p.works.remember()
        cache.write(personKey(source, id), PersonDetail.serializer(), p)
        return p
    }

    private suspend fun tmdbPerson(id: String): PersonDetail {
        val p = requireTmdb().person(id, "combined_credits")
        val credits = p.combinedCredits?.cast.orEmpty() + p.combinedCredits?.crew.orEmpty()
        return PersonDetail(
            name = p.name,
            photoUrl = tmdbImage(p.profilePath, "w342"),
            bio = p.biography?.takeIf { it.isNotBlank() },
            worksTitle = "Filmography",
            works = credits
                .sortedByDescending { it.popularity ?: 0.0 }
                .mapNotNull { it.toSummary() }
                .distinctBy { it.key }
                .take(150),
        )
    }

    /** A developer or publisher, with the games it worked on (most popular first). */
    private suspend fun igdbCompany(id: String): PersonDetail = coroutineScope {
        val client = requireIgdb()
        val gamesCall = async {
            client.games(
                "${IgdbClient.SUMMARY_FIELDS} where involved_companies.company = $id & version_parent = null; " +
                    "sort total_rating_count desc; limit 100;"
            )
        }
        val c = client.companies("fields name,description,logo.image_id; where id = $id;").firstOrNull()
            ?: throw NoSuchElementException("Company not found")
        PersonDetail(
            name = c.name.orEmpty(),
            photoUrl = igdbLogo(c.logo?.imageId),
            bio = c.description?.takeIf { it.isNotBlank() },
            worksTitle = "Games",
            works = gamesCall.await().map { it.toSummary() }.distinctBy { it.key },
        )
    }

    // ---------------- Discover ----------------

    fun discoverRows(): List<DiscoverRow> {
        val today = LocalDate.now()
        val now = System.currentTimeMillis() / 1000
        val sixMonthsAgo = now - 182L * 24 * 3600
        val movie = setOf(MediaType.MOVIE)
        val series = setOf(MediaType.SERIES)
        val game = setOf(MediaType.GAME)
        return listOf(
            DiscoverRow("trending", "Trending this week", movie + series) {
                requireTmdb().trending().results.mapNotNull { it.toSummary() }
            },
            DiscoverRow("upcoming-movies", "Upcoming movies", movie) {
                requireTmdb().upcomingMovies(region).results
                    .mapNotNull { it.toSummary(MediaType.MOVIE) }
                    .filter { s -> parseDate(s.releaseDate)?.isBefore(today) == false }
                    .sortedBy { it.releaseDate }
            },
            DiscoverRow("popular-movies", "Popular movies", movie) {
                requireTmdb().popularMovies(region).results.mapNotNull { it.toSummary(MediaType.MOVIE) }
            },
            DiscoverRow("top-movies", "Top rated movies", movie, inAll = false) {
                requireTmdb().topRatedMovies(region).results.mapNotNull { it.toSummary(MediaType.MOVIE) }
            },
            DiscoverRow("popular-series", "Popular series", series) {
                requireTmdb().popularSeries().results.mapNotNull { it.toSummary(MediaType.SERIES) }
            },
            DiscoverRow("airing-series", "Airing this week", series) {
                requireTmdb().airingSeries().results.mapNotNull { it.toSummary(MediaType.SERIES) }
            },
            DiscoverRow("top-series", "Top rated series", series, inAll = false) {
                requireTmdb().topRatedSeries().results.mapNotNull { it.toSummary(MediaType.SERIES) }
            },
            DiscoverRow("anticipated-games", "Anticipated games", game) {
                requireIgdb().games(
                    "${IgdbClient.SUMMARY_FIELDS} where first_release_date > $now & hypes > 3 & version_parent = null; sort hypes desc; limit 20;"
                ).map { it.toSummary() }.sortedBy { it.releaseDate }
            },
            DiscoverRow("new-games", "Popular new games", game) {
                requireIgdb().games(
                    "${IgdbClient.SUMMARY_FIELDS} where first_release_date > $sixMonthsAgo & first_release_date < $now & total_rating_count > 3 & version_parent = null; sort total_rating_count desc; limit 20;"
                ).map { it.toSummary() }
            },
            DiscoverRow("top-games", "Top rated games", game, inAll = false) {
                requireIgdb().games(
                    "${IgdbClient.SUMMARY_FIELDS} where total_rating_count > 300 & version_parent = null; sort total_rating desc; limit 30;"
                ).map { it.toSummary() }
            },
        )
    }

    private fun rowKey(row: DiscoverRow) = "discover/${row.id}"

    suspend fun cachedRow(row: DiscoverRow): Cached<List<MediaSummary>>? =
        cache.read(rowKey(row), ListSerializer(MediaSummary.serializer()))?.also { it.value.remember() }

    suspend fun loadRow(row: DiscoverRow): List<MediaSummary> {
        val items = row.load().remember()
        if (items.isNotEmpty()) cache.write(rowKey(row), ListSerializer(MediaSummary.serializer()), items)
        return items
    }

    // ---------------- Recommendations ----------------

    /** TMDB's "if you liked this" list for a movie or series. */
    suspend fun recommendationsFor(type: MediaType, id: String): List<MediaSummary> = when (type) {
        MediaType.MOVIE -> requireTmdb().movieRecommendations(id).results.mapNotNull { it.toSummary(MediaType.MOVIE) }
        MediaType.SERIES -> requireTmdb().tvRecommendations(id).results.mapNotNull { it.toSummary(MediaType.SERIES) }
        else -> emptyList()
    }.remember()

    /** IGDB's similar games for several games in one request: game id → similar games. */
    suspend fun similarGames(ids: List<String>): Map<String, List<MediaSummary>> {
        if (ids.isEmpty()) return emptyMap()
        return requireIgdb()
            .games("${IgdbClient.SIMILAR_FIELDS} where id = (${ids.joinToString(",")}); limit ${ids.size};")
            .associate { g -> g.id.toString() to g.similarGames.map { it.toSummary() }.remember() }
    }

    // ---------------- Reminders ----------------

    /** Lightweight refresh of release dates for the daily reminder check. */
    suspend fun releaseInfo(type: MediaType, id: String): ReleaseInfo? = when (type) {
        MediaType.MOVIE -> requireTmdb().movie(id, null).let { ReleaseInfo(it.releaseDate?.ifBlank { null }, null, null) }
        MediaType.SERIES -> requireTmdb().tv(id, null).let { d ->
            val next = d.nextEpisodeToAir
            ReleaseInfo(
                d.firstAirDate?.ifBlank { null },
                next?.airDate,
                next?.let { episodeLabel(it.seasonNumber, it.episodeNumber, it.name) },
            )
        }
        MediaType.GAME -> requireIgdb().games("fields first_release_date; where id = $id;").firstOrNull()
            ?.let { ReleaseInfo(it.firstReleaseDate?.let(::epochToIso), null, null) }
    }
}

// ---------------- Mapping helpers ----------------

private fun TmdbItem.toSummary(fallback: MediaType? = null): MediaSummary? {
    val type = when (mediaType) {
        "movie" -> MediaType.MOVIE
        "tv" -> MediaType.SERIES
        null -> fallback
        else -> null
    } ?: return null
    val date = (if (type == MediaType.MOVIE) releaseDate else firstAirDate)?.takeIf { it.isNotBlank() }
    return MediaSummary(type, id.toString(), (title ?: name).orEmpty(), date?.take(4), tmdbImage(posterPath), date)
}

private fun TmdbDetail.toSummary(type: MediaType): MediaSummary {
    val date = (if (type == MediaType.MOVIE) releaseDate else firstAirDate)?.takeIf { it.isNotBlank() }
    return MediaSummary(type, id.toString(), (title ?: name).orEmpty(), date?.take(4), tmdbImage(posterPath), date)
}

private fun TmdbItem.toPerson(role: String?) =
    PersonRef(id.toString(), name.orEmpty(), role?.takeIf { it.isNotBlank() }, tmdbImage(profilePath, "w185"), PersonSource.TMDB)

private fun TmdbDetail.trailerUrl(): String? {
    val youtube = videos?.results.orEmpty().filter { it.site == "YouTube" && it.key.isNotBlank() }
    val pick = youtube.firstOrNull { it.type == "Trailer" && it.official }
        ?: youtube.firstOrNull { it.type == "Trailer" }
        ?: youtube.firstOrNull { it.type == "Teaser" }
        ?: youtube.firstOrNull()
    return pick?.let { "https://www.youtube.com/watch?v=${it.key}" }
}

private fun IgdbGame.toSummary(): MediaSummary {
    val date = firstReleaseDate?.let(::epochToIso)
    return MediaSummary(MediaType.GAME, id.toString(), name.orEmpty(), date?.take(4), igdbImage(cover?.imageId), date)
}

private fun epochToIso(seconds: Long): String =
    Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).toLocalDate().toString()

private fun formatMinutes(minutes: Int): String =
    if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"

private fun hours(seconds: Long): String {
    val h = seconds / 3600.0
    return if (h < 1) "<1h" else "~${Math.round(h)}h"
}

private fun episodeLabel(season: Int, episode: Int, name: String?): String {
    val code = "S${season}E$episode"
    return if (name.isNullOrBlank() || name.startsWith("Episode")) code else "$code · $name"
}

/** TMDB series statuses that mean more episodes may still come ("Ended" and "Canceled" don't). */
private val ONGOING_STATUSES = setOf("Returning Series", "In Production", "Planned", "Pilot")
