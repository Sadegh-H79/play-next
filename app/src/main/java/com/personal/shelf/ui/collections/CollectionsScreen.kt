package com.personal.shelf.ui.collections

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.ViewMode
import com.personal.shelf.data.ViewPrefs
import com.personal.shelf.data.local.CollectionMember
import com.personal.shelf.data.local.CollectionSection
import com.personal.shelf.data.local.CollectionWithCount
import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.mediaType
import com.personal.shelf.data.local.statusValue
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.Status
import com.personal.shelf.ui.CountBadge
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.Poster
import com.personal.shelf.ui.CircleIconButton
import com.personal.shelf.ui.LargeTitleBar
import com.personal.shelf.ui.PosterCard
import com.personal.shelf.ui.PosterShape
import com.personal.shelf.ui.appViewModel
import com.personal.shelf.ui.scrollToTop
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CollectionsViewModel(private val library: LibraryRepository, private val prefs: ViewPrefs) : ViewModel() {
    val collections = library.collections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val mode = prefs.mode(ViewPrefs.COLLECTIONS, ViewMode.GRID)

    fun setMode(value: ViewMode) = prefs.setMode(ViewPrefs.COLLECTIONS, value)

    fun create(name: String) {
        viewModelScope.launch { library.createCollection(name) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsScreen(onOpenCollection: (Long) -> Unit, scrollToTop: Flow<Unit>) {
    val vm = appViewModel { CollectionsViewModel(it.library, it.viewPrefs) }
    val collections by vm.collections.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    LaunchedEffect(scrollToTop) {
        scrollToTop.collect { if (vm.mode.value == ViewMode.LIST) listState.scrollToTop() else gridState.scrollToTop() }
    }

    Scaffold(
        topBar = {
            // Sequel keeps "new collection" up by the title rather than in a floating button.
            LargeTitleBar(
                title = "Collections",
                actions = {
                    ViewModeButton(mode, vm::setMode, round = true)
                    CircleIconButton(Icons.Outlined.Add, contentDescription = "New collection", onClick = { creating = true })
                },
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
            mode == ViewMode.LIST -> LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                items(list, key = { it.id }) { c ->
                    ListItem(
                        headlineContent = { Text(c.name) },
                        supportingContent = { Text(countLabel(c.count)) },
                        modifier = Modifier.clickable { onOpenCollection(c.id) },
                    )
                }
            }
            else -> LazyVerticalGrid(
                state = gridState,
                columns = if (mode == ViewMode.LARGE) GridCells.Fixed(2) else GridCells.Adaptive(108.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                items(list, key = { it.id }) { c ->
                    Column(Modifier.clickable { onOpenCollection(c.id) }) {
                        CollectionCover(c, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            countLabel(c.count),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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

private fun countLabel(count: Int) = "$count item${if (count == 1) "" else "s"}"

/** The collection's face: its chosen item's poster, else its first item's, else an icon. */
@Composable
private fun CollectionCover(collection: CollectionWithCount, modifier: Modifier = Modifier) {
    if (collection.coverUrl != null) {
        Poster(collection.coverUrl, collection.name, modifier)
    } else {
        Box(
            modifier
                .aspectRatio(2f / 3f)
                .clip(PosterShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.CollectionsBookmark,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** Toolbar button that switches between large posters, a poster grid and a list. */
@Composable
private fun ViewModeButton(mode: ViewMode, onMode: (ViewMode) -> Unit, round: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Box {
        if (round) {
            CircleIconButton(mode.icon, contentDescription = "View: ${mode.label}", onClick = { open = true })
        } else {
            IconButton(onClick = { open = true }) { Icon(mode.icon, contentDescription = "View: ${mode.label}") }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ViewMode.entries.forEach { m ->
                DropdownMenuItem(
                    text = { Text(m.label) },
                    leadingIcon = { Icon(m.icon, contentDescription = null) },
                    trailingIcon = { if (m == mode) Icon(Icons.Outlined.Check, contentDescription = "Selected") },
                    onClick = { open = false; onMode(m) },
                )
            }
        }
    }
}

private val ViewMode.icon: ImageVector
    get() = when (this) {
        ViewMode.LARGE -> Icons.Outlined.ViewAgenda
        ViewMode.GRID -> Icons.Outlined.GridView
        ViewMode.LIST -> Icons.AutoMirrored.Outlined.ViewList
    }

/** How a collection's titles are ordered (within each section). */
enum class CollectionSort(val label: String) {
    ADDED("Order added"),
    NEWEST("Newest added first"),
    TITLE("Title"),
    RELEASE("Release date"),
    RATING("Your rating"),
}

/** Titles under one heading: a section of the collection, or (null) the ones not in any section. */
data class ItemGroup(val section: CollectionSection?, val items: List<SavedItem>)

class CollectionDetailViewModel(
    private val id: Long,
    private val library: LibraryRepository,
    private val prefs: ViewPrefs,
) : ViewModel() {
    val collection = library.observeCollection(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val members = library.observeCollectionMembers(id)
    val items = members.map { list -> list.map { it.item } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val sections = library.observeSections(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val mode = prefs.mode(ViewPrefs.COLLECTION_ITEMS, ViewMode.GRID)
    val sort = prefs.choice(ViewPrefs.collectionSort(id), CollectionSort.ADDED, CollectionSort::valueOf)
    val hideDone = prefs.flag(ViewPrefs.collectionHideDone(id))

    /** Unfiled titles first, then each section in order (empty sections too, so you can see them). */
    val groups = combine(members, sections, sort, hideDone) { list, secs, order, hide ->
        val known = secs.map { it.id }.toSet()
        val shown = sortMembers(list.filter { !hide || it.item.statusValue != Status.DONE }, order)
        val bySection = shown.groupBy { it.sectionId?.takeIf { s -> s in known } }
        buildList {
            bySection[null]?.let { add(ItemGroup(null, it.map { m -> m.item })) }
            secs.forEach { section -> add(ItemGroup(section, bySection[section.id].orEmpty().map { it.item })) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The item whose poster is the face: the chosen one if it's still in here, else the first. */
    val faceId = combine(collection, items) { c, list ->
        c?.coverItemId?.takeIf { cover -> list.any { it.id == cover } } ?: list.firstOrNull()?.id
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setMode(value: ViewMode) = prefs.setMode(ViewPrefs.COLLECTION_ITEMS, value)
    fun setSort(value: CollectionSort) = prefs.setChoice(ViewPrefs.collectionSort(id), value)
    fun toggleHideDone() = prefs.setFlag(ViewPrefs.collectionHideDone(id), !hideDone.value)

    fun rename(name: String) {
        viewModelScope.launch { library.renameCollection(id, name) }
    }

    fun delete() {
        viewModelScope.launch { library.deleteCollection(id) }
    }

    fun removeItem(item: SavedItem) {
        viewModelScope.launch { library.removeFromCollection(id, item.id) }
    }

    fun setFace(item: SavedItem) {
        viewModelScope.launch { library.setCollectionCover(id, item.id) }
    }

    fun createSection(name: String) {
        viewModelScope.launch { library.createSection(id, name) }
    }

    fun renameSection(section: CollectionSection, name: String) {
        viewModelScope.launch { library.renameSection(section.id, name) }
    }

    fun deleteSection(section: CollectionSection) {
        viewModelScope.launch { library.deleteSection(section.id) }
    }

    fun moveItem(item: SavedItem, section: CollectionSection?) {
        viewModelScope.launch { library.setItemSection(id, item.id, section?.id) }
    }
}

/** Members arrive in the order they were added; every sort is stable, so that breaks ties. */
private fun sortMembers(list: List<CollectionMember>, order: CollectionSort): List<CollectionMember> = when (order) {
    CollectionSort.ADDED -> list
    CollectionSort.NEWEST -> list.asReversed()
    CollectionSort.TITLE -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.item.title.removePrefix("The ") })
    CollectionSort.RELEASE -> list.sortedWith(
        compareByDescending<CollectionMember, String?>(nullsFirst()) { it.item.releaseDate?.takeIf(String::isNotBlank) }
    )
    CollectionSort.RATING -> list.sortedWith(compareByDescending<CollectionMember, Int?>(nullsFirst()) { it.item.rating })
}

/** What's being named in the name dialog. */
private sealed interface Naming {
    data object Collection : Naming
    data object NewSection : Naming
    data class Section(val section: CollectionSection) : Naming
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CollectionDetailScreen(
    id: Long,
    onBack: () -> Unit,
    onOpen: (MediaType, String) -> Unit,
    onAdd: () -> Unit,
) {
    val vm = appViewModel { CollectionDetailViewModel(id, it.library, it.viewPrefs) }
    val collection by vm.collection.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val sections by vm.sections.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val hideDone by vm.hideDone.collectAsStateWithLifecycle()
    val faceId by vm.faceId.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(collection?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = onAdd) { Icon(Icons.Outlined.Add, contentDescription = "Add to collection") }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort") }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            CollectionSort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    trailingIcon = { if (option == sort) Icon(Icons.Outlined.Check, contentDescription = "Selected") },
                                    onClick = { sortMenu = false; vm.setSort(option) },
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Hide watched & played") },
                                trailingIcon = { if (hideDone) Icon(Icons.Outlined.Check, contentDescription = "On") },
                                onClick = { sortMenu = false; vm.toggleHideDone() },
                            )
                        }
                    }
                    ViewModeButton(mode, vm::setMode)
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("New section") },
                                leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                                onClick = { menu = false; naming = Naming.NewSection },
                            )
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; naming = Naming.Collection })
                            DropdownMenuItem(text = { Text("Delete collection") }, onClick = { menu = false; confirmDelete = true })
                        }
                    }
                },
            )
        },
    ) { padding ->
        val itemMenu: @Composable (SavedItem, Long?, @Composable (openMenu: () -> Unit) -> Unit) -> Unit = { item, sectionId, content ->
            ItemWithMenu(
                item = item,
                isFace = item.id == faceId,
                sections = sections,
                currentSection = sectionId,
                onFace = vm::setFace,
                onRemove = vm::removeItem,
                onMove = vm::moveItem,
                content = content,
            )
        }
        // Headings only matter once there are sections.
        val showHeadings = sections.isNotEmpty()
        if (items.isEmpty() && sections.isEmpty()) {
            MessageBox(
                "This collection is empty.",
                Modifier.padding(padding),
                actionLabel = "Add titles",
                onAction = onAdd,
            )
        } else if (mode == ViewMode.LIST) {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                groups.forEach { group ->
                    if (showHeadings) {
                        item(key = "h-${group.section?.id}") {
                            GroupHeader(
                                group,
                                onRename = { naming = Naming.Section(it) },
                                onDelete = vm::deleteSection,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    items(group.items, key = { it.id }) { item ->
                        itemMenu(item, group.section?.id) { openMenu ->
                            ListItem(
                                headlineContent = { Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(listOfNotNull(item.mediaType.label, item.year).joinToString(" · ")) },
                                leadingContent = { Poster(item.posterUrl, item.title, Modifier.width(48.dp)) },
                                modifier = Modifier.combinedClickable(
                                    onClick = { onOpen(item.mediaType, item.sourceId) },
                                    onLongClick = openMenu,
                                ),
                            )
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = if (mode == ViewMode.LARGE) GridCells.Fixed(2) else GridCells.Adaptive(108.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                groups.forEach { group ->
                    if (showHeadings) {
                        item(key = "h-${group.section?.id}", span = { GridItemSpan(maxLineSpan) }) {
                            GroupHeader(group, onRename = { naming = Naming.Section(it) }, onDelete = vm::deleteSection)
                        }
                    }
                    items(group.items, key = { it.id }) { item ->
                        itemMenu(item, group.section?.id) { openMenu ->
                            PosterCard(
                                title = item.title,
                                subtitle = listOfNotNull(item.mediaType.label, item.year).joinToString(" · "),
                                posterUrl = item.posterUrl,
                                onClick = { onOpen(item.mediaType, item.sourceId) },
                                onLongClick = openMenu,
                            )
                        }
                    }
                }
            }
        }
    }

    when (val n = naming) {
        null -> Unit
        Naming.Collection -> NameDialog(
            title = "Rename collection",
            initial = collection?.name.orEmpty(),
            onConfirm = { vm.rename(it); naming = null },
            onDismiss = { naming = null },
        )
        Naming.NewSection -> NameDialog(
            title = "New section",
            initial = "",
            onConfirm = { vm.createSection(it); naming = null },
            onDismiss = { naming = null },
        )
        is Naming.Section -> NameDialog(
            title = "Rename section",
            initial = n.section.name,
            onConfirm = { vm.renameSection(n.section, it); naming = null },
            onDismiss = { naming = null },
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

/** A section's heading (name, count and a menu to rename or delete it), or "Not in a section". */
@Composable
private fun GroupHeader(
    group: ItemGroup,
    onRename: (CollectionSection) -> Unit,
    onDelete: (CollectionSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(group.section?.name ?: "Not in a section", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.width(8.dp))
        CountBadge(group.items.size)
        Spacer(Modifier.weight(1f))
        val section = group.section
        if (section != null) {
            Box {
                IconButton(onClick = { open = true }) {
                    Icon(Icons.Outlined.MoreHoriz, contentDescription = "Section options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(text = { Text("Rename section") }, onClick = { open = false; onRename(section) })
                    DropdownMenuItem(
                        text = { Text("Delete section") },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                        onClick = { open = false; onDelete(section) },
                    )
                }
            }
        } else {
            Spacer(Modifier.height(48.dp))
        }
    }
}

/** Wraps an item with its long-press menu: move it to a section, make it the face, or remove it. */
@Composable
private fun ItemWithMenu(
    item: SavedItem,
    isFace: Boolean,
    sections: List<CollectionSection>,
    currentSection: Long?,
    onFace: (SavedItem) -> Unit,
    onRemove: (SavedItem) -> Unit,
    onMove: (SavedItem, CollectionSection?) -> Unit,
    content: @Composable (openMenu: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        content { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sections.filter { it.id != currentSection }.forEach { section ->
                DropdownMenuItem(
                    text = { Text("Move to ${section.name}") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) },
                    onClick = { open = false; onMove(item, section) },
                )
            }
            if (currentSection != null) {
                DropdownMenuItem(
                    text = { Text("Take out of section") },
                    leadingIcon = { Icon(Icons.Outlined.FolderOff, contentDescription = null) },
                    onClick = { open = false; onMove(item, null) },
                )
            }
            if (sections.isNotEmpty()) HorizontalDivider()
            if (!isFace) {
                DropdownMenuItem(
                    text = { Text("Set as collection face") },
                    leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                    onClick = { open = false; onFace(item) },
                )
            }
            DropdownMenuItem(
                text = { Text("Remove from collection") },
                leadingIcon = { Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = null) },
                onClick = { open = false; onRemove(item) },
            )
        }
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
