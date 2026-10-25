package com.personal.shelf

import android.app.Application
import android.content.Context
import com.personal.shelf.reminders.Notifier
import com.personal.shelf.reminders.ReleaseCheckWorker

class ShelfApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.createChannel(this)
        ReleaseCheckWorker.schedule(this)
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as ShelfApp).container
