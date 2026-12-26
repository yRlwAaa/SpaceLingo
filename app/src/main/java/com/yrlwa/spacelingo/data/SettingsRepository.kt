package com.yrlwa.spacelingo.data

import android.content.Context
import android.content.SharedPreferences
import com.yrlwa.spacelingo.model.AppBackground
import com.yrlwa.spacelingo.model.AppFont
import com.yrlwa.spacelingo.model.AppSettings
import com.yrlwa.spacelingo.model.EngineMode
import com.yrlwa.spacelingo.model.Languages
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App-wide settings backed by SharedPreferences and the Android Keystore.
 */
object SettingsRepository {
    private const val PREFS_NAME = "spacelingo_settings"
    private const val TAG = "SpaceLingoPrefs"

    private const val KEY_BASE_URL = "base_url"
    private const val KEY_STT_MODEL = "stt_model"
    private const val KEY_CHAT_MODEL = "chat_model"
    private const val KEY_REALTIME_MODEL = "realtime_model"
    private const val KEY_MODE = "mode"
    private const val KEY_TARGET = "target_language"
    private const val KEY_SHOW_ORIGINAL = "show_original"
    private const val KEY_FONT_SCALE = "overlay_font_scale"
    private const val KEY_OPACITY = "overlay_opacity"
    private const val KEY_COST_ACK = "realtime_cost_ack"
    private const val KEY_FONT_OPTION = "font_option"
    private const val KEY_BACKGROUND = "background_color"

    private lateinit var prefs: SharedPreferences
    private var secureStore: SecureStore? = null
    private var initialized = false

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val app = context.applicationContext
            prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            secureStore = SecureStore(app)
            _settings.value = read()
            initialized = true
        }
    }

    private fun ensureInit() {
        check(initialized) { "SettingsRepository.init(context) must be called first" }
    }

    /**
     * Persists the full settings object. Returns false when the API key could not be
     * encrypted (the old key and fields remain untouched in that case).
     */
    fun update(newSettings: AppSettings): Boolean {
        ensureInit()
        val sanitized = sanitize(newSettings)
        synchronized(this) {
            val oldKey = _settings.value.apiKey
            val newKey = sanitized.apiKey
            if (newKey != oldKey) {
                val result = secureStore?.saveApiKey(newKey)
                if (result == null) return false
            }
            prefs.edit()
                .putString(KEY_BASE_URL, sanitized.baseUrl)
                .putString(KEY_STT_MODEL, sanitized.sttModel)
                .putString(KEY_CHAT_MODEL, sanitized.chatModel)
                .putString(KEY_REALTIME_MODEL, sanitized.realtimeModel)
                .putString(KEY_MODE, sanitized.mode.storageKey)
                .putString(KEY_TARGET, sanitized.targetLanguageId)
                .putBoolean(KEY_SHOW_ORIGINAL, sanitized.showOriginal)
                .putFloat(KEY_FONT_SCALE, sanitized.overlayFontScale)
                .putFloat(KEY_OPACITY, sanitized.overlayOpacity)
                .putBoolean(KEY_COST_ACK, sanitized.realtimeCostAcknowledged)
                .putString(KEY_FONT_OPTION, sanitized.fontOption.storageKey)
                .putString(KEY_BACKGROUND, sanitized.background.storageKey)
                .apply()
            _settings.value = sanitized
        }
        return true
    }

    fun update(transform: (AppSettings) -> AppSettings): Boolean = update(transform(_settings.value))

    fun clearApiKey(): Boolean {
        ensureInit()
        val current = _settings.value
        return update(current.copy(apiKey = ""))
    }

    fun resetEndpointsAndStyle() {
        ensureInit()
        val current = _settings.value
        update(
            current.copy(
                baseUrl = AppSettings.DEFAULT_BASE_URL,
                sttModel = AppSettings.DEFAULT_STT_MODEL,
                chatModel = AppSettings.DEFAULT_CHAT_MODEL,
                realtimeModel = AppSettings.DEFAULT_REALTIME_MODEL,
                showOriginal = true,
                overlayFontScale = 1f,
                overlayOpacity = 0.88f,
                fontOption = AppFont.SYSTEM,
                background = AppBackground.MIST,
            ),
        )
    }

    private fun sanitize(value: AppSettings): AppSettings {
        val mode = value.mode
        val target = Languages.byId(value.targetLanguageId).id
        return value.copy(
            baseUrl = AppSettings.normalizeBaseUrl(value.baseUrl),
            sttModel = value.sttModel.trim().ifBlank { AppSettings.DEFAULT_STT_MODEL },
            chatModel = value.chatModel.trim().ifBlank { AppSettings.DEFAULT_CHAT_MODEL },
            realtimeModel = value.realtimeModel.trim().ifBlank { AppSettings.DEFAULT_REALTIME_MODEL },
            mode = mode,
            targetLanguageId = target,
            overlayFontScale = value.overlayFontScale.coerceIn(0.8f, 1.35f),
            overlayOpacity = value.overlayOpacity.coerceIn(0.35f, 0.98f),
        )
    }

    private fun read(): AppSettings {
        val defaults = AppSettings()
        val apiKey = secureStore?.loadApiKey().orEmpty()
        return AppSettings(
            apiKey = apiKey,
            baseUrl = prefs.getString(KEY_BASE_URL, defaults.baseUrl) ?: defaults.baseUrl,
            sttModel = prefs.getString(KEY_STT_MODEL, defaults.sttModel) ?: defaults.sttModel,
            chatModel = prefs.getString(KEY_CHAT_MODEL, defaults.chatModel) ?: defaults.chatModel,
            realtimeModel = prefs.getString(KEY_REALTIME_MODEL, defaults.realtimeModel) ?: defaults.realtimeModel,
            mode = EngineMode.fromKey(prefs.getString(KEY_MODE, defaults.mode.storageKey)),
            targetLanguageId = prefs.getString(KEY_TARGET, defaults.targetLanguageId) ?: defaults.targetLanguageId,
            showOriginal = prefs.getBoolean(KEY_SHOW_ORIGINAL, defaults.showOriginal),
            overlayFontScale = prefs.getFloat(KEY_FONT_SCALE, defaults.overlayFontScale),
            overlayOpacity = prefs.getFloat(KEY_OPACITY, defaults.overlayOpacity),
            realtimeCostAcknowledged = prefs.getBoolean(KEY_COST_ACK, defaults.realtimeCostAcknowledged),
            fontOption = AppFont.fromKey(
                prefs.getString(KEY_FONT_OPTION, defaults.fontOption.storageKey),
            ),
            background = AppBackground.fromKey(
                prefs.getString(KEY_BACKGROUND, defaults.background.storageKey),
            ),
        )
    }
}
