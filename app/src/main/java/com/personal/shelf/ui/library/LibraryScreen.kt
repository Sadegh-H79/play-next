package com.personal.shelf.ui.library

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.personal.shelf.data.BackupException
import com.personal.shelf.data.BackupRepository
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.ViewPrefs
import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.mediaType
import com.personal.shelf.data.local.priorityValue
import com.personal.shelf.data.local.statusValue
import com.personal.shelf.model.EpisodeProgress
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.PRIORITY_DEFAULT
import com.personal.shelf.ui.PriorityPicker
import com.personal.shelf.model.Status
import com.personal.shelf.model.UpcomingItem
import com.personal.shelf.reminders.BatteryOptimization
import com.personal.shelf.reminders.Notifier
import com.personal.shelf.reminders.ReleaseCheckWorker
import com.personal.shelf.model.countdown
import com.personal.shelf.model.upcomingFrom
import com.personal.shelf.ui.CircleIconButton
import com.personal.shelf.ui.CollapsibleSectionHeader
import com.personal.shelf.ui.LargeTitleBar
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.PillRow
import com.personal.shelf.ui.PosterBadge
import com.personal.shelf.ui.PosterShape
import com.personal.shelf.ui.StarGold
import com.personal.shelf.ui.Poster
import com.personal.shelf.ui.PosterCard
import com.personal.shelf.ui.SectionTitle
import com.personal.shelf.ui.appViewModel
import com.personal.shelf.ui.scrollToTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One status section of the library (Watching, To watch, Watched), already filtered by type and sorted. */
data class LibrarySection(
    val status: Status,
    val items: List<SavedItem>,
    /** The history: finished titles by the month you finished them (Watched, with the Smart order). */
    val months: List<MonthGroup>? = null,
)

data class MonthGroup(val label: String, val items: List<SavedItem>)

/** How the library's sections are ordered. */
enum class LibrarySort(val label: String) {
    /** To watch by priority, Watching by last change, Watched as a month-by-month history. */
    SMART("Smart"),
    UPDATED("Recently changed"),
    ADDED("Date added"),
    RELEASE("Release date"),
    TITLE("Title"),
    RATING("Your rating"),
}

data class LibraryState(
    /** The library always shows one type at a time; there is no "all" view. */
    val type: MediaType = MediaType.entries.first(),
    /** In Sequel's order: what you're on now, what's next, what's done. Empty ones are left out. */
    val sections: List<LibrarySection> = emptyList(),
    /** Section names (Status.name) folded away. */
    val folded: Set<String> = emptySet(),
    val sort: LibrarySort = LibrarySort.SMART,
    val counts: Map<MediaType?, Int> = emptyMap(),
    val upNext: List<UpcomingItem> = emptyList(),
    val isEmpty: Boolean = true,
    /** False until the database has answered, so an empty library message never flashes at start. */
    val loaded: Boolean = false,
)

class LibraryViewModel(
    private val library: LibraryRepository,
    private val backup: BackupRepository,
    private val prefs: ViewPrefs,
) : ViewModel() {
    /** The selected type pill, remembered between launches. */
    private val type = prefs.choice(ViewPrefs.LIBRARY_TYPE, MediaType.entries.first(), MediaType::valueOf)

    private val sort = prefs.choice(ViewPrefs.LIBRARY_SORT, LibrarySort.SMART, LibrarySort::valueOf)

    val state = combine(library.items, type, prefs.foldedSections, sort) { all, t, folded, order ->
        val shown = all.filter { it.mediaType == t }
        LibraryState(
            type = t,
            sections = SECTION_ORDER.mapNotNull { s ->
                val inStatus = shown.filter { it.statusValue == s }
                if (inStatus.isEmpty()) return@mapNotNull null
                val ordered = sorted(inStatus, s, order)
                LibrarySection(
                    status = s,
                    items = ordered,
                    months = if (s == Status.DONE && order == LibrarySort.SMART) byMonth(ordered) else null,
                )
            },
            folded = folded,
            sort = order,
            counts = all.groupingBy { it.mediaType }.eachCount(),
            upNext = upcomingFrom(shown),
            isEmpty = all.isEmpty(),
            loaded = true,
        )
    }.flowOn(Dispatchers.Default) // Sorting and date maths stay off the UI thread.
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())

    fun setType(value: MediaType) = prefs.setChoice(ViewPrefs.LIBRARY_TYPE, value)
    fun setSort(value: LibrarySort) = prefs.setChoice(ViewPrefs.LIBRARY_SORT, value)
    fun toggleFolded(status: Status) = prefs.setFolded(status.name, status.name !in state.value.folded)

    fun changeStatus(item: SavedItem, value: Status) = viewModelScope.launch { library.setStatus(item.id, value) }
    fun setPriority(item: SavedItem, value: Int) = viewModelScope.launch { library.setPriority(item.id, value) }
    fun remove(item: SavedItem) = viewModelScope.launch { library.remove(item.id) }

    /** One-off messages for the snackbar (backup results). */
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun export(uri: Uri) = viewModelScope.launch {
        _messages.send(
            backupMessage("Export failed.") {
                val count = backup.export(uri)
                "Exported $count ${if (count == 1) "item" else "items"}"
            }
        )
    }

    fun import(uri: Uri) = viewModelScope.launch {
        _messages.send(
            backupMessage("Import failed.") {
                val r = backup.import(uri)
                if (r.itemsAdded + r.itemsUpdated + r.collectionsAdded == 0) {
                    "Nothing new to import"
                } else {
                    "Imported: ${r.itemsAdded} added, ${r.itemsUpdated} updated, ${r.collectionsAdded} new collections"
                }
            }
        )
    }

    private suspend fun backupMessage(fallback: String, block: suspend () -> String): String = try {
        block()
    } catch (e: BackupException) {
        e.message ?: fallback
    } catch (e: java.io.IOException) {
        fallback
    } catch (e: SecurityException) {
        fallback
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpen: (MediaType, String) -> Unit,
    onSearch: () -> Unit,
    scrollToTop: Flow<Unit>,
) {
    val vm = appViewModel { LibraryViewModel(it.library, it.backup, it.viewPrefs) }
    val state by vm.state.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // The system file picker lets you save/open the backup anywhere (Downloads, Drive, a USB stick...)
    // without the app needing any storage permission.
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { vm.export(it) }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.import(it) }
    }
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    LaunchedEffect(scrollToTop) { scrollToTop.collect { grid.scrollToTop() } }

    Scaffold(
        topBar = {
            LargeTitleBar(
                title = "Library",
                actions = {
                    Box {
                        CircleIconButton(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort", onClick = { sortMenu = true })
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            LibrarySort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    trailingIcon = { if (option == state.sort) Icon(Icons.Outlined.Check, contentDescription = "Selected") },
                                    onClick = { sortMenu = false; vm.setSort(option) },
                                )
                            }
                        }
                    }
                    CircleIconButton(Icons.Outlined.Search, contentDescription = "Search", onClick = onSearch)
                    Box {
                        CircleIconButton(Icons.Outlined.MoreHoriz, contentDescription = "More", onClick = { menu = true })
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Export library") },
                                onClick = { menu = false; exportFile.launch("playnext-backup-${LocalDate.now()}.json") },
                            )
                            DropdownMenuItem(
                                text = { Text("Import library") },
                                onClick = {
                                    menu = false
                                    // Some file managers label .json files as plain text or generic binary.
                                    importFile.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Test notifications") },
                                onClick = {
                                    menu = false
                                    if (Notifier.enabled(context)) {
                                        // A sample right away, plus a real check of your list for releases.
                                        Notifier.test(context)
                                        ReleaseCheckWorker.checkNow(context)
                                        scope.launch { snackbar.showSnackbar("Sent a test notification. Checking your list for releases now.") }
                                    } else {
                                        scope.launch { snackbar.showSnackbar("Notifications are off for Play Next. Turn them on here.") }
                                        context.startActivity(
                                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        )
                                    }
                                },
                            )
                            // Only shown until Shelf is allowed: without it Android delays the
                            // widgets and reminders until the app is opened.
                            if (!BatteryOptimization.isExempt(context)) {
                                DropdownMenuItem(
                                    text = { Text("Allow background updates") },
                                    onClick = { menu = false; BatteryOptimization.request(context) },
                                )
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        if (!state.loaded) return@Scaffold
        if (state.isEmpty) {
            MessageBox(
                message = "Your library is empty.\nSearch for a movie, series or game and save it to start tracking.",
                actionLabel = "Search",
                onAction = onSearch,
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }
        // The type pills stay pinned at the top once you scroll past them: a copy is drawn over the
        // grid as soon as the real one starts to leave the screen.
        val pinFilters by remember {
            derivedStateOf {
                val info = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == FILTERS_KEY }
                if (info != null) info.offset.y < 0 else grid.firstVisibleItemIndex > 0
            }
        }
        Box(Modifier.padding(padding).fillMaxSize()) {
            // Sequel's library: one long page of poster-only grids, a section per status, each with a
            // header you can tap to fold it away.
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = FILTERS_KEY, span = { GridItemSpan(maxLineSpan) }) {
                    LibraryFilters(state, vm::setType)
                }
                if (state.upNext.isNotEmpty()) {
                    item(key = "up-next", span = { GridItemSpan(maxLineSpan) }) {
                        UpNextRow(state.upNext, onOpen)
                    }
                }
                if (state.sections.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "Nothing here yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 32.dp),
                        )
                    }
                }
                state.sections.forEach { section ->
                    val folded = section.status.name in state.folded
                    item(key = "h-${section.status}", span = { GridItemSpan(maxLineSpan) }) {
                        CollapsibleSectionHeader(
                            title = sectionTitle(section.status, state.type),
                            count = section.items.size,
                            collapsed = folded,
                            onToggle = { vm.toggleFolded(section.status) },
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (!folded) {
                        val groups = section.months ?: listOf(MonthGroup("", section.items))
                        groups.forEach { group ->
                            if (group.label.isNotEmpty()) {
                                item(key = "m-${section.status}-${group.label}", span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        text = group.label.uppercase(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                            }
                            items(group.items, key = { it.id }) { item ->
                                LibraryCard(
                                    item = item,
                                    onOpen = { onOpen(item.mediaType, item.sourceId) },
                                    onStatus = { vm.changeStatus(item, it) },
                                    onPriority = { vm.setPriority(item, it) },
                                    onRemove = { vm.remove(item) },
                                )
                            }
                        }
                    }
                }
            }
            if (pinFilters) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LibraryFilters(state, vm::setType, Modifier.fillMaxWidth().padding(bottom = 8.dp))
                }
            }
        }
    }
}


private const val FILTERS_KEY = "filters"

/** In Sequel's order: what you're on now, what's next, what's done. */
private val SECTION_ORDER = listOf(Status.IN_PROGRESS, Status.WANT, Status.DONE)

/** When you finished it; titles finished before Shelf kept dates fall back to their last change. */
private val SavedItem.finishedAt: Long get() = completedAt ?: updatedAt

/** The library arrives most recently changed first; every sort here is stable, so that breaks ties. */
private fun sorted(items: List<SavedItem>, status: Status, order: LibrarySort): List<SavedItem> = when (order) {
    LibrarySort.SMART -> when (status) {
        Status.WANT -> items.sortedByDescending { it.priorityValue }
        Status.IN_PROGRESS -> items
        Status.DONE -> items.sortedByDescending { it.finishedAt }
    }
    LibrarySort.UPDATED -> items
    LibrarySort.ADDED -> items.sortedByDescending { it.addedAt }
    // Dates are "YYYY-MM-DD", so they sort as text; titles with no date go last.
    LibrarySort.RELEASE -> items.sortedWith(compareByDescending<SavedItem, String?>(nullsFirst()) { it.releaseDate?.takeIf(String::isNotBlank) })
    LibrarySort.TITLE -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title.removePrefix("The ") })
    LibrarySort.RATING -> items.sortedWith(compareByDescending<SavedItem, Int?>(nullsFirst()) { it.rating })
}

private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

/** Finished titles grouped by the month you finished them, newest month first. */
private fun byMonth(items: List<SavedItem>): List<MonthGroup> {
    val zone = ZoneId.systemDefault()
    return items
        .groupBy { YearMonth.from(Instant.ofEpochMilli(it.finishedAt).atZone(zone)) }
        .map { (month, list) -> MonthGroup(month.format(MONTH), list) }
}

/** The type pills (Movies / Series / Games) with how many of each you have. One is always selected. */
@Composable
private fun LibraryFilters(
    state: LibraryState,
    onType: (MediaType) -> Unit,
    modifier: Modifier = Modifier,
) {
    PillRow(
        options = MediaType.entries,
        selected = state.type,
        label = { it.plural },
        onSelect = onType,
        count = { state.counts[it] ?: 0 },
        modifier = modifier
            // The grid has 16 dp side margins; let the pills scroll right up to the screen's edges.
            .layout { measurable, constraints ->
                val extra = 32.dp.roundToPx()
                val placeable = measurable.measure(
                    constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra)
                )
                layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
            }
            .padding(vertical = 4.dp),
    )
}

/** Poster with a long-press menu for quickly changing status (and priority), like Sequel. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryCard(
    item: SavedItem,
    onOpen: () -> Unit,
    onStatus: (Status) -> Unit,
    onPriority: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val wanted = item.statusValue == Status.WANT
    val priority = item.priorityValue
    // Like Sequel, the grid shows posters only; a badge in the corner adds what matters for the
    // section: where you are in a series, your rating, or a raised/lowered priority.
    val badge: Pair<String, ImageVector?>? = when (item.statusValue) {
        Status.IN_PROGRESS -> EpisodeProgress.of(item.watchedSeason, item.watchedEpisode)?.let { it.label to null }
        Status.DONE -> item.rating?.let { "$it" to Icons.Filled.Star }
        Status.WANT -> priority.takeIf { it != PRIORITY_DEFAULT }?.let { "$it" to Icons.Outlined.Flag }
    }
    Box(
        Modifier
            .clip(PosterShape)
            .combinedClickable(onClick = onOpen, onLongClick = { menu = true }),
    ) {
        Poster(item.posterUrl, item.title, Modifier.fillMaxWidth())
        if (badge != null) {
            PosterBadge(
                text = badge.first,
                icon = badge.second,
                iconTint = if (item.statusValue == Status.DONE) StarGold else Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (wanted) {
                PriorityPicker(
                    value = priority,
                    onSet = { menu = false; onPriority(it) },
                    modifier = Modifier.align(Alignment.End).padding(horizontal = 12.dp, vertical = 6.dp),
                )
                HorizontalDivider()
            }
            Status.entries.filter { it != item.statusValue }.forEach { s ->
                DropdownMenuItem(
                    text = { Text("Move to ${s.labelFor(item.mediaType)}") },
                    onClick = { menu = false; onStatus(s) },
                )
            }
            DropdownMenuItem(
                text = { Text("Remove") },
                leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                onClick = { menu = false; onRemove() },
            )
        }
    }
}

@Composable
private fun UpNextRow(items: List<UpcomingItem>, onOpen: (MediaType, String) -> Unit) {
    Column {
        SectionTitle("Up next", horizontalPadding = 0.dp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { it.item.id }) { up ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    // A fixed size, so long titles don't make some cards taller than others.
                    modifier = Modifier
                        .size(width = 250.dp, height = 92.dp)
                        .clickable { onOpen(up.item.mediaType, up.item.sourceId) },
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Poster(up.item.posterUrl, up.item.title, Modifier.width(48.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = countdown(up.date).uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = up.item.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = up.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "To watch", "Playing"... and with all types shown, both words ("To watch & play"). */
private fun sectionTitle(status: Status, type: MediaType?): String = if (type != null) {
    status.labelFor(type)
} else when (status) {
    Status.WANT -> "To watch & play"
    Status.IN_PROGRESS -> "Watching & playing"
    Status.DONE -> "Watched & played"
}
