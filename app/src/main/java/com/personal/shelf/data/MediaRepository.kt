package com.personal.shelf.data

import com.personal.shelf.data.remote.IgdbClient
import com.personal.shelf.data.remote.IgdbGame
import com.personal.shelf.data.remote.OlDoc
import com.personal.shelf.data.remote.OpenLibraryApi
import com.personal.shelf.data.remote.TmdbApi
import com.personal.shelf.data.remote.TmdbDetail
import com.personal.shelf.data.remote.TmdbItem
import com.personal.shelf.data.remote.igdbImage
import com.personal.shelf.data.remote.olAuthorPhoto
import com.personal.shelf.data.remote.olCover
import com.personal.shelf.data.remote.olText
import com.personal.shelf.data.remote.tmdbImage
import com.personal.shelf.model.DiscoverSection
import com.personal.shelf.model.MediaDetail
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.PersonDetail
import com.personal.shelf.model.PersonRef
import com.personal.shelf.model.PersonSource
import com.personal.shelf.model.ReleaseInfo
import com.personal.shelf.model.formatDate
import com.personal.shelf.model.parseDate
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

class MissingKeyException(service: String, key: String) :
    IllegalStateException("$service isn't set up. Add $key to local.properties and rebuild.")

data class SearchResult(val items: List<MediaSummary>, val problems: List<String>)

/** Talks to TMDB, IGDB and Open Library and maps everything to one shared model. */
class MediaRepository(
    private val tmdb: TmdbApi?,
    private val igdb: IgdbClient?,
    private val openLibrary: OpenLibraryApi,
) {
    private fun requireTmdb() = tmdb ?: throw MissingKeyException("Movies & series (TMDB)", "TMDB_API_KEY")
    private fun requireIgdb() = igdb ?: throw MissingKeyException("Games (IGDB)", "IGDB_CLIENT_ID and IGDB_CLIENT_SECRET")

    private val region: String? = Locale.getDefault().country.takeIf { it.length == 2 }

    // ---------------- Search ----------------

    suspend fun search(query: String): SearchResult = coroutineScope {
        val screen = async {
            runCatching {
                requireTmdb().search(query, false).results.mapNotNull { it.toSummary() }
            }
        }
        val games = async {
            runCatching {
                val q = query.replace("\"", "")
                requireIgdb().games("search \"$q\"; ${IgdbClient.SUMMARY_FIELDS} where version_parent = null; limit 20;")
                    .map { it.toSummary() }
            }
        }
        val books = async {
            runCatching {
                openLibrary.search(query, OpenLibraryApi.SEARCH_FIELDS, 20).docs.map { it.toSummary() }
            }
        }
        val results = listOf("Movies & series" to screen.await(), "Games" to games.await(), "Books" to books.await())
        SearchResult(
            items = results.flatMap { it.second.getOrNull().orEmpty() },
            problems = results.mapNotNull { (name, r) ->
                r.exceptionOrNull()?.let { e -> if (e is MissingKeyException) e.message else "$name: ${e.message ?: "couldn't load"}" }
            },
        )
    }

    // ---------------- Details ----------------

    suspend fun detail(type: MediaType, id: String): MediaDetail = when (type) {
        MediaType.MOVIE -> movieDetail(id)
        MediaType.SERIES -> seriesDetail(id)
        MediaType.GAME -> gameDetail(id)
        MediaType.BOOK -> bookDetail(id)
    }

    private suspend fun movieDetail(id: String): MediaDetail {
        val d = requireTmdb().movie(id, "videos,credits,recommendations")
        val directors = d.credits?.crew.orEmpty().filter { it.job == "Director" }
            .map { it.toPerson("Director") }
        val cast = d.credits?.cast.orEmpty().take(20).map { it.toPerson(it.character) }
        return MediaDetail(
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
            people = (directors + cast).distinctBy { it.id + it.role },
            peopleTitle = "Cast & crew",
            related = d.recommendations?.results.orEmpty().mapNotNull { it.toSummary(MediaType.MOVIE) },
            relatedTitle = "You might also like",
            nextEpisodeDate = null,
            nextEpisodeLabel = null,
        )
    }

    private suspend fun seriesDetail(id: String): MediaDetail {
        val d = requireTmdb().tv(id, "videos,credits,recommendations")
        val creators = d.createdBy.map { it.toPerson("Creator") }
        val cast = d.credits?.cast.orEmpty().take(20).map { it.toPerson(it.character) }
        val next = d.nextEpisodeToAir
        return MediaDetail(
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
            people = (creators + cast).distinctBy { it.id + it.role },
            peopleTitle = "Cast & crew",
            related = d.recommendations?.results.orEmpty().mapNotNull { it.toSummary(MediaType.SERIES) },
            relatedTitle = "You might also like",
            nextEpisodeDate = next?.airDate,
            nextEpisodeLabel = next?.let { episodeLabel(it.seasonNumber, it.episodeNumber, it.name) },
        )
    }

    private suspend fun gameDetail(id: String): MediaDetail = coroutineScope {
        val client = requireIgdb()
        val gameCall = async { client.games("${IgdbClient.DETAIL_FIELDS} where id = $id;").firstOrNull() }
        val ttbCall = async { runCatching { client.timeToBeat(id) }.getOrNull() }
        val g = gameCall.await() ?: throw NoSuchElementException("Game not found")
        val ttb = ttbCall.await()
        val developers = g.involvedCompanies.filter { it.developer }.mapNotNull { it.company?.name }
        val publishers = g.involvedCompanies.filter { it.publisher }.mapNotNull { it.company?.name }
        val timeToBeat = listOfNotNull(
            ttb?.normally?.takeIf { it > 0 }?.let { "Main ${hours(it)}" },
            ttb?.completely?.takeIf { it > 0 }?.let { "100% ${hours(it)}" },
        ).joinToString(" · ").takeIf { it.isNotEmpty() }
        MediaDetail(
            summary = g.toSummary(),
            overview = g.summary ?: g.storyline,
            backdropUrl = igdbImage(
                g.artworks.firstOrNull()?.imageId ?: g.screenshots.firstOrNull()?.imageId,
                "t_screenshot_big",
            ),
            rating = g.totalRating?.div(10.0),
            ratingCount = g.totalRatingCount,
            genres = g.genres.mapNotNull { it.name },
            facts = listOfNotNull(
                g.firstReleaseDate?.let { formatDate(epochToIso(it)) }?.let { "Release" to it },
                timeToBeat?.let { "Time to beat" to it },
                g.platforms.takeIf { it.isNotEmpty() }
                    ?.let { p -> "Platforms" to p.joinToString { it.abbreviation ?: it.name.orEmpty() } },
                developers.takeIf { it.isNotEmpty() }?.let { "Developer" to it.joinToString() },
                publishers.takeIf { it.isNotEmpty() }?.let { "Publisher" to it.joinToString() },
            ),
            trailerUrl = g.videos.firstOrNull()?.videoId?.let { "https://www.youtube.com/watch?v=$it" },
            webUrl = g.url,
            webLabel = "IGDB",
            people = emptyList(),
            peopleTitle = "",
            related = g.similarGames.map { it.toSummary() },
            relatedTitle = "Similar games",
            nextEpisodeDate = null,
            nextEpisodeLabel = null,
        )
    }

    private suspend fun bookDetail(id: String): MediaDetail = coroutineScope {
        val ratingsCall = async { runCatching { openLibrary.ratings(id).summary }.getOrNull() }
        val work = openLibrary.work(id)
        val authorIds = work.authors.mapNotNull { it.author?.key?.substringAfterLast('/') }.distinct().take(3)
        val authorsCall = authorIds.map { aid -> async { runCatching { aid to openLibrary.author(aid) }.getOrNull() } }
        val moreCall = authorIds.firstOrNull()?.let { aid ->
            async { runCatching { openLibrary.authorWorks(aid, 30).entries }.getOrDefault(emptyList()) }
        }
        val authors = authorsCall.awaitAll().filterNotNull()
        val ratings = ratingsCall.await()
        val firstAuthor = authors.firstOrNull()?.second?.name
        val year = work.firstPublishDate?.let { Regex("\\d{4}").find(it)?.value }
        MediaDetail(
            summary = MediaSummary(
                type = MediaType.BOOK,
                sourceId = id,
                title = work.title.orEmpty(),
                year = year,
                posterUrl = olCover(work.covers.firstOrNull { it > 0 }),
                releaseDate = null,
            ),
            overview = work.description.olText(),
            backdropUrl = null,
            rating = ratings?.average?.times(2),
            ratingCount = ratings?.count,
            genres = work.subjects.take(5),
            facts = listOfNotNull(
                authors.takeIf { it.isNotEmpty() }?.let { "By" to it.mapNotNull { a -> a.second.name }.joinToString() },
                work.firstPublishDate?.let { "First published" to it },
            ),
            trailerUrl = null,
            webUrl = "https://openlibrary.org/works/$id",
            webLabel = "Open Library",
            people = authors.map { (aid, a) ->
                PersonRef(aid, a.name.orEmpty(), "Author", olAuthorPhoto(a.photos.firstOrNull()), PersonSource.OPENLIBRARY)
            },
            peopleTitle = "Author",
            related = moreCall?.await().orEmpty()
                .map { w ->
                    MediaSummary(
                        type = MediaType.BOOK,
                        sourceId = w.key.substringAfterLast('/'),
                        title = w.title.orEmpty(),
                        year = w.firstPublishDate?.let { Regex("\\d{4}").find(it)?.value },
                        posterUrl = olCover(w.covers.firstOrNull { it > 0 }, "M"),
                        releaseDate = null,
                    )
                }
                .filter { it.sourceId != id && it.title.isNotBlank() }
                .distinctBy { it.title.lowercase() },
            relatedTitle = firstAuthor?.let { "More by $it" } ?: "More by this author",
            nextEpisodeDate = null,
            nextEpisodeLabel = null,
        )
    }

    // ---------------- People ----------------

    suspend fun person(source: PersonSource, id: String): PersonDetail = when (source) {
        PersonSource.TMDB -> {
            val p = requireTmdb().person(id, "combined_credits")
            val credits = p.combinedCredits?.cast.orEmpty() + p.combinedCredits?.crew.orEmpty()
            PersonDetail(
                name = p.name,
                photoUrl = tmdbImage(p.profilePath, "w342"),
                bio = p.biography?.takeIf { it.isNotBlank() },
                worksTitle = "Filmography",
                works = credits
                    .sortedByDescending { it.popularity ?: 0.0 }
                    .mapNotNull { it.toSummary() }
                    .distinctBy { it.key }
                    .take(80),
            )
        }
        PersonSource.OPENLIBRARY -> coroutineScope {
            val worksCall = async { openLibrary.authorWorks(id, 60).entries }
            val a = openLibrary.author(id)
            PersonDetail(
                name = a.name.orEmpty(),
                photoUrl = olAuthorPhoto(a.photos.firstOrNull()),
                bio = a.bio.olText(),
                worksTitle = "Books",
                works = worksCall.await()
                    .filter { !it.title.isNullOrBlank() }
                    .map { w ->
                        MediaSummary(
                            MediaType.BOOK, w.key.substringAfterLast('/'), w.title.orEmpty(),
                            w.firstPublishDate?.let { Regex("\\d{4}").find(it)?.value },
                            olCover(w.covers.firstOrNull { it > 0 }, "M"), null,
                        )
                    }
                    .distinctBy { it.title.lowercase() },
            )
        }
    }

    // ---------------- Discover ----------------

    suspend fun discover(): List<DiscoverSection> = coroutineScope {
        val today = LocalDate.now()
        val now = System.currentTimeMillis() / 1000
        val sixMonthsAgo = now - 182L * 24 * 3600
        fun section(title: String, load: suspend () -> List<MediaSummary>) = title to load
        val loaders = listOf(
            section("Trending this week") { requireTmdb().trending().results.mapNotNull { it.toSummary() } },
            section("Upcoming movies") {
                requireTmdb().upcomingMovies(region).results
                    .mapNotNull { it.toSummary(MediaType.MOVIE) }
                    .filter { s -> parseDate(s.releaseDate)?.isBefore(today) == false }
                    .sortedBy { it.releaseDate }
            },
            section("Popular movies") { requireTmdb().popularMovies(region).results.mapNotNull { it.toSummary(MediaType.MOVIE) } },
            section("Popular series") { requireTmdb().popularSeries().results.mapNotNull { it.toSummary(MediaType.SERIES) } },
            section("Airing this week") { requireTmdb().airingSeries().results.mapNotNull { it.toSummary(MediaType.SERIES) } },
            section("Anticipated games") {
                requireIgdb().games(
                    "${IgdbClient.SUMMARY_FIELDS} where first_release_date > $now & hypes > 3 & version_parent = null; sort hypes desc; limit 20;"
                ).map { it.toSummary() }.sortedBy { it.releaseDate }
            },
            section("Popular new games") {
                requireIgdb().games(
                    "${IgdbClient.SUMMARY_FIELDS} where first_release_date > $sixMonthsAgo & first_release_date < $now & total_rating_count > 3 & version_parent = null; sort total_rating_count desc; limit 20;"
                ).map { it.toSummary() }
            },
            section("Trending books") { openLibrary.trending("weekly", 20).works.map { it.toSummary() } },
        )
        loaders.map { (title, load) -> async { runCatching { DiscoverSection(title, load()) }.getOrNull() } }
            .awaitAll()
            .filterNotNull()
            .filter { it.items.isNotEmpty() }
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
        MediaType.BOOK -> null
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

private fun OlDoc.toSummary() = MediaSummary(
    type = MediaType.BOOK,
    sourceId = key.substringAfterLast('/'),
    title = title.orEmpty(),
    year = listOfNotNull(firstPublishYear?.toString(), authorName.firstOrNull()).joinToString(" · ").ifBlank { null },
    posterUrl = olCover(coverId, "M"),
    releaseDate = null,
)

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
