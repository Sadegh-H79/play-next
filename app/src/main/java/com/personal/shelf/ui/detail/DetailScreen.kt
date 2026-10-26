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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.unit.Dp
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
import com.personal.shelf.data.local.toSummary
import com.personal.shelf.model.EpisodeProgress
import com.personal.shelf.model.Loadable
import com.personal.shelf.model.MediaDetail
import com.personal.shelf.model.MediaExtras
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.PersonRef
import com.personal.shelf.model.PersonSource
import com.personal.shelf.model.ReleaseInfo
import com.personal.shelf.model.SeasonInfo
import com.personal.shelf.model.Status
import com.personal.shelf.model.countdown
import com.personal.shelf.model.keyOf
import com.personal.shelf.model.parseDate
import com.personal.shelf.ui.LoadingBox
import com.personal.shelf.ui.MediaRow
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.Placeholder
import com.personal.shelf.ui.PlaceholderRow
import com.personal.shelf.ui.Poster
import com.personal.shelf.ui.SectionTitle
import com.personal.shelf.ui.StarGold
import com.personal.shelf.ui.ratingColor
import com.personal.shelf.ui.appViewModel
import kotlinx.coroutines.Job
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

    /** Title and poster from the list this page was opened from, so the header shows immediately. */
    val known: MediaSummary? = media.knownSummary(key)

    private val _detail = MutableStateFlow<Loadable<MediaDetail>>(Loadable.Loading)
    val detail = _detail.asStateFlow()
    private val _extras = MutableStateFlow<Loadable<MediaExtras>>(Loadable.Loading)
    val extras = _extras.asStateFlow()

    val saved = library.observe(key).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val collections = library.collections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val membership = library.observeMembership(key).map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private var job: Job? = null

    init { load() }

    /**
     * The essentials (title, synopsis, facts) and the extras (cast, related) load in parallel, and each
     * shows its cached copy from the last visit first. A failure only matters if there's nothing to show.
     */
    fun load() {
        job?.cancel()
        job = viewModelScope.launch {
            launch {
                if (_detail.value !is Loadable.Loaded) {
                    media.cachedDetail(type, id)?.let { _detail.value = Loadable.Loaded(it) } ?: run { _detail.value = Loadable.Loading }
                }
                runCatching { media.detail(type, id) }
                    .onSuccess { _detail.value = Loadable.Loaded(it) }
                    .onFailure { e ->
                        if (_detail.value !is Loadable.Loaded) _detail.value = Loadable.Failed(e.message ?: "Couldn't load details.")
                    }
            }
            launch {
                if (_extras.value !is Loadable.Loaded) {
                    media.cachedExtras(type, id)?.let { _extras.value = Loadable.Loaded(it) } ?: run { _extras.value = Loadable.Loading }
                }
                runCatching { media.extras(type, id) }
                    .onSuccess { _extras.value = Loadable.Loaded(it) }
                    .onFailure { e ->
                        if (_extras.value !is Loadable.Loaded) _extras.value = Loadable.Failed(e.message ?: "Couldn't load.")
                    }
            }
        }
    }

    private suspend fun saveWith(status: Status) {
        val d = (_detail.value as? Loadable.Loaded)?.value
        val summary = d?.summary ?: saved.value?.toSummary() ?: known ?: return
        library.save(summary, status, d?.let { ReleaseInfo(it.summary.releaseDate, it.nextEpisodeDate, it.nextEpisodeLabel) })
    }

    fun setStatus(status: Status) {
        viewModelScope.launch { saveWith(status) }
    }

    fun setRating(stars: Int?) {
        viewModelScope.launch { library.setRating(key, stars) }
    }

    fun setProgress(progress: EpisodeProgress?) {
        viewModelScope.launch { library.setProgress(key, progress?.season, progress?.episode) }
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
    /** Leaves every page opened on top of the tab you came from (the second pull-down). */
    onExit: () -> Unit,
    onOpen: (MediaType, String) -> Unit,
    onPerson: (PersonSource, String) -> Unit,
) {
    val vm = appViewModel { DetailViewModel(type, id, it.media, it.library) }
    val detail by vm.detail.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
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
        val d = detail
        val loaded = (d as? Loadable.Loaded)?.value
        // Something to put in the header right away: the full details, or what the list/library knew.
        val summary = loaded?.summary ?: saved?.toSummary() ?: vm.known
        when {
            summary == null && d is Loadable.Failed -> MessageBox(d.message, Modifier.padding(padding), "Retry", vm::load)
            summary == null -> LoadingBox(Modifier.padding(padding))
            else -> DetailContent(
                summary = summary,
                detail = loaded,
                detailError = (d as? Loadable.Failed)?.message,
                extras = extras,
                saved = saved,
                bottomPadding = padding.calculateBottomPadding(),
                onRetry = vm::load,
                onStatus = vm::setStatus,
                onRemove = vm::remove,
                onRating = vm::setRating,
                onProgress = vm::setProgress,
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
    summary: MediaSummary,
    /** Null while the essentials are still loading. */
    detail: MediaDetail?,
    detailError: String?,
    extras: Loadable<MediaExtras>,
    saved: SavedItem?,
    bottomPadding: Dp,
    onRetry: () -> Unit,
    onStatus: (Status) -> Unit,
    onRemove: () -> Unit,
    onRating: (Int?) -> Unit,
    onProgress: (EpisodeProgress?) -> Unit,
    onCollections: () -> Unit,
    onOpen: (MediaType, String) -> Unit,
    onPerson: (PersonSource, String) -> Unit,
) {
    val context = LocalContext.current
    val type = summary.type
    val loadedExtras = (extras as? Loadable.Loaded)?.value
    var pickingEpisode by remember { mutableStateOf(false) }
    val seasons = detail?.seasons.orEmpty()
    val progress = saved?.let { EpisodeProgress.of(it.watchedSeason, it.watchedEpisode) }
    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = bottomPadding + 24.dp)) {
        // Header: backdrop, poster, title
        item {
            val backdrop = detail?.backdropUrl
            Box(Modifier.fillMaxWidth().height(if (backdrop != null || detail == null) 300.dp else 240.dp)) {
                if (backdrop != null) {
                    AsyncImage(
                        model = backdrop,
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
                        detail?.rating?.let { rating ->
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Star, contentDescription = null, tint = StarGold, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "%.1f".format(rating),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = ratingColor(rating),
                                )
                                detail.ratingCount?.takeIf { it > 0 }?.let { count ->
                                    Text(
                                        text = " · ${NumberFormat.getIntegerInstance().format(count)} ratings",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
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
                    // You can rate something you're partway through as well as something finished.
                    if (saved.statusValue != Status.WANT) {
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
                                    tint = if (filled) StarGold else MaterialTheme.colorScheme.onSurfaceVariant,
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

        // Series progress, while watching
        if (type == MediaType.SERIES && saved?.statusValue == Status.IN_PROGRESS) {
            item {
                ProgressCard(
                    progress = progress,
                    seasons = seasons,
                    onPick = { pickingEpisode = true },
                    onNext = { onProgress(progress?.next(seasons) ?: EpisodeProgress.first(seasons)) },
                    onFinished = { onStatus(Status.DONE) },
                )
            }
        }

        // Quick actions
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                detail?.trailerUrl?.let { url ->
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
                detail?.webUrl?.let { url ->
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

        if (detail == null) {
            item {
                if (detailError != null) {
                    MessageBox(detailError, Modifier.height(220.dp), "Retry", onRetry)
                } else {
                    TextPlaceholder()
                }
            }
        }

        // Next episode
        val nextDate = parseDate(detail?.nextEpisodeDate)
        if (detail != null && nextDate != null && !nextDate.isBefore(LocalDate.now())) {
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
        detail?.overview?.let { overview ->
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
        val facts = detail?.facts.orEmpty() + loadedExtras?.extraFacts.orEmpty()
        if (detail != null && (facts.isNotEmpty() || detail.links.isNotEmpty())) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    facts.forEach { (label, value) -> FactRow(label) { Text(text = value, style = MaterialTheme.typography.bodyMedium) } }
                    detail.links.forEach { link ->
                        FactRow(link.label) {
                            Column {
                                link.targets.forEach { target ->
                                    CompanyLink(target) { onPerson(target.source, target.id) }
                                }
                            }
                        }
                    }
                }
            }
        }

        // People and related titles: placeholders until they arrive, nothing if they fail.
        if (extras is Loadable.Loading) {
            if (type == MediaType.MOVIE || type == MediaType.SERIES) {
                item { PeoplePlaceholder() }
            }
            item {
                Spacer(Modifier.height(8.dp))
                PlaceholderRow(null)
            }
        }
        if (loadedExtras != null && loadedExtras.people.isNotEmpty()) {
            item { SectionTitle(loadedExtras.peopleTitle) }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(loadedExtras.people, key = { it.id + (it.role ?: "") }) { person ->
                        PersonChip(person) { onPerson(person.source, person.id) }
                    }
                }
            }
        }
        if (loadedExtras != null && loadedExtras.related.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                MediaRow(loadedExtras.relatedTitle, loadedExtras.related, onOpen = { onOpen(it.type, it.sourceId) })
            }
        }
    }

    if (pickingEpisode && seasons.isNotEmpty()) {
        EpisodePicker(
            seasons = seasons,
            current = progress,
            onPick = { onProgress(it); pickingEpisode = false },
            onClear = { onProgress(null); pickingEpisode = false },
            onDismiss = { pickingEpisode = false },
        )
    }
}

/** "Watched up to S2 E5 · 14 of 30 episodes", with buttons to pick an episode or move on by one. */
@Composable
private fun ProgressCard(
    progress: EpisodeProgress?,
    seasons: List<SeasonInfo>,
    onPick: () -> Unit,
    onNext: () -> Unit,
    onFinished: () -> Unit,
) {
    val total = seasons.sumOf { it.episodeCount }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = progress?.let { "Watched up to ${it.label}" } ?: "Which episode are you on?",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (progress != null && total > 0) {
                        Text(
                            text = "${progress.watchedCount(seasons).coerceAtMost(total)} of $total episodes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                // The picker needs the season list, which arrives with the details.
                TextButton(onClick = onPick, enabled = seasons.isNotEmpty()) { Text(if (progress == null) "Set" else "Change") }
                if (progress == null || !progress.isLast(seasons)) {
                    IconButton(onClick = onNext) { Icon(Icons.Outlined.Add, contentDescription = "Watched next episode") }
                }
            }
            if (progress != null && total > 0) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress.watchedCount(seasons).toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (progress != null && progress.isLast(seasons)) {
                TextButton(onClick = onFinished, modifier = Modifier.padding(top = 4.dp)) {
                    Text("That's the last episode. Mark as watched")
                }
            }
        }
    }
}

/** Pick a season, then tap the last episode you watched. */
@Composable
private fun EpisodePicker(
    seasons: List<SeasonInfo>,
    current: EpisodeProgress?,
    onPick: (EpisodeProgress) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var season by remember {
        mutableStateOf(seasons.firstOrNull { it.number == current?.season } ?: seasons.first())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Watched up to…") },
        text = {
            Column {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seasons, key = { it.number }) { s ->
                        FilterChip(
                            selected = s.number == season.number,
                            onClick = { season = s },
                            label = { Text("Season ${s.number}") },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(48.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 280.dp),
                ) {
                    items((1..season.episodeCount).toList()) { ep ->
                        val watched = current != null &&
                            (season.number < current.season || (season.number == current.season && ep <= current.episode))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (watched) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .height(44.dp)
                                .clickable { onPick(EpisodeProgress(season.number, ep)) },
                        ) {
                            Box(contentAlignment = Alignment.Center) { Text("$ep", style = MaterialTheme.typography.labelLarge) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        dismissButton = if (current != null) {
            { TextButton(onClick = onClear) { Text("Clear") } }
        } else null,
    )
}

@Composable
private fun FactRow(label: String, value: @Composable () -> Unit) {
    Row(Modifier.padding(vertical = 4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        value()
    }
}

/** A developer or publisher: its logo (when IGDB has one) and name, opening the company's page. */
@Composable
private fun CompanyLink(company: PersonRef, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp, horizontal = 2.dp),
    ) {
        if (company.photoUrl != null) {
            Box(
                Modifier
                    .size(width = 44.dp, height = 28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.9f))
                    .padding(3.dp),
            ) {
                AsyncImage(
                    model = company.photoUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = company.name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Stand-in for the synopsis and facts while they load. */
@Composable
private fun TextPlaceholder() {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        listOf(1f, 1f, 1f, 0.6f).forEach { fraction ->
            Placeholder(Modifier.fillMaxWidth(fraction).height(14.dp), RoundedCornerShape(4.dp))
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(12.dp))
        repeat(3) {
            Row(Modifier.padding(vertical = 4.dp)) {
                Placeholder(Modifier.width(90.dp).height(14.dp), RoundedCornerShape(4.dp))
                Spacer(Modifier.width(30.dp))
                Placeholder(Modifier.width(140.dp).height(14.dp), RoundedCornerShape(4.dp))
            }
        }
    }
}

@Composable
private fun PeoplePlaceholder() {
    Column {
        Placeholder(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).width(110.dp).height(18.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            repeat(4) {
                Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Placeholder(Modifier.size(72.dp), CircleShape)
                    Spacer(Modifier.height(6.dp))
                    Placeholder(Modifier.width(60.dp).height(12.dp), RoundedCornerShape(4.dp))
                }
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
