package com.mustafadroid.app.engine

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.hardware.usb.UsbManager
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityManager
import androidx.core.location.LocationManagerCompat
import androidx.core.net.toUri
import com.mustafadroid.app.core.Access
import kotlinx.coroutines.CoroutineScope

/** Cihazın o anki durumu. Kısıtlar ve tetikleyicilerin başlangıç değeri aynı yerden okunur. */
class DeviceFacts(private val context: Context, scope: CoroutineScope) {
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
        "mobile" -> onOff(activeHas(NetworkCapabilities.TRANSPORT_CELLULAR))
        "vpn" -> onOff(anyNetwork { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) })
        "nfc" -> onOff(NfcAdapter.getDefaultAdapter(context)?.isEnabled == true)
        "ssid" -> ssid()
        "auto_rotate" -> onOff(Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1)
        "sync" -> onOff(ContentResolver.getMasterSyncAutomatically())
        "uptime" -> (SystemClock.elapsedRealtime() / 60_000).toString()
        "battery_temp" -> context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::temperature)?.toString()
        "location" -> places.last()?.toString()
        "screen_text" -> UiService.live?.readScreen()
        "keyboard" -> UiService.live?.let { onOff(it.keyboardVisible()) }
        "ringing" -> onOff(audio().mode == AudioManager.MODE_RINGTONE)
        "speakerphone" -> @Suppress("DEPRECATION") onOff(audio().isSpeakerphoneOn)
        "launcher" -> foregroundApp()?.let { onOff(it == home()) }
        "camera" -> cameras.camera
        "torch" -> cameras.torch
        "mic" -> onOff(audio().activeRecordingConfigurations.isNotEmpty())
        "speaking" -> onOff(speaking)
        "proximity" -> sensors.near()
        "flip" -> sensors.flip()
        "brightness" -> "${Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0) * 100 / 255}"
        "usb" -> onOff(context.getSystemService(UsbManager::class.java).deviceList.isNotEmpty())
        "location_mode" -> context.getSystemService(LocationManager::class.java).let { lm ->
            val gps = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
            val net = runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
            if (!LocationManagerCompat.isLocationEnabled(lm)) "off" else if (gps && net) "high" else if (net) "battery" else "device"
        }
        "network_type", "signal", "sim", "roaming", "roaming_allowed", "data", "ip", "usb_tether", "hotspot" -> phone.read(name)
        "ambient" -> onOff(!context.getSystemService(PowerManager::class.java).isInteractive &&
            context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.state in setOf(Display.STATE_DOZE, Display.STATE_DOZE_SUSPEND))
        "adb" -> onOff(Accesses.granted(context, Access.SECURE))
        "calendar" -> personal.current()
        "dock" -> onOff((context.registerReceiver(null, IntentFilter(Intent.ACTION_DOCK_EVENT))?.getIntExtra(Intent.EXTRA_DOCK_STATE, 0) ?: 0) != 0)
        "android_auto" -> onOff(androidAuto())
        "work_profile" -> context.getSystemService(UserManager::class.java).let { um -> onOff(um.userProfiles.any { it != Process.myUserHandle() && !um.isQuietModeEnabled(it) }) }
        "watch" -> watch()
        "notifications" -> NotificationWatcher.live?.present()
        else -> when (name.substringBefore(':')) {
            "volume" -> volume(name.substringAfter(':')).toString()
            "bluetooth_device" -> bluetooth(name.substringAfter(':'))
            "sensor" -> sensors.read(name.substringAfter(':'))
            "cell" -> phone.nearCell(name.substringAfter(':'))
            "data_used" -> phone.dataUsed(name.substringAfter(':'))?.toString()
            "app_installed" -> onOff(runCatching { context.packageManager.getApplicationInfo(name.substringAfter(':'), 0) }.isSuccess)
            "a11y_service" -> name.substringAfter(':').trim().let { n ->
                onOff(n.isNotEmpty() && context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    .any { it.id.contains(n, ignoreCase = true) || it.resolveInfo?.loadLabel(context.packageManager)?.contains(n, ignoreCase = true) == true })
            }
            "setting" -> setting(name.split(':', limit = 3))
            else -> null
        }
    }

    val places = Places(context)
    val phone = PhoneState(context)
    val sensors = Sensors(context)
    private val cameras = CameraState(context, scope)
    @Volatile var speaking = false

    private fun home() = context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

    /** Bazı gizli ayarları sistem uygulamalara kapatıyor; o zaman null. */
    private fun setting(p: List<String>): String? = runCatching {
        val r = context.contentResolver
        when (p[1]) { "secure" -> Settings.Secure.getString(r, p[2]); "global" -> Settings.Global.getString(r, p[2]); else -> Settings.System.getString(r, p[2]) }
    }.getOrNull()
    val personal = Personal(context)
    fun temperature(battery: Intent) = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10

    fun volume(stream: String): Int {
        val s = when (stream) { "ring" -> AudioManager.STREAM_RING; "notification" -> AudioManager.STREAM_NOTIFICATION; "alarm" -> AudioManager.STREAM_ALARM; else -> AudioManager.STREAM_MUSIC }
        return audio().getStreamVolume(s) * 100 / audio().getStreamMaxVolume(s).coerceAtLeast(1)
    }

    private fun activeHas(transport: Int): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(transport) == true
    }

    /** İzin yoksa ya da konum kapalıysa sistem adı gizler; o zaman null. */
    @Suppress("DEPRECATION") // Yerine gelen yol yalnız geri çağrıyla çalışıyor.
    private fun ssid(): String? = context.applicationContext.getSystemService(WifiManager::class.java).connectionInfo?.ssid
        ?.removeSurrounding("\"")?.takeIf { it.isNotEmpty() && it != WifiManager.UNKNOWN_SSID }

    /** Bağlı olup olmadığını söyleyen yöntem herkese açık değil; ulaşılamazsa null. */
    @SuppressLint("MissingPermission")
    private fun bluetooth(name: String): String? {
        if (!Accesses.granted(context, Access.BLUETOOTH)) return null
        return runCatching {
            val devices = context.getSystemService(BluetoothManager::class.java).adapter.bondedDevices
            onOff(devices.any { it.name.orEmpty().contains(name, ignoreCase = true) && it.javaClass.getMethod("isConnected").invoke(it) == true })
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun watch(): String? {
        if (!Accesses.granted(context, Access.BLUETOOTH)) return null
        return runCatching {
            onOff(context.getSystemService(BluetoothManager::class.java).adapter.bondedDevices.any { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.WEARABLE && it.javaClass.getMethod("isConnected").invoke(it) == true })
        }.getOrNull()
    }

    /** 0 bağlı değil, 1 aracın kendi sistemi, 2 telefondan yansıtma. Android Auto yoksa sorgu boş döner. */
    private fun androidAuto() = runCatching {
        context.contentResolver.query("content://androidx.car.app.connection".toUri(), arrayOf("CarConnectionState"), null, null, null)?.use { it.moveToFirst() && it.getInt(0) != 0 }
    }.getOrNull() == true

    fun dark(c: Configuration) = onOff(c.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
    fun orientation(c: Configuration) = if (c.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"

    @Suppress("DEPRECATION") // Bağlı ağları anlık okumanın eşzamanlı başka yolu yok.
    private fun anyNetwork(test: (NetworkCapabilities) -> Boolean): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.allNetworks.any { n -> cm.getNetworkCapabilities(n)?.let(test) == true }
    }

    private fun wifi() = anyNetwork { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) }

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
