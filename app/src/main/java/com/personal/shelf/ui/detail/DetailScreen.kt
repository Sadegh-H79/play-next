package com.personal.shelf.ui.detail

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.MediaRepository
import com.personal.shelf.data.local.CollectionWithCount
import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.statusValue
import com.personal.shelf.model.Loadable
import com.personal.shelf.model.MediaDetail
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.PersonRef
import com.personal.shelf.model.PersonSource
import com.personal.shelf.model.ReleaseInfo
import com.personal.shelf.model.Status
import com.personal.shelf.model.countdown
import com.personal.shelf.model.keyOf
import com.personal.shelf.model.parseDate
import com.personal.shelf.ui.LoadingBox
import com.personal.shelf.ui.MediaRow
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.Poster
import com.personal.shelf.ui.SectionTitle
import com.personal.shelf.ui.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate

class DetailViewModel(
    private val type: MediaType,
    private val id: String,
    private val media: MediaRepository,
    private val library: LibraryRepository,
) : ViewModel() {
    private val key = keyOf(type, id)
    private val _detail = MutableStateFlow<Loadable<MediaDetail>>(Loadable.Loading)
    val detail = _detail.asStateFlow()

    val saved = library.observe(key).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val collections = library.collections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val membership = library.observeMembership(key).map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    init { load() }

    fun load() {
        viewModelScope.launch {
            _detail.value = Loadable.Loading
            _detail.value = runCatching { media.detail(type, id) }.fold(
                onSuccess = { Loadable.Loaded(it) },
                onFailure = { Loadable.Failed(it.message ?: "Couldn't load details.") },
            )
        }
    }

    private suspend fun saveWith(status: Status) {
        val d = (_detail.value as? Loadable.Loaded)?.value ?: return
        library.save(d.summary, status, ReleaseInfo(d.summary.releaseDate, d.nextEpisodeDate, d.nextEpisodeLabel))
    }

    fun setStatus(status: Status) {
        viewModelScope.launch { saveWith(status) }
    }

    fun setRating(stars: Int?) {
        viewModelScope.launch { library.setRating(key, stars) }
    }

    fun remove() {
        viewModelScope.launch { library.remove(key) }
    }

    fun toggleCollection(collectionId: Long) {
        viewModelScope.launch {
            if (collectionId in membership.value) {
                library.removeFromCollection(collectionId, key)
            } else {
                if (saved.value == null) saveWith(Status.WANT)
                library.addToCollection(collectionId, key)
            }
        }
    }

    fun createCollection(name: String) {
        viewModelScope.launch {
            val newId = library.createCollection(name)
            if (saved.value == null) saveWith(Status.WANT)
            library.addToCollection(newId, key)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    type: MediaType,
    id: String,
    onBack: () -> Unit,
    onOpen: (MediaType, String) -> Unit,
    onPerson: (PersonSource, String) -> Unit,
) {
    val vm = appViewModel { DetailViewModel(type, id, it.media, it.library) }
    val detail by vm.detail.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val collections by vm.collections.collectAsStateWithLifecycle()
    val membership by vm.membership.collectAsStateWithLifecycle()
    var showCollections by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        when (val d = detail) {
            Loadable.Loading -> LoadingBox(Modifier.padding(padding))
            is Loadable.Failed -> MessageBox(d.message, Modifier.padding(padding), "Retry", vm::load)
            is Loadable.Loaded -> DetailContent(
                detail = d.value,
                saved = saved,
                bottomPadding = padding.calculateBottomPadding(),
                onStatus = vm::setStatus,
                onRemove = vm::remove,
                onRating = vm::setRating,
                onCollections = { showCollections = true },
                onOpen = onOpen,
                onPerson = onPerson,
            )
        }
    }

    if (showCollections) {
        CollectionPicker(
            collections = collections,
            selected = membership,
            onToggle = vm::toggleCollection,
            onCreate = vm::createCollection,
            onDismiss = { showCollections = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailContent(
    detail: MediaDetail,
    saved: SavedItem?,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onStatus: (Status) -> Unit,
    onRemove: () -> Unit,
    onRating: (Int?) -> Unit,
    onCollections: () -> Unit,
    onOpen: (MediaType, String) -> Unit,
    onPerson: (PersonSource, String) -> Unit,
) {
    val context = LocalContext.current
    val summary = detail.summary
    val type = summary.type
    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = bottomPadding + 24.dp)) {
        // Header: backdrop, poster, title
        item {
            Box(Modifier.fillMaxWidth().height(if (detail.backdropUrl != null) 300.dp else 240.dp)) {
                if (detail.backdropUrl != null) {
                    AsyncImage(
                        model = detail.backdropUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.75f to MaterialTheme.colorScheme.surface,
                            )
                        )
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 16.dp),
                ) {
                    Poster(summary.posterUrl, summary.title, Modifier.width(110.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.padding(bottom = 4.dp)) {
                        Text(
                            text = summary.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOfNotNull(type.label, summary.year?.take(4)).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        detail.rating?.let { rating ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "★ %.1f".format(rating) +
                                    (detail.ratingCount?.takeIf { it > 0 }
                                        ?.let { " · ${NumberFormat.getIntegerInstance().format(it)} ratings" } ?: ""),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }
        }

        // Status
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (saved == null) {
                    Button(onClick = { onStatus(Status.WANT) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.BookmarkAdd, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add to ${Status.WANT.labelFor(type)}")
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                            Status.entries.forEachIndexed { index, s ->
                                SegmentedButton(
                                    selected = saved.statusValue == s,
                                    onClick = { onStatus(s) },
                                    shape = SegmentedButtonDefaults.itemShape(index, Status.entries.size),
                                ) { Text(s.labelFor(type), maxLines = 1) }
                            }
                        }
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remove from library")
                        }
                    }
                    if (saved.statusValue == Status.DONE) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Text("Your rating", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(8.dp))
                            (1..5).forEach { star ->
                                val filled = (saved.rating ?: 0) >= star
                                Icon(
                                    imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                    contentDescription = "$star stars",
                                    tint = if (filled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable { onRating(if (saved.rating == star) null else star) }
                                        .padding(4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick actions
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                detail.trailerUrl?.let { url ->
                    item {
                        AssistChip(
                            onClick = { openUrl(url) },
                            label = { Text("Trailer") },
                            leadingIcon = { Icon(Icons.Outlined.PlayArrow, contentDescription = null) },
                        )
                    }
                }
                item {
                    AssistChip(
                        onClick = onCollections,
                        label = { Text("Collections") },
                        leadingIcon = { Icon(Icons.Outlined.LibraryAdd, contentDescription = null) },
                    )
                }
                detail.webUrl?.let { url ->
                    item {
                        AssistChip(
                            onClick = { openUrl(url) },
                            label = { Text(detail.webLabel) },
                            leadingIcon = { Icon(Icons.Outlined.Language, contentDescription = null) },
                        )
                    }
                }
            }
        }

        // Next episode
        val nextDate = parseDate(detail.nextEpisodeDate)
        if (nextDate != null && !nextDate.isBefore(LocalDate.now())) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Next episode · ${countdown(nextDate)}", style = MaterialTheme.typography.labelLarge)
                        detail.nextEpisodeLabel?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }

        // Overview
        detail.overview?.let { overview ->
            item {
                var expanded by remember { mutableStateOf(false) }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = overview,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (expanded) Int.MAX_VALUE else 5,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { expanded = !expanded },
                    )
                    if (detail.genres.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = detail.genres.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Facts
        if (detail.facts.isNotEmpty()) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    detail.facts.forEach { (label, value) ->
                        Row(Modifier.padding(vertical = 4.dp)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(120.dp),
                            )
                            Text(text = value, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        // People
        if (detail.people.isNotEmpty()) {
            item { SectionTitle(detail.peopleTitle) }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(detail.people, key = { it.id + (it.role ?: "") }) { person ->
                        PersonChip(person) { onPerson(person.source, person.id) }
                    }
                }
            }
        }

        // Related
        if (detail.related.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                MediaRow(detail.relatedTitle, detail.related, onOpen = { onOpen(it.type, it.sourceId) })
            }
        }
    }
}

@Composable
private fun PersonChip(person: PersonRef, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(84.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(person.name.take(1), style = MaterialTheme.typography.titleLarge)
            if (person.photoUrl != null) {
                AsyncImage(
                    model = person.photoUrl,
                    contentDescription = person.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(person.name, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        person.role?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CollectionPicker(
    collections: List<CollectionWithCount>,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Add to collection") },
        text = {
            Column {
                if (collections.isEmpty()) {
                    Text("No collections yet. Create one below.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                collections.forEach { c ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggle(c.id) },
                    ) {
                        Checkbox(checked = c.id in selected, onCheckedChange = { onToggle(c.id) })
                        Text(c.name, modifier = Modifier.weight(1f))
                        Text("${c.count}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New collection") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (newName.isNotBlank()) {
                                    onCreate(newName.trim())
                                    newName = ""
                                }
                            },
                        ) { Icon(Icons.Outlined.Add, contentDescription = "Create") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}
