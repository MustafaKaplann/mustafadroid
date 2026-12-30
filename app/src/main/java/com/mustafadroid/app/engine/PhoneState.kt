@file:Suppress("DEPRECATION") // Yeni karşılıklar ya geri çağrı istiyor ya da minSdk 26'da yok.

package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.*
import com.mustafadroid.app.core.Access
import com.mustafadroid.app.core.Event
import kotlinx.coroutines.*
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/** Hücresel ağ, IP adresi ve veri kullanımı. Bilinmeyen değer null döner. */
@SuppressLint("MissingPermission") // Her okuma izin yoksa null'a düşer.
class PhoneState(private val context: Context) {
    private val tm = context.getSystemService(TelephonyManager::class.java)
    private fun onOff(b: Boolean) = if (b) "on" else "off"
    private fun global(key: String) = Settings.Global.getInt(context.contentResolver, key, 0) == 1

    fun read(name: String): String? = runCatching {
        when (name) {
            "network_type" -> if (Accesses.granted(context, Access.PHONE_STATE)) type(tm.dataNetworkType) else null
            "signal" -> if (Build.VERSION.SDK_INT >= 28) onOff((tm.signalStrength?.level ?: 0) > 0) else null
            "sim" -> when (tm.simState) { TelephonyManager.SIM_STATE_READY -> "on"; TelephonyManager.SIM_STATE_ABSENT -> "off"; else -> null }
            "roaming" -> onOff(tm.isNetworkRoaming)
            "roaming_allowed" -> onOff(if (Build.VERSION.SDK_INT >= 29) tm.isDataRoamingEnabled else global(Settings.Global.DATA_ROAMING))
            "data" -> onOff(tm.isDataEnabled)
            "ip" -> ip()
            // Paylaşım açılınca telefonda bu adla bir ağ arayüzü belirir.
            "usb_tether" -> onOff(NetworkInterface.getNetworkInterfaces().asSequence().any { it.isUp && Regex("(rndis|usb|ncm)\\d+").matches(it.name) })
            "hotspot" -> when (context.registerReceiver(null, IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED"))?.getIntExtra("wifi_state", 0)) { 13 -> "on"; 11 -> "off"; else -> null }
            else -> null
        }
    }.getOrNull()

    private fun type(t: Int) = when (t) {
        TelephonyManager.NETWORK_TYPE_UNKNOWN -> "none"
        TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT, TelephonyManager.NETWORK_TYPE_GSM -> "2g"
        TelephonyManager.NETWORK_TYPE_LTE, TelephonyManager.NETWORK_TYPE_IWLAN -> "4g"
        TelephonyManager.NETWORK_TYPE_NR -> "5g"
        else -> "3g"
    }

    private fun ip(): String? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val all = cm.getLinkProperties(cm.activeNetwork)?.linkAddresses.orEmpty().map { it.address }.filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
        return (all.firstOrNull { it is Inet4Address } ?: all.firstOrNull())?.hostAddress
    }

    /** Telefonun o an gördüğü baz istasyonlarının numaraları. */
    fun cells(): List<String> {
        if (!Accesses.foregroundLocation(context)) return emptyList()
        return runCatching {
            tm.allCellInfo.orEmpty().mapNotNull { c ->
                val id: Long = when {
                    c is CellInfoGsm -> c.cellIdentity.cid.toLong()
                    c is CellInfoWcdma -> c.cellIdentity.cid.toLong()
                    c is CellInfoLte -> c.cellIdentity.ci.toLong()
                    Build.VERSION.SDK_INT >= 29 && c is CellInfoNr -> (c.cellIdentity as CellIdentityNr).nci
                    else -> return@mapNotNull null
                }
                id.takeIf { it > 0 && it != Int.MAX_VALUE.toLong() && it != Long.MAX_VALUE }?.toString()
            }.distinct()
        }.getOrDefault(emptyList())
    }

    fun nearCell(ids: String): String? {
        val now = cells().ifEmpty { return null }
        return onOff(ids.split(',').any { it.trim() in now })
    }

    /** Megabayt. */
    fun dataUsed(period: String): Long? {
        if (!Accesses.granted(context, Access.USAGE)) return null
        val from = LocalDate.now().let { if (period == "month") it.withDayOfMonth(1) else it }.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return runCatching {
            context.getSystemService(NetworkStatsManager::class.java).querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, from, System.currentTimeMillis())
                .let { (it.rxBytes + it.txBytes) / 1_000_000 }
        }.getOrNull()
    }

    fun callerName(number: String): String {
        if (number.isBlank() || !Accesses.granted(context, Access.CONTACTS)) return ""
        return runCatching {
            context.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)), arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull().orEmpty()
    }
}

/** Algılayıcıların tek seferlik okunması. */
class Sensors(context: Context) {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val handler by lazy { Handler(HandlerThread("sensors").apply { start() }.looper) }

    /** Ana iş parçacığında çağrılsa da kilitlenmez: değer başka bir iş parçacığında alınır. En çok 0,7 saniye bekler. */
    fun values(type: Int): FloatArray? {
        val sensor = manager.getDefaultSensor(type) ?: return null
        val got = CountDownLatch(1)
        var result: FloatArray? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { if (result == null) { result = e.values.clone(); got.countDown() } }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
        }
        if (!manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI, handler)) return null
        try { got.await(700, TimeUnit.MILLISECONDS) } finally { manager.unregisterListener(listener) }
        return result
    }

    fun read(name: String): String? = types[name]?.let(::values)?.let { "%.1f".format(java.util.Locale.ROOT, amount(it, name)) }

    fun flip(): String? = values(Sensor.TYPE_ACCELEROMETER)?.let { if (it[2] < -8.5f) "down" else if (it[2] > 8.5f) "up" else "other" }
    fun near(): String? = values(Sensor.TYPE_PROXIMITY)?.let { if (it[0] < minOf(manager.getDefaultSensor(Sensor.TYPE_PROXIMITY)!!.maximumRange, 5f)) "near" else "far" }

    companion object {
        val types = mapOf("light" to Sensor.TYPE_LIGHT, "proximity" to Sensor.TYPE_PROXIMITY, "pressure" to Sensor.TYPE_PRESSURE, "magnetic" to Sensor.TYPE_MAGNETIC_FIELD,
            "acceleration" to Sensor.TYPE_ACCELEROMETER, "humidity" to Sensor.TYPE_RELATIVE_HUMIDITY, "temperature" to Sensor.TYPE_AMBIENT_TEMPERATURE, "hinge" to 36 /* TYPE_HINGE_ANGLE, API 30 */)
        /** Üç eksenli algılayıcılarda yön değil büyüklük kullanılır. */
        fun amount(v: FloatArray, name: String) = if (name == "magnetic" || name == "acceleration") sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) else v[0]
    }
}

/** Kameranın ve fenerin durumu yalnız geri çağrıyla öğrenilebiliyor; bu yüzden süreç boyunca dinlenir. İzin istemez, görüntüye erişmez. */
class CameraState(context: Context, private val scope: CoroutineScope) {
    private val busy = HashSet<String>()
    private val lit = HashSet<String>()
    @Volatile var camera: String? = null; private set
    @Volatile var torch: String? = null; private set
    private var cameraJob: Job? = null
    private var torchJob: Job? = null

    init {
        val cm = context.getSystemService(CameraManager::class.java)
        val main = Handler(Looper.getMainLooper())
        runCatching {
            cm.registerAvailabilityCallback(object : CameraManager.AvailabilityCallback() {
                override fun onCameraAvailable(id: String) { busy -= id; cameraChanged() }
                override fun onCameraUnavailable(id: String) { busy += id; cameraChanged() }
            }, main)
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, on: Boolean) { if (on) lit += id else lit -= id; torchChanged() }
                override fun onTorchModeUnavailable(id: String) { lit -= id; torchChanged() }
            }, main)
        }
    }

    /** Ön ve arka kamera arasında geçerken arada "kapandı" üretilmesin. */
    private fun cameraChanged() {
        val now = if (busy.isEmpty()) "off" else "on"
        cameraJob?.cancel()
        cameraJob = scope.launch { delay(1000); val old = camera; camera = now; if (old != null && old != now) Engine.fire(Event("camera", mapOf("state" to now))) }
    }

    private fun torchChanged() {
        val now = if (lit.isEmpty()) "off" else "on"
        torchJob?.cancel()
        torchJob = scope.launch { delay(200); val old = torch; torch = now; if (old != null && old != now) Engine.fire(Event("torch", mapOf("state" to now))) }
    }
}
