package com.lean.reddittube

import android.app.Application
import com.lean.reddittube.di.AppContainer
import com.lean.reddittube.ui.main.components.initThumbnailCache
import com.lean.reddittube.ui.main.components.trimThumbnailCache

// Application subclass for manual DI container initialization
class RdTubeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        initThumbnailCache(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        trimThumbnailCache(level)
    }
}
