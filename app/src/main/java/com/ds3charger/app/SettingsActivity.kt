package com.ds3charger.app

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.TextView

/**
 * Simple TV-remote-friendly settings screen - preset interval buttons
 * instead of a text field (no on-screen keyboard needed), backed by the
 * same SharedPreferences Ds3ChargerService reads from (see Prefs object).
 * Changes take effect on the SERVICE's next poll cycle, not instantly -
 * it re-reads prefs at the top of every pollRunnable tick rather than
 * caching them, so no restart/rebind is needed for a change to apply.
 */
class SettingsActivity : Activity() {

    private lateinit var intervalStatus: TextView
    private lateinit var chargeAlertsToggle: Button
    private lateinit var chargeAlertsStatus: TextView
    private lateinit var lowBatteryAlertsToggle: Button
    private lateinit var lowBatteryAlertsStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        intervalStatus = findViewById(R.id.intervalStatus)
        chargeAlertsToggle = findViewById(R.id.chargeAlertsToggle)
        chargeAlertsStatus = findViewById(R.id.chargeAlertsStatus)
        lowBatteryAlertsToggle = findViewById(R.id.lowBatteryAlertsToggle)
        lowBatteryAlertsStatus = findViewById(R.id.lowBatteryAlertsStatus)

        findViewById<Button>(R.id.interval1).setOnClickListener { setInterval(1) }
        findViewById<Button>(R.id.interval5).setOnClickListener { setInterval(5) }
        findViewById<Button>(R.id.interval15).setOnClickListener { setInterval(15) }
        findViewById<Button>(R.id.interval30).setOnClickListener { setInterval(30) }
        chargeAlertsToggle.setOnClickListener {
            Prefs.setChargeAlertsEnabled(this, !Prefs.isChargeAlertsEnabled(this))
            refreshUi()
        }
        lowBatteryAlertsToggle.setOnClickListener {
            Prefs.setLowBatteryAlertsEnabled(this, !Prefs.isLowBatteryAlertsEnabled(this))
            refreshUi()
        }
        findViewById<Button>(R.id.lightModeButton).setOnClickListener {
            Prefs.setLightMode(this, (Prefs.getLightMode(this) + 1) % 3)
            refreshUi()
        }
        findViewById<Button>(R.id.lightWarnButton).setOnClickListener {
            Prefs.setLightWarnEarly(this, !Prefs.isLightWarnEarly(this))
            refreshUi()
        }
        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }

        refreshUi()
    }

    private fun setInterval(minutes: Int) {
        Prefs.setPollIntervalMinutes(this, minutes)
        refreshUi()
    }

    private fun refreshUi() {
        val mode = Prefs.getLightMode(this)
        val early = Prefs.isLightWarnEarly(this)
        findViewById<Button>(R.id.lightModeButton).text = when (mode) {
            Prefs.LIGHTS_FOUR_IS_FULL -> "Light 4 = full"
            Prefs.LIGHTS_ONE_IS_FULL -> "Light 1 = full"
            else -> "Off"
        }
        findViewById<Button>(R.id.lightWarnButton).text =
            if (early) "Flash from 25%" else "Flash when nearly empty"
        findViewById<TextView>(R.id.lightModeStatus).text = when (mode) {
            Prefs.LIGHTS_FOUR_IS_FULL -> "Light 4 = 100%, 3 = 75%, 2 = 50%, 1 = 25%, all flashing = low"
            Prefs.LIGHTS_ONE_IS_FULL -> "Light 1 = 100%, 2 = 75%, 3 = 50%, 4 = 25%, all flashing = low"
            else -> "Light 1 stays on. The battery is not shown."
        }
        intervalStatus.text = "Currently: every ${Prefs.getPollIntervalMinutes(this)} min"
        val enabled = Prefs.isChargeAlertsEnabled(this)
        chargeAlertsToggle.text = if (enabled) "Turn off" else "Turn on"
        chargeAlertsStatus.text = if (enabled)
            "Currently: on - alerts when a controller finishes charging"
        else
            "Currently: off"

        val lowBattEnabled = Prefs.isLowBatteryAlertsEnabled(this)
        lowBatteryAlertsToggle.text = if (lowBattEnabled) "Turn off" else "Turn on"
        lowBatteryAlertsStatus.text = if (lowBattEnabled)
            "Currently: on - alerts when a controller (on battery) drops to 25%"
        else
            "Currently: off"
    }
}
