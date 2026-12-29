package com.imbigdark.wavesnap

import android.app.Application
import com.imbigdark.wavesnap.data.AppPreferences
import com.imbigdark.wavesnap.ml.ModelManager

class WaveSnapApp : Application() {
    lateinit var preferences: AppPreferences
        private set

    lateinit var modelManager: ModelManager
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        modelManager = ModelManager(this)
    }
}
