package com.personal.shelf.ui.discover

import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Scaffold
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
import com.personal.shelf.data.MediaRepository
import com.personal.shelf.data.MissingKeyException
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.ui.MediaRow
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.PlaceholderRow
import com.personal.shelf.ui.appViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscoverUiState(
    val rows: List<DiscoverRow> = emptyList(),
    /** Row id → titles, from the cache or the network. */
    val items: Map<String, List<MediaSummary>> = emptyMap(),
    /** Rows still waiting for the network. */
    val pending: Set<String> = emptySet(),
    val problems: Set<String> = emptySet(),
) {
    val nothingToShow get() = pending.isEmpty() && items.values.all { it.isEmpty() }
}

class DiscoverViewModel(private val media: MediaRepository) : ViewModel() {
    private val rows = media.discoverRows()
    private val items = MutableStateFlow<Map<String, List<MediaSummary>>>(emptyMap())
    private val pending = MutableStateFlow(rows.map { it.id }.toSet())
    private val problems = MutableStateFlow<Set<String>>(emptySet())

    val state = combine(items, pending, problems) { i, p, e -> DiscoverUiState(rows, i, p, e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiscoverUiState(rows, pending = pending.value))

    private var job: Job? = null

    init { load(force = false) }

    fun refresh() = load(force = true)

    /**
     * Each row first shows what was cached last time (instantly, no network), then refreshes on its
     * own, so a slow source (Open Library can take 15+ seconds) only delays its own row.
     */
    private fun load(force: Boolean) {
        job?.cancel()
        problems.value = emptySet()
        pending.value = rows.map { it.id }.toSet()
        job = viewModelScope.launch {
            rows.forEach { row ->
                launch {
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
    }

    private companion object {
        /** Cached rows younger than this aren't re-downloaded when the tab opens. */
        const val FRESH_FOR = 30 * 60 * 1000L
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(onOpen: (MediaType, String) -> Unit) {
    val vm = appViewModel { DiscoverViewModel(it.media) }
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Discover") },
                actions = {
                    IconButton(onClick = vm::refresh) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh") }
                },
            )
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
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                val visible = state.rows.filter { !state.items[it.id].isNullOrEmpty() || it.id in state.pending }
                items(visible, key = { it.id }) { row ->
                    val rowItems = state.items[row.id]
                    if (rowItems.isNullOrEmpty()) {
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
            if (state.pending.any { !state.items[it].isNullOrEmpty() }) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}
