package com.loveyoursong.app

import android.app.Application

class LoveYourSongApp : Application() {
    lateinit var controller: AppController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = AppController(this)
        controller.start()
    }
}
