package com.personal.shelf.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.personal.shelf.MainActivity
import com.personal.shelf.R
import com.personal.shelf.appContainer
import com.personal.shelf.model.UpcomingItem
import com.personal.shelf.model.countdown
import com.personal.shelf.model.formatDate
import com.personal.shelf.model.upcomingFrom

/** Small home-screen widget: just the very next thing on your list, its poster and when it's out. */
class NextUpWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val next = upcomingFrom(context.appContainer.library.allOnce()).firstOrNull()
        // Widgets can't load images from the internet themselves, so the poster is fetched here
        // (usually straight from the app's image cache) and handed over as a small bitmap.
        val poster = next?.item?.posterUrl?.let { loadPoster(context, it) }
        provideContent {
            GlanceTheme {
                Content(next, poster)
            }
        }
    }

    private suspend fun loadPoster(context: Context, url: String): Bitmap? = runCatching {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(240, 360)
            .allowHardware(false) // Widgets need a plain bitmap they can copy to the home screen.
            .build()
        (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
    }.getOrNull()

    @Composable
    private fun Content(next: UpcomingItem?, poster: Bitmap?) {
        val open = if (next != null) {
            actionStartActivity<MainActivity>(actionParametersOf(UpNextWidget.ItemKey to next.item.id))
        } else {
            actionStartActivity<MainActivity>()
        }
        val onPoster = poster != null
        val main = if (onPoster) ColorProvider(Color.White) else GlanceTheme.colors.onSurface
        val secondary = if (onPoster) ColorProvider(Color.White.copy(alpha = 0.8f)) else GlanceTheme.colors.onSurfaceVariant

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(20.dp)
                .background(GlanceTheme.colors.widgetBackground)
                .clickable(open),
            contentAlignment = Alignment.BottomStart,
        ) {
            if (poster != null) {
                Image(
                    provider = ImageProvider(poster),
                    contentDescription = next?.item?.title,
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Box(GlanceModifier.fillMaxWidth().height(90.dp).background(ImageProvider(R.drawable.widget_scrim))) {}
            }
            Column(GlanceModifier.padding(12.dp)) {
                if (next == null) {
                    Text("Nothing coming up", style = TextStyle(fontSize = 14.sp, color = main))
                } else {
                    // A text-only fallback still says what it is when there's no poster.
                    if (!onPoster) {
                        Text(next.item.title, maxLines = 2, style = TextStyle(fontSize = 13.sp, color = secondary))
                    }
                    Text(
                        text = countdown(next.date),
                        maxLines = 1,
                        style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = main),
                    )
                    formatDate(next.date.toString())?.let {
                        Text(it, maxLines = 1, style = TextStyle(fontSize = 12.sp, color = secondary))
                    }
                }
            }
        }
    }
}

class NextUpWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextUpWidget()
}
