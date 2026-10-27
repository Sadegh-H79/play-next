package com.personal.shelf.ui.detail

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/*
 * Material You on the details page.
 *
 * Material You builds a whole colour scheme from one "seed" colour: five tonal palettes (primary,
 * secondary, tertiary, neutral, neutral variant), each a single hue at a set chroma, sampled at fixed
 * lightness "tones" (0 = black … 100 = white). Android 12+ takes the seed from the wallpaper. Here it
 * comes from the title's poster instead, so every details page wears its own colours (Google's own apps
 * do this for album art and films). The wallpaper scheme is the fallback while the poster loads, or when
 * the poster is black and white.
 *
 * Tones are CIE L* lightness, the same scale Material's HCT colour space uses for tone; hue and chroma
 * come from CIELAB's LCh, which is close to HCT's and needs no extra library.
 */

/** The details page's theme: the colour scheme from [posterUrl], Material 3's type scale and shapes. */
@Composable
fun MaterialYouTheme(posterUrl: String?, content: @Composable () -> Unit) {
    val target = rememberPosterScheme(posterUrl)
    MaterialTheme(
        colorScheme = animateColorScheme(target),
        typography = MaterialYouTypography,
        shapes = MaterialYouShapes,
        content = content,
    )
}

private val MaterialYouTypography = Typography()
private val MaterialYouShapes = Shapes()

/** A seed colour as hue (degrees) and chroma in CIELAB's LCh. */
private data class Seed(val hue: Double, val chroma: Double)

/** Seeds already worked out this session, so coming back to a page shows its colours at once. */
private val seeds = LruCache<String, Seed>(200)

@Composable
private fun rememberPosterScheme(posterUrl: String?): ColorScheme {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    var seed by remember(posterUrl) { mutableStateOf(posterUrl?.let { seeds.get(it) }) }
    LaunchedEffect(posterUrl) {
        if (posterUrl != null && seed == null) seed = loadSeed(context, posterUrl)
    }
    return remember(seed, dark) { seed?.let { schemeFor(it, dark) } ?: fallbackScheme(context, dark) }
}

/** Fades from one scheme to the next (the wallpaper's to the poster's) instead of snapping. */
@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        from = lerp(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(450))
    }
    val t = progress.value
    return if (t >= 1f) to else lerp(from, to, t)
}

private fun fallbackScheme(context: Context, dark: Boolean): ColorScheme = when {
    Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(context)
    Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(context)
    else -> schemeFor(DEFAULT_SEED, dark)
}

/** Material's baseline purple, for phones older than Android 12 (no wallpaper colours). */
private val DEFAULT_SEED = Seed(hue = 300.0, chroma = 40.0)

// ---- Seed from a poster ----

private suspend fun loadSeed(context: Context, url: String): Seed? = withContext(Dispatchers.Default) {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(96) // A thumbnail is plenty to find the main colour.
        .allowHardware(false) // Hardware bitmaps can't be read pixel by pixel.
        .build()
    val result = context.imageLoader.execute(request) as? SuccessResult ?: return@withContext null
    seedOf(result.drawable.toBitmap())?.also { seeds.put(url, it) }
}

/**
 * The poster's most prominent colourful hue: pixels are sorted into 24 hue buckets weighted by how
 * colourful they are, so a small bright area can beat a large dull one (as Material's own scoring
 * does), while greys, near-blacks and near-whites don't count at all.
 */
private fun seedOf(bitmap: Bitmap): Seed? {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val weight = DoubleArray(BUCKETS)
    val sumA = DoubleArray(BUCKETS)
    val sumB = DoubleArray(BUCKETS)
    for (argb in pixels) {
        if (argb ushr 24 < 200) continue
        val lab = labOf(argb)
        val chroma = hypot(lab[1], lab[2])
        if (chroma < 12 || lab[0] < 15 || lab[0] > 92) continue
        val hue = (Math.toDegrees(atan2(lab[2], lab[1])) + 360) % 360
        val bucket = (hue / (360.0 / BUCKETS)).toInt().coerceIn(0, BUCKETS - 1)
        weight[bucket] += chroma
        sumA[bucket] += lab[1] * chroma
        sumB[bucket] += lab[2] * chroma
    }
    // Neighbouring buckets count a little too, so a hue split across a boundary isn't penalised.
    val smoothed = DoubleArray(BUCKETS) { i ->
        weight[i] + 0.5 * (weight[(i + 1) % BUCKETS] + weight[(i + BUCKETS - 1) % BUCKETS])
    }
    val best = smoothed.indices.maxByOrNull { smoothed[it] } ?: return null
    // Too little colour to call it (a black-and-white poster): let the wallpaper scheme stay.
    if (weight[best] < pixels.size * 2.0) return null
    val a = sumA[best] / weight[best]
    val b = sumB[best] / weight[best]
    return Seed(hue = (Math.toDegrees(atan2(b, a)) + 360) % 360, chroma = hypot(a, b))
}

private const val BUCKETS = 24

// ---- Scheme from a seed ----

private class Palette(val hue: Double, val chroma: Double) {
    fun tone(tone: Int): Color = colorOf(hue, chroma, tone.toDouble())
}

/** The Material 3 colour roles, each a palette at the tone the spec gives it (dark and light). */
private fun schemeFor(seed: Seed, dark: Boolean): ColorScheme {
    val p = Palette(seed.hue, seed.chroma.coerceIn(30.0, 56.0))
    val s = Palette(seed.hue, 14.0)
    val t = Palette((seed.hue + 60) % 360, 26.0)
    val n = Palette(seed.hue, 4.0)
    val v = Palette(seed.hue, 9.0)
    val e = Palette(25.0, 70.0)
    return if (dark) {
        androidx.compose.material3.darkColorScheme(
            primary = p.tone(80), onPrimary = p.tone(20), primaryContainer = p.tone(30), onPrimaryContainer = p.tone(90),
            inversePrimary = p.tone(40), surfaceTint = p.tone(80),
            secondary = s.tone(80), onSecondary = s.tone(20), secondaryContainer = s.tone(30), onSecondaryContainer = s.tone(90),
            tertiary = t.tone(80), onTertiary = t.tone(20), tertiaryContainer = t.tone(30), onTertiaryContainer = t.tone(90),
            background = n.tone(6), onBackground = n.tone(90), surface = n.tone(6), onSurface = n.tone(90),
            surfaceVariant = v.tone(30), onSurfaceVariant = v.tone(80), outline = v.tone(60), outlineVariant = v.tone(30),
            inverseSurface = n.tone(90), inverseOnSurface = n.tone(20),
            surfaceDim = n.tone(6), surfaceBright = n.tone(24),
            surfaceContainerLowest = n.tone(4), surfaceContainerLow = n.tone(10), surfaceContainer = n.tone(12),
            surfaceContainerHigh = n.tone(17), surfaceContainerHighest = n.tone(22),
            error = e.tone(80), onError = e.tone(20), errorContainer = e.tone(30), onErrorContainer = e.tone(90),
            scrim = Color.Black,
        )
    } else {
        androidx.compose.material3.lightColorScheme(
            primary = p.tone(40), onPrimary = p.tone(100), primaryContainer = p.tone(90), onPrimaryContainer = p.tone(10),
            inversePrimary = p.tone(80), surfaceTint = p.tone(40),
            secondary = s.tone(40), onSecondary = s.tone(100), secondaryContainer = s.tone(90), onSecondaryContainer = s.tone(10),
            tertiary = t.tone(40), onTertiary = t.tone(100), tertiaryContainer = t.tone(90), onTertiaryContainer = t.tone(10),
            background = n.tone(98), onBackground = n.tone(10), surface = n.tone(98), onSurface = n.tone(10),
            surfaceVariant = v.tone(90), onSurfaceVariant = v.tone(30), outline = v.tone(50), outlineVariant = v.tone(80),
            inverseSurface = n.tone(20), inverseOnSurface = n.tone(95),
            surfaceDim = n.tone(87), surfaceBright = n.tone(98),
            surfaceContainerLowest = n.tone(100), surfaceContainerLow = n.tone(96), surfaceContainer = n.tone(94),
            surfaceContainerHigh = n.tone(92), surfaceContainerHighest = n.tone(90),
            error = e.tone(40), onError = e.tone(100), errorContainer = e.tone(90), onErrorContainer = e.tone(10),
            scrim = Color.Black,
        )
    }
}

// ---- Colour maths (sRGB <-> CIELAB, D65) ----

private fun labOf(argb: Int): DoubleArray {
    val r = linear(((argb shr 16) and 0xFF) / 255.0)
    val g = linear(((argb shr 8) and 0xFF) / 255.0)
    val b = linear((argb and 0xFF) / 255.0)
    val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047
    val y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b
    val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883
    val fx = labF(x)
    val fy = labF(y)
    val fz = labF(z)
    return doubleArrayOf(116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))
}

/**
 * The colour with this hue and lightness, as colourful as asked if sRGB can show it, otherwise the most
 * colourful one it can (found by halving the chroma range).
 */
private fun colorOf(hue: Double, chroma: Double, lightness: Double): Color {
    if (lightness <= 0.0) return Color.Black
    if (lightness >= 100.0) return Color.White
    rgbOf(lightness, hue, chroma)?.let { return it }
    var low = 0.0
    var high = chroma
    var best = rgbOf(lightness, hue, 0.0) ?: Color.Gray
    repeat(14) {
        val mid = (low + high) / 2
        val rgb = rgbOf(lightness, hue, mid)
        if (rgb != null) {
            best = rgb
            low = mid
        } else {
            high = mid
        }
    }
    return best
}

/** The sRGB colour for an LCh value, or null if it falls outside what sRGB can show. */
private fun rgbOf(l: Double, hue: Double, chroma: Double): Color? {
    val h = Math.toRadians(hue)
    val fy = (l + 16) / 116
    val fx = fy + chroma * cos(h) / 500
    val fz = fy - chroma * sin(h) / 200
    val x = labFInverse(fx) * 0.95047
    val y = labFInverse(fy)
    val z = labFInverse(fz) * 1.08883
    val r = 3.2404542 * x - 1.5371385 * y - 0.4985314 * z
    val g = -0.9692660 * x + 1.8760108 * y + 0.0415560 * z
    val b = 0.0556434 * x - 0.2040259 * y + 1.0572252 * z
    val range = -1e-4..1.0001
    if (r !in range || g !in range || b !in range) return null
    return Color(gamma(r).toFloat(), gamma(g).toFloat(), gamma(b).toFloat())
}

private fun linear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
private fun gamma(c: Double) = c.coerceIn(0.0, 1.0).let { if (it <= 0.0031308) 12.92 * it else 1.055 * it.pow(1 / 2.4) - 0.055 }
private fun labF(t: Double) = if (t > 216.0 / 24389) cbrt(t) else (24389.0 / 27 * t + 16) / 116
private fun labFInverse(f: Double) = (f * f * f).let { if (it > 216.0 / 24389) it else (116 * f - 16) / (24389.0 / 27) }

// ---- Blending two schemes ----

private fun lerp(a: ColorScheme, b: ColorScheme, t: Float): ColorScheme = a.copy(
    primary = lerp(a.primary, b.primary, t),
    onPrimary = lerp(a.onPrimary, b.onPrimary, t),
    primaryContainer = lerp(a.primaryContainer, b.primaryContainer, t),
    onPrimaryContainer = lerp(a.onPrimaryContainer, b.onPrimaryContainer, t),
    inversePrimary = lerp(a.inversePrimary, b.inversePrimary, t),
    secondary = lerp(a.secondary, b.secondary, t),
    onSecondary = lerp(a.onSecondary, b.onSecondary, t),
    secondaryContainer = lerp(a.secondaryContainer, b.secondaryContainer, t),
    onSecondaryContainer = lerp(a.onSecondaryContainer, b.onSecondaryContainer, t),
    tertiary = lerp(a.tertiary, b.tertiary, t),
    onTertiary = lerp(a.onTertiary, b.onTertiary, t),
    tertiaryContainer = lerp(a.tertiaryContainer, b.tertiaryContainer, t),
    onTertiaryContainer = lerp(a.onTertiaryContainer, b.onTertiaryContainer, t),
    background = lerp(a.background, b.background, t),
    onBackground = lerp(a.onBackground, b.onBackground, t),
    surface = lerp(a.surface, b.surface, t),
    onSurface = lerp(a.onSurface, b.onSurface, t),
    surfaceVariant = lerp(a.surfaceVariant, b.surfaceVariant, t),
    onSurfaceVariant = lerp(a.onSurfaceVariant, b.onSurfaceVariant, t),
    surfaceTint = lerp(a.surfaceTint, b.surfaceTint, t),
    inverseSurface = lerp(a.inverseSurface, b.inverseSurface, t),
    inverseOnSurface = lerp(a.inverseOnSurface, b.inverseOnSurface, t),
    error = lerp(a.error, b.error, t),
    onError = lerp(a.onError, b.onError, t),
    errorContainer = lerp(a.errorContainer, b.errorContainer, t),
    onErrorContainer = lerp(a.onErrorContainer, b.onErrorContainer, t),
    outline = lerp(a.outline, b.outline, t),
    outlineVariant = lerp(a.outlineVariant, b.outlineVariant, t),
    scrim = lerp(a.scrim, b.scrim, t),
    surfaceBright = lerp(a.surfaceBright, b.surfaceBright, t),
    surfaceDim = lerp(a.surfaceDim, b.surfaceDim, t),
    surfaceContainer = lerp(a.surfaceContainer, b.surfaceContainer, t),
    surfaceContainerHigh = lerp(a.surfaceContainerHigh, b.surfaceContainerHigh, t),
    surfaceContainerHighest = lerp(a.surfaceContainerHighest, b.surfaceContainerHighest, t),
    surfaceContainerLow = lerp(a.surfaceContainerLow, b.surfaceContainerLow, t),
    surfaceContainerLowest = lerp(a.surfaceContainerLowest, b.surfaceContainerLowest, t),
)
