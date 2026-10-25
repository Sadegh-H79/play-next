package com.personal.shelf.ui.library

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.mediaType
import com.personal.shelf.data.local.statusValue
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.Status
import com.personal.shelf.model.UpcomingItem
import com.personal.shelf.model.countdown
import com.personal.shelf.model.upcomingFrom
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.Poster
import com.personal.shelf.ui.PosterCard
import com.personal.shelf.ui.SectionTitle
import com.personal.shelf.ui.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryState(
    val type: MediaType? = null,
    val status: Status = Status.WANT,
    val items: List<SavedItem> = emptyList(),
    val counts: Map<MediaType?, Int> = emptyMap(),
    val upNext: List<UpcomingItem> = emptyList(),
    val isEmpty: Boolean = true,
)

class LibraryViewModel(private val library: LibraryRepository) : ViewModel() {
    private val type = MutableStateFlow<MediaType?>(null)
    private val status = MutableStateFlow(Status.WANT)

    val state = combine(library.items, type, status) { all, t, s ->
        val inStatus = all.filter { it.statusValue == s }
        LibraryState(
            type = t,
            status = s,
            items = inStatus.filter { t == null || it.mediaType == t },
            counts = inStatus.groupingBy<SavedItem, MediaType?> { it.mediaType }.eachCount() + (null to inStatus.size),
            upNext = upcomingFrom(all),
            isEmpty = all.isEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())

    fun setType(value: MediaType?) { type.value = value }
    fun setStatus(value: Status) { status.value = value }

    fun changeStatus(item: SavedItem, value: Status) = viewModelScope.launch { library.setStatus(item.id, value) }
    fun remove(item: SavedItem) = viewModelScope.launch { library.remove(item.id) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpen: (MediaType, String) -> Unit,
    onSearch: () -> Unit,
) {
    val vm = appViewModel { LibraryViewModel(it.library) }
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Library") },
                actions = {
                    IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, contentDescription = "Search") }
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        if (state.isEmpty) {
            MessageBox(
                message = "Your library is empty.\nSearch for a movie, series, game or book and save it to start tracking.",
                actionLabel = "Search",
                onAction = onSearch,
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            if (state.upNext.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    UpNextRow(state.upNext, onOpen)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Status.entries.forEachIndexed { index, s ->
                        SegmentedButton(
                            selected = state.status == s,
                            onClick = { vm.setStatus(s) },
                            shape = SegmentedButtonDefaults.itemShape(index, Status.entries.size),
                        ) { Text(s.labelFor(state.type), maxLines = 1) }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val filters = listOf<MediaType?>(null) + MediaType.entries
                    items(filters) { t ->
                        FilterChip(
                            selected = state.type == t,
                            onClick = { vm.setType(t) },
                            label = { Text("${t?.plural ?: "All"} ${state.counts[t] ?: 0}") },
                        )
                    }
                }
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
                    onRemove = { vm.remove(item) },
                )
            }
        }
    }
}

/** Poster with a long-press menu for quickly changing status, like Sequel. */
@Composable
private fun LibraryCard(
    item: SavedItem,
    onOpen: () -> Unit,
    onStatus: (Status) -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        PosterCard(
            title = item.title,
            subtitle = listOfNotNull(
                item.mediaType.label,
                item.year,
                item.rating?.let { "★".repeat(it) },
            ).joinToString(" · "),
            posterUrl = item.posterUrl,
            onClick = onOpen,
            onLongClick = { menu = true },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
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
                    modifier = Modifier
                        .width(250.dp)
                        .clickable { onOpen(up.item.mediaType, up.item.sourceId) },
                ) {
                    Row(Modifier.padding(10.dp)) {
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
                                maxLines = 2,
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
