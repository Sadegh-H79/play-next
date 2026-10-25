package com.personal.shelf.ui.discover

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.personal.shelf.data.DiscoverRow
import com.personal.shelf.data.ForYou
import com.personal.shelf.data.ForYouItem
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.MediaRepository
import com.personal.shelf.data.MissingKeyException
import com.personal.shelf.data.Recommender
import com.personal.shelf.data.reason
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.ui.MediaRow
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.PlaceholderRow
import com.personal.shelf.ui.appViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Discover tabs: null is "All". */
val discoverTabs: List<MediaType?> = listOf(null) + MediaType.entries

data class DiscoverUiState(
    val tab: MediaType? = null,
    /** The rows that belong in the selected tab. */
    val rows: List<DiscoverRow> = emptyList(),
    /** Row id → titles, from the cache or the network. */
    val items: Map<String, List<MediaSummary>> = emptyMap(),
    /** Rows still waiting for the network. */
    val pending: Set<String> = emptySet(),
    val problems: Set<String> = emptySet(),
    val forYou: ForYouUi = ForYouUi(),
) {
    /** A row's titles as shown in the selected tab (a type tab only shows that type). */
    fun itemsFor(row: DiscoverRow): List<MediaSummary> =
        items[row.id].orEmpty().filter { tab == null || it.type == tab }

    val forYouItems: List<ForYouItem> get() = forYou.items.filter { tab == null || it.summary.type == tab }

    val nothingToShow get() = forYouItems.isEmpty() && rows.none { it.id in pending || itemsFor(it).isNotEmpty() }
}

/** The "For you" row: picks not yet in the library, and whether there are any ratings to go on. */
data class ForYouUi(
    val items: List<ForYouItem> = emptyList(),
    val loading: Boolean = true,
    /** Null until known; 0 means nothing is rated 4–5 stars yet. */
    val seeds: Int? = null,
)

@OptIn(FlowPreview::class)
class DiscoverViewModel(
    private val media: MediaRepository,
    library: LibraryRepository,
    private val recommender: Recommender,
) : ViewModel() {
    private val allRows = media.discoverRows()
    private val tab = MutableStateFlow<MediaType?>(null)
    private val items = MutableStateFlow<Map<String, List<MediaSummary>>>(emptyMap())
    private val pending = MutableStateFlow<Set<String>>(emptySet())
    private val problems = MutableStateFlow<Set<String>>(emptySet())
    private val jobs = mutableMapOf<String, Job>()

    private val forYou = MutableStateFlow<ForYou?>(null)
    private val forYouLoading = MutableStateFlow(true)
    private var forYouJob: Job? = null

    // Titles you add to your library disappear from "For you" right away.
    private val forYouUi = combine(forYou, forYouLoading, library.items) { f, loading, saved ->
        val keys = saved.map { it.id }.toSet()
        ForYouUi(f?.items.orEmpty().filter { it.summary.key !in keys }, loading, f?.seeds)
    }

    val state = combine(tab, items, pending, problems, forYouUi) { t, i, p, e, f ->
        DiscoverUiState(t, rowsFor(t), i, p, e, f)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiscoverUiState(rows = rowsFor(null)))

    private fun rowsFor(t: MediaType?) = allRows.filter { if (t == null) it.inAll else t in it.types }

    init {
        start(rowsFor(null), force = false)
        loadForYou(force = false)
        // Rating something changes the seeds; the recommender only refetches if they really changed.
        viewModelScope.launch {
            library.items.drop(1).debounce(1_000).collect { loadForYou(force = false) }
        }
    }

    fun setTab(value: MediaType?) {
        tab.value = value
        start(rowsFor(value), force = false)
    }

    fun refresh() {
        problems.value = emptySet()
        start(rowsFor(tab.value), force = true)
        loadForYou(force = true)
    }

    private fun loadForYou(force: Boolean) {
        forYouJob?.cancel()
        forYouJob = viewModelScope.launch {
            forYouLoading.value = true
            if (forYou.value == null) forYou.value = recommender.cached()
            recommender.refreshIfStale(force)?.let { forYou.value = it }
            forYouLoading.value = false
        }
    }

    /**
     * Each row first shows what was cached last time (instantly, no network), then refreshes on its
     * own, so a slow source (Open Library can take 15+ seconds) only delays its own row.
     * Rows already loaded or loading are left alone unless [force] is set.
     */
    private fun start(rows: List<DiscoverRow>, force: Boolean) {
        rows.filter { force || it.id !in jobs }.forEach { row ->
            jobs[row.id]?.cancel()
            pending.update { it + row.id }
            jobs[row.id] = viewModelScope.launch {
                val cached = if (items.value[row.id] == null) media.cachedRow(row) else null
                if (cached != null) items.update { it + (row.id to cached.value) }
                if (!force && cached != null && !cached.isOlderThan(FRESH_FOR)) {
                    pending.update { it - row.id }
                    return@launch
                }
                runCatching { media.loadRow(row) }
                    .onSuccess { list -> if (list.isNotEmpty()) items.update { it + (row.id to list) } }
                    .onFailure { e -> if (e is MissingKeyException) problems.update { it + e.message.orEmpty() } }
                pending.update { it - row.id }
            }
        }
    }

    private companion object {
        /** Cached rows younger than this aren't re-downloaded when the tab opens. */
        const val FRESH_FOR = 30 * 60 * 1000L
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(onOpen: (MediaType, String) -> Unit) {
    val vm = appViewModel { DiscoverViewModel(it.media, it.library, it.recommender) }
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Discover") },
                    actions = {
                        IconButton(onClick = vm::refresh) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh") }
                    },
                )
                ScrollableTabRow(
                    selectedTabIndex = discoverTabs.indexOf(state.tab),
                    edgePadding = 16.dp,
                    divider = {},
                ) {
                    discoverTabs.forEach { t ->
                        Tab(
                            selected = state.tab == t,
                            onClick = { vm.setTab(t) },
                            text = { Text(t?.plural ?: "All") },
                        )
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        if (state.nothingToShow) {
            MessageBox(
                state.problems.firstOrNull()
                    ?: "Couldn't load anything to discover. Check your connection and the API keys in local.properties.",
                Modifier.padding(padding),
                "Retry",
                vm::refresh,
            )
            return@Scaffold
        }
        Box(Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                val picks = state.forYouItems
                when {
                    picks.isNotEmpty() -> item(key = "for-you") {
                        val reasons = picks.associate { it.summary.key to it.reason() }
                        MediaRow(
                            "For you",
                            picks.map { it.summary },
                            onOpen = { onOpen(it.type, it.sourceId) },
                            subtitleFor = { reasons[it.key] },
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    state.forYou.loading && state.forYou.seeds != 0 && state.tab != MediaType.BOOK -> item(key = "for-you") {
                        PlaceholderRow("For you")
                        Spacer(Modifier.height(12.dp))
                    }
                    state.tab == null && state.forYou.seeds == 0 -> item(key = "for-you") {
                        Text(
                            text = "Rate titles you've finished 4 or 5 stars to get personal picks here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
                val visible = state.rows.filter { state.itemsFor(it).isNotEmpty() || it.id in state.pending }
                items(visible, key = { it.id }) { row ->
                    val rowItems = state.itemsFor(row)
                    if (rowItems.isEmpty()) {
                        PlaceholderRow(row.title)
                    } else {
                        MediaRow(
                            row.title,
                            rowItems,
                            onOpen = { onOpen(it.type, it.sourceId) },
                            showType = rowItems.map { it.type }.distinct().size > 1,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            // Cached rows are on screen but fresher ones are still coming.
            if (state.rows.any { it.id in state.pending && state.itemsFor(it).isNotEmpty() }) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}
