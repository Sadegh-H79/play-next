package com.personal.shelf.model

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

enum class MediaType(val label: String, val plural: String) {
    MOVIE("Movie", "Movies"),
    SERIES("Series", "Series"),
    GAME("Game", "Games"),
    // Books were removed. Old book rows in the database are stored as "BOOK" and filtered out in SQL.
}

enum class Status {
    WANT, IN_PROGRESS, DONE;

    fun labelFor(type: MediaType?): String = when (this) {
        WANT -> when (type) {
            MediaType.MOVIE, MediaType.SERIES -> "To watch"
            MediaType.GAME -> "To play"
            null -> "Want"
        }
        IN_PROGRESS -> when (type) {
            MediaType.MOVIE, MediaType.SERIES -> "Watching"
            MediaType.GAME -> "Playing"
            null -> "In progress"
        }
        DONE -> when (type) {
            MediaType.MOVIE, MediaType.SERIES -> "Watched"
            MediaType.GAME -> "Played"
            null -> "Done"
        }
    }
}

/** A title as it appears in search results, lists and rows. */
@Serializable
data class MediaSummary(
    val type: MediaType,
    val sourceId: String,
    val title: String,
    val year: String?,
    val posterUrl: String?,
    val releaseDate: String?,
) {
    val key: String get() = keyOf(type, sourceId)
}

fun keyOf(type: MediaType, sourceId: String) = "${type.name}:$sourceId"

/** Where a person page comes from. Game companies (developers, publishers) use the same page. */
enum class PersonSource { TMDB, IGDB_COMPANY }

@Serializable
data class PersonRef(
    val id: String,
    val name: String,
    val role: String?,
    val photoUrl: String?,
    val source: PersonSource,
)

/**
 * The essentials of a details page: what's needed for the header, synopsis and facts.
 * Loaded separately from [MediaExtras] (cast, related titles) so the page appears sooner.
 */
@Serializable
data class MediaDetail(
    val summary: MediaSummary,
    val overview: String?,
    val backdropUrl: String?,
    /** Normalised to a 0–10 scale. */
    val rating: Double?,
    val ratingCount: Int?,
    val genres: List<String>,
    val facts: List<Pair<String, String>>,
    val trailerUrl: String?,
    val webUrl: String?,
    val webLabel: String,
    val nextEpisodeDate: String?,
    val nextEpisodeLabel: String?,
    /** Facts whose values open a page, e.g. a game's developers and publishers. */
    val links: List<FactLinks> = emptyList(),
    /** A series' seasons (specials left out), for tracking which episode you're on. */
    val seasons: List<SeasonInfo> = emptyList(),
    /** A series that is still running (more episodes may come), so finishing it can mean "for now". */
    val ongoing: Boolean = false,
)

@Serializable
data class SeasonInfo(val number: Int, val episodeCount: Int, val name: String? = null)

/** Where you are in a series: the last episode you watched. */
data class EpisodeProgress(val season: Int, val episode: Int) {
    val label: String get() = "S$season E$episode"

    /** Episodes watched so far, counting every earlier season in full. */
    fun watchedCount(seasons: List<SeasonInfo>): Int =
        seasons.filter { it.number < season }.sumOf { it.episodeCount } + episode

    /** The episode after this one, moving on to the next season when this one is finished. */
    fun next(seasons: List<SeasonInfo>): EpisodeProgress {
        val count = seasons.firstOrNull { it.number == season }?.episodeCount
        if (count == null || episode < count) return copy(episode = episode + 1)
        val nextSeason = seasons.filter { it.number > season }.minByOrNull { it.number } ?: return this
        return EpisodeProgress(nextSeason.number, 1)
    }

    fun isLast(seasons: List<SeasonInfo>): Boolean {
        val last = seasons.maxByOrNull { it.number } ?: return false
        return season == last.number && episode >= last.episodeCount
    }

    companion object {
        fun of(season: Int?, episode: Int?) =
            if (season != null && episode != null) EpisodeProgress(season, episode) else null

        /** Where a series starts: the first episode of its first regular season. */
        fun first(seasons: List<SeasonInfo>) = EpisodeProgress(seasons.minOfOrNull { it.number } ?: 1, 1)
    }
}

@Serializable
data class FactLinks(val label: String, val targets: List<PersonRef>)

/** The slower, heavier part of a details page. */
@Serializable
data class MediaExtras(
    val people: List<PersonRef> = emptyList(),
    val peopleTitle: String = "",
    val related: List<MediaSummary> = emptyList(),
    val relatedTitle: String = "",
    /** Facts that need another request (e.g. a game's time to beat), shown after the main ones. */
    val extraFacts: List<Pair<String, String>> = emptyList(),
)

@Serializable
data class PersonDetail(
    val name: String,
    val photoUrl: String?,
    val bio: String?,
    val worksTitle: String,
    val works: List<MediaSummary>,
)

data class ReleaseInfo(
    val releaseDate: String?,
    val nextEpisodeDate: String?,
    val nextEpisodeLabel: String?,
)

@Serializable
data class DiscoverSection(val title: String, val items: List<MediaSummary>)

sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Loaded<T>(val value: T) : Loadable<T>
    data class Failed(val message: String) : Loadable<Nothing>
}

// ---- Date helpers ----

fun parseDate(value: String?): LocalDate? =
    value?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

fun formatDate(value: String?): String? =
    parseDate(value)?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

fun countdown(date: LocalDate, today: LocalDate = LocalDate.now()): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days <= 0L -> "Today"
        days == 1L -> "Tomorrow"
        days < 14L -> "In $days days"
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("MMM d"))
        else -> date.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
    }
}

/** How soon you want to get to something on your To watch/play list. Stored as [value] (null = Normal). */
enum class Priority(val value: Int, val label: String) {
    HIGH(1, "High"),
    NORMAL(0, "Normal"),
    LOW(-1, "Low");

    companion object {
        fun of(value: Int?): Priority = entries.firstOrNull { it.value == (value ?: 0) } ?: NORMAL
    }
}
