package com.ngas.smctrader

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class NGasSMCApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize any global components here
    }
}