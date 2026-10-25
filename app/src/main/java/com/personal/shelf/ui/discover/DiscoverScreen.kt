package com.personal.shelf.ui.discover

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.personal.shelf.data.MediaRepository
import com.personal.shelf.model.DiscoverSection
import com.personal.shelf.model.Loadable
import com.personal.shelf.model.MediaType
import com.personal.shelf.ui.LoadingBox
import com.personal.shelf.ui.MediaRow
import com.personal.shelf.ui.MessageBox
import com.personal.shelf.ui.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DiscoverViewModel(private val media: MediaRepository) : ViewModel() {
    private val _state = MutableStateFlow<Loadable<List<DiscoverSection>>>(Loadable.Loading)
    val state = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            _state.value = Loadable.Loading
            val sections = media.discover()
            _state.value = if (sections.isEmpty()) {
                Loadable.Failed("Couldn't load anything to discover. Check your connection and the API keys in local.properties.")
            } else {
                Loadable.Loaded(sections)
            }
        }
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
        when (val s = state) {
            Loadable.Loading -> LoadingBox(Modifier.padding(padding))
            is Loadable.Failed -> MessageBox(s.message, Modifier.padding(padding), "Retry", vm::refresh)
            is Loadable.Loaded -> LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            ) {
                items(s.value, key = { it.title }) { section ->
                    MediaRow(section.title, section.items, onOpen = { onOpen(it.type, it.sourceId) }, showType = section.items.map { it.type }.distinct().size > 1)
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}
