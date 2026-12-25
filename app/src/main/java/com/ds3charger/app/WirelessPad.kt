package com.ds3charger.app

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

/**
 * A DS3 connected by Bluetooth, on Android 11 (Shield):
 * - shows the battery on the four lights (1 = full, 2 = 75%, 3 = 50%, 4 = 25%, all flashing = nearly empty)
 * - makes the controller vibrate when a Moonlight stream asks for rumble (needs Shizuku to read Moonlight's log)
 *
 * The Shield gives this controller no vibrator, so the output report is sent through the hidden
 * BluetoothHidHost calls. Those are only reachable while the app targets SDK 27 or lower.
 * Every output report carries both the lights and the motors.
 */
class WirelessPad(private val context: Context) {
    private val worker = HandlerThread("ds3-wireless").apply { start() }
    private val handler = Handler(worker.looper)
    private var proxy: BluetoothProfile? = null
    private var device: BluetoothDevice? = null
    private var battery = -1          // raw report byte 30, -1 = not read yet
    private var motorLow = 0          // large motor, 0..255
    private var motorHigh = false     // small motor
    private var rumbleSince = 0L
    private var lastBatteryAsk = 0L
    private var shownSettings: Pair<Int, Boolean>? = null
    @Volatile private var stopped = false
    @Volatile private var logProcess: Process? = null

    private val reportReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val report = intent.getByteArrayExtra("android.bluetooth.BluetoothHidHost.extra.REPORT") ?: return
            val from = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
            if (from != device || report.size <= 30 || report[0].toInt() != 1) return
            val level = report[30].toInt() and 0xFF
            handler.post {
                if (level != battery) Log.i(TAG, "wireless battery byte $level")
                battery = level
                send() // every reading, so the lights come back if something else changed them
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            runCatching { step() }.onFailure { Log.w(TAG, "wireless step failed: ${it.message}") }
            if (!stopped) handler.postDelayed(this, TICK_MS)
        }
    }

    fun start() {
        if (Build.VERSION.SDK_INT != 30) return // the hidden calls were only checked on Android 11
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
        context.registerReceiver(reportReceiver, IntentFilter("android.bluetooth.input.profile.action.REPORT"))
        adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, p: BluetoothProfile) {
                handler.post { proxy = p; handler.removeCallbacks(tick); handler.post(tick) }
            }
            override fun onServiceDisconnected(profile: Int) { handler.post { proxy = null; device = null } }
        }, HID_HOST)
        thread(name = "ds3-rumble-log", isDaemon = true) { readRumbleLog() }
    }

    fun stop() {
        stopped = true
        runCatching { context.unregisterReceiver(reportReceiver) }
        logProcess?.destroy()
        handler.post {
            motorLow = 0; motorHigh = false; send()
            proxy?.let { BluetoothAdapter.getDefaultAdapter()?.closeProfileProxy(HID_HOST, it) }
            worker.quitSafely()
        }
    }

    private fun step() {
        val p = proxy ?: return
        val pad = p.connectedDevices.firstOrNull { it.name?.contains("PLAYSTATION(R)3") == true }
        if (pad != device) {
            device = pad
            battery = -1; motorLow = 0; motorHigh = false; lastBatteryAsk = 0
            if (pad != null) setReport(3, "F442030000") // enable output
            return
        }
        if (pad == null) return
        val now = SystemClock.elapsedRealtime()
        if (shownSettings != null && shownSettings != Prefs.getLightMode(context) to Prefs.isLightWarnEarly(context)) send()
        if (now - lastBatteryAsk >= if (battery < 0) 5_000 else BATTERY_MS) {
            lastBatteryAsk = now
            p.javaClass.getMethod("getReport", BluetoothDevice::class.java, Byte::class.javaPrimitiveType,
                Byte::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .invoke(p, pad, 1.toByte(), 1.toByte(), 64)
        }
        if (motorLow != 0 || motorHigh) {
            if (now - rumbleSince > MAX_RUMBLE_MS) { motorLow = 0; motorHigh = false }
            send() // one report only buzzes for about 2.5 seconds
        }
    }

    private fun setReport(type: Int, hex: String) {
        val p = proxy ?: return
        val pad = device ?: return
        p.javaClass.getMethod("setReport", BluetoothDevice::class.java, Byte::class.javaPrimitiveType, String::class.java)
            .invoke(p, pad, type.toByte(), hex)
    }

    private fun sendData(hex: String) {
        val p = proxy ?: return
        val pad = device ?: return
        p.javaClass.getMethod("sendData", BluetoothDevice::class.java, String::class.java).invoke(p, pad, hex)
    }

    private fun send() {
        if (device == null) return
        val mode = Prefs.getLightMode(context)
        val warnEarly = Prefs.isLightWarnEarly(context)
        shownSettings = mode to warnEarly
        val empty = battery == 0 || battery == 1 || (warnEarly && battery == 2)
        val step = when (battery) { 5, 0xEF -> 4; 4 -> 3; 3 -> 2; 2 -> 1; else -> 0 } // 0 = not known
        val show = mode != Prefs.LIGHTS_OFF && battery >= 0
        val lights = when {
            !show || (step == 0 && !empty) -> LED1
            empty -> ALL_LEDS
            mode == Prefs.LIGHTS_FOUR_IS_FULL -> ledNumber(step)
            else -> ledNumber(5 - step)
        }
        val block = if (show && empty) "ff27101919" else "ff27100032" // flashing / steady
        val report = "0101" + "fe" + hex(if (motorHigh) 1 else 0) + "fe" + hex(motorLow) + "00000000" +
            hex(lights) + block.repeat(4) + "00".repeat(18) // 49 bytes, the length PS3 libraries use
        runCatching { setReport(2, report); sendData(report) }.onFailure { Log.w(TAG, "send failed: ${it.message}") }
    }

    private fun ledNumber(n: Int) = when (n) { 1 -> LED1; 2 -> LED2; 3 -> LED3; else -> LED4 }

    private fun hex(value: Int) = "%02x".format(value and 0xFF)

    /** Moonlight logs every rumble request. Shizuku lets us read that log. */
    private fun readRumbleLog() {
        val line = Regex("""^\s*(\d+\.\d+).*Rumble on gamepad 0: ([0-9a-f]{4}) ([0-9a-f]{4})""")
        while (!stopped) {
            runCatching {
                if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                    val startSeconds = System.currentTimeMillis() / 1000.0
                    val newProcess = Shizuku::class.java.getDeclaredMethod("newProcess",
                        Array<String>::class.java, Array<String>::class.java, String::class.java)
                    newProcess.isAccessible = true
                    val process = newProcess.invoke(null,
                        arrayOf("logcat", "-v", "epoch", "-T", "1", "-s", "com.limelight.LimeLog:I"), null, null) as Process
                    logProcess = process
                    process.inputStream.bufferedReader().forEachLine { text ->
                        val m = line.find(text) ?: return@forEachLine
                        if (m.groupValues[1].toDouble() < startSeconds) return@forEachLine // old request
                        val low = m.groupValues[2].toInt(16) shr 8
                        // The small motor is only on or off, so very weak requests are ignored.
                        val high = (m.groupValues[3].toInt(16) shr 8) >= SMALL_MOTOR_MIN
                        handler.post {
                            Log.i(TAG, "rumble request low=$low high=$high pad=${device != null}")
                            motorLow = low; motorHigh = high
                            rumbleSince = SystemClock.elapsedRealtime()
                            send()
                        }
                    }
                }
            }.onFailure { Log.w(TAG, "rumble log: ${it.message}") }
            handler.post { if (motorLow != 0 || motorHigh) { motorLow = 0; motorHigh = false; send() } }
            SystemClock.sleep(10_000)
        }
    }

    private companion object {
        const val TAG = "Ds3Wireless"
        const val HID_HOST = 4
        const val TICK_MS = 1_000L
        const val BATTERY_MS = 60_000L
        const val MAX_RUMBLE_MS = 60_000L // safety stop only; games hold rumble 30 s and more
        const val SMALL_MOTOR_MIN = 32 // of 255
        const val LED1 = 0x02
        const val LED2 = 0x04
        const val LED3 = 0x08
        const val LED4 = 0x10
        const val ALL_LEDS = 0x1E
    }
}
