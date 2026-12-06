package com.personal.shelf.ui.detail

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * The title as Sequel shows it: plain text first, then, once the title's own logo (its wordmark from
 * TMDB or IGDB) has downloaded, a cross-fade to that logo. With no logo, or one that would be hard to
 * see on this page's background (a white logo in light mode, say), the text simply stays.
 */
@Composable
fun TitleTreatment(title: String, logoUrl: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val background = MaterialTheme.colorScheme.surface.toArgb()
    var logo by remember(logoUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(logoUrl, background) {
        logo = logoUrl?.let { loadReadableLogo(context, it, background) }
    }
    AnimatedContent(
        targetState = logo,
        transitionSpec = {
            (fadeIn(tween(350, delayMillis = 90)) + scaleIn(tween(350, delayMillis = 90), initialScale = 0.94f))
                .togetherWith(fadeOut(tween(150)))
        },
        contentAlignment = Alignment.BottomStart,
        label = "title",
        modifier = modifier,
    ) { bitmap ->
        if (bitmap == null) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Image(
                bitmap = bitmap,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = LOGO_MAX_HEIGHT)
                    .padding(bottom = 6.dp),
            )
        }
    }
}

private val LOGO_MAX_HEIGHT = 64.dp

/** Remembered per URL for this launch, so reopening a page shows its logo without a second check. */
private val checked = HashMap<String, Bitmap?>()

private suspend fun loadReadableLogo(context: Context, url: String, background: Int): ImageBitmap? {
    val key = "$url|$background"
    synchronized(checked) { if (checked.containsKey(key)) return checked[key]?.asImageBitmap() }
    val request = ImageRequest.Builder(context)
        .data(url)
        .allowHardware(false) // Its pixels are read below to check it stands out from the background.
        .build()
    // A failed download isn't remembered, so the next visit tries again.
    val result = context.imageLoader.execute(request) as? SuccessResult ?: return null
    val bitmap = withContext(Dispatchers.Default) {
        result.drawable.toBitmap().takeIf { readable(it, background) }
    }
    synchronized(checked) { checked[key] = bitmap }
    return bitmap?.asImageBitmap()
}

/**
 * Whether the logo's visible pixels are, on average, far enough in brightness from the background.
 * Colourful logos pass on both light and dark pages; an all-white one fails on a light page.
 */
private fun readable(bitmap: Bitmap, background: Int): Boolean {
    val step = max(1, max(bitmap.width, bitmap.height) / 160)
    var sum = 0.0
    var weight = 0.0
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val argb = bitmap.getPixel(x, y)
            val alpha = (argb ushr 24) / 255.0
            if (alpha > 0.5) {
                sum += luminanceOf(argb) * alpha
                weight += alpha
            }
            x += step
        }
        y += step
    }
    if (weight == 0.0) return false
    val logo = sum / weight
    val bg = luminanceOf(background)
    val contrast = (max(logo, bg) + 0.05) / (min(logo, bg) + 0.05)
    return contrast >= 2.0
}

/** WCAG relative luminance of an sRGB colour (0 = black, 1 = white). */
private fun luminanceOf(argb: Int): Double {
    fun channel(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)
}
