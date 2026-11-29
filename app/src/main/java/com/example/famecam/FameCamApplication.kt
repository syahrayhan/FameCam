package com.example.famecam

import android.app.Application
import com.example.famecam.core.di.AppContainer

class FameCamApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }
}
