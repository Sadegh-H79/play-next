package com.personal.shelf.ui.detail

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.personal.shelf.R
import com.personal.shelf.data.LibraryRepository
import com.personal.shelf.data.MediaRepository
import com.personal.shelf.data.local.CollectionWithCount
import com.personal.shelf.data.local.SavedItem
import com.personal.shelf.data.local.priorityValue
import com.personal.shelf.data.local.statusValue
import com.personal.shelf.data.local.toSummary
import com.personal.shelf.model.EpisodeProgress
import com.personal.shelf.model.ExternalRating
import com.personal.shelf.model.Loadable
import com.personal.shelf.model.MediaDetail
import com.personal.shelf.model.MediaExtras
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.PersonRef
import com.personal.shelf.model.PersonSource
import com.personal.shelf.model.PlatformRef
import com.personal.shelf.ui.PriorityPicker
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
import com.personal.shelf.ui.PullDownState
import com.personal.shelf.ui.pullDownPage
import com.personal.shelf.ui.rememberPullDownState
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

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

    fun setCompletedAt(millis: Long) {
        viewModelScope.launch { library.setCompletedAt(key, millis) }
    }

    fun setPriority(priority: Int) {
        viewModelScope.launch { library.setPriority(key, priority) }
    }

    fun setFollow(follow: Boolean) {
        viewModelScope.launch { library.setFollowNewEpisodes(key, follow) }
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
    val membership by vm.membership.collectAsStateWithLifecycle()
    var showCollections by remember { mutableStateOf(false) }
    var askFollow by remember { mutableStateOf(false) }

    // Finishing a series that's still running asks whether to hear about the next episodes.
    val setStatus: (Status) -> Unit = { status ->
        vm.setStatus(status)
        val ongoing = (detail as? Loadable.Loaded)?.value?.ongoing == true
        if (status == Status.DONE && type == MediaType.SERIES && ongoing && saved?.followNewEpisodes != true) {
            askFollow = true
        }
    }

    // Material You: the page takes its colours from the poster (the wallpaper's until it's read).
    val posterUrl = (detail as? Loadable.Loaded)?.value?.summary?.posterUrl ?: saved?.posterUrl ?: vm.known?.posterUrl
    MaterialYouTheme(posterUrl) {
        // Pull down at the top: first the banner opens, then the page slides away to the tab it came from.
        val listState = rememberLazyListState()
        val pullDown = rememberPullDownState(
            isAtTop = { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 },
            onExit = onExit,
        )

        Scaffold(
            modifier = Modifier.pullDownPage(pullDown),
            topBar = {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        // A tonal round button stays readable over any backdrop.
                        // Fades out as the banner opens, so nothing sits on the full image.
                        FilledTonalIconButton(
                            onClick = onBack,
                            modifier = Modifier.graphicsLayer { alpha = 1f - pullDown.expandFraction },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                            ),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    // Status bar plus any camera cutout (also at the side in landscape).
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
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
                    onStatus = setStatus,
                    onFollow = vm::setFollow,
                    onPriority = vm::setPriority,
                    onRemove = vm::remove,
                    onRating = vm::setRating,
                    onCompletedAt = vm::setCompletedAt,
                    onProgress = vm::setProgress,
                    onCollections = { showCollections = true },
                    listState = listState,
                    pullDown = pullDown,
                    onOpen = onOpen,
                    onPerson = onPerson,
                )
            }
        }

        if (showCollections) {
            CollectionPicker(
                // Only watched while the picker is open, so the page doesn't re-run that query on every change.
                collections = vm.collections.collectAsStateWithLifecycle().value,
                selected = membership,
                onToggle = vm::toggleCollection,
                onCreate = vm::createCollection,
                onDismiss = { showCollections = false },
            )
        }
        if (askFollow) {
            AlertDialog(
                onDismissRequest = { askFollow = false },
                icon = { Icon(Icons.Outlined.NotificationsActive, contentDescription = null) },
                title = { Text("Tell you about new episodes?") },
                text = {
                    Text(
                        "This series is still running. When new episodes are announced, Play Next will notify you " +
                            "and move it back to Watching."
                    )
                },
                confirmButton = { TextButton(onClick = { askFollow = false; vm.setFollow(true) }) { Text("Notify me") } },
                dismissButton = { TextButton(onClick = { askFollow = false }) { Text("No thanks") } },
            )
        }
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
    onFollow: (Boolean) -> Unit,
    onPriority: (Int) -> Unit,
    onRemove: () -> Unit,
    onRating: (Int?) -> Unit,
    onCompletedAt: (Long) -> Unit,
    onProgress: (EpisodeProgress?) -> Unit,
    onCollections: () -> Unit,
    listState: LazyListState,
    pullDown: PullDownState,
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

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding + 24.dp),
        modifier = Modifier.nestedScroll(pullDown.connection),
    ) {
        // Header: backdrop, poster, title
        item(key = "header") {
            BannerHeader(
                backdrop = detail?.backdropUrl,
                loading = detail == null,
                pullDown = pullDown,
            ) {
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
                            fontWeight = FontWeight.Medium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOfNotNull(type.label, summary.year?.take(4)).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        detail?.rating?.let { rating ->
                            Spacer(Modifier.height(8.dp))
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                                ) {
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
                                            text = " · ${NumberFormat.getIntegerInstance().format(count)}",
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
        }

        // Status
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (saved == null) {
                    // A split button: the wide part adds to the want list, the narrow part on the right
                    // marks it as already watched/played in one tap.
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Button(
                            onClick = { onStatus(Status.WANT) },
                            shape = RoundedCornerShape(topStart = 50.dp, bottomStart = 50.dp, topEnd = 6.dp, bottomEnd = 6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.BookmarkAdd, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Add to ${Status.WANT.labelFor(type)}", maxLines = 1)
                        }
                        Button(
                            onClick = { onStatus(Status.DONE) },
                            shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 50.dp, bottomEnd = 50.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                        ) {
                            Icon(Icons.Outlined.Done, contentDescription = "Mark as ${Status.DONE.labelFor(type)}")
                        }
                    }
                } else {
                    // Everything about your copy of the title in one filled card.
                    Card(
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.BookmarkAdded,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "In your library",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                // Priority sits up here (to watch/play only) instead of taking a row of its own.
                                if (saved.statusValue == Status.WANT) {
                                    PriorityPicker(value = saved.priorityValue, onSet = onPriority)
                                }
                                IconButton(onClick = onRemove) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Remove from library")
                                }
                            }
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(end = 8.dp)) {
                                Status.entries.forEachIndexed { index, s ->
                                    SegmentedButton(
                                        selected = saved.statusValue == s,
                                        onClick = { onStatus(s) },
                                        shape = SegmentedButtonDefaults.itemShape(index, Status.entries.size),
                                        // Unchosen segments show the card through them.
                                        colors = SegmentedButtonDefaults.colors(inactiveContainerColor = Color.Transparent),
                                    ) { Text(s.labelFor(type), maxLines = 1) }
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
                                            tint = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .clickable { onRating(if (saved.rating == star) null else star) }
                                                .padding(4.dp),
                                        )
                                    }
                                }
                            }
                            if (saved.statusValue == Status.DONE) {
                                FinishedOn(saved.completedAt ?: saved.updatedAt, onCompletedAt)
                            }
                            if (type == MediaType.SERIES && saved.statusValue == Status.DONE && detail?.ongoing == true) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onFollow(!saved.followNewEpisodes) },
                                ) {
                                    Icon(
                                        if (saved.followNewEpisodes) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsNone,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text("Alert me about new episodes", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = saved.followNewEpisodes,
                                        onCheckedChange = onFollow,
                                        thumbContent = if (saved.followNewEpisodes) {
                                            { Icon(Icons.Outlined.Done, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                                        } else null,
                                        modifier = Modifier.padding(end = 8.dp),
                                    )
                                }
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

        // Other sites' scores (IMDb, Rotten Tomatoes, Metacritic), when OMDb is set up.
        val ratings = loadedExtras?.ratings.orEmpty()
        if (ratings.isNotEmpty()) {
            item(key = "ratings") { RatingCards(ratings, onOpen = ::openUrl) }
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
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Event, contentDescription = null)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("Next episode · ${countdown(nextDate)}", style = MaterialTheme.typography.titleSmall)
                            detail.nextEpisodeLabel?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        }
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
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = if (expanded) Int.MAX_VALUE else 5,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { expanded = !expanded },
                    )
                    if (detail.genres.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        GenreChips(detail.genres)
                    }
                }
            }
        }

        // Facts
        val facts = detail?.facts.orEmpty() + loadedExtras?.extraFacts.orEmpty()
        if (detail != null && (facts.isNotEmpty() || detail.links.isNotEmpty() || detail.platforms.isNotEmpty())) {
            item {
                OutlinedCard(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Details", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
                        facts.forEach { (label, value) -> FactRow(label) { Text(text = value, style = MaterialTheme.typography.bodyMedium) } }
                        if (detail.platforms.isNotEmpty()) {
                            FactRow("Platforms") { PlatformLogos(detail.platforms) }
                        }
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

/**
 * The backdrop with the poster and title over its lower edge.
 *
 * Collapsed, the banner shows the middle [COLLAPSED_BANNER] of the image and fades into the page.
 * Pulling down (see [PullDownState]) opens it with the finger until the whole image shows at its own
 * aspect ratio, with nothing over it. The image itself is always laid out at full size and only
 * uncovered, never re-scaled, and every size is read in the layout phase, so the drag doesn't
 * recompose or reload anything.
 */
@Composable
private fun BannerHeader(
    backdrop: String?,
    loading: Boolean,
    pullDown: PullDownState,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    // Status bar and camera cutout: once open, the image starts below them so none of it is hidden.
    val topInsetPx = WindowInsets.safeDrawing.getTop(density)
    val topInset = with(density) { topInsetPx.toDp() }
    var aspect by remember(backdrop) { mutableFloatStateOf(16f / 9f) }
    // The whole image at its own aspect ratio, unless that's taller than the screen leaves room for.
    val maxFull = (screenHeight - topInset - BELOW_OPEN).coerceAtLeast(COLLAPSED_BANNER)
    val full = (screenWidth / aspect).coerceAtMost(maxFull)
    val collapsed = when {
        backdrop != null -> minOf(full, COLLAPSED_BANNER)
        loading -> COLLAPSED_BANNER
        else -> 160.dp
    }
    val surface = MaterialTheme.colorScheme.surface
    // A fixed request size: otherwise the image loader would restart whenever the banner's height changes.
    val request = remember(backdrop) {
        backdrop?.let { ImageRequest.Builder(context).data(it).size(coil.size.Size.ORIGINAL).build() }
    }
    // Opening grows two things: the banner (to the image's full height) and the part of the poster row
    // hanging below it (so the poster stops covering the image). Together they add up to exactly the
    // distance pulled, so everything under the header moves 1:1 with the finger.
    val collapsedPx = with(density) { collapsed.toPx() }
    // Open, the banner is the inset strip plus the full image.
    val bannerGrowth = if (backdrop != null) with(density) { (full - collapsed).toPx() } + topInsetPx else 0f
    val fullPx = with(density) { full.toPx() }
    val belowGrowth = if (backdrop != null) with(density) { (BELOW_OPEN - BELOW_CLOSED).toPx() } else 0f
    SideEffect { pullDown.expandRange = bannerGrowth + belowGrowth }
    fun bannerPx(): Float = collapsedPx + bannerGrowth * pullDown.expandFraction
    fun Density.belowPx(): Float = BELOW_CLOSED.toPx() + belowGrowth * pullDown.expandFraction
    val bannerHeight = Modifier.layout { measurable, constraints ->
        val h = bannerPx().roundToInt()
        val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
        layout(placeable.width, h) { placeable.place(0, 0) }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val h = (bannerPx() + belowPx()).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                layout(placeable.width, h) { placeable.place(0, 0) }
            },
    ) {
        if (request != null) {
            Box(Modifier.fillMaxWidth().then(bannerHeight).clipToBounds()) {
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { state ->
                        val size = state.painter.intrinsicSize
                        if (size.width > 0f && size.height > 0f) aspect = size.width / size.height
                    },
                    // Collapsed, the middle of the image shows (behind the status bar); opening slides it
                    // down until its top sits just under the status bar and cutout.
                    modifier = Modifier
                        .fillMaxWidth()
                        .layout { measurable, constraints ->
                            val h = fullPx.roundToInt()
                            val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                            layout(placeable.width, constraints.maxHeight) {
                                val inset = topInsetPx * pullDown.expandFraction
                                val y = (constraints.maxHeight - inset - h) / 2f + inset
                                placeable.place(0, y.roundToInt())
                            }
                        },
                )
            }
            // Fades the banner into the page; gone once open so the whole image shows.
            Box(
                Modifier
                    .fillMaxWidth()
                    .then(bannerHeight)
                    .graphicsLayer { alpha = 1f - pullDown.expandFraction }
                    .background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to surface)),
            )
        }
        // Keeps the status bar and back button readable on bright images.
        Box(
            Modifier
                .fillMaxWidth()
                .height(110.dp)
                .graphicsLayer { alpha = 1f - pullDown.expandFraction }
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 1f to Color.Transparent)),
        )
        content()
    }
}

private val COLLAPSED_BANNER = 200.dp
private val BELOW_CLOSED = 80.dp
private val BELOW_OPEN = 180.dp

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
    val hasBar = progress != null && total > 0
    // The bar is tucked away until you tap "Watched up to…".
    var showBar by rememberSaveable { mutableStateOf(false) }
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = hasBar) { showBar = !showBar },
                ) {
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(
                            text = progress?.let { "Watched up to ${it.label}" } ?: "Which episode are you on?",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (progress != null && total > 0) {
                            Text(
                                text = "${progress.watchedCount(seasons).coerceAtMost(total)} of $total episodes",
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalContentColor.current.copy(alpha = 0.75f),
                            )
                        }
                    }
                    if (hasBar) {
                        Icon(
                            imageVector = if (showBar) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (showBar) "Hide progress" else "Show progress",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                // The picker needs the season list, which arrives with the details.
                TextButton(onClick = onPick, enabled = seasons.isNotEmpty()) { Text(if (progress == null) "Set" else "Change") }
                if (progress == null || !progress.isLast(seasons)) {
                    FilledIconButton(onClick = onNext) { Icon(Icons.Outlined.Add, contentDescription = "Watched next episode") }
                }
            }
            AnimatedVisibility(visible = hasBar && showBar) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    SeasonProgressBar(seasons, progress)
                }
            }
            if (progress != null && progress.isLast(seasons)) {
                TextButton(onClick = onFinished, modifier = Modifier.padding(top = 4.dp)) {
                    Text("That's the last episode. Mark as watched")
                }
            }
        }
    }
}

/**
 * One segment per season, sized by its episode count and filled as far as you've watched in it,
 * with the season numbers underneath when there's room.
 */
@Composable
private fun SeasonProgressBar(seasons: List<SeasonInfo>, progress: EpisodeProgress?) {
    val filled = MaterialTheme.colorScheme.primary
    val track = LocalContentColor.current.copy(alpha = 0.15f)
    val total = seasons.sumOf { it.episodeCount }.toFloat()
    fun watchedIn(s: SeasonInfo): Int = when {
        progress == null -> 0
        s.number < progress.season -> s.episodeCount
        s.number == progress.season -> progress.episode.coerceAtMost(s.episodeCount)
        else -> 0
    }
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        val gap = if (seasons.size > 1) 3.dp.toPx() else 0f
        val usable = size.width - gap * (seasons.size - 1)
        val radius = CornerRadius(size.height / 2)
        var x = 0f
        seasons.forEach { s ->
            val width = usable * s.episodeCount / total
            drawRoundRect(track, Offset(x, 0f), Size(width, size.height), radius)
            val watched = watchedIn(s)
            if (watched > 0) {
                drawRoundRect(filled, Offset(x, 0f), Size(width * watched / s.episodeCount, size.height), radius)
            }
            x += width + gap
        }
    }
    if (seasons.size in 2..12) {
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            seasons.forEach { s ->
                Text(
                    text = "S${s.number}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (watchedIn(s) > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(s.episodeCount.toFloat()),
                )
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

/**
 * Each site's score in its own Material 3 outlined card, side by side: the number big, the site under it.
 * IMDb's card opens the title on IMDb.
 */
@Composable
private fun RatingCards(ratings: List<ExternalRating>, onOpen: (String) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        ratings.forEach { rating ->
            OutlinedCard(
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.large)
                    .clickable(enabled = rating.url != null) { rating.url?.let(onOpen) },
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(
                        text = when (rating.source) {
                            "IMDb" -> "${rating.value}/10"
                            "Metacritic" -> "${rating.value}/100"
                            else -> rating.value
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = ratingTint(rating),
                        maxLines = 1,
                    )
                    Text(
                        text = rating.source,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The same green / yellow / red as Shelf's own rating, read off each site's scale. */
@Composable
private fun ratingTint(rating: ExternalRating): Color {
    val outOfTen = when (rating.source) {
        "IMDb" -> rating.value.toDoubleOrNull()
        "Rotten Tomatoes" -> rating.value.removeSuffix("%").toDoubleOrNull()?.div(10)
        "Metacritic" -> rating.value.toDoubleOrNull()?.div(10)
        else -> null
    }
    return outOfTen?.let { ratingColor(it) } ?: MaterialTheme.colorScheme.onSurface
}

/** "Finished · 12 Oct 2026", tap to pick the real date (Material 3 date picker). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinishedOn(millis: Long, onPick: (Long) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(top = 4.dp, end = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { picking = true }
            .padding(vertical = 8.dp),
    ) {
        Icon(Icons.Outlined.Event, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text("Finished", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    if (picking) {
        // The picker works in UTC midnights; the chosen day is stored as noon local time, so it never
        // slips to the day before or after in the history.
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis()
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { utc ->
                        val day = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                        onPick(day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
                    }
                    picking = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(state = state, title = { Text("When did you finish it?", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) }) }
    }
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

/** Genres as small tonal chips (Material 3's secondary container). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenreChips(genres: List<String>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        genres.forEach { genre ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Text(genre, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
}

/**
 * A game's platforms as small chips: the family's icon (PlayStation, Xbox, Switch, Windows, Apple,
 * Android, Linux) and a short name, so "PS5" and "PS4" share the PlayStation mark. Platforms outside
 * those families show just their name.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlatformLogos(platforms: List<PlatformRef>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        platforms.forEach { platform ->
            val (icon, label) = platformChip(platform)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                if (icon != null) {
                    Icon(
                        painter = painterResource(icon),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/** The family icon (if it has one) and the short name to show for a platform. */
private fun platformChip(platform: PlatformRef): Pair<Int?, String> {
    val name = (platform.name ?: platform.label).lowercase()
    return when {
        name.startsWith("playstation") -> R.drawable.ic_platform_playstation to playStationLabel(name, platform.label)
        name.startsWith("xbox") -> R.drawable.ic_platform_xbox to when {
            "series" in name -> "Series X|S"
            "one" in name -> "One"
            "360" in name -> "360"
            else -> "Xbox"
        }
        name.startsWith("nintendo switch") -> R.drawable.ic_platform_nintendoswitch to
            (if ("2" in name) "Switch 2" else "Switch")
        "windows" in name || name == "pc" -> R.drawable.ic_platform_windows to "PC"
        name == "mac" || name.startsWith("macos") -> R.drawable.ic_platform_apple to "Mac"
        name == "ios" || name.startsWith("ipad") -> R.drawable.ic_platform_apple to "iOS"
        name.startsWith("android") -> R.drawable.ic_platform_android to "Android"
        name.startsWith("linux") -> R.drawable.ic_platform_linux to "Linux"
        else -> null to platform.label
    }
}

private fun playStationLabel(name: String, abbreviation: String): String = when {
    "portable" in name -> "PSP"
    "vita" in name -> "Vita"
    "vr" in name -> abbreviation
    else -> name.firstOrNull { it.isDigit() }?.let { "PS$it" } ?: "PS1"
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
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(person.name.take(1), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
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
