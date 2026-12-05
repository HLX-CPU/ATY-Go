package com.hlx.atygo.store

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.hlx.atygo.model.HostConfig

object AtyPrefs {
    private const val PREF_NAME = "aty_go_secure_prefs"
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREF_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (_: Throwable) {
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        }
    }

    fun getHostConfig(): HostConfig {
        val token = prefs.getString("device_token", "") ?: ""
        return HostConfig(
            paired = token.isNotBlank(),
            deviceId = prefs.getString("device_id", "") ?: "",
            deviceToken = token,
            hubId = prefs.getString("hub_id", "") ?: "",
            hubName = prefs.getString("hub_name", "") ?: "",
            lanUrl = prefs.getString("lan_url", "") ?: "",
            remoteUrl = prefs.getString("remote_url", "") ?: "",
            preferRemote = prefs.getBoolean("prefer_remote", false),
        )
    }

    fun saveHostConfig(cfg: HostConfig) {
        prefs.edit()
            .putString("device_id", cfg.deviceId)
            .putString("device_token", cfg.deviceToken)
            .putString("hub_id", cfg.hubId)
            .putString("hub_name", cfg.hubName)
            .putString("lan_url", cfg.lanUrl.trim().trimEnd('/'))
            .putString("remote_url", cfg.remoteUrl.trim().trimEnd('/'))
            .putBoolean("prefer_remote", cfg.preferRemote)
            .apply()
    }

    fun clearHostConfig() {
        prefs.edit()
            .remove("device_id")
            .remove("device_token")
            .remove("hub_id")
            .remove("hub_name")
            .apply()
    }

    fun updateEndpoints(lanUrl: String, remoteUrl: String, preferRemote: Boolean) {
        prefs.edit()
            .putString("lan_url", lanUrl.trim().trimEnd('/'))
            .putString("remote_url", remoteUrl.trim().trimEnd('/'))
            .putBoolean("prefer_remote", preferRemote)
            .apply()
    }

    var remoteControlEnabled: Boolean
        get() = prefs.getBoolean("remote_control_enabled", true)
        set(v) = prefs.edit().putBoolean("remote_control_enabled", v).apply()

    var sensitiveGuardEnabled: Boolean
        get() = prefs.getBoolean("sensitive_guard_enabled", true)
        set(v) = prefs.edit().putBoolean("sensitive_guard_enabled", v).apply()

    var shizukuEnabled: Boolean
        get() = prefs.getBoolean("shizuku_enabled", false)
        set(v) = prefs.edit().putBoolean("shizuku_enabled", v).apply()

    var maskOtpNotifications: Boolean
        get() = prefs.getBoolean("mask_otp_notifications", true)
        set(v) = prefs.edit().putBoolean("mask_otp_notifications", v).apply()

    var darkTheme: Boolean
        get() = prefs.getBoolean("dark_theme", true)
        set(v) = prefs.edit().putBoolean("dark_theme", v).apply()

    var themePreset: String
        get() = prefs.getString("theme_preset", "cyber_neon") ?: "cyber_neon"
        set(v) = prefs.edit().putString("theme_preset", v).apply()

    var fxShaderPreset: String
        get() = prefs.getString("fx_shader_preset", "spectral_aurora") ?: "spectral_aurora"
        set(v) = prefs.edit().putString("fx_shader_preset", v).apply()

    var fxLiquidGlass: Boolean
        get() = prefs.getBoolean("fx_liquid_glass", true)
        set(v) = prefs.edit().putBoolean("fx_liquid_glass", v).apply()

    var fxNeonGlow: Boolean
        get() = prefs.getBoolean("fx_neon_glow", true)
        set(v) = prefs.edit().putBoolean("fx_neon_glow", v).apply()

    var fxParticles: Boolean
        get() = prefs.getBoolean("fx_particles", true)
        set(v) = prefs.edit().putBoolean("fx_particles", v).apply()

    var floatingOverlayEnabled: Boolean
        get() = prefs.getBoolean("floating_overlay_enabled", true)
        set(v) = prefs.edit().putBoolean("floating_overlay_enabled", v).apply()

    var screenGlowEnabled: Boolean
        get() = prefs.getBoolean("screen_glow_enabled", true)
        set(v) = prefs.edit().putBoolean("screen_glow_enabled", v).apply()

    var localOcrEnabled: Boolean
        get() = prefs.getBoolean("local_ocr_enabled", true)
        set(v) = prefs.edit().putBoolean("local_ocr_enabled", v).apply()

    var appRulesJson: String
        get() = prefs.getString("app_rules_json", "") ?: ""
        set(v) = prefs.edit().putString("app_rules_json", v).apply()

    var customSensitiveKeywords: String
        get() = prefs.getString("custom_sensitive_keywords", "") ?: ""
        set(v) = prefs.edit().putString("custom_sensitive_keywords", v).apply()

    var selfAdbConnectPort: Int
        get() = prefs.getInt("self_adb_connect_port", 0)
        set(v) = prefs.edit().putInt("self_adb_connect_port", v).apply()

    var preferredModel: String
        get() = prefs.getString("preferred_model", "") ?: ""
        set(v) = prefs.edit().putString("preferred_model", v.trim()).apply()

    var preferredCodexModel: String
        get() = prefs.getString("preferred_codex_model", "") ?: ""
        set(v) = prefs.edit().putString("preferred_codex_model", v.trim()).apply()

    var activeEngine: String
        get() = prefs.getString("active_engine", "antigravity") ?: "antigravity"
        set(v) = prefs.edit().putString("active_engine", v.trim()).apply()
}
