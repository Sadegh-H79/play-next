package com.personal.shelf.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.personal.shelf.MainActivity
import com.personal.shelf.appContainer
import com.personal.shelf.model.UpcomingItem
import com.personal.shelf.model.countdown
import com.personal.shelf.model.upcomingFrom
import java.time.LocalDate

/** Home-screen widget: what's coming up from your list (releases and new episodes). */
class UpNextWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val upcoming = upcomingFrom(context.appContainer.library.allOnce()).take(10)
        provideContent {
            GlanceTheme {
                Content(upcoming)
            }
        }
    }

    @Composable
    private fun Content(items: List<UpcomingItem>) {
        val today = LocalDate.now()
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(20.dp)
                .padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Text(
                text = "Up next",
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, color = GlanceTheme.colors.onSurface),
            )
            Spacer(GlanceModifier.height(8.dp))
            if (items.isEmpty()) {
                Text(
                    text = "Nothing coming up. Save upcoming movies, series or games to see them here.",
                    style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant),
                )
            } else {
                LazyColumn {
                    items(items) { upcoming ->
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable(
                                    actionStartActivity<MainActivity>(
                                        actionParametersOf(ItemKey to upcoming.item.id)
                                    )
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = GlanceModifier.defaultWeight()) {
                                Text(
                                    text = upcoming.item.title,
                                    maxLines = 1,
                                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface),
                                )
                                Text(
                                    text = upcoming.label,
                                    maxLines = 1,
                                    style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
                                )
                            }
                            Text(
                                text = countdown(upcoming.date, today),
                                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.primary),
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        /** Delivered to MainActivity as an intent extra with this name. */
        val ItemKey = ActionParameters.Key<String>(MainActivity.EXTRA_ITEM_ID)
    }
}

class UpNextWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UpNextWidget()
}
