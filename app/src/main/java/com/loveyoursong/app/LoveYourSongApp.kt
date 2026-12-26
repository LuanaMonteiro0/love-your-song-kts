package com.loveyoursong.app

import android.app.Application

class LoveYourSongApp : Application() {
    lateinit var controller: AppController
        private set

    fun controllerOrNull(): AppController? = if (::controller.isInitialized) controller else null

    override fun onCreate() {
        super.onCreate()
        controller = AppController(this)
        controller.start()
    }
}
