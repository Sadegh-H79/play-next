package com.personal.shelf.model

import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.mediaType
import com.personal.shelf.data.local.statusValue
import java.time.LocalDate

/** The next thing to look forward to for a saved item: a release or a new episode. */
data class UpcomingItem(val item: SavedItem, val date: LocalDate, val label: String)

fun upcomingFrom(items: List<SavedItem>, today: LocalDate = LocalDate.now()): List<UpcomingItem> =
    items.asSequence()
        .filter { it.statusValue != Status.DONE }
        .mapNotNull { item ->
            val episode = parseDate(item.nextEpisodeDate)
                ?.takeIf { !it.isBefore(today) }
                ?.let { UpcomingItem(item, it, item.nextEpisodeLabel ?: "New episode") }
            val release = parseDate(item.releaseDate)
                ?.takeIf { !it.isBefore(today) }
                ?.let {
                    UpcomingItem(item, it, if (item.mediaType == MediaType.SERIES) "Series premiere" else "Release")
                }
            listOfNotNull(episode, release).minByOrNull { it.date }
        }
        .sortedBy { it.date }
        .toList()
