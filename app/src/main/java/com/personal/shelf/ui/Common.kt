package com.personal.shelf.ui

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
            .clip(RoundedCornerShape(10.dp))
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
            style = MaterialTheme.typography.labelLarge,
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
 * Width of a poster in a horizontal row, chosen so a whole number of posters (at least 3) fills the
 * screen exactly instead of the last one being cut off at the right edge.
 */
@Composable
fun rowPosterWidth(): Dp {
    val screen = LocalConfiguration.current.screenWidthDp
    return remember(screen) {
        val available = screen - 2 * ROW_PADDING
        val count = ((available + ROW_GAP) / (118f + ROW_GAP)).roundToInt().coerceAtLeast(3)
        ((available - ROW_GAP * (count - 1)) / count).dp
    }
}

private const val ROW_PADDING = 16f
private const val ROW_GAP = 12f

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, horizontalPadding: Dp = 16.dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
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
    val alpha by rememberInfiniteTransition(label = "placeholder").animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "alpha",
    )
    Box(
        modifier
            .graphicsLayer { this.alpha = alpha }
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
