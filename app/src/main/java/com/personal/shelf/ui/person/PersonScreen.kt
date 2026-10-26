package com.personal.shelf.ui.person

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.personal.shelf.data.MediaRepository
import com.personal.shelf.model.Loadable
import com.personal.shelf.model.MediaSummary
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.PersonDetail
import com.personal.shelf.model.PersonSource
import com.personal.shelf.ui.LoadingBox
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.PosterCard
import com.personal.shelf.ui.appViewModel
import com.personal.shelf.ui.pullDownPage
import com.personal.shelf.ui.rememberPullDownState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PersonViewModel(
    private val source: PersonSource,
    private val id: String,
    private val media: MediaRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<Loadable<PersonDetail>>(Loadable.Loading)
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            // Show the copy from the last visit straight away, then refresh it.
            if (_state.value !is Loadable.Loaded) {
                _state.value = media.cachedPerson(source, id)?.let { Loadable.Loaded(it.newestFirst()) } ?: Loadable.Loading
            }
            runCatching { media.person(source, id) }
                .onSuccess { _state.value = Loadable.Loaded(it.newestFirst()) }
                .onFailure { e ->
                    if (_state.value !is Loadable.Loaded) _state.value = Loadable.Failed(e.message ?: "Couldn't load.")
                }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonScreen(
    source: PersonSource,
    id: String,
    onBack: () -> Unit,
    /** Closes every page opened on top of the tab (the pull-down gesture). */
    onExit: () -> Unit,
    onOpen: (MediaType, String) -> Unit,
) {
    val vm = appViewModel { PersonViewModel(source, id, it.media) }
    val state by vm.state.collectAsStateWithLifecycle()
    val title = (state as? Loadable.Loaded)?.value?.name.orEmpty()

    // Pull down at the top to slide the page away, back to the tab it was opened from.
    val grid = rememberLazyGridState()
    val pullDown = rememberPullDownState(
        isAtTop = { grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset == 0 },
        onExit = onExit,
    )

    Scaffold(
        modifier = Modifier.pullDownPage(pullDown),
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        when (val s = state) {
            Loadable.Loading -> LoadingBox(Modifier.padding(padding))
            is Loadable.Failed -> MessageBox(s.message, Modifier.padding(padding), "Retry", vm::load)
            is Loadable.Loaded -> {
                val person = s.value
                LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Adaptive(108.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .padding(padding)
                        .nestedScroll(pullDown.connection)
                        .fillMaxSize(),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        var expanded by remember { mutableStateOf(false) }
                        // Companies get their logo uncropped on a light tile; people get a round photo.
                        val isCompany = source == PersonSource.IGDB_COMPANY
                        Row {
                            Box(
                                Modifier
                                    .size(96.dp)
                                    .clip(if (isCompany) RoundedCornerShape(16.dp) else CircleShape)
                                    .background(
                                        if (isCompany && person.photoUrl != null) Color.White
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (person.photoUrl == null) {
                                    Text(person.name.take(1), style = MaterialTheme.typography.headlineMedium)
                                } else {
                                    AsyncImage(
                                        model = person.photoUrl,
                                        contentDescription = person.name,
                                        contentScale = if (isCompany) ContentScale.Fit else ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().padding(if (isCompany) 10.dp else 0.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(16.dp))
                            Column {
                                Text(person.name, style = MaterialTheme.typography.titleLarge)
                                person.bio?.let { bio ->
                                    Text(
                                        text = bio,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = if (expanded) Int.MAX_VALUE else 5,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable { expanded = !expanded },
                                    )
                                }
                            }
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(person.worksTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    items(person.works, key = { it.key }) { work ->
                        PosterCard(
                            title = work.title,
                            subtitle = listOfNotNull(work.type.label, work.year)
                                .joinToString(" · "),
                            posterUrl = work.posterUrl,
                            onClick = { onOpen(work.type, work.sourceId) },
                        )
                    }
                }
            }
        }
    }
}

/** Works by release date, newest (and upcoming) first; titles without a date go last. */
private fun PersonDetail.newestFirst(): PersonDetail =
    copy(works = works.sortedWith(compareBy<MediaSummary> { it.releaseDate == null && it.year == null }
        .thenByDescending { it.releaseDate ?: it.year }))
