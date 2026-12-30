package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.AlarmClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.view.KeyEvent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.mustafadroid.app.R
import com.mustafadroid.app.core.Access
import com.mustafadroid.app.core.Event
import com.mustafadroid.app.core.Item
import com.mustafadroid.app.core.LoopGuard
import com.mustafadroid.app.core.PhoneNumber
import com.mustafadroid.app.core.Place
import com.mustafadroid.app.core.Weather
import com.mustafadroid.app.core.UrlPolicy
import com.mustafadroid.app.core.parseTime
import kotlinx.coroutines.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** Eylemlerin cihazdaki karşılığı. Başarısızlıkta istisna atar; Runner günlüğe yazar. */
class DeviceActions(private val context: Context) {
    private val nextNotification = AtomicInteger(100)

    /** Sihirli metinden gelen sayı ondalıklı veya aralık dışı olabilir. */
    internal fun Item.number(key: String, range: LongRange): Long =
        (this[key].trim().toDoubleOrNull() ?: error("sayı değil: ${this[key]}")).toLong().coerceIn(range)

    suspend fun perform(a: Item, event: Event, fill: (String) -> String, setVar: (String, String) -> Unit) {
        when (a.type) {
            "notify" -> notify(a["title"], a["text"], a["button"], a["macro"])
            "overlay_text" -> { need(Access.OVERLAY); Engine.overlays.showText(a["text"], a.number("seconds", 0L..86_400L), a["side"]) }
            "overlay_hide" -> Engine.overlays.hideText()

            "sync" -> ContentResolver.setMasterSyncAutomatically(a["state"] == "on")
            "get_location" -> setVar(a["var"].trim(), Engine.facts.places.current().toString())
            "nav" -> screen().press(a["key"])
            "click_text" -> screen().clickText(a["text"])
            "tap" -> screen().tap(a.number("x", 0L..100L), a.number("y", 0L..100L), a["long"] == "yes")
            "swipe" -> screen().swipe(a["dir"])
            "type_text" -> screen().typeText(a["text"])
            "read_screen" -> setVar(a["var"].trim(), screen().readScreen())
            "wait_text" -> {
                val s = screen()
                val found = withTimeoutOrNull(a.number("seconds", 1L..600L) * 1000) { while (!s.readScreen().contains(a["text"], ignoreCase = true)) delay(500); true } ?: false
                if (a["var"].isNotBlank()) setVar(a["var"].trim(), if (found) "evet" else "hayır") else if (!found) error("yazı belirmedi: ${a["text"]}")
            }

            "call_answer" -> answer(true)
            "call_end" -> answer(false)
            "send_sms" -> sendSms(a["number"], a["text"])
            "close_app" -> context.getSystemService(ActivityManager::class.java).killBackgroundProcesses(a["package"])
            "send_intent" -> sendIntent(a)
            "file_write" -> files.write(a["name"], a["text"], append = a["mode"] != "replace")
            "file_read" -> setVar(a["var"].trim(), files.read(a["name"]))
            "file_delete" -> files.delete(a["name"])
            "toast" -> withContext(Dispatchers.Main) { Toast.makeText(context, a["text"], Toast.LENGTH_LONG).show() }
            "message" -> prompt("message", a["title"], a["text"])
            "ask" -> setVar(a["var"].trim(), prompt("ask", "", a["text"]))
            "input" -> setVar(a["var"].trim(), prompt("input", "", a["text"]))
            "choose" -> {
                val options = a["options"].split(',').map { it.trim() }.filter { it.isNotEmpty() }
                if (options.isEmpty()) error("seçenek yok")
                setVar(a["var"].trim(), prompt("choose", "", a["text"], options))
            }

            "volume" -> {
                val s = stream(a["stream"])
                audio().setStreamVolume(s, ((audio().getStreamMaxVolume(s) * a.number("level", 0L..100L) + 50) / 100).toInt(), 0)
            }
            "volume_step" -> audio().adjustStreamVolume(stream(a["stream"]), if (a["dir"] == "down") AudioManager.ADJUST_LOWER else AudioManager.ADJUST_RAISE, 0)
            "ringer" -> { need(Access.DND); audio().ringerMode = when (a["mode"]) {
                "silent" -> AudioManager.RINGER_MODE_SILENT
                "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
                else -> AudioManager.RINGER_MODE_NORMAL
            } }
            "dnd" -> { need(Access.DND); context.getSystemService(NotificationManager::class.java).setInterruptionFilter(when (a["mode"]) {
                "priority" -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
                "alarms" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
                "none" -> NotificationManager.INTERRUPTION_FILTER_NONE
                else -> NotificationManager.INTERRUPTION_FILTER_ALL
            }) }
            "media" -> {
                val code = when (a["key"]) {
                    "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
                    "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                    "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                    "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                }
                audio().dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                audio().dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            }
            "sound" -> sound(a["sound"], a.number("seconds", 1L..60L))
            "speak" -> speak(a["text"])
            "vibrate" -> context.getSystemService(Vibrator::class.java)
                .vibrate(VibrationEffect.createOneShot(a.number("ms", 1L..10_000L), VibrationEffect.DEFAULT_AMPLITUDE))

            "brightness" -> {
                system(Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                system(Settings.System.SCREEN_BRIGHTNESS, (a.number("level", 0L..100L) * 255 / 100).toInt().coerceAtLeast(1))
            }
            "auto_brightness" -> system(Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (a["state"] == "on") Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            "screen_timeout" -> system(Settings.System.SCREEN_OFF_TIMEOUT, (a.number("seconds", 15L..3600L) * 1000).toInt())
            "auto_rotate" -> system(Settings.System.ACCELEROMETER_ROTATION, if (a["state"] == "on") 1 else 0)
            "screen_on" -> screenOn(a.number("seconds", 1L..600L))
            "flashlight" -> flashlight(a["state"])
            "bluetooth_set" -> bluetooth(a["state"] == "on")
            "settings_screen" -> open(Intent(when (a["page"]) {
                "wifi" -> Settings.ACTION_WIFI_SETTINGS
                "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
                "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                "nfc" -> Settings.ACTION_NFC_SETTINGS
                "sound" -> Settings.ACTION_SOUND_SETTINGS
                "display" -> Settings.ACTION_DISPLAY_SETTINGS
                "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
                else -> Settings.ACTION_SETTINGS
            }))

            "launch_app" -> open(context.packageManager.getLaunchIntentForPackage(a["package"]) ?: error("uygulama bulunamadı"))
            "home" -> open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            "open_url" -> {
                val uri = a["url"].trim().toUri()
                if (uri.scheme?.lowercase() !in setOf("http", "https")) error("yalnızca http ve https açılabilir")
                open(Intent(Intent.ACTION_VIEW, uri))
            }
            "dial" -> open(Intent(Intent.ACTION_DIAL, phone(a["number"])))
            "call" -> { need(Access.CALL); open(Intent(Intent.ACTION_CALL, phone(a["number"]))) }
            "email" -> open(Intent(Intent.ACTION_SENDTO, "mailto:${Uri.encode(a["to"].trim(), "@,")}".toUri())
                .putExtra(Intent.EXTRA_SUBJECT, a["subject"]).putExtra(Intent.EXTRA_TEXT, a["text"]))
            "share" -> open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, a["text"]), null))
            "clipboard" -> copy(a["text"])
            "alarm" -> {
                val time = parseTime(a["time"]) ?: error("saat anlaşılamadı")
                open(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, time.hour).putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, a["text"]).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            }
            "timer" -> open(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, a.number("seconds", 1L..86_400L).toInt())
                .putExtra(AlarmClock.EXTRA_MESSAGE, a["text"]).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "http" -> {
                val body = http(a["method"], a["url"].trim(), a["body"])
                if (a["var"].isNotBlank()) setVar(a["var"].trim(), body)
            }

            "reply" -> watcher().reply(notificationKey(event), a["text"])
            "dismiss" -> watcher().dismiss(notificationKey(event))
            "clear_notifications" -> watcher().clear(a["package"])

            "macro_state" -> Engine.changeState(a["macro"], a["state"])
            else -> if (!manage.perform(a, setVar) && !phone.perform(a, event, setVar) && !screens.perform(a, fill, setVar) && !systems.perform(a, event, setVar) && !smart.perform(a, event, fill, setVar)) error("bilinmeyen eylem")
        }
    }

    internal val files = Files(context)
    private val manage = ManageActions(context, this)
    private val phone = PhoneActions(context, this)
    private val screens = ScreenActions(context, this)
    private val systems = SystemActions(context, this)
    private val smart = SmartActions(context, this)

    internal suspend fun weather(place: String): Weather =
        Weather.parse(http("GET", Weather.url(Place.parse(place) ?: error("yer anlaşılamadı")), ""))
    /** SMS ücretli olabilir: bütün makrolar toplam dakikada 5. */
    private val smsGuard = LoopGuard(limit = 5, windowMs = 60_000, resetOnBlock = false)

    internal fun screen(): UiService { need(Access.ACCESSIBILITY); return UiService.live ?: error("erişilebilirlik servisi henüz bağlanmadı") }

    @SuppressLint("MissingPermission") // need() denetliyor.
    @Suppress("DEPRECATION") // Yerine gelen yol yalnız varsayılan telefon uygulamasına açık.
    private fun answer(accept: Boolean) {
        need(Access.ANSWER)
        val telecom = context.getSystemService(TelecomManager::class.java)
        if (accept) telecom.acceptRingingCall()
        else if (Build.VERSION.SDK_INT < 28) error("Android 9 gerekiyor")
        else if (!telecom.endCall()) error("kapatılacak arama yok")
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun sms(number: String, text: String, send: SmsManager.(String) -> Unit) {
        need(Access.SMS_SEND)
        val to = PhoneNumber.clean(number) ?: error("telefon numarası geçersiz")
        if (text.isEmpty()) error("mesaj boş")
        if (!smsGuard.allow("sms", SystemClock.elapsedRealtime())) error("dakikada en çok 5 SMS gönderilebilir, gönderilmedi")
        (if (Build.VERSION.SDK_INT >= 31) context.getSystemService(SmsManager::class.java) else SmsManager.getDefault()).send(to)
    }
    internal fun sendSms(number: String, text: String) = sms(number, text) { sendMultipartTextMessage(it, null, divideMessage(text), null, null) }
    internal fun sendData(number: String, port: Int, text: String) {
        val bytes = text.encodeToByteArray()
        if (bytes.size > 133) error("veri SMS'i en çok 133 bayt olabilir")
        sms(number, text) { sendDataMessage(it, null, port.toShort(), bytes, null, null) }
    }
    internal fun copy(text: String) { Engine.clip = text; context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("mustafadroid", text)) }

    private fun sendIntent(a: Item) {
        val i = Intent(a["action"].trim())
        if (a["package"].isNotBlank()) i.setPackage(a["package"].trim())
        if (a["data"].isNotBlank()) i.data = a["data"].trim().toUri()
        a["extras"].lines().filter { '=' in it }.forEach { i.putExtra(it.substringBefore('=').trim(), it.substringAfter('=')) }
        if (a["mode"] == "activity") open(i) else context.sendBroadcast(i)
    }

    internal fun watcher(): NotificationWatcher { need(Access.NOTIFICATION_LISTENER); return NotificationWatcher.live ?: error("bildirim servisi henüz bağlanmadı") }
    private fun notificationKey(e: Event) = e.data["not_key"] ?: error("bu makroyu bir bildirim başlatmadı")
    private fun phone(number: String): Uri = Uri.fromParts("tel", PhoneNumber.clean(number) ?: error("telefon numarası geçersiz"), null)

    private suspend fun prompt(kind: String, title: String, text: String, options: List<String> = emptyList()): String {
        need(Access.OVERLAY)
        return Prompts.show(context, kind, title, text, options)
    }

    internal fun system(name: String, value: Int) {
        need(Access.WRITE_SETTINGS)
        Settings.System.putInt(context.contentResolver, name, value)
    }

    private suspend fun sound(name: String, seconds: Long) {
        val type = when (name) { "alarm" -> RingtoneManager.TYPE_ALARM; "ringtone" -> RingtoneManager.TYPE_RINGTONE; else -> RingtoneManager.TYPE_NOTIFICATION }
        val r = RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(type) ?: error("telefonda bu ses seçili değil")) ?: error("ses açılamadı")
        // Belirtilmezse alarm sesi de zil kanalından çalar ve sessizdeki telefonda duyulmaz.
        if (type == RingtoneManager.TYPE_ALARM) r.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        try {
            r.play()
            withTimeoutOrNull(seconds * 1000) { delay(300); while (r.isPlaying) delay(200) }
        } finally { r.stop() }
    }

    @Suppress("DEPRECATION") // Servisten ekran açmanın başka yolu yok.
    private fun screenOn(seconds: Long) = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "mustafadroid:screen").acquire(seconds * 1000)

    @SuppressLint("MissingPermission") // need() denetliyor.
    @Suppress("DEPRECATION")
    private fun bluetooth(on: Boolean) {
        need(Access.BLUETOOTH)
        if (Build.VERSION.SDK_INT >= 33) error("Android 13 ve sonrası buna izin vermiyor")
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: error("cihazda Bluetooth yok")
        if (adapter.isEnabled != on && !(if (on) adapter.enable() else adapter.disable())) error("Bluetooth değiştirilemedi")
    }

    internal fun need(access: Access) {
        if (!Accesses.granted(context, access)) error("izin eksik: ${Accesses.title(access)}")
    }

    private fun audio() = context.getSystemService(AudioManager::class.java)

    internal fun stream(name: String): Int {
        val s = when (name) {
            "ring" -> AudioManager.STREAM_RING
            "notification" -> AudioManager.STREAM_NOTIFICATION
            "alarm" -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }
        if (s == AudioManager.STREAM_RING || s == AudioManager.STREAM_NOTIFICATION) need(Access.DND)
        return s
    }

    internal fun notify(title: String, text: String, button: String = "", macro: String = "") {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) error("bildirim izni kapalı")
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("macros", "Makro bildirimleri", NotificationManager.IMPORTANCE_DEFAULT))
        val n = NotificationCompat.Builder(context, "macros").setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true)
            .apply { if (button.isNotBlank() && macro.isNotBlank()) addAction(0, button, RunReceiver.pending(context, RunReceiver.MACRO, macro)) }.build()
        try { nm.notify(nextNotification.incrementAndGet(), n) } catch (_: SecurityException) { error("bildirim izni kapalı") }
    }

    internal fun open(intent: Intent) {
        need(Access.OVERLAY)
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private suspend fun flashlight(state: String) {
        val cm = context.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: error("cihazda flaş yok")
        cm.setTorchMode(id, if (state == "toggle") !torchOn(cm, id) else state == "on")
    }

    /** Geri çağrı kaydedilince sistem fenerin o anki durumunu hemen bildirir. */
    private suspend fun torchOn(cm: CameraManager, id: String): Boolean {
        val now = CompletableDeferred<Boolean>()
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == id) now.complete(enabled) }
            override fun onTorchModeUnavailable(cameraId: String) { if (cameraId == id) now.complete(false) }
        }
        cm.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
        return try { withTimeoutOrNull(1000) { now.await() } ?: false } finally { cm.unregisterTorchCallback(callback) }
    }

    private suspend fun speak(text: String) {
        val ready = CompletableDeferred<Int>()
        Engine.facts.speaking = true
        val tts = withContext(Dispatchers.Main) { TextToSpeech(context) { ready.complete(it) } }
        try {
            withTimeoutOrNull(120_000) {
                if (ready.await() != TextToSpeech.SUCCESS) error("ses motoru açılamadı")
                val done = CompletableDeferred<Boolean>()
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) { done.complete(true) }
                    @Deprecated("Deprecated in Java") override fun onError(id: String?) { done.complete(false) }
                    override fun onError(id: String?, code: Int) { done.complete(false) }
                })
                if (tts.speak(text.take(TextToSpeech.getMaxSpeechInputLength()), TextToSpeech.QUEUE_ADD, null, UUID.randomUUID().toString()) != TextToSpeech.SUCCESS || !done.await())
                    error("metin okunamadı")
            } ?: error("sesli okuma zaman aşımına uğradı")
        } finally { Engine.facts.speaking = false; tts.shutdown() }
    }

    private suspend fun http(method: String, url: String, body: String): String = withContext(Dispatchers.IO) {
        UrlPolicy.error(url)?.let { error(it) }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = url.startsWith("https", ignoreCase = true) // http yönlendirmesi yerel ağ kuralını aşabilir
            if (body.isNotEmpty() && method != "GET") {
                c.doOutput = true
                c.setRequestProperty("Content-Type", if (body.trimStart().firstOrNull() in listOf('{', '[')) "application/json; charset=utf-8" else "text/plain; charset=utf-8")
                c.outputStream.use { it.write(body.encodeToByteArray()) }
            }
            val code = c.responseCode
            if (code !in 200..299) error("sunucu $code döndürdü")
            // Büyük yanıt belleği doldurmasın.
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (out.size() < MAX_BODY) {
                    val n = input.read(buf, 0, minOf(buf.size, MAX_BODY - out.size()))
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
                out.toByteArray().decodeToString()
            }
        } finally { c.disconnect() }
    }

    private companion object { const val MAX_BODY = 256 * 1024 }
}
