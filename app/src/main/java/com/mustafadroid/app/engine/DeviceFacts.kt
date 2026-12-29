package com.mustafadroid.app.engine

import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.res.Configuration
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import android.provider.Settings
import androidx.core.location.LocationManagerCompat
import com.mustafadroid.app.core.Access

/** Cihazın o anki durumu. Kısıtlar ve tetikleyicilerin başlangıç değeri aynı yerden okunur. */
class DeviceFacts(private val context: Context) {
    private fun onOff(on: Boolean) = if (on) "on" else "off"
    private fun audio() = context.getSystemService(AudioManager::class.java)

    fun read(name: String): String? = when (name) {
        "wifi" -> onOff(wifi())
        "internet" -> {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            onOff(cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
        }
        "airplane" -> onOff(Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1)
        "gps" -> onOff(LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java)))
        "battery_saver" -> onOff(context.getSystemService(PowerManager::class.java).isPowerSaveMode)
        "headphones" -> onOff(audio().getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in headphoneTypes })
        "locked" -> onOff(context.getSystemService(KeyguardManager::class.java).isKeyguardLocked)
        "dark" -> dark(context.resources.configuration)
        "orientation" -> orientation(context.resources.configuration)
        "ringer" -> when (audio().ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else -> "normal"
        }
        "dnd" -> onOff(context.getSystemService(NotificationManager::class.java).currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL)
        "music" -> onOff(audio().isMusicActive)
        "in_call" -> onOff(audio().mode == AudioManager.MODE_IN_CALL || audio().mode == AudioManager.MODE_IN_COMMUNICATION)
        "foreground_app" -> foregroundApp()
        else -> null
    }

    fun dark(c: Configuration) = onOff(c.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
    fun orientation(c: Configuration) = if (c.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"

    @Suppress("DEPRECATION") // Bağlı ağları anlık okumanın eşzamanlı başka yolu yok.
    private fun wifi(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.allNetworks.any { n ->
            cm.getNetworkCapabilities(n)?.let {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            } == true
        }
    }

    private fun foregroundApp(): String? {
        if (!Accesses.granted(context, Access.USAGE)) return null
        val now = System.currentTimeMillis()
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(now - 6 * 3_600_000L, now) ?: return null
        val e = UsageEvents.Event()
        var last: String? = null
        while (events.getNextEvent(e)) if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last = e.packageName
        return last
    }

    private companion object {
        val headphoneTypes = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* TYPE_BLE_HEADSET, API 31 */)
    }
}
