package com.personal.shelf.ui.collections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.MediaRepository
import com.personal.shelf.data.local.toSummary
import com.personal.shelf.model.MediaSummary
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddToCollectionState(
    val collectionName: String = "",
    /** Library titles matching the query (the whole library when the query is empty). */
    val fromLibrary: List<MediaSummary> = emptyList(),
    /** Online results that aren't already listed under the library. */
    val online: List<MediaSummary> = emptyList(),
    val searching: Boolean = false,
    val alreadyIn: Set<String> = emptySet(),
    val selected: Map<String, MediaSummary> = emptyMap(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class AddToCollectionViewModel(
    private val collectionId: Long,
    media: MediaRepository,
    private val library: LibraryRepository,
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()
    private val selected = MutableStateFlow<Map<String, MediaSummary>>(emptyMap())

    private val online = _query
        .debounce(350)
        .map { it.trim() }
        .distinctUntilChanged()
        .flatMapLatest { q ->
            if (q.length < 2) {
                flowOf(false to emptyList())
            } else {
                media.search(q).map { !it.complete to it.items }.onStart { emit(true to emptyList()) }
            }
        }

    private val header = combine(
        library.observeCollection(collectionId),
        library.observeCollectionItems(collectionId),
    ) { c, members -> c?.name.orEmpty() to members.map { it.id }.toSet() }

    val state = combine(_query, library.items, online, header, selected) { q, saved, (searching, results), (name, members), sel ->
        val needle = q.trim()
        val fromLibrary = saved
            .filter { needle.isEmpty() || it.title.contains(needle, ignoreCase = true) }
            .map { it.toSummary() }
        val shown = fromLibrary.map { it.key }.toSet()
        AddToCollectionState(
            collectionName = name,
            fromLibrary = fromLibrary,
            online = results.filter { it.key !in shown },
            searching = searching,
            alreadyIn = members,
            selected = sel,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AddToCollectionState())

    fun setQuery(value: String) { _query.value = value }

    fun toggle(item: MediaSummary) {
        selected.update { if (item.key in it) it - item.key else it + (item.key to item) }
    }

    fun addSelected(onDone: () -> Unit) {
        val picks = selected.value.values.toList()
        viewModelScope.launch {
            library.addAllToCollection(collectionId, picks)
            onDone()
        }
    }
}

/** Search the library and the web, tick any number of titles, and add them to the collection in one go. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToCollectionScreen(collectionId: Long, onBack: () -> Unit) {
    val vm = appViewModel { AddToCollectionViewModel(collectionId, it.media, it.library) }
    val query by vm.query.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (state.collectionName.isBlank()) "Add titles" else "Add to ${state.collectionName}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
        bottomBar = {
            if (state.selected.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Button(
                        onClick = { vm.addSelected(onBack) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        val n = state.selected.size
                        Text("Add $n title${if (n == 1) "" else "s"}")
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = vm::setQuery,
                placeholder = { Text("Search your library and online") },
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
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())

            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                if (state.fromLibrary.isNotEmpty()) {
                    item(key = "h-library") { SectionTitle("In your library") }
                    items(state.fromLibrary, key = { "l-" + it.key }) { item -> PickRow(item, state, vm::toggle) }
                }
                if (state.online.isNotEmpty()) {
                    item(key = "h-online") { SectionTitle("Search results") }
                    items(state.online, key = { "o-" + it.key }) { item -> PickRow(item, state, vm::toggle) }
                }
                if (state.fromLibrary.isEmpty() && state.online.isEmpty() && !state.searching) {
                    item(key = "empty") {
                        Text(
                            text = if (query.isBlank()) "Search for movies, series, games or books to add." else "No results.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickRow(item: MediaSummary, state: AddToCollectionState, onToggle: (MediaSummary) -> Unit) {
    val already = item.key in state.alreadyIn
    val checked = already || item.key in state.selected
    ListItem(
        headlineContent = { Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                listOfNotNull(item.type.label, item.year, "Already added".takeIf { already }).joinToString(" · "),
                maxLines = 1,
            )
        },
        leadingContent = { Poster(item.posterUrl, item.title, Modifier.width(44.dp)) },
        trailingContent = {
            Checkbox(checked = checked, enabled = !already, onCheckedChange = { onToggle(item) })
        },
        modifier = Modifier.clickable(enabled = !already) { onToggle(item) },
    )
}
