package com.personal.shelf.ui.collections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.mediaType
import com.personal.shelf.model.MediaType
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.PosterCard
import com.personal.shelf.ui.appViewModel
import com.personal.shelf.ui.scrollToTop
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CollectionsViewModel(private val library: LibraryRepository) : ViewModel() {
    val collections = library.collections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun create(name: String) {
        viewModelScope.launch { library.createCollection(name) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsScreen(onOpenCollection: (Long) -> Unit, scrollToTop: Flow<Unit>) {
    val vm = appViewModel { CollectionsViewModel(it.library) }
    val collections by vm.collections.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(scrollToTop) { scrollToTop.collect { listState.scrollToTop() } }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Collections") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { creating = true },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("New") },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        val list = collections
        when {
            list == null -> Box(Modifier.padding(padding))
            list.isEmpty() -> MessageBox(
                "Group titles any way you like: \"Comfort movies\", \"Weekend binge\", \"Co-op games\"…",
                Modifier.padding(padding),
            )
            else -> LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                items(list, key = { it.id }) { c ->
                    ListItem(
                        headlineContent = { Text(c.name) },
                        supportingContent = { Text("${c.count} item${if (c.count == 1) "" else "s"}") },
                        leadingContent = { Icon(Icons.Outlined.CollectionsBookmark, contentDescription = null) },
                        modifier = Modifier.clickable { onOpenCollection(c.id) },
                    )
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = "New collection",
            initial = "",
            onConfirm = { vm.create(it); creating = false },
            onDismiss = { creating = false },
        )
    }
}

class CollectionDetailViewModel(private val id: Long, private val library: LibraryRepository) : ViewModel() {
    val collection = library.observeCollection(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val items = library.observeCollectionItems(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun rename(name: String) {
        viewModelScope.launch { library.renameCollection(id, name) }
    }

    fun delete() {
        viewModelScope.launch { library.deleteCollection(id) }
    }

    fun removeItem(item: SavedItem) {
        viewModelScope.launch { library.removeFromCollection(id, item.id) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionDetailScreen(
    id: Long,
    onBack: () -> Unit,
    onOpen: (MediaType, String) -> Unit,
    onAdd: () -> Unit,
) {
    val vm = appViewModel { CollectionDetailViewModel(id, it.library) }
    val collection by vm.collection.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(collection?.name.orEmpty()) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = onAdd) { Icon(Icons.Outlined.Add, contentDescription = "Add to collection") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                            DropdownMenuItem(text = { Text("Delete collection") }, onClick = { menu = false; confirmDelete = true })
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (items.isEmpty()) {
            MessageBox(
                "This collection is empty.",
                Modifier.padding(padding),
                actionLabel = "Add titles",
                onAction = onAdd,
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(108.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                items(items, key = { it.id }) { item ->
                    var itemMenu by remember { mutableStateOf(false) }
                    Box {
                        PosterCard(
                            title = item.title,
                            subtitle = listOfNotNull(item.mediaType.label, item.year).joinToString(" · "),
                            posterUrl = item.posterUrl,
                            onClick = { onOpen(item.mediaType, item.sourceId) },
                            onLongClick = { itemMenu = true },
                        )
                        DropdownMenu(expanded = itemMenu, onDismissRequest = { itemMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Remove from collection") },
                                onClick = { itemMenu = false; vm.removeItem(item) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (renaming) {
        NameDialog(
            title = "Rename collection",
            initial = collection?.name.orEmpty(),
            onConfirm = { vm.rename(it); renaming = false },
            onDismiss = { renaming = false },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete collection?") },
            text = { Text("The titles stay in your library.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete(); onBack() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Name") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onConfirm(name.trim()) }, enabled = name.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
