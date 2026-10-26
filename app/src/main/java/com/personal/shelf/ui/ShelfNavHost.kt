package com.personal.shelf.ui

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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

private data class Tab(val route: String, val label: String, val icon: ImageVector)

// Search lives at the bottom of Discover now, so there are three tabs.
private val tabs = listOf(
    Tab(Routes.LIBRARY, "Library", Icons.Outlined.VideoLibrary),
    Tab(Routes.DISCOVER, "Discover", Icons.Outlined.Explore),
    Tab(Routes.COLLECTIONS, "Collections", Icons.Outlined.CollectionsBookmark),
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

    val openItem: (MediaType, String) -> Unit = { type, id -> nav.navigate(Routes.detail(type, id)) }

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
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute == tab.route) reselected.tryEmit(tab.route) else nav.switchTab(tab.route)
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.LIBRARY,
            // Consuming the tab bar's height lets screens add only the keyboard's extra height.
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            // Quicker than the default 0.7 s cross-fade, so switching pages feels snappy.
            enterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
            exitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
        ) {
            composable(Routes.LIBRARY) {
                LibraryScreen(onOpen = openItem, onSearch = { startSearch(null) }, scrollToTop = libraryReselected)
            }
            composable(Routes.DISCOVER) {
                DiscoverScreen(
                    onOpen = openItem,
                    scrollToTop = discoverReselected,
                    searchRequest = searchRequest,
                    onSearchRequestHandled = { searchRequest = null },
                )
            }
            composable(Routes.COLLECTIONS) {
                CollectionsScreen(
                    onOpenCollection = { nav.navigate(Routes.collection(it)) },
                    scrollToTop = collectionsReselected,
                )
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

private fun Flow<String>.only(route: String): Flow<Unit> = filter { it == route }.map { }
private const val PAGE_FADE_MS = 200
