package com.personal.shelf.ui.library

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreVert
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.personal.shelf.data.BackupException
import com.personal.shelf.data.BackupRepository
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.mediaType
import com.personal.shelf.data.local.priorityValue
import com.personal.shelf.data.local.statusValue
import com.personal.shelf.model.EpisodeProgress
import com.personal.shelf.model.MediaType
import com.personal.shelf.ui.PriorityPicker
import com.personal.shelf.model.Status
import com.personal.shelf.model.UpcomingItem
import com.personal.shelf.reminders.Notifier
import com.personal.shelf.reminders.ReleaseCheckWorker
import com.personal.shelf.model.countdown
import com.personal.shelf.model.upcomingFrom
import com.personal.shelf.ui.MessageBox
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
import java.time.LocalDate

data class LibraryState(
    val type: MediaType? = null,
    val status: Status = Status.WANT,
    val items: List<SavedItem> = emptyList(),
    val counts: Map<MediaType?, Int> = emptyMap(),
    val upNext: List<UpcomingItem> = emptyList(),
    val isEmpty: Boolean = true,
    /** False until the database has answered, so an empty library message never flashes at start. */
    val loaded: Boolean = false,
)

class LibraryViewModel(
    private val library: LibraryRepository,
    private val backup: BackupRepository,
) : ViewModel() {
    private val type = MutableStateFlow<MediaType?>(null)
    private val status = MutableStateFlow(Status.WANT)

    val state = combine(library.items, type, status) { all, t, s ->
        val inStatus = all.filter { it.statusValue == s }
        val shown = inStatus.filter { t == null || it.mediaType == t }
        LibraryState(
            type = t,
            status = s,
            // The to watch/play list is in priority order (the list is already newest first,
            // and the sort is stable, so within a priority the newest stays first).
            items = if (s == Status.WANT) shown.sortedByDescending { it.priorityValue } else shown,
            counts = inStatus.groupingBy<SavedItem, MediaType?> { it.mediaType }.eachCount() + (null to inStatus.size),
            upNext = upcomingFrom(all),
            isEmpty = all.isEmpty(),
            loaded = true,
        )
    }.flowOn(Dispatchers.Default) // Sorting and date maths stay off the UI thread.
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())

    fun setType(value: MediaType?) { type.value = value }
    fun setStatus(value: Status) { status.value = value }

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
    val vm = appViewModel { LibraryViewModel(it.library, it.backup) }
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    LaunchedEffect(scrollToTop) { scrollToTop.collect { grid.scrollToTop() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Library") },
                actions = {
                    IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, contentDescription = "Search") }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Export library") },
                                onClick = { menu = false; exportFile.launch("shelf-backup-${LocalDate.now()}.json") },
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
                                        scope.launch { snackbar.showSnackbar("Notifications are off for Shelf. Turn them on here.") }
                                        context.startActivity(
                                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        )
                                    }
                                },
                            )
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
        // The status and type filters stay pinned at the top once you scroll past them: a copy is
        // drawn over the grid as soon as the real one starts to leave the screen.
        val filtersIndex = if (state.upNext.isNotEmpty()) 1 else 0
        val pinFilters by remember(filtersIndex) {
            derivedStateOf {
                val info = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == FILTERS_KEY }
                if (info != null) info.offset.y < 0 else grid.firstVisibleItemIndex > filtersIndex
            }
        }
        Box(Modifier.padding(padding).fillMaxSize()) {
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(108.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (state.upNext.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        UpNextRow(state.upNext, onOpen)
                    }
                }
                item(key = FILTERS_KEY, span = { GridItemSpan(maxLineSpan) }) {
                    LibraryFilters(state, vm::setStatus, vm::setType)
                }
                if (state.items.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "Nothing here yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 32.dp),
                        )
                    }
                }
                items(state.items, key = { it.id }) { item ->
                    LibraryCard(
                        item = item,
                        onOpen = { onOpen(item.mediaType, item.sourceId) },
                        onStatus = { vm.changeStatus(item, it) },
                        onPriority = { vm.setPriority(item, it) },
                        onRemove = { vm.remove(item) },
                    )
                }
            }
            if (pinFilters) {
                Surface(color = MaterialTheme.colorScheme.background, shadowElevation = 3.dp) {
                    LibraryFilters(
                        state,
                        vm::setStatus,
                        vm::setType,
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    )
                }
            }
        }
    }
}


private const val FILTERS_KEY = "filters"

/** The status buttons (To watch / Watching / Watched) and the type chips with their counts. */
@Composable
private fun LibraryFilters(
    state: LibraryState,
    onStatus: (Status) -> Unit,
    onType: (MediaType?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Status.entries.forEachIndexed { index, s ->
                SegmentedButton(
                    selected = state.status == s,
                    onClick = { onStatus(s) },
                    shape = SegmentedButtonDefaults.itemShape(index, Status.entries.size),
                ) { Text(s.labelFor(state.type), maxLines = 1) }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val filters = listOf<MediaType?>(null) + MediaType.entries
            items(filters) { t ->
                FilterChip(
                    selected = state.type == t,
                    onClick = { onType(t) },
                    label = { Text("${t?.plural ?: "All"} ${state.counts[t] ?: 0}") },
                )
            }
        }
    }
}
/** Poster with a long-press menu for quickly changing status (and priority), like Sequel. */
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
    Box {
        PosterCard(
            title = item.title,
            subtitle = listOfNotNull(
                item.mediaType.label,
                // A series you're watching shows where you are instead of its year.
                EpisodeProgress.of(item.watchedSeason, item.watchedEpisode)
                    ?.takeIf { item.statusValue == Status.IN_PROGRESS }?.label ?: item.year,
            ).joinToString(" · "),
            stars = item.rating,
            posterUrl = item.posterUrl,
            onClick = onOpen,
            onLongClick = { menu = true },
        )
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
                    color = MaterialTheme.colorScheme.surfaceVariant,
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
                                text = countdown(up.date),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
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
