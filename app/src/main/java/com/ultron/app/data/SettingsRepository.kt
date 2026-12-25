package com.ultron.app.data

import android.content.Context
import android.content.SharedPreferences
import com.ultron.app.providers.ProviderConfig
import com.ultron.app.providers.ProviderRegistry
import com.ultron.app.providers.ProviderSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** App-wide settings that are not secrets. */
data class AppSettings(
    val providerId: String = ProviderRegistry.DEFAULT_PROVIDER_ID,
    val confirmAllActions: Boolean = false,
    val captureScreenshots: Boolean = true,
    val overlayEnabled: Boolean = false
)

/** Editable settings for one provider. The API key is stored encrypted in [SecurePrefs]. */
data class ProviderSettings(
    val providerId: String,
    val spec: ProviderSpec,
    val hasStoredKey: Boolean,
    val model: String,
    val baseUrlOverride: String
)

/**
 * Saves the selected provider, per-provider API keys, model names, base URL overrides,
 * and safety / capture toggles.
 *
 * API keys never go into the plain preferences file. They go to [SecurePrefs].
 */
class SettingsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    private val securePrefs = SecurePrefs(appContext)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    // ---------------------------------------------------------------------
    // Provider selection
    // ---------------------------------------------------------------------

    fun setProvider(providerId: String) {
        if (!ProviderRegistry.exists(providerId)) return
        prefs.edit().putString(KEY_PROVIDER_ID, providerId).apply()
        _settings.value = readSettings()
    }

    fun getProviderSettings(providerId: String = _settings.value.providerId): ProviderSettings {
        val spec = ProviderRegistry.byId(providerId)
        return ProviderSettings(
            providerId = spec.id,
            spec = spec,
            hasStoredKey = hasApiKey(spec.id),
            model = prefs.getString(modelKey(spec.id), null)?.takeIf { it.isNotBlank() } ?: spec.defaultModel,
            baseUrlOverride = prefs.getString(baseUrlKey(spec.id), null).orEmpty()
        )
    }

    /**
     * Saves the model and base URL override for a provider.
     * A blank model falls back to the provider's default model.
     * A blank base URL override removes the override and uses the provider's default URL.
     */
    fun saveProviderConfig(providerId: String, model: String, baseUrlOverride: String) {
        val spec = ProviderRegistry.byId(providerId)
        val editor = prefs.edit()
        val cleanModel = model.trim()
        if (cleanModel.isBlank() || cleanModel == spec.defaultModel) {
            editor.remove(modelKey(spec.id))
        } else {
            editor.putString(modelKey(spec.id), cleanModel)
        }
        val cleanBase = baseUrlOverride.trim()
        if (cleanBase.isBlank()) {
            editor.remove(baseUrlKey(spec.id))
        } else {
            editor.putString(baseUrlKey(spec.id), cleanBase)
        }
        editor.apply()
    }

    // ---------------------------------------------------------------------
    // API keys (encrypted)
    // ---------------------------------------------------------------------

    /** Saves an API key for a provider. A blank value clears the saved key. */
    fun setApiKey(providerId: String, apiKey: String) {
        securePrefs.putSecret(secretKey(ProviderRegistry.byId(providerId).id), apiKey)
    }

    fun getApiKey(providerId: String = _settings.value.providerId): String {
        return securePrefs.getSecret(secretKey(ProviderRegistry.byId(providerId).id))
    }

    fun hasApiKey(providerId: String = _settings.value.providerId): Boolean = getApiKey(providerId).isNotBlank()

    fun clearApiKey(providerId: String) {
        securePrefs.removeSecret(secretKey(ProviderRegistry.byId(providerId).id))
    }

    fun isSelectedProviderReady(): Boolean {
        val spec = ProviderRegistry.byId(_settings.value.providerId)
        return !spec.requiresApiKey || hasApiKey(spec.id)
    }

    /**
     * Resolves a provider into the exact values used for a network request.
     * The API key is read from encrypted storage. The base URL is the override when set,
     * otherwise the provider's default base URL.
     */
    fun resolvedConfig(providerId: String = _settings.value.providerId): ProviderConfig {
        val spec = ProviderRegistry.byId(providerId)
        val saved = getProviderSettings(spec.id)
        return ProviderConfig(
            providerId = spec.id,
            apiKey = getApiKey(spec.id),
            model = saved.model,
            baseUrl = saved.baseUrlOverride.ifBlank { spec.baseUrl }
        )
    }

    // ---------------------------------------------------------------------
    // Safety and capture toggles
    // ---------------------------------------------------------------------

    fun setConfirmAllActions(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONFIRM_ALL, enabled).apply()
        _settings.value = readSettings()
    }

    fun setCaptureScreenshots(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CAPTURE_SCREENSHOTS, enabled).apply()
        _settings.value = readSettings()
    }

    fun setOverlayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_OVERLAY, enabled).apply()
        _settings.value = readSettings()
    }

    // ---------------------------------------------------------------------
    // Internal helpers
    // ---------------------------------------------------------------------

    private fun readSettings(): AppSettings {
        val storedProvider = prefs.getString(KEY_PROVIDER_ID, null)
        val providerId = storedProvider?.takeIf { ProviderRegistry.exists(it) }
            ?: ProviderRegistry.DEFAULT_PROVIDER_ID
        return AppSettings(
            providerId = providerId,
            confirmAllActions = prefs.getBoolean(KEY_CONFIRM_ALL, false),
            captureScreenshots = prefs.getBoolean(KEY_CAPTURE_SCREENSHOTS, true),
            overlayEnabled = prefs.getBoolean(KEY_OVERLAY, false)
        )
    }

    private fun secretKey(providerId: String) = "api_key_$providerId"
    private fun modelKey(providerId: String) = "model_$providerId"
    private fun baseUrlKey(providerId: String) = "base_url_$providerId"

    companion object {
        private const val PREFS_FILE = "ultron_settings"
        private const val KEY_PROVIDER_ID = "provider_id"
        private const val KEY_CONFIRM_ALL = "confirm_all_actions"
        private const val KEY_CAPTURE_SCREENSHOTS = "capture_screenshots"
        private const val KEY_OVERLAY = "overlay_enabled"
    }
}
