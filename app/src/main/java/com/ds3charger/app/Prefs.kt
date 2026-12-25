package com.ds3charger.app

import android.content.Context

/** Shared SharedPreferences accessors - SettingsActivity writes, Ds3ChargerService reads. */
object Prefs {
    private const val FILE = "ds3_charger_prefs"
    private const val KEY_POLL_INTERVAL_MIN = "poll_interval_min"
    private const val KEY_CHARGE_ALERTS_ENABLED = "charge_alerts_enabled"
    private const val KEY_LOW_BATTERY_ALERTS_ENABLED = "low_battery_alerts_enabled"
    const val DEFAULT_POLL_INTERVAL_MIN = 15

    private const val KEY_LIGHT_MODE = "battery_light_mode"
    private const val KEY_LIGHT_WARN_EARLY = "battery_light_warn_early"
    const val LIGHTS_FOUR_IS_FULL = 0
    const val LIGHTS_ONE_IS_FULL = 1
    const val LIGHTS_OFF = 2

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getLightMode(ctx: Context): Int = prefs(ctx).getInt(KEY_LIGHT_MODE, LIGHTS_FOUR_IS_FULL)

    fun setLightMode(ctx: Context, mode: Int) {
        prefs(ctx).edit().putInt(KEY_LIGHT_MODE, mode).apply()
    }

    /** True: start flashing at the 25% step instead of only when nearly empty. */
    fun isLightWarnEarly(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_LIGHT_WARN_EARLY, false)

    fun setLightWarnEarly(ctx: Context, early: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_LIGHT_WARN_EARLY, early).apply()
    }

    fun getPollIntervalMinutes(ctx: Context): Int =
        prefs(ctx).getInt(KEY_POLL_INTERVAL_MIN, DEFAULT_POLL_INTERVAL_MIN)

    fun setPollIntervalMinutes(ctx: Context, minutes: Int) {
        prefs(ctx).edit().putInt(KEY_POLL_INTERVAL_MIN, minutes).apply()
    }

    // Default true - most people want to know their controller's done
    // charging without having to check the app.
    fun isChargeAlertsEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_CHARGE_ALERTS_ENABLED, true)

    fun setChargeAlertsEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_CHARGE_ALERTS_ENABLED, enabled).apply()
    }

    fun isLowBatteryAlertsEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_LOW_BATTERY_ALERTS_ENABLED, true)

    fun setLowBatteryAlertsEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_LOW_BATTERY_ALERTS_ENABLED, enabled).apply()
    }
}
