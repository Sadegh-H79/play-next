package com.personal.shelf

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.personal.shelf.reminders.Notifier
import com.personal.shelf.reminders.ReleaseCheckWorker
import com.personal.shelf.reminders.WidgetRefreshReceiver

class ShelfApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.createChannel(this)
        ReleaseCheckWorker.schedule(this)
        WidgetRefreshReceiver.scheduleMidnight(this)
    }

    /** How every poster and backdrop in the app is loaded (Coil asks for this once). */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        // Images fade in instead of popping; ones already in memory show at once.
        .crossfade(150)
        // A poster at a given URL never changes, so a cached copy is used without asking the
        // server again (faster, and works offline).
        .respectCacheHeaders(false)
        .build()
}

val Context.appContainer: AppContainer
    get() = (applicationContext as ShelfApp).container
