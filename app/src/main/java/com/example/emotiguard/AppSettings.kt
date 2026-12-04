package com.example.emotiguard

import android.content.Context

class AppSettings(ctx: Context) {
    private val p = ctx.getSharedPreferences("emotiguard", Context.MODE_PRIVATE)

    var deviceLabel: String
        get() = p.getString("label", "Facedynamics phone")!!
        set(v) = p.edit().putString("label", v).apply()
    var ntfyServer: String
        get() = p.getString("ntfyServer", "https://ntfy.sh")!!
        set(v) = p.edit().putString("ntfyServer", v).apply()
    var ntfyTopic: String
        get() = p.getString("ntfyTopic", "")!!
        set(v) = p.edit().putString("ntfyTopic", v).apply()
    var telegramToken: String
        get() = p.getString("tgToken", "")!!
        set(v) = p.edit().putString("tgToken", v).apply()
    var telegramChatId: String
        get() = p.getString("tgChat", "")!!
        set(v) = p.edit().putString("tgChat", v).apply()
    var alarmSeconds: Int
        get() = p.getInt("alarmSec", 10)
        set(v) = p.edit().putInt("alarmSec", v).apply()

    /** Whether the user has accepted the first-run consent / disclaimer. */
    var consentGiven: Boolean
        get() = p.getBoolean("consent", false)
        set(v) = p.edit().putBoolean("consent", v).apply()

    /** Cached Pro-unlock entitlement. Source of truth is Google Play; this is the offline cache. */
    var isPro: Boolean
        get() = p.getBoolean("pro", false)
        set(v) = p.edit().putBoolean("pro", v).apply()

    var rulesJson: String
        get() = p.getString("rules", null) ?: Rule.listToJson(Rule.DEFAULTS)
        set(v) = p.edit().putString("rules", v).apply()

    val rules: List<Rule>
        get() = try { Rule.listFromJson(rulesJson) } catch (e: Exception) { Rule.DEFAULTS }
}
