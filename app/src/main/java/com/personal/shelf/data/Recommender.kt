package com.personal.shelf.data

import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.mediaType
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable

@Serializable
data class ForYouItem(
    val summary: MediaSummary,
    /** Titles from your library that led to this pick, best rated first. */
    val because: List<String>,
)

@Serializable
data class ForYou(
    /** Which ratings this was computed from; a change means it's out of date. */
    val signature: String,
    /** How many 4–5 star titles there were to start from. */
    val seeds: Int,
    val items: List<ForYouItem>,
)

/**
 * "For you" picks on Discover, built from your own ratings:
 * - every movie, series or game you rated 4–5 stars is a seed;
 * - each seed contributes TMDB's recommendations or IGDB's similar games;
 * - titles already in your library are dropped, and so is anything suggested at least as often by
 *   titles you rated 1–2 stars as by ones you liked;
 * - the rest is ranked by how many seeds suggest it.
 * The result is cached and recomputed once a day, or sooner when your ratings change.
 */
class Recommender(
    private val library: LibraryRepository,
    private val media: MediaRepository,
    private val cache: DiskCache,
) {
    suspend fun cached(): ForYou? = cache.read(KEY, ForYou.serializer())?.value

    /** Returns the cached picks if still current, otherwise recomputes them. Never throws. */
    suspend fun refreshIfStale(force: Boolean = false): ForYou? = runCatching {
        val all = library.allOnce()
        val rated = all.filter { it.rating != null && it.mediaType != MediaType.BOOK }
        val liked = rated.filter { it.rating!! >= 4 }
            .sortedWith(compareByDescending<SavedItem> { it.rating }.thenByDescending { it.updatedAt })
            .take(MAX_SEEDS)
        val disliked = rated.filter { it.rating!! <= 2 }.sortedByDescending { it.updatedAt }.take(MAX_SEEDS)
        val signature = (liked + disliked).map { "${it.id}=${it.rating}" }.sorted().joinToString(",")

        val cached = cache.read(KEY, ForYou.serializer())
        if (!force && cached != null && cached.value.signature == signature && !cached.isOlderThan(DAY)) {
            return@runCatching cached.value
        }
        if (liked.isEmpty()) {
            return@runCatching ForYou(signature, 0, emptyList()).also { cache.write(KEY, ForYou.serializer(), it) }
        }

        val suggestions = fetchSuggestions(liked + disliked)
        // Nothing came back at all (probably offline): keep showing the previous picks.
        if (suggestions.isEmpty()) return@runCatching cached?.value

        val candidates = linkedMapOf<String, Candidate>()
        liked.forEach { seed ->
            suggestions[seed.id].orEmpty().forEachIndexed { index, s ->
                val c = candidates.getOrPut(s.key) { Candidate(s) }
                if (seed !in c.seeds) {
                    c.seeds += seed
                    c.position += 1.0 / (index + 1) // Higher in a seed's list counts a little more.
                }
            }
        }
        disliked.forEach { seed ->
            suggestions[seed.id].orEmpty().forEach { s -> candidates[s.key]?.let { it.against++ } }
        }

        val inLibrary = all.map { it.id }.toSet()
        val items = candidates.values
            .filter { it.summary.key !in inLibrary && it.summary.title.isNotBlank() && it.against < it.seeds.size }
            .sortedWith(
                compareByDescending<Candidate> { it.seeds.size - it.against }
                    .thenByDescending { c -> c.seeds.sumOf { it.rating ?: 0 } }
                    .thenByDescending { it.position }
            )
            .take(MAX_ITEMS)
            .map { c -> ForYouItem(c.summary, c.seeds.sortedByDescending { it.rating }.map { it.title }) }

        ForYou(signature, liked.size, items).also { cache.write(KEY, ForYou.serializer(), it) }
    }.getOrNull()

    /** Seed id ("MOVIE:603") → its suggestions. Seeds whose request failed are simply missing. */
    private suspend fun fetchSuggestions(seeds: List<SavedItem>): Map<String, List<MediaSummary>> = coroutineScope {
        val screen = seeds.filter { it.mediaType == MediaType.MOVIE || it.mediaType == MediaType.SERIES }
            .map { seed ->
                async { runCatching { seed.id to media.recommendationsFor(seed.mediaType, seed.sourceId) }.getOrNull() }
            }
        val games = async {
            val gameSeeds = seeds.filter { it.mediaType == MediaType.GAME && it.sourceId.all(Char::isDigit) }
            runCatching {
                media.similarGames(gameSeeds.map { it.sourceId })
                    .mapKeys { (gameId, _) -> "${MediaType.GAME.name}:$gameId" }
            }.getOrDefault(emptyMap())
        }
        screen.awaitAll().filterNotNull().toMap() + games.await()
    }

    private class Candidate(val summary: MediaSummary) {
        val seeds = mutableListOf<SavedItem>()
        var position = 0.0
        var against = 0
    }

    private companion object {
        const val KEY = "for-you"
        const val MAX_SEEDS = 25
        const val MAX_ITEMS = 40
        const val DAY = 24 * 3600 * 1000L
    }
}

/** "Because you liked Dune", "… Dune and Arrival", "… Dune and 3 more". */
fun ForYouItem.reason(): String = when (because.size) {
    0 -> "Recommended"
    1 -> "Because you liked ${because[0]}"
    2 -> "Because you liked ${because[0]} and ${because[1]}"
    else -> "Because you liked ${because[0]} and ${because.size - 1} more"
}
