package com.snapspend.app

import android.app.Application
import com.snapspend.app.ui.components.Haptics

class SnapSpendApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        Haptics.init(this)
        container = AppContainer(this)
    }
}
