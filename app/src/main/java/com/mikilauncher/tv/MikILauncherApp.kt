package com.mikilauncher.tv

import android.app.Application
import com.mikilauncher.tv.web.PhotoService

/** Starts the phone website with the app, so it's up whenever the home screen is. */
class MikILauncherApp : Application() {
    lateinit var service: PhotoService
        private set

    override fun onCreate() {
        super.onCreate()
        service = PhotoService(this).also { it.start() }
    }
}
