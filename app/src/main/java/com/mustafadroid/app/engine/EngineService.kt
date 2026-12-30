package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.database.ContentObserver
import android.hardware.usb.UsbManager
import android.location.LocationManager
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Handler
import android.provider.CalendarContract
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.mustafadroid.app.R
import com.mustafadroid.app.core.Access
import com.mustafadroid.app.core.Event
import com.mustafadroid.app.core.Streak
import com.mustafadroid.app.ui.HomeActivity
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/** Etkin makro varken açık kalır; yalnızca çalışırken alınabilen sistem olaylarını dinler. */
class EngineService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lastBattery: Int? = null
    private var callState = TelephonyManager.EXTRA_STATE_IDLE
    @Volatile private var lastStartId = 0
    private val known = ConcurrentHashMap<String, String>()
    private lateinit var motion: MotionWatcher
    private lateinit var watchers: Watchers

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = Engine.batteryPercent(intent)
                    val prev = lastBattery
                    lastBattery = level
                    if (prev != null && prev != level) Engine.fire(Event("battery", mapOf("previous" to "$prev", "level" to "$level")))
                    crossing("battery_temp", Engine.facts.temperature(intent).toString())
                }
                Intent.ACTION_POWER_CONNECTED -> state("power", "on")
                Intent.ACTION_POWER_DISCONNECTED -> state("power", "off")
                Intent.ACTION_SCREEN_ON -> {
                    state("screen", "on"); powerKey(); Engine.layers.update()
                    if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) Engine.awake() // Kilitsiz telefonda "kilit açıldı" gelmez.
                }
                Intent.ACTION_SCREEN_OFF -> { state("screen", "off"); powerKey(); Engine.screenOff(); Engine.layers.update() }
                Intent.ACTION_DREAMING_STARTED -> state("dream", "on")
                Intent.ACTION_DREAMING_STOPPED -> state("dream", "off")
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> state("usb", "on")
                UsbManager.ACTION_USB_DEVICE_DETACHED -> state("usb", "off")
                NfcAdapter.ACTION_ADAPTER_STATE_CHANGED -> changed("nfc")
                Intent.ACTION_DOCK_EVENT -> changed("dock")
                HOTSPOT -> hotspot(intent.getIntExtra("wifi_state", 0), isInitialStickyBroadcast)
                Intent.ACTION_USER_PRESENT -> { state("screen", "unlocked"); Engine.awake(); Engine.layers.update() }
                // Kayıt anında gelen eski durum yeni bir olay değildir.
                Intent.ACTION_HEADSET_PLUG -> if (!isInitialStickyBroadcast) state("headset", if (intent.getIntExtra("state", 0) == 1) "on" else "off")
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> changed("airplane")
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> changed("battery_saver")
                LocationManager.PROVIDERS_CHANGED_ACTION -> changed("gps")
                AudioManager.RINGER_MODE_CHANGED_ACTION -> changed("ringer")
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> changed("dnd")
                BluetoothDevice.ACTION_ACL_CONNECTED -> bluetooth(intent, "on")
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> bluetooth(intent, "off")
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    @Suppress("DEPRECATION") val key = TelephonyManager.EXTRA_INCOMING_NUMBER
                    // Arama kaydı izni varsa sistem aynı durumu bir de numarayla yollar; numarasız olan beklenmez.
                    if (Build.VERSION.SDK_INT < 28 || intent.hasExtra(key) || !Accesses.granted(context, Access.CALL_LOG)) {
                        intent.getStringExtra(key)?.takeIf { it.isNotEmpty() }?.let { callNumber = it }
                        intent.getStringExtra(TelephonyManager.EXTRA_STATE)?.let(::call)
                    }
                }
                Intent.ACTION_PACKAGE_ADDED -> if (!intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) pkg(intent, "installed")
                Intent.ACTION_PACKAGE_REMOVED -> if (!intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) pkg(intent, "removed")
                Intent.ACTION_PACKAGE_REPLACED -> pkg(intent, "updated")
            }
        }
    }

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        private val networks = ConcurrentHashMap.newKeySet<Network>()
        // Bir Wi-Fi ağından diğerine geçerken arada "koptu" olayı üretilmez.
        override fun onAvailable(network: Network) { networks += network; wifi(true) }
        override fun onLost(network: Network) { networks -= network; if (networks.isEmpty()) wifi(false) }
    }

    private val vpnCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = changed("vpn", "on")
        override fun onLost(network: Network) = changed("vpn", "off")
    }

    /** Kullanıcının yazdığı yayın adları. Dışarıya açık olması özelliğin kendisi; gelen veriler kullanılmaz. */
    private val custom = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!isInitialStickyBroadcast) Engine.fire(Event("intent", mapOf("intent_action" to intent.action.orEmpty())))
        }
    }
    private var customActions = emptySet<String>()
    private var destroyed = false
    @Volatile private var buttons = emptyList<String>()

    private var calendarWatched = false
    private var calendarJob: Job? = null
    /** Eşitleme art arda çok bildirim üretiyor; alarm bir kez yeniden kurulur. */
    private val calendarObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { calendarJob?.cancel(); calendarJob = scope.launch { delay(3000); Engine.refresh() } }
    }

    private val power = Streak(1500)
    private fun powerKey() { if (Engine.uses("power_toggle")) Engine.fire(Event("power_toggle", mapOf("count" to "${power.hit(SystemClock.elapsedRealtime())}"))) }

    private fun crossing(type: String, now: String) {
        val old = known.put(type, now)
        if (old != null && old != now) Engine.fire(Event(type, mapOf("previous" to old, "level" to now)))
    }

    /** Algılayıcılar saniyede çok kez değer yollar; yalnız bir makronun sınırı aşılınca olay üretilir. */
    private fun sensor(name: String, now: String) {
        val old = known.put("sensor:$name", now)?.toDoubleOrNull() ?: return
        val value = now.toDoubleOrNull() ?: return
        if (Engine.items("sensor").any { t -> t["sensor"] == name && t["level"].toDoubleOrNull()?.let { it in minOf(old, value)..maxOf(old, value) } == true })
            Engine.fire(Event("sensor", mapOf("sensor" to name, "previous" to "$old", "level" to now)))
    }

    private fun hotspot(raw: Int, initial: Boolean) {
        val now = when (raw) { 13 -> "on"; 11 -> "off"; else -> return } // Ara durumlar atlanır.
        if (initial) known["hotspot"] = now else { known.putIfAbsent("hotspot", if (now == "on") "off" else "on"); changed("hotspot", now) }
    }

    private var ssid = ""
    private var wifiJob: Job? = null
    /** Ağ adı bağlantıdan biraz sonra okunabiliyor. Ağ değişiminde eski ad için "koptu", yeni ad için "bağlandı" üretilir. */
    @Synchronized private fun wifi(on: Boolean) {
        wifiJob?.cancel()
        fun emit(value: String, name: String, switch: Boolean) =
            Engine.fire(Event("wifi", mapOf("state" to value, "ssid" to name, "switch" to if (switch) "yes" else "no")))
        if (!on) {
            if (known.put("wifi", "off") == "on") emit("off", ssid, false)
            ssid = ""
            return
        }
        wifiJob = scope.launch {
            delay(1500)
            val name = Engine.facts.read("ssid").orEmpty()
            val before = known.put("wifi", "on")
            val old = ssid
            ssid = name
            if (before == "off") emit("on", name, false)
            else if (old.isNotEmpty() && name.isNotEmpty() && old != name) { emit("off", old, true); emit("on", name, true) }
        }
    }

    private val internetCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = changed("internet", "on")
        override fun onLost(network: Network) = changed("internet", "off")
    }

    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            // Parça geçişindeki kısa sessizlik "durdu" sayılmasın.
            scope.launch { delay(1500); changed("music") }
        }
    }

    private fun state(type: String, value: String) = Engine.fire(Event(type, mapOf("state" to value)))

    /** Yalnız bilinen durum gerçekten değiştiyse olay üretir; sistem aynı durumu birden çok kez bildirebiliyor. */
    private fun changed(type: String, value: String? = Engine.facts.read(type)) {
        if (value == null) return
        val old = known.put(type, value)
        if (old != null && old != value) state(type, value)
    }

    @SuppressLint("MissingPermission") // İzin aşağıda denetleniyor.
    private fun bluetooth(intent: Intent, value: String) {
        if (!Accesses.granted(this, Access.BLUETOOTH)) return
        val name = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)?.name.orEmpty()
        Engine.fire(Event("bluetooth", mapOf("state" to value, "bt_name" to name)))
    }

    private var callNumber = ""
    private fun call(now: String) {
        val name = Engine.facts.phone.callerName(callNumber)
        fun state(type: String, value: String) = Engine.fire(Event(type, mapOf("state" to value, "call_number" to callNumber, "call_name" to name)))
        val before = callState
        callState = now
        if (before == now) return
        when (now) {
            TelephonyManager.EXTRA_STATE_RINGING -> state("call", "ringing")
            TelephonyManager.EXTRA_STATE_OFFHOOK -> { if (before == TelephonyManager.EXTRA_STATE_IDLE) state("call", "outgoing"); state("call", "active") }
            TelephonyManager.EXTRA_STATE_IDLE -> { state("call", if (before == TelephonyManager.EXTRA_STATE_RINGING) "missed" else "ended"); callNumber = "" }
        }
    }

    private fun pkg(intent: Intent, value: String) {
        val name = intent.data?.schemeSpecificPart ?: return
        Engine.fire(Event("package", mapOf("state" to value, "app_package" to name, "app_name" to Engine.appName(name))))
    }

    override fun onCreate() {
        super.onCreate()
        showForeground()
        motion = MotionWatcher(this) { type, value -> when (type) { "shake" -> Engine.fire(Event("shake")); "light" -> crossing(type, value); else -> if (type.startsWith("sensor:")) sensor(type.substringAfter(':'), value) else changed(type, value) } }
        watchers = Watchers(this, scope)
        for (type in listOf("wifi", "internet", "airplane", "battery_saver", "gps", "ringer", "dnd", "music", "dark", "orientation", "vpn", "nfc", "dock"))
            Engine.facts.read(type)?.let { known[type] = it }
        ssid = Engine.facts.read("ssid").orEmpty()

        // Hepsi yalnız sistemin gönderebildiği yayınlar. Bluetooth ve telefon ayrı süreçten geldiği için EXPORTED gerekiyor.
        ContextCompat.registerReceiver(this, receiver, IntentFilter().apply {
            listOf(Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_SCREEN_ON,
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT, Intent.ACTION_HEADSET_PLUG, Intent.ACTION_AIRPLANE_MODE_CHANGED,
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED, LocationManager.PROVIDERS_CHANGED_ACTION, AudioManager.RINGER_MODE_CHANGED_ACTION,
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED, BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED,
                TelephonyManager.ACTION_PHONE_STATE_CHANGED, Intent.ACTION_DREAMING_STARTED, Intent.ACTION_DREAMING_STOPPED,
                UsbManager.ACTION_USB_DEVICE_ATTACHED, UsbManager.ACTION_USB_DEVICE_DETACHED, NfcAdapter.ACTION_ADAPTER_STATE_CHANGED, Intent.ACTION_DOCK_EVENT, HOTSPOT).forEach(::addAction)
        }, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(this, receiver, IntentFilter().apply {
            listOf(Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_REPLACED).forEach(::addAction)
            addDataScheme("package")
        }, ContextCompat.RECEIVER_EXPORTED)

        val cm = getSystemService(ConnectivityManager::class.java)
        cm.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifiCallback)
        cm.registerDefaultNetworkCallback(internetCallback)
        cm.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), vpnCallback)
        getSystemService(AudioManager::class.java).registerAudioPlaybackCallback(playback, Handler(Looper.getMainLooper()))

        scope.launch { watchApps() }
        scope.launch { Engine.store.macros.collect { update() } }
        scope.launch { Engine.store.paused.collect { update() } }
        scope.launch { Engine.changes.collect { update() } }
        scope.launch { Engine.store.settings.map { it["service_text"] to it["service_icon"] }.distinctUntilChanged().drop(1).collect { showForeground() } }
    }

    /** Algılayıcılar pil harcar; yalnız kullanan makro varken açılır. */
    @Synchronized private fun update() {
        if (destroyed) return // Kapanırken sırada bekleyen güncelleme dinleyicileri yeniden açmasın.
        Engine.facts.places.watch(Engine.items("location"))
        val actions = Engine.items("intent").map { it["action"].trim() }.filter { it.isNotEmpty() }.toSet()
        if (actions != customActions) {
            if (customActions.isNotEmpty()) unregisterReceiver(custom)
            customActions = actions
            if (actions.isNotEmpty()) ContextCompat.registerReceiver(this, custom, IntentFilter().apply { actions.forEach(::addAction) }, ContextCompat.RECEIVER_EXPORTED)
        }
        val calendar = Engine.uses("calendar") && Accesses.granted(this, Access.CALENDAR)
        if (calendar != calendarWatched) {
            calendarWatched = calendar
            if (calendar) contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, calendarObserver) else contentResolver.unregisterContentObserver(calendarObserver)
        }
        watchers.update()
        val texts = Engine.items("notification_button").map { it["text"].trim() }.filter { it.isNotEmpty() }.distinct().take(3)
        if (texts != buttons) { buttons = texts; showForeground() }
        val used = Engine.items("sensor").map { "sensor:${it["sensor"]}" }.toSet()
        known.keys.removeIf { it.startsWith("sensor:") && it !in used }
        motion.watch(listOf("shake", "flip", "proximity", "light").filter { Engine.uses(it) }.toSet() + used)
        listOf("flip", "proximity", "light").filterNot { Engine.uses(it) }.forEach(known::remove)
        stopIfIdle()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        changed("dark", Engine.facts.dark(newConfig))
        changed("orientation", Engine.facts.orientation(newConfig))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        showForeground()
        update() // Sonradan verilen izinler (ör. konum) burada devreye girer.
        return START_STICKY
    }

    /** Kimlikli durdurma: sırada yeni bir başlatma varsa sistem servisi kapatmaz. */
    private fun stopIfIdle() {
        if (lastStartId != 0 && Engine.idle()) stopSelf(lastStartId)
    }

    private fun showForeground() {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Arka plan servisi", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, HomeActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val settings = Engine.store.settings.value
        val icon = when (settings["service_icon"]) { "star" -> R.drawable.ic_star; "home" -> R.drawable.ic_home; "work" -> R.drawable.ic_work; "car" -> R.drawable.ic_car
            "sleep" -> R.drawable.ic_sleep; "alert" -> R.drawable.ic_alert; else -> R.drawable.ic_stat }
        val n = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(icon)
            .setContentTitle("mustafadroid çalışıyor").setContentText(settings["service_text"] ?: "Makrolar olayları bekliyor").setContentIntent(open).setOngoing(true)
            .apply { buttons.forEach { addAction(0, it, RunReceiver.pending(this@EngineService, RunReceiver.BUTTON, it)) } }.build()
        ServiceCompat.startForeground(this, 1, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
    }

    /** Uygulama geçişlerini, yalnızca bunu kullanan makro varsa ve ekran açıksa okur. */
    private suspend fun watchApps() {
        val usage = getSystemService(UsageStatsManager::class.java)
        val power = getSystemService(PowerManager::class.java)
        var from = System.currentTimeMillis()
        var current = ""
        var screen = ""
        fun app(type: String) = Engine.fire(Event(type, mapOf("app_package" to current, "app_name" to Engine.appName(current))))
        while (currentCoroutineContext().isActive) {
            delay(1500)
            if (!Engine.uses("app_opened", "app_closed", "activity_opened") || !power.isInteractive || !Accesses.granted(this, Access.USAGE)) {
                from = System.currentTimeMillis()
                current = ""
                continue
            }
            val events = usage.queryEvents(from, System.currentTimeMillis()) ?: continue
            val e = UsageEvents.Event()
            while (events.getNextEvent(e)) {
                from = maxOf(from, e.timeStamp + 1)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && e.className != null && "${e.packageName}/${e.className}" != screen) {
                    screen = "${e.packageName}/${e.className}"
                    if (Engine.uses("activity_opened")) Engine.fire(Event("activity_opened", mapOf("app_package" to e.packageName, "app_name" to Engine.appName(e.packageName), "class" to e.className)))
                }
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && e.packageName != current) {
                    if (current.isNotEmpty()) app("app_closed")
                    current = e.packageName
                    app("app_opened")
                }
            }
        }
    }

    override fun onDestroy() {
        synchronized(this) {
            destroyed = true
            scope.cancel()
            unregisterReceiver(receiver)
            if (customActions.isNotEmpty()) unregisterReceiver(custom)
            customActions = emptySet()
            if (calendarWatched) contentResolver.unregisterContentObserver(calendarObserver)
        }
        Engine.facts.places.watch(emptyList())
        getSystemService(ConnectivityManager::class.java).let { it.unregisterNetworkCallback(wifiCallback); it.unregisterNetworkCallback(internetCallback); it.unregisterNetworkCallback(vpnCallback) }
        getSystemService(AudioManager::class.java).unregisterAudioPlaybackCallback(playback)
        motion.watch(emptySet())
        watchers.close()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object { const val CHANNEL = "service"; const val HOTSPOT = "android.net.wifi.WIFI_AP_STATE_CHANGED" }
}
