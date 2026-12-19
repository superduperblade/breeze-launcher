package org.breeze.launcher.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class BreezeProfile(
    val id: String,
    val name: String,
    val serverUrl: String = "",
    val username: String = "",
    val jellyfinUserId: String = "",
)

class ProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("breeze_profiles", Context.MODE_PRIVATE)

    fun themeModeKey(): String = prefs.getString(KEY_THEME, "glass_dark") ?: "glass_dark"

    fun setThemeModeKey(key: String) {
        prefs.edit().putString(KEY_THEME, key).apply()
    }

    fun sideloadingEnabled(): Boolean =
        prefs.getBoolean("sideloading_enabled", true)

    fun setSideloadingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("sideloading_enabled", enabled).apply()
    }

    fun autoUpdateEnabled(packageName: String): Boolean =
        prefs.getBoolean("auto_update_$packageName", true)

    fun setAutoUpdateEnabled(packageName: String, enabled: Boolean) {
        prefs.edit().putBoolean("auto_update_$packageName", enabled).apply()
    }

    fun ambientIdleEnabled(): Boolean = prefs.getBoolean("ambient_idle_enabled", true)

    fun setAmbientIdleEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("ambient_idle_enabled", enabled).apply()
    }

    fun setupCompleted(): Boolean = prefs.getBoolean("setup_completed", false)

    fun setupSkipped(): Boolean = prefs.getBoolean("setup_skipped", false)

    fun setSetupCompleted(completed: Boolean, skipped: Boolean) {
        prefs.edit()
            .putBoolean("setup_completed", completed)
            .putBoolean("setup_skipped", skipped)
            .apply()
    }

    fun setupLanguageTag(): String? = prefs.getString("setup_language", null)

    fun setSetupLanguageTag(tag: String) {
        prefs.edit().putString("setup_language", tag).apply()
    }

    fun setupTimezone(): String? = prefs.getString("setup_timezone", null)

    fun setSetupTimezone(id: String) {
        prefs.edit().putString("setup_timezone", id).apply()
    }

    fun setupDisplayMode(): String = prefs.getString("setup_display_mode", "auto") ?: "auto"

    fun setSetupDisplayMode(mode: String) {
        prefs.edit().putString("setup_display_mode", mode).apply()
    }

    fun setupDisplayScale(): Float = prefs.getFloat("setup_display_scale", 1f)

    fun setSetupDisplayScale(scale: Float) {
        prefs.edit().putFloat("setup_display_scale", scale).apply()
    }

    fun setupAudioOutput(): String = prefs.getString("setup_audio_output", "auto") ?: "auto"

    fun setSetupAudioOutput(output: String) {
        prefs.edit().putString("setup_audio_output", output).apply()
    }

    fun setupWifiSsid(): String = prefs.getString("setup_wifi_ssid", "") ?: ""

    fun setSetupWifiSsid(ssid: String) {
        prefs.edit().putString("setup_wifi_ssid", ssid).apply()
    }

    fun setupBluetoothDevice(): String = prefs.getString("setup_bt_device", "") ?: ""

    fun setSetupBluetoothDevice(name: String) {
        prefs.edit().putString("setup_bt_device", name).apply()
    }

    fun deviceId(): String {
        prefs.getString(KEY_DEVICE_ID, null)?.let { return it }
        val id = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        return id
    }

    fun loadProfiles(): List<BreezeProfile> {
        val raw = prefs.getString(KEY_PROFILES, null)
        if (raw != null) {
            try {
                val array = JSONArray(raw)
                val list = buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        add(
                            BreezeProfile(
                                id = obj.getString("id"),
                                name = obj.getString("name"),
                                serverUrl = obj.optString("serverUrl", ""),
                                username = obj.optString("username", ""),
                                jellyfinUserId = obj.optString("jellyfinUserId", ""),
                            ),
                        )
                    }
                }
                if (list.isNotEmpty()) return list
            } catch (_: Exception) {
                // fall through to default profile
            }
        }
        return listOf(defaultProfile())
    }

    fun activeProfileId(): String? = prefs.getString(KEY_ACTIVE_PROFILE, null)

    fun saveProfiles(profiles: List<BreezeProfile>, activeId: String) {
        val array = JSONArray()
        profiles.forEach { profile ->
            array.put(
                JSONObject()
                    .put("id", profile.id)
                    .put("name", profile.name)
                    .put("serverUrl", profile.serverUrl)
                    .put("username", profile.username)
                    .put("jellyfinUserId", profile.jellyfinUserId),
            )
        }
        prefs.edit()
            .putString(KEY_PROFILES, array.toString())
            .putString(KEY_ACTIVE_PROFILE, activeId)
            .apply()
    }

    private fun defaultProfile() = BreezeProfile(id = "home", name = "Home")

    private companion object {
        const val KEY_PROFILES = "profiles"
        const val KEY_ACTIVE_PROFILE = "active_profile"
        const val KEY_THEME = "theme_mode"
        const val KEY_DEVICE_ID = "device_id"
    }
}
