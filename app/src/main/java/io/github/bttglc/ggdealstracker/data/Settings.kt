package io.github.bttglc.ggdealstracker.data

import android.content.Context
import androidx.core.content.edit

/** gg.deals API key and Steam profile, in app-private storage (backups are off). */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString("apiKey", "").orEmpty()
        set(value) = prefs.edit { putString("apiKey", value) }

    /** What the user typed: link, custom URL name or SteamID64. */
    var steamProfile: String
        get() = prefs.getString("steamProfile", "").orEmpty()
        set(value) = prefs.edit { putString("steamProfile", value) }

    var steamId: String
        get() = prefs.getString("steamId", "").orEmpty()
        set(value) = prefs.edit { putString("steamId", value) }

    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && steamId.isNotBlank()
}
