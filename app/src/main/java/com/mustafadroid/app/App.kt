package com.mustafadroid.app

import android.app.Application
import com.mustafadroid.app.engine.Engine

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Engine.init(this)
    }
}
