package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.*
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Telephony
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import com.mustafadroid.app.core.*
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque

/** Sistemin haber vermediği ya da yalnız kullanılırken dinlenmesi gereken durumlar. Kullanan makro yoksa hiçbiri açık kalmaz. */
@SuppressLint("MissingPermission") // İzin her girişte denetleniyor.
class Watchers(private val context: Context, private val scope: CoroutineScope) {
    private val main = Handler(Looper.getMainLooper())
    private val resolver = context.contentResolver
    private val known = ConcurrentHashMap<String, String>()

    /** Açma ve kapama işlerini tek yerde tutar. */
    private inner class Toggle(val on: () -> Unit, val off: () -> Unit) {
        private var active = false
        fun set(want: Boolean) {
            if (want == active) return
            active = want
            runCatching { if (want) on() else off() }.onFailure { active = false; Engine.store.addLog("Hata, dinleyici: ${it.message}") }
        }
    }

    // --- Gönderilen SMS, çekilen fotoğraf ---
    private class Row(val id: Long, val a: String, val b: String)
    private fun rows(uri: Uri, columns: Array<String>, after: Long): List<Row> =
        resolver.query(uri, columns, "${columns[0]}>?", arrayOf("$after"), "${columns[0]} DESC")?.use { c ->
            buildList { while (c.moveToNext() && size < 20) add(Row(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty())) }
        }.orEmpty().reversed()

    /** Bir tabloya eklenen yeni satırları bildirir; kayıt anında var olanlar sayılmaz. */
    private inner class Table(val uri: Uri, val columns: Array<String>, val wait: Long, val fresh: (Row) -> Unit) {
        private var last = 0L
        private var job: Job? = null
        private val observer = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) { job?.cancel(); job = scope.launch { delay(wait); runCatching { check() }.onFailure { Engine.store.addLog("Hata, izleme: ${it.message}") } } }
        }
        @Synchronized private fun check() = rows(uri, columns, last).forEach { last = maxOf(last, it.id); fresh(it) }
        val toggle = Toggle({
            last = resolver.query(uri, arrayOf(columns[0]), null, null, "${columns[0]} DESC")?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L
            resolver.registerContentObserver(if (uri == Telephony.Sms.Sent.CONTENT_URI) Telephony.Sms.CONTENT_URI else uri, true, observer)
        }, { resolver.unregisterContentObserver(observer) })
    }

    private val sms = Table(Telephony.Sms.Sent.CONTENT_URI, arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY), 500) {
        Engine.fire(Event("sms_sent", mapOf("sms_to" to it.a, "sms_text" to it.b)))
    }

    @Suppress("DEPRECATION")
    private val path = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
    private fun media(base: Uri, video: Boolean) = Table(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, path), 1500) { r ->
        val kind = when {
            !video && r.b.contains("screenshot", ignoreCase = true) -> "screenshot"
            // İndirilen ve gelen resimler sayılmaz, yalnız kameranın klasörü.
            r.b.contains("DCIM", ignoreCase = true) && !r.b.contains("screen", ignoreCase = true) -> if (video) "video" else "photo"
            else -> return@Table
        }
        val screen = if (kind == "screenshot" && Engine.items("photo").any { it["contains"].isNotBlank() }) UiService.live?.readScreen().orEmpty() else ""
        Engine.fire(Event("photo", mapOf("kind" to kind, "file_name" to r.a, "file_uri" to ContentUris.withAppendedId(base, r.id).toString(), "screen" to screen)))
    }
    private val photos = media(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false)
    private val videos = media(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)

    // --- Mikrofon ---
    private val audio = context.getSystemService(AudioManager::class.java)
    private val recording = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) = state("mic", if (configs.isNullOrEmpty()) "off" else "on")
    }
    private val mic = Toggle({ known["mic"] = Engine.facts.read("mic") ?: "off"; audio.registerAudioRecordingCallback(recording, main) }, { audio.unregisterAudioRecordingCallback(recording) })

    // --- Kulaklık düğmesi ---
    private var session: MediaSession? = null
    private var presses = 0
    private var pressJob: Job? = null
    private val button = Toggle({
        session = MediaSession(context, "mustafadroid").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onMediaButtonEvent(intent: Intent): Boolean {
                    val e = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
                    if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) when (e.keyCode) {
                        // Bazı kulaklıklar iki ve üç basışı kendisi "sonraki" ve "önceki" tuşuna çevirir.
                        KeyEvent.KEYCODE_MEDIA_NEXT -> press(2)
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> press(3)
                        KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> press(1)
                        else -> return false
                    }
                    return true
                }
            }, main)
            setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE)
                .setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
            isActive = true
        }
        // Sistem düğmeyi son ses çalan uygulamaya gönderir; bu yüzden kısa bir sessizlik çalınır.
        scope.launch { runCatching { silence() } }
    }, { session?.release(); session = null })

    private fun press(n: Int) {
        presses += n
        pressJob?.cancel()
        pressJob = scope.launch { delay(600); val n = presses; presses = 0; Engine.fire(Event("media_button", mapOf("count" to "$n"))) }
    }

    private suspend fun silence() {
        val data = ShortArray(4000)
        val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(8000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(data.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
        try { t.write(data, 0, data.size); t.play(); delay(600) } finally { t.release() }
    }

    // --- Çalan şarkı ---
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, NotificationWatcher::class.java)
    private val playing = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }
    private val track = Toggle({
        sessions.addOnActiveSessionsChangedListener(sessionsChanged, listener, main)
        follow(sessions.getActiveSessions(listener))
    }, { sessions.removeOnActiveSessionsChangedListener(sessionsChanged); follow(emptyList()) })

    @Synchronized private fun follow(now: List<MediaController>) {
        val tokens = now.map { it.sessionToken }.toSet()
        playing.filterKeys { it !in tokens }.forEach { (t, p) -> p.first.unregisterCallback(p.second); playing -= t }
        for (c in now) if (c.sessionToken !in playing) {
            val cb = object : MediaController.Callback() { override fun onMetadataChanged(m: MediaMetadata?) = song(c, m, true) }
            c.registerCallback(cb, main)
            playing[c.sessionToken] = c to cb
            song(c, c.metadata, false)
        }
    }

    private fun song(c: MediaController, m: MediaMetadata?, report: Boolean) {
        val title = m?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = m?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        if (title.isEmpty() || known.put("track:${c.packageName}", "$title\n$artist") == "$title\n$artist" || !report) return
        Engine.fire(Event("track", mapOf("track_title" to title, "track_artist" to artist, "app_package" to c.packageName, "app_name" to Engine.appName(c.packageName))))
    }

    // --- Yürüme, koşma, araç ---
    private val steps = ConcurrentLinkedDeque<Long>()
    private val guess = ActivityGuess()
    @Volatile private var speed: Pair<Double, Long>? = null
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val stepListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) { steps += SystemClock.elapsedRealtime() }
        override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
    }
    private val stepper = Toggle({
        val s = sensors.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        if (s == null || !sensors.registerListener(stepListener, s, SensorManager.SENSOR_DELAY_NORMAL)) error("telefonda adım algılayıcısı yok")
    }, { sensors.unregisterListener(stepListener); steps.clear() })
    private val lm = context.getSystemService(LocationManager::class.java)
    private val mover = object : LocationListener {
        override fun onLocationChanged(l: Location) { if (l.hasSpeed()) speed = l.speed.toDouble() to SystemClock.elapsedRealtime() }
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
        @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    }
    private val moving = Toggle({ lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 30_000L, 0f, mover, Looper.getMainLooper()) }, { lm.removeUpdates(mover); speed = null })

    private fun activity() {
        val now = SystemClock.elapsedRealtime()
        while (steps.peekFirst()?.let { now - it > 30_000 } == true) steps.pollFirst()
        guess.update(steps.size * 2, speed?.takeIf { now - it.second < 90_000 }?.first)?.let { Engine.fire(Event("activity", mapOf("state" to it))) }
    }

    // --- Bluetooth yayını ---
    private var beaconNames = emptySet<String>()
    private var scanStart = 0L
    private var scanning = false
    private val heard = ConcurrentHashMap<String, Long>()
    private val near = ConcurrentHashMap.newKeySet<String>()
    private fun scanner() = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
    private val scan = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            val now = SystemClock.elapsedRealtime()
            beaconNames.filter { it.equals(r.device.address, ignoreCase = true) || it == r.scanRecord?.deviceName }.forEach { name ->
                heard[name] = now
                // Dinleme başlar başlamaz duyulan cihaz zaten yakındaydı.
                if (near.add(name) && now - scanStart > 15_000) Engine.fire(Event("beacon", mapOf("state" to "on", "name" to name)))
            }
        }
        override fun onScanFailed(code: Int) { scanning = false }
    }

    @Synchronized private fun beacons(names: Set<String>) {
        if (names != beaconNames) { stopScan(); beaconNames = names; near.retainAll(names); heard.keys.retainAll(names) }
        if (names.isEmpty()) return
        if (!scanning) scanner()?.let { s ->
            // Süzgeçsiz tarama ekran kapanınca sistemce durdurulur.
            val filters = names.map { ScanFilter.Builder().apply { if (BluetoothAdapter.checkBluetoothAddress(it.uppercase())) setDeviceAddress(it.uppercase()) else setDeviceName(it) }.build() }
            scanStart = SystemClock.elapsedRealtime()
            scanning = runCatching { s.startScan(filters, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build(), scan) }.isSuccess
        }
        val now = SystemClock.elapsedRealtime()
        near.filter { now - (heard[it] ?: 0) > 60_000 }.forEach { near -= it; Engine.fire(Event("beacon", mapOf("state" to "off", "name" to it))) }
    }

    private fun stopScan() { if (scanning) runCatching { scanner()?.stopScan(scan) }; scanning = false }

    // --- Klasörler ---
    private val folders = ConcurrentHashMap<String, Map<String, String>>()
    private fun folders() {
        val used = Engine.items("file_changed").map { it["folder"] }.filter { it.isNotBlank() }.toSet()
        folders.keys.retainAll(used)
        for (f in used) {
            val tree = f.toUri()
            val ids = HashMap<String, String>()
            val now = HashMap<String, String>()
            val list = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            // İzin kalkmış ya da klasör silinmişse eldeki liste korunur; yoksa her dosya silinmiş görünürdü.
            val c = runCatching { resolver.query(list, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE), null, null, null) }.getOrNull() ?: continue
            c.use { while (it.moveToNext()) {
                val name = it.getString(1) ?: continue
                // Henüz inmekte olan dosyalar sayılmaz.
                if (name.startsWith(".") || partial.any { p -> name.endsWith(p, ignoreCase = true) }) continue
                ids[name] = it.getString(0); now[name] = "${it.getLong(2)}:${it.getLong(3)}"
            } }
            val old = folders.put(f, now) ?: continue
            fileChanges(old, now).take(50).forEach { (name, what) ->
                val uri = ids[name]?.let { DocumentsContract.buildDocumentUriUsingTree(tree, it).toString() }.orEmpty()
                Engine.fire(Event("file_changed", mapOf("folder" to f, "what" to what, "file_name" to name, "file_uri" to uri)))
            }
        }
    }

    // --- Sistem günlüğü ---
    private var logProcess: Process? = null
    private val logPid = Regex("""\(\s*(\d+)\)""")
    private val logcat = Toggle({
        val p = ProcessBuilder("logcat", "-v", "brief", "-T", "1").redirectErrorStream(true).start()
        logProcess = p
        scope.launch(Dispatchers.IO) {
            val last = HashMap<String, Long>()
            runCatching { p.inputStream.bufferedReader().forEachLine { line ->
                // Kendi satırlarımız sayılsaydı makro kendini tetiklerdi.
                if (logPid.find(line)?.groupValues?.get(1) == "${android.os.Process.myPid()}") return@forEachLine
                val now = SystemClock.elapsedRealtime()
                Engine.items("logcat").map { it["contains"] }.toSet().forEach { want ->
                    if (want.isNotBlank() && line.contains(want.trim(), ignoreCase = true) && now - (last[want] ?: -1000) >= 1000) { last[want] = now; Engine.fire(Event("logcat", mapOf("contains" to want, "log_line" to line.take(2000)))) }
                }
            } }
        }
    }, { logProcess?.destroy(); logProcess = null })

    private val http = HttpServer(scope)
    private val webhooks = Webhooks(scope)
    private val watchLink = WatchBridge(context, scope)
    private val plugins = Plugins.Watch(context, scope).let { Toggle(it::start, it::stop) }

    // --- Spotify ---
    private val spotifyReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            // Bu yayını başka uygulamalar da yollayabilir; içeriği yalnız metin olarak kullanılır.
            runCatching {
                val song = mapOf("track_title" to i.getStringExtra("track").orEmpty(), "track_artist" to i.getStringExtra("artist").orEmpty())
                if (i.action == SPOTIFY_TRACK) { if (known.put("spotify", song.toString()) != song.toString() && song["track_title"] != "") Engine.fire(Event("spotify", song + ("state" to "track"))) }
                else { val now = if (i.getBooleanExtra("playing", false)) "play" else "pause"; if (known.put("spotify_play", now) != now) Engine.fire(Event("spotify", song + ("state" to now))) }
            }
        }
    }
    private val spotify = Toggle({ ContextCompat.registerReceiver(context, spotifyReceiver, IntentFilter().apply { addAction(SPOTIFY_TRACK); addAction(SPOTIFY_PLAY) }, ContextCompat.RECEIVER_EXPORTED) }, { context.unregisterReceiver(spotifyReceiver) })

    // --- Yoklama ---
    private fun state(type: String, value: String) { val old = known.put(type, value); if (old != null && old != value) Engine.fire(Event(type, mapOf("state" to value))) }

    /** Değer değiştiyse olay üretir; ilk okuma yalnız başlangıç değeridir. */
    private fun poll(key: String, value: String?, event: (old: String, now: String) -> Event) {
        if (value == null) return
        val old = known.put(key, value)
        if (old != null && old != value) Engine.fire(event(old, value))
    }

    private var weatherAt = 0L
    private val weather = HashMap<String, Boolean>()
    private suspend fun weather() {
        val items = Engine.items("weather")
        weather.keys.retainAll(items.map { it.id }.toSet())
        // Yeni eklenen makro yarım saat beklemesin.
        if (items.isEmpty() || (items.all { it.id in weather } && SystemClock.elapsedRealtime() - weatherAt < 30 * 60_000)) return
        if (SystemClock.elapsedRealtime() - weatherAt < 5 * 60_000 && weatherAt > 0) return
        weatherAt = SystemClock.elapsedRealtime()
        for ((p, list) in items.groupBy { it["place"] }) {
            val w = runCatching { Engine.weather(p) }.onFailure { if (it is CancellationException) throw it; Engine.store.addLog("Hava durumu alınamadı: ${it.message}") }.getOrNull() ?: continue
            for (t in list) { val now = w.holds(t); if (weather.put(t.id, now) == false && now) Engine.fire(Event("weather", w.data() + ("item_id" to t.id))) }
        }
    }

    private fun pollAll() {
        val used = HashSet<String>()
        fun check(key: String, value: () -> String?, event: (String, String) -> Event) { used += key; poll("poll:$key", value(), event) }
        for (type in simple) if (Engine.uses(type)) check(type, { Engine.facts.read(type) }) { _, now -> Event(type, mapOf("state" to now)) }
        if (Engine.uses("ip")) check("ip", { Engine.facts.read("ip") }) { _, now -> Event("ip", mapOf("ip" to now)) }
        Engine.items("cell").map { it["cells"] }.toSet().forEach { c -> check("cell:$c", { Engine.facts.read("cell:$c") }) { _, now -> Event("cell", mapOf("state" to now, "cells" to c)) } }
        Engine.items("a11y_service").map { it["name"] }.toSet().forEach { n -> check("a11y:$n", { Engine.facts.read("a11y_service:$n") }) { _, now -> Event("a11y_service", mapOf("state" to now, "name" to n)) } }
        Engine.items("system_setting").map { it["table"] to it["key"].trim() }.toSet().forEach { (t, k) ->
            check("setting:$t:$k", { Engine.facts.read("setting:$t:$k") }) { _, now -> Event("system_setting", mapOf("table" to t, "key" to k, "setting_value" to now)) }
        }
        Engine.items("data_used").map { it["period"] }.toSet().forEach { p ->
            check("used:$p", { Engine.facts.read("data_used:$p") }) { old, now -> Event("data_used", mapOf("period" to p, "previous" to old, "level" to now)) }
        }
        known.keys.removeIf { it.startsWith("poll:") && it.removePrefix("poll:") !in used }
    }

    private val loop = scope.launch {
        while (isActive) {
            runCatching {
                pollAll()
                if (Engine.uses("activity")) activity()
                beacons(if (Accesses.granted(context, Access.BEACON)) Engine.items("beacon").map { it["name"].trim() }.filter { it.isNotEmpty() }.toSet() else emptySet())
                folders()
                if (Engine.uses("helper", "quick_switch") || HelperClient.live) { HelperClient.check(); state("helper", if (HelperClient.live) "on" else "off") }
                weather()
            }.onFailure { if (it is CancellationException) throw it; Engine.store.addLog("Hata, izleme: ${it.message}") }
            delay(20_000)
        }
    }

    @Synchronized fun update() {
        fun want(type: String, access: Access? = null) = Engine.uses(type) && (access == null || Accesses.granted(context, access))
        sms.toggle.set(want("sms_sent", Access.SMS_READ))
        val media = want("photo", Access.MEDIA)
        photos.toggle.set(media && Engine.items("photo").any { it["kind"] != "video" })
        videos.toggle.set(media && Engine.items("photo").any { it["kind"] == "video" })
        mic.set(want("mic"))
        main.post { button.set(!closed && want("media_button")); track.set(!closed && want("track", Access.NOTIFICATION_LISTENER)) }
        logcat.set(want("logcat", Access.LOGS))
        http.update(if (closed) emptySet() else (Engine.items("http_request") + Engine.items("mcp")).filter { it["key"].isNotBlank() }.mapNotNull { it["port"].trim().toIntOrNull() }.toSet())
        webhooks.update(if (closed) emptySet() else Engine.items("webhook").filter { UrlPolicy.error(it["server"]) == null && it["topic"].isNotBlank() }.map { it["server"].trim().trimEnd('/') to it["topic"].trim() }.toSet())
        watchLink.update(!closed && want("watch_button", Access.BLUETOOTH))
        plugins.set(want("plugin")); spotify.set(want("spotify"))
        stepper.set(want("activity", Access.ACTIVITY))
        moving.set(want("activity", Access.ACTIVITY) && Engine.items("activity").any { it["state"] == "vehicle" } && Accesses.foregroundLocation(context))
    }

    @Volatile private var closed = false
    @Synchronized fun close() {
        closed = true
        loop.cancel()
        listOf(sms.toggle, photos.toggle, videos.toggle, mic, stepper, moving, logcat, plugins, spotify).forEach { it.set(false) }
        http.update(emptySet()); webhooks.update(emptySet()); watchLink.update(false)
        main.post { button.set(false); track.set(false) }
        stopScan()
    }

    private companion object { val partial = listOf(".crdownload", ".part", ".partial", ".tmp", ".download"); val simple = listOf("network_type", "signal", "sim", "roaming", "data", "usb_tether", "auto_rotate", "sync", "android_auto", "work_profile", "watch")
        const val SPOTIFY_TRACK = "com.spotify.music.metadatachanged"; const val SPOTIFY_PLAY = "com.spotify.music.playbackstatechanged" }
}
