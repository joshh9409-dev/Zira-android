package com.zira.assistant

import android.app.KeyguardManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

object InteractionGuard {
    fun unlocked(context: Context): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return false
        val lock = context.getSystemService(KeyguardManager::class.java) ?: return false
        return power.isInteractive && !lock.isKeyguardLocked && !lock.isDeviceLocked
    }
    fun conserve(context: Context): Boolean {
        val p = context.getSystemService(PowerManager::class.java) ?: return true
        val b = context.getSystemService(BatteryManager::class.java)
        val level = b?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        return p.isPowerSaveMode || (level in 0..15) ||
            (Build.VERSION.SDK_INT >= 29 && p.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE)
    }
}
