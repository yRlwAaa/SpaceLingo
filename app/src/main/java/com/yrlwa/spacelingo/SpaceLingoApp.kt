package com.yrlwa.spacelingo

import android.app.Application
import com.yrlwa.spacelingo.data.SettingsRepository
import com.yrlwa.spacelingo.local.LocalModels
import com.yrlwa.spacelingo.state.LiveState

class SpaceLingoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
        LocalModels.init(this)
        LiveState.ensureHistoryLoaded(this)
        // This build is fully local. Drop any API key left over from the retired cloud build.
        if (SettingsRepository.settings.value.apiKey.isNotBlank()) {
            runCatching { SettingsRepository.clearApiKey() }
        }
    }
}
