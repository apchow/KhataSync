package com.khatasync.telemetry

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.khatasync.data.TelemetrySnapshot

/**
 * Surfaces thermal headroom, battery temperature, and local inference latency
 * right in the UI to verify HackTracker efficiency during sprint testing.
 */
class DeviceTelemetryMonitor(private val context: Context) {

    fun snapshot(
        ocrLatencyMs: Long,
        llmLatencyMs: Long,
        activeBackend: String
    ): TelemetrySnapshot {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermalLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (powerManager.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "NOMINAL"
                PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
                PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
                PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
                else -> "CRITICAL"
            }
        } else {
            "UNSUPPORTED"
        }

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenthsC = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0

        return TelemetrySnapshot(
            thermalStatusLabel = thermalLabel,
            batteryTempCelsius = tenthsC / 10f,
            ocrLatencyMs = ocrLatencyMs,
            llmLatencyMs = llmLatencyMs,
            activeBackend = activeBackend
        )
    }
}
