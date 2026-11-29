package eu.readcom.englishtutor.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import eu.readcom.englishtutor.gemini.TutorPrompts

class SecurePrefs(context: Context) {

    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "englishtutor_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var geminiApiKey: String
        get() = prefs.getString(KEY_API, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API, value.trim()).apply()

    var liveModel: String
        get() = prefs.getString(KEY_LIVE_MODEL, DEFAULT_LIVE_MODEL).orEmpty()
        set(value) = prefs.edit().putString(KEY_LIVE_MODEL, value.trim().ifBlank { DEFAULT_LIVE_MODEL }).apply()

    var analysisModel: String
        get() {
            val saved = prefs.getString(KEY_ANALYSIS_MODEL, DEFAULT_ANALYSIS_MODEL).orEmpty()
            return if (saved.isBlank() || saved == "gemini-2.5-flash-lite" || saved == "gemini-2.0-flash") {
                prefs.edit().putString(KEY_ANALYSIS_MODEL, DEFAULT_ANALYSIS_MODEL).apply()
                DEFAULT_ANALYSIS_MODEL
            } else {
                saved
            }
        }
        set(value) = prefs.edit().putString(KEY_ANALYSIS_MODEL, value.trim().ifBlank { DEFAULT_ANALYSIS_MODEL }).apply()

    var voiceName: String
        get() = prefs.getString(KEY_VOICE, "Kore").orEmpty()
        set(value) = prefs.edit().putString(KEY_VOICE, value).apply()

    var cefrLevel: String
        get() = prefs.getString(KEY_LEVEL, "B1").orEmpty()
        set(value) = prefs.edit().putString(KEY_LEVEL, value).apply()

    var selectedScenario: String
        get() = prefs.getString(KEY_SCENARIO, TutorPrompts.DEFAULT_SCENARIOS.first()).orEmpty()
        set(value) = prefs.edit().putString(KEY_SCENARIO, value).apply()

    var immediateCorrections: Boolean
        get() = prefs.getBoolean(KEY_IMMEDIATE_CORRECTIONS, true)
        set(value) = prefs.edit().putBoolean(KEY_IMMEDIATE_CORRECTIONS, value).apply()

    var otaManifestUrl: String
        get() {
            val saved = prefs.getString(KEY_OTA_URL, DEFAULT_OTA_URL).orEmpty()
            return if (saved.isBlank() || saved.contains("readcom.eu/ota/")) {
                prefs.edit().putString(KEY_OTA_URL, DEFAULT_OTA_URL).apply()
                DEFAULT_OTA_URL
            } else {
                saved
            }
        }
        set(value) = prefs.edit().putString(KEY_OTA_URL, value.trim().ifBlank { DEFAULT_OTA_URL }).apply()

    companion object {
        private const val KEY_API = "gemini_api_key"
        private const val KEY_LIVE_MODEL = "gemini_live_model"
        private const val KEY_ANALYSIS_MODEL = "gemini_analysis_model"
        private const val KEY_VOICE = "gemini_voice"
        private const val KEY_LEVEL = "cefr_level"
        private const val KEY_SCENARIO = "selected_scenario"
        private const val KEY_IMMEDIATE_CORRECTIONS = "immediate_corrections"
        private const val KEY_OTA_URL = "ota_manifest_url"

        const val DEFAULT_LIVE_MODEL = "gemini-2.5-flash-native-audio-preview-09-2025"
        const val DEFAULT_ANALYSIS_MODEL = "auto"
        const val DEFAULT_OTA_URL = "https://github.com/readcom/english-tutor/releases/latest/download/version.json"
    }
}
