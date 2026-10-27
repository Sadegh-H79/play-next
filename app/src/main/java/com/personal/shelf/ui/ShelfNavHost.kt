package com.personal.shelf.ui

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.PersonSource
import com.personal.shelf.ui.collections.AddToCollectionScreen
import com.personal.shelf.ui.collections.CollectionDetailScreen
import com.personal.shelf.ui.collections.CollectionsScreen
import com.personal.shelf.ui.detail.DetailScreen
import com.personal.shelf.ui.discover.DiscoverScreen
import com.personal.shelf.ui.discover.SearchRequest
import com.personal.shelf.ui.library.LibraryScreen
import com.personal.shelf.ui.person.PersonScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private object Routes {
    const val LIBRARY = "library"
    const val DISCOVER = "discover"
    const val COLLECTIONS = "collections"
    const val DETAIL = "detail/{type}/{id}"
    const val PERSON = "person/{source}/{id}"
    const val COLLECTION = "collection/{id}"
    const val ADD_TO_COLLECTION = "collection/{id}/add"

    fun detail(type: MediaType, id: String) = "detail/${type.name}/${Uri.encode(id)}"
    fun person(source: PersonSource, id: String) = "person/${source.name}/${Uri.encode(id)}"
    fun collection(id: Long) = "collection/$id"
    fun addToCollection(id: Long) = "collection/$id/add"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

// Search lives at the bottom of Discover now, so there are three tabs.
private val tabs = listOf(
    Tab(Routes.LIBRARY, "Library", Icons.Outlined.VideoLibrary, Icons.Filled.VideoLibrary),
    Tab(Routes.DISCOVER, "Discover", Icons.Outlined.Explore, Icons.Filled.Explore),
    Tab(Routes.COLLECTIONS, "Collections", Icons.Outlined.CollectionsBookmark, Icons.Filled.CollectionsBookmark),
)
private val tabRoutes = tabs.map { it.route }.toSet()

private fun NavHostController.switchTab(target: String) = navigate(target) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Pops every page opened on top of the current tab, back to the tab itself. */
private fun NavHostController.backToTab() {
    while (currentDestination?.route !in tabRoutes && popBackStack()) Unit
}

/**
 * @param openItemId  "MOVIE:603"-style key to open on launch (from a notification or the widget).
 * @param sharedQuery text shared to the app from another app, opened as a search.
 */
@Composable
fun ShelfNavHost(openItemId: String?, sharedQuery: String?) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    // Snapshots of the tabs, taken as you leave one, so a page being dragged down can show the tab it
    // will return to behind it (blurred, sharpening as the page slides away). Each tab records its
    // drawing into a layer; leaving the tab turns that layer into a bitmap.
    val scope = rememberCoroutineScope()
    val tabLayers = tabs.associate { it.route to rememberGraphicsLayer() }
    val snapshots = remember { mutableStateMapOf<String, ImageBitmap>() }
    var stackTab by remember { mutableStateOf(Routes.LIBRARY) }
    LaunchedEffect(currentRoute) { if (currentRoute in tabRoutes) stackTab = currentRoute!! }
    val pageDrag = remember { mutableFloatStateOf(0f) }
    /** Runs [go] (a navigation) after snapshotting the current tab, if a tab is what's being left. */
    fun leaveTab(go: () -> Unit) {
        val route = currentRoute
        val layer = tabLayers[route]
        if (route == null || layer == null) return go()
        scope.launch {
            runCatching { layer.toImageBitmap() }.onSuccess { snapshots[route] = it }
            go()
        }
    }

    val openItem: (MediaType, String) -> Unit = { type, id -> leaveTab { nav.navigate(Routes.detail(type, id)) } }

    // Tapping the tab you're already on scrolls that tab back to the top.
    val reselected = remember { MutableSharedFlow<String>(extraBufferCapacity = 1) }
    val libraryReselected = remember { reselected.only(Routes.LIBRARY) }
    val discoverReselected = remember { reselected.only(Routes.DISCOVER) }
    val collectionsReselected = remember { reselected.only(Routes.COLLECTIONS) }

    var searchRequest by remember { mutableStateOf<SearchRequest?>(null) }
    val startSearch: (String?) -> Unit = { query ->
        searchRequest = SearchRequest(query)
        nav.switchTab(Routes.DISCOVER)
    }

    LaunchedEffect(openItemId) {
        val parts = openItemId?.split(":", limit = 2)
        if (parts != null && parts.size == 2) {
            runCatching { MediaType.valueOf(parts[0]) }.getOrNull()?.let { nav.navigate(Routes.detail(it, parts[1])) }
        }
    }
    LaunchedEffect(sharedQuery) {
        if (!sharedQuery.isNullOrBlank()) startSearch(sharedQuery)
    }

    Scaffold(
        bottomBar = {
            if (currentRoute in tabRoutes) {
                ShelfTabBar(currentRoute) { tab ->
                    if (currentRoute == tab.route) reselected.tryEmit(tab.route) else nav.switchTab(tab.route)
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        // Consuming the tab bar's height lets screens add only the keyboard's extra height.
        Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
            // Behind every page: the tab this stack of pages belongs to, only visible while a page is
            // being dragged down. Its blur fades from strong to none as the page slides away.
            snapshots[stackTab]?.let { snapshot ->
                Image(
                    bitmap = snapshot,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val progress = pageDrag.floatValue
                            alpha = if (progress > 0f) 1f else 0f
                            val radius = BEHIND_BLUR.toPx() * (1f - progress)
                            renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Clamp) else null
                        },
                )
            }
            CompositionLocalProvider(LocalPageDrag provides pageDrag) {
                NavHost(
                    navController = nav,
                    startDestination = Routes.LIBRARY,
                    modifier = Modifier.fillMaxSize(),
                    // Quicker than the default 0.7 s cross-fade, so switching pages feels snappy.
                    enterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
                    exitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
                ) {
                    composable(Routes.LIBRARY) {
                        RecordedTab(tabLayers.getValue(Routes.LIBRARY)) {
                            LibraryScreen(onOpen = openItem, onSearch = { startSearch(null) }, scrollToTop = libraryReselected)
                        }
                    }
                    composable(Routes.DISCOVER) {
                        RecordedTab(tabLayers.getValue(Routes.DISCOVER)) {
                            DiscoverScreen(
                                onOpen = openItem,
                                scrollToTop = discoverReselected,
                                searchRequest = searchRequest,
                                onSearchRequestHandled = { searchRequest = null },
                            )
                        }
                    }
                    composable(Routes.COLLECTIONS) {
                        RecordedTab(tabLayers.getValue(Routes.COLLECTIONS)) {
                            CollectionsScreen(
                                onOpenCollection = { id -> leaveTab { nav.navigate(Routes.collection(id)) } },
                                scrollToTop = collectionsReselected,
                            )
                        }
                    }
                    composable(Routes.DETAIL) { entry ->
                        val type = runCatching { MediaType.valueOf(entry.arguments?.getString("type").orEmpty()) }
                            .getOrDefault(MediaType.MOVIE)
                        DetailScreen(
                            type = type,
                            id = entry.arguments?.getString("id").orEmpty(),
                            onBack = { nav.popBackStack() },
                            onExit = { nav.backToTab() },
                            onOpen = openItem,
                            onPerson = { source, id -> nav.navigate(Routes.person(source, id)) },
                        )
                    }
                    composable(Routes.PERSON) { entry ->
                        val source = runCatching { PersonSource.valueOf(entry.arguments?.getString("source").orEmpty()) }
                            .getOrDefault(PersonSource.TMDB)
                        PersonScreen(
                            source = source,
                            id = entry.arguments?.getString("id").orEmpty(),
                            onBack = { nav.popBackStack() },
                            onExit = { nav.backToTab() },
                            onOpen = openItem,
                        )
                    }
                    composable(
                        Routes.COLLECTION,
                        arguments = listOf(navArgument("id") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("id") ?: 0L
                        CollectionDetailScreen(
                            id = id,
                            onBack = { nav.popBackStack() },
                            onOpen = openItem,
                            onAdd = { nav.navigate(Routes.addToCollection(id)) },
                        )
                    }
                    composable(
                        Routes.ADD_TO_COLLECTION,
                        arguments = listOf(navArgument("id") { type = NavType.LongType }),
                    ) { entry ->
                        AddToCollectionScreen(
                            collectionId = entry.arguments?.getLong("id") ?: 0L,
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
    }
            }
        }
}

private fun Flow<String>.only(route: String): Flow<Unit> = filter { it == route }.map { }
private const val PAGE_FADE_MS = 200
private val BEHIND_BLUR = 24.dp

/** Draws a tab normally while also recording its drawing into [layer], so it can be snapshotted. */
@Composable
private fun RecordedTab(layer: GraphicsLayer, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            },
    ) { content() }
}

/**
 * An iOS-style tab bar, as in Sequel: a hairline on top, small icons with tiny labels, the current tab
 * white (filled icon) and the others grey, and no highlight pill.
 */
@Composable
private fun ShelfTabBar(currentRoute: String?, onTab: (Tab) -> Unit) {
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(54.dp),
        ) {
            tabs.forEach { tab ->
                val selected = currentRoute == tab.route
                val tint = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        // No ripple: iOS tab bars just switch.
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onTab(tab) },
                ) {
                    Icon(
                        if (selected) tab.selectedIcon else tab.icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(25.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(tab.label, style = MaterialTheme.typography.labelSmall, color = tint)
                }
            }
        }
    }
}
