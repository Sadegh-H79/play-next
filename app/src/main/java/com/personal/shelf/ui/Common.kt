package com.personal.shelf.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.personal.shelf.AppContainer
import com.personal.shelf.appContainer
import com.personal.shelf.model.MediaSummary
import kotlin.math.roundToInt

/** Creates a ViewModel scoped to the current screen, with access to the app container. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (AppContainer) -> VM): VM {
    val container = LocalContext.current.appContainer
    return viewModel(initializer = { create(container) })
}

@Composable
fun Poster(url: String?, title: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(PosterShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(8.dp),
        )
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    title: String,
    subtitle: String?,
    posterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    /** Your own 1–5 star rating, drawn in gold after the subtitle. */
    stars: Int? = null,
) {
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Poster(posterUrl, title, Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank() || stars != null) {
            Text(
                text = buildAnnotatedString {
                    append(subtitle.orEmpty())
                    if (stars != null) {
                        if (!subtitle.isNullOrBlank()) append(" · ")
                        withStyle(SpanStyle(color = StarGold)) { append("★".repeat(stars)) }
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The star next to ratings. */
val StarGold = Color(0xFFFFC107)

/** A 0–10 rating's colour: green from 7, yellow from 4.5, red below. */
fun ratingColor(rating: Double): Color = when {
    rating >= 7.0 -> Color(0xFF4CAF50)
    rating >= 4.5 -> Color(0xFFFFC107)
    else -> Color(0xFFE53935)
}

/**
 * Width of a poster in a horizontal row, chosen so a whole number of posters (at least 3) fits the
 * screen, with nothing cut off at the right edge.
 */
@Composable
fun rowPosterWidth(): Dp {
    val screen = LocalConfiguration.current.screenWidthDp
    return remember(screen) {
        // Each poster plus the gap after it takes an equal share of the width right of the left margin,
        // so the last whole poster ends one gap from the edge and the next one starts exactly at the
        // edge: no sliver of it peeking in.
        val available = screen - ROW_PADDING
        val count = (available / (118f + ROW_GAP)).roundToInt().coerceAtLeast(3)
        (available / count - ROW_GAP).dp
    }
}

private const val ROW_PADDING = 16f
private const val ROW_GAP = 12f

/** A bold section heading, like Sequel's (20-point bold, iOS's "title 3"). */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, horizontalPadding: Dp = 16.dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier.padding(horizontal = horizontalPadding, vertical = 8.dp),
    )
}

@Composable
fun MediaRow(
    title: String,
    items: List<MediaSummary>,
    onOpen: (MediaSummary) -> Unit,
    showType: Boolean = false,
) {
    val width = rowPosterWidth()
    Column {
        SectionTitle(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = ROW_PADDING.dp),
            horizontalArrangement = Arrangement.spacedBy(ROW_GAP.dp),
        ) {
            items(items, key = { it.key }) { item ->
                PosterCard(
                    title = item.title,
                    subtitle = if (showType) listOfNotNull(item.type.label, item.year).joinToString(" · ") else item.year,
                    posterUrl = item.posterUrl,
                    onClick = { onOpen(item) },
                    modifier = Modifier.width(width),
                )
            }
        }
    }
}

/** A gently pulsing grey block that stands in for content that is still loading. */
@Composable
fun Placeholder(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(10.dp)) {
    val alpha = rememberInfiniteTransition(label = "placeholder").animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "alpha",
    )
    Box(
        modifier
            // Read only while drawing, so the pulse redraws the block without recomposing it.
            .graphicsLayer { this.alpha = alpha.value }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
    )
}

/** Same size as a [MediaRow], shown while that row loads. */
@Composable
fun PlaceholderRow(title: String?) {
    val width = rowPosterWidth()
    Column {
        if (title != null) {
            SectionTitle(title)
        } else {
            Placeholder(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).width(140.dp).height(18.dp))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(ROW_GAP.dp),
            modifier = Modifier.padding(horizontal = ROW_PADDING.dp),
        ) {
            repeat(4) {
                Column(Modifier.width(width)) {
                    Placeholder(Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                    Spacer(Modifier.height(6.dp))
                    Placeholder(Modifier.fillMaxWidth(0.8f).height(14.dp), RoundedCornerShape(4.dp))
                }
            }
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun MessageBox(message: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(16.dp))
                Button(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

// ---- Scroll to top (tapping the tab you're already on) ----

/** Scrolls back to the top in [durationMillis], however far down the list is. */
suspend fun LazyListState.scrollToTop(durationMillis: Int = SCROLL_TOP_MILLIS) {
    // Very long jumps would make the list build hundreds of rows in a few frames; skip most of them.
    if (firstVisibleItemIndex > FAR_ITEMS) scrollToItem(FAR_ITEMS)
    scrollToTopIn(durationMillis) {
        val visible = layoutInfo.visibleItemsInfo
        val average = if (visible.isEmpty()) 0f else visible.sumOf { it.size }.toFloat() / visible.size
        firstVisibleItemIndex * (average + layoutInfo.mainAxisItemSpacing) + firstVisibleItemScrollOffset
    }
    scrollToItem(0)
}

suspend fun LazyGridState.scrollToTop(durationMillis: Int = SCROLL_TOP_MILLIS) {
    if (firstVisibleItemIndex > FAR_ITEMS) scrollToItem(FAR_ITEMS)
    scrollToTopIn(durationMillis) {
        val visible = layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) return@scrollToTopIn 0f
        // Items per row and row height, measured from what's on screen.
        val perRow = visible.groupingBy { it.offset.y }.eachCount().values.max()
        val rowHeight = visible.maxOf { it.size.height } + layoutInfo.mainAxisItemSpacing
        firstVisibleItemIndex.toFloat() / perRow * rowHeight + firstVisibleItemScrollOffset
    }
    scrollToItem(0)
}

/**
 * Each frame scrolls by the share of the remaining distance that the eased timeline says is due,
 * re-measuring as it goes, so it always lands on the top exactly when the time is up.
 */
private suspend fun ScrollableState.scrollToTopIn(durationMillis: Int, remaining: () -> Float) {
    scroll {
        val start = withFrameNanos { it }
        var done = 0f
        while (true) {
            val now = withFrameNanos { it }
            val t = ((now - start) / 1_000_000f / durationMillis).coerceAtMost(1f)
            val eased = FastOutSlowInEasing.transform(t)
            val left = remaining()
            if (left <= 0f) break
            scrollBy(-(if (t >= 1f) left else left * (eased - done) / (1f - done)))
            done = eased
            if (t >= 1f) break
        }
    }
}

private const val SCROLL_TOP_MILLIS = 450
private const val FAR_ITEMS = 30
