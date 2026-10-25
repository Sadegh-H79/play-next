package com.personal.shelf.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.MediaRepository
import com.personal.shelf.data.SearchResult
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.Status
import com.personal.shelf.ui.Poster
import com.personal.shelf.ui.SectionTitle
import com.personal.shelf.ui.appViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SearchUiState(
    val loading: Boolean = false,
    val result: SearchResult? = null,
    val filter: MediaType? = null,
    val savedKeys: Set<String> = emptySet(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val media: MediaRepository,
    private val library: LibraryRepository,
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()
    private val filter = MutableStateFlow<MediaType?>(null)

    private val results = _query
        .debounce(350)
        .map { it.trim() }
        .distinctUntilChanged()
        .flatMapLatest { q ->
            if (q.length < 2) {
                flowOf<Pair<Boolean, SearchResult?>>(false to null)
            } else {
                // Results from each source appear as soon as that source answers.
                media.search(q)
                    .map<SearchResult, Pair<Boolean, SearchResult?>> { !it.complete to it }
                    .onStart { emit(true to null) }
            }
        }

    val state = combine(results, filter, library.items) { (loading, result), f, saved ->
        SearchUiState(loading, result, f, saved.map { it.id }.toSet())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun setQuery(value: String) { _query.value = value }
    fun setFilter(value: MediaType?) { filter.value = value }

    fun toggleSaved(item: MediaSummary, saved: Boolean) = viewModelScope.launch {
        if (saved) library.remove(item.key) else library.save(item, Status.WANT)
    }
}

@Composable
fun SearchScreen(
    initialQuery: String?,
    onOpen: (MediaType, String) -> Unit,
) {
    val vm = appViewModel { SearchViewModel(it.media, it.library) }
    val query by vm.query.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(initialQuery) {
        if (!initialQuery.isNullOrBlank()) vm.setQuery(initialQuery) else if (query.isEmpty()) focus.requestFocus()
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = vm::setQuery,
                placeholder = { Text("Movies, series, games, books…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Outlined.Close, contentDescription = "Clear") }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf<MediaType?>(null) + MediaType.entries) { t ->
                    FilterChip(
                        selected = state.filter == t,
                        onClick = { vm.setFilter(t) },
                        label = { Text(t?.plural ?: "All") },
                    )
                }
            }
        }
        if (state.loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        }

        val result = state.result
        if (result == null) {
            if (!state.loading) {
                Text(
                    text = "Search across movies, series, games and books at once.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
            return@Column
        }

        val visible = result.items.filter { state.filter == null || it.type == state.filter }
        val groups = MediaType.entries.associateWith { t -> visible.filter { it.type == t } }
            .filterValues { it.isNotEmpty() }

        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            result.problems.forEach { problem ->
                item {
                    Text(
                        text = problem,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            if (groups.isEmpty() && !state.loading) {
                item {
                    Text(
                        text = "No results.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            groups.forEach { (type, list) ->
                item(key = "header-$type") { SectionTitle(type.plural) }
                val shown = if (state.filter == null) list.take(6) else list
                items(shown, key = { it.key }) { item ->
                    val saved = item.key in state.savedKeys
                    ListItem(
                        headlineContent = { Text(item.title, maxLines = 2) },
                        supportingContent = {
                            Text(listOfNotNull(item.type.label, item.year).joinToString(" · "), maxLines = 1)
                        },
                        leadingContent = { Poster(item.posterUrl, item.title, Modifier.width(48.dp)) },
                        trailingContent = {
                            IconButton(onClick = { vm.toggleSaved(item, saved) }) {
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
                if (state.filter == null && list.size > 6) {
                    item(key = "more-$type") {
                        Text(
                            text = "Show all ${list.size} ${type.plural.lowercase()}",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .clickable { vm.setFilter(type) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}
