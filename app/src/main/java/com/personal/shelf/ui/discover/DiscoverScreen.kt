package com.personal.shelf.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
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
import com.personal.shelf.data.SearchResult
import com.personal.shelf.data.local.toSummary
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.Status
import com.personal.shelf.ui.MediaRow
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.PlaceholderRow
import com.personal.shelf.ui.Poster
import com.personal.shelf.ui.SectionTitle
import com.personal.shelf.ui.appViewModel
import com.personal.shelf.ui.scrollToTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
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
    /** A pull-to-refresh is running. */
    val refreshing: Boolean = false,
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

data class SearchUiState(
    val query: String = "",
    val loading: Boolean = false,
    /** Instant matches from your library and recently seen titles, shown while the network answers. */
    val suggestions: List<MediaSummary> = emptyList(),
    val result: SearchResult? = null,
    val savedKeys: Set<String> = emptySet(),
) {
    val active: Boolean get() = query.isNotBlank()
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class DiscoverViewModel(
    private val media: MediaRepository,
    private val library: LibraryRepository,
    private val recommender: Recommender,
) : ViewModel() {
    private val allRows = media.discoverRows()
    private val tab = MutableStateFlow<MediaType?>(null)
    private val items = MutableStateFlow<Map<String, List<MediaSummary>>>(emptyMap())
    private val pending = MutableStateFlow<Set<String>>(emptySet())
    private val problems = MutableStateFlow<Set<String>>(emptySet())
    private val manualRefresh = MutableStateFlow(false)
    private val jobs = mutableMapOf<String, Job>()

    private val forYou = MutableStateFlow<ForYou?>(null)
    private val forYouLoading = MutableStateFlow(true)
    private var forYouJob: Job? = null

    // Titles you add to your library disappear from "For you" right away.
    private val forYouUi = combine(forYou, forYouLoading, library.items) { f, loading, saved ->
        val keys = saved.mapTo(HashSet()) { it.id }
        ForYouUi(f?.items.orEmpty().filter { it.summary.key !in keys }, loading, f?.seeds)
    }

    private val rowsState = combine(tab, items, pending, problems, manualRefresh) { t, i, p, e, manual ->
        val rows = rowsFor(t)
        DiscoverUiState(t, rows, i, p, e, refreshing = manual && rows.any { it.id in p })
    }

    val state = combine(rowsState, forYouUi) { s, f -> s.copy(forYou = f) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiscoverUiState(rows = rowsFor(null)))

    // ---- Search ----

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val remote: Flow<Pair<Boolean, SearchResult?>> =
        combine(_query.debounce(300).map { it.trim() }, tab) { q, t -> q to t }
            .distinctUntilChanged()
            .flatMapLatest { (q, t) ->
                if (q.length < 2) {
                    flowOf(false to null)
                } else {
                    // The tab you're on decides which sources are asked.
                    media.search(q, t)
                        .map<SearchResult, Pair<Boolean, SearchResult?>> { !it.complete to it }
                        .onStart { emit(true to null) }
                }
            }

    private val suggestions = combine(_query, tab, library.items) { q, t, saved ->
        suggestionsFor(q.trim(), t, saved.map { it.toSummary() })
    }.flowOn(Dispatchers.Default)

    val search = combine(_query, remote, suggestions, library.items) { q, (loading, result), s, saved ->
        SearchUiState(q, loading, s, result, saved.mapTo(HashSet()) { it.id })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun setQuery(value: String) { _query.value = value }

    fun toggleSaved(item: MediaSummary, saved: Boolean) = viewModelScope.launch {
        if (saved) library.remove(item.key) else library.save(item, Status.WANT)
    }

    /**
     * Titles you already know of (library first, then anything seen recently in Discover, search or
     * details) whose name starts with, or has a word starting with, what's been typed so far.
     */
    private fun suggestionsFor(q: String, t: MediaType?, saved: List<MediaSummary>): List<MediaSummary> {
        if (q.isEmpty()) return emptyList()
        val needle = q.lowercase()
        fun score(title: String): Int {
            val lower = title.lowercase()
            return when {
                lower.startsWith(needle) -> 0
                lower.split(' ', ':', '-').any { it.startsWith(needle) } -> 1
                else -> -1
            }
        }
        return (saved + media.recentlySeen())
            .asSequence()
            .filter { t == null || it.type == t }
            .distinctBy { it.key }
            .map { it to score(it.title) }
            .filter { it.second >= 0 }
            .sortedBy { it.second }
            .take(MAX_SUGGESTIONS)
            .map { it.first }
            .toList()
    }

    // ---- Rows ----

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
        manualRefresh.value = false
        start(rowsFor(value), force = false)
    }

    fun refresh() {
        problems.value = emptySet()
        manualRefresh.value = true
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
     * own, so a slow source only delays its own row.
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
        const val MAX_SUGGESTIONS = 5
    }
}

/** Something that asks Discover to open search: shared text to look up, or just the empty bar. */
data class SearchRequest(val query: String?, val id: Long = System.nanoTime())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    onOpen: (MediaType, String) -> Unit,
    /** Emits when the Discover tab is tapped while already on it. */
    scrollToTop: Flow<Unit>,
    searchRequest: SearchRequest?,
    onSearchRequestHandled: () -> Unit,
) {
    val vm = appViewModel { DiscoverViewModel(it.media, it.library, it.recommender) }
    val state by vm.state.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val rowsList = rememberLazyListState()
    val resultsList = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(scrollToTop) {
        scrollToTop.collect { if (query.isNotBlank()) resultsList.scrollToTop() else rowsList.scrollToTop() }
    }
    LaunchedEffect(searchRequest) {
        val request = searchRequest ?: return@LaunchedEffect
        if (request.query != null) vm.setQuery(request.query) else focus.requestFocus()
        onSearchRequestHandled()
    }
    // Back clears a search before it leaves the tab.
    BackHandler(enabled = query.isNotEmpty()) {
        vm.setQuery("")
        focusManager.clearFocus()
    }

    Scaffold(
        topBar = {
            Column {
                // While a search is typed, the title becomes a back button that leaves search mode.
                if (query.isNotEmpty()) {
                    TopAppBar(
                        title = { Text("Search") },
                        navigationIcon = {
                            IconButton(onClick = { vm.setQuery(""); focusManager.clearFocus() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Discover")
                            }
                        },
                    )
                } else {
                    TopAppBar(title = { Text("Discover") })
                }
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
        bottomBar = {
            BottomSearchBar(
                query = query,
                placeholder = state.tab?.let { "Search ${it.plural.lowercase()}" } ?: "Search",
                onQuery = vm::setQuery,
                onClear = { vm.setQuery(""); focusManager.clearFocus() },
                focus = focus,
                // The tab bar's space is already taken off by the app's frame, so this only adds
                // whatever the keyboard covers beyond it.
                modifier = Modifier.imePadding(),
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        if (search.active) {
            SearchResults(
                search = search,
                tab = state.tab,
                listState = resultsList,
                onOpen = onOpen,
                onToggleSaved = vm::toggleSaved,
                onShowAll = vm::setTab,
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }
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
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = vm::refresh,
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            DiscoverRows(state, rowsList, onOpen)
            // Cached rows are on screen but fresher ones are still coming (only when not pulled).
            if (!state.refreshing && state.rows.any { it.id in state.pending && state.itemsFor(it).isNotEmpty() }) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}

@Composable
private fun DiscoverRows(
    state: DiscoverUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpen: (MediaType, String) -> Unit,
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        val picks = state.forYouItems
        when {
            picks.isNotEmpty() -> item(key = "for-you") {
                MediaRow(
                    "For you",
                    picks.map { it.summary },
                    onOpen = { onOpen(it.type, it.sourceId) },
                    showType = state.tab == null,
                )
                Spacer(Modifier.height(12.dp))
            }
            state.forYou.loading && state.forYou.seeds != 0 -> item(key = "for-you") {
                PlaceholderRow("For you")
                Spacer(Modifier.height(12.dp))
            }
            state.tab == null && state.forYou.seeds == 0 -> item(key = "for-you") {
                Text(
                    text = "Rate titles 4 or 5 stars to get personal picks here.",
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
                    showType = state.tab == null && row.types.size > 1,
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** A pill-shaped search field that sits at the bottom of Discover, within thumb reach. */
@Composable
private fun BottomSearchBar(
    query: String,
    placeholder: String,
    onQuery: (String) -> Unit,
    onClear: () -> Unit,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    Box(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 3.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(52.dp).padding(start = 16.dp, end = 4.dp),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQuery,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = onClear) { Icon(Icons.Outlined.Close, contentDescription = "Clear") }
                } else {
                    Spacer(Modifier.width(12.dp))
                }
            }
        }
    }
}

@Composable
private fun SearchResults(
    search: SearchUiState,
    tab: MediaType?,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpen: (MediaType, String) -> Unit,
    onToggleSaved: (MediaSummary, Boolean) -> Unit,
    onShowAll: (MediaType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val result = search.result
    val suggestionKeys = search.suggestions.mapTo(HashSet()) { it.key }
    val visible = result?.items.orEmpty().filter { (tab == null || it.type == tab) && it.key !in suggestionKeys }
    val groups = MediaType.entries.associateWith { t -> visible.filter { it.type == t } }.filterValues { it.isNotEmpty() }

    Column(modifier.fillMaxSize()) {
        if (search.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp), modifier = Modifier.fillMaxSize()) {
            if (search.suggestions.isNotEmpty()) {
                item(key = "h-suggestions") { SectionTitle("Suggestions") }
                items(search.suggestions, key = { "s-" + it.key }) { item ->
                    ResultRow(item, item.key in search.savedKeys, onOpen, onToggleSaved)
                }
            }
            result?.problems?.forEach { problem ->
                item {
                    Text(
                        text = problem,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            if (result != null && groups.isEmpty() && search.suggestions.isEmpty() && !search.loading) {
                item(key = "empty") {
                    Text(
                        text = "No results.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            groups.forEach { (type, list) ->
                item(key = "h-$type") { SectionTitle(type.plural) }
                // In "All", each type shows its best few; a type tab shows everything.
                val shown = if (tab == null) list.take(6) else list
                items(shown, key = { "r-" + it.key }) { item ->
                    ResultRow(item, item.key in search.savedKeys, onOpen, onToggleSaved)
                }
                if (tab == null && list.size > 6) {
                    item(key = "more-$type") {
                        Text(
                            text = "Show all ${type.plural.lowercase()}",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .clickable { onShowAll(type) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(
    item: MediaSummary,
    saved: Boolean,
    onOpen: (MediaType, String) -> Unit,
    onToggleSaved: (MediaSummary, Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(listOfNotNull(item.type.label, item.year).joinToString(" · "), maxLines = 1) },
        leadingContent = { Poster(item.posterUrl, item.title, Modifier.width(48.dp)) },
        trailingContent = {
            IconButton(onClick = { onToggleSaved(item, saved) }) {
                Icon(
                    imageVector = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = if (saved) "Remove from library" else "Save",
                    tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        modifier = Modifier.clickable { onOpen(item.type, item.sourceId) },
    )
}
