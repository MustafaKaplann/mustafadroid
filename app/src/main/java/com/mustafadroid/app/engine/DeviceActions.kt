package com.mustafadroid.app.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.mustafadroid.app.R
import com.mustafadroid.app.core.Access
import com.mustafadroid.app.core.Item
import com.mustafadroid.app.core.UrlPolicy
import kotlinx.coroutines.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** Eylemlerin cihazdaki karşılığı. Başarısızlıkta istisna atar; Runner günlüğe yazar. */
class DeviceActions(private val context: Context) {
    private val nextNotification = AtomicInteger(100)

    suspend fun perform(a: Item, setVar: (String, String) -> Unit) {
        when (a.type) {
            "notify" -> notify(a["title"], a["text"])
            "toast" -> withContext(Dispatchers.Main) { Toast.makeText(context, a["text"], Toast.LENGTH_LONG).show() }
            "speak" -> speak(a["text"])
            "vibrate" -> context.getSystemService(Vibrator::class.java)
                .vibrate(VibrationEffect.createOneShot(a["ms"].toLong().coerceIn(1, 10_000), VibrationEffect.DEFAULT_AMPLITUDE))
            "volume" -> volume(a["stream"], a["level"].toInt())
            "ringer" -> { need(Access.DND); audio().ringerMode = when (a["mode"]) {
                "silent" -> AudioManager.RINGER_MODE_SILENT
                "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
                else -> AudioManager.RINGER_MODE_NORMAL
            } }
            "brightness" -> {
                need(Access.WRITE_SETTINGS)
                val r = context.contentResolver
                Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS, (a["level"].toInt().coerceIn(0, 100) * 255 / 100).coerceAtLeast(1))
            }
            "flashlight" -> flashlight(a["state"] == "on")
            "launch_app" -> open(context.packageManager.getLaunchIntentForPackage(a["package"]) ?: error("uygulama bulunamadı"))
            "open_url" -> {
                val uri = a["url"].trim().toUri()
                if (uri.scheme?.lowercase() !in setOf("http", "https")) error("yalnızca http ve https açılabilir")
                open(Intent(Intent.ACTION_VIEW, uri))
            }
            "clipboard" -> context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("mustafadroid", a["text"]))
            "http" -> {
                val body = http(a["method"], a["url"].trim(), a["body"])
                if (a["var"].isNotBlank()) setVar(a["var"].trim(), body)
            }
            else -> error("bilinmeyen eylem")
        }
    }

    private fun need(access: Access) {
        if (!Accesses.granted(context, access)) error("izin eksik: ${Accesses.title(access)}")
    }

    private fun audio() = context.getSystemService(AudioManager::class.java)

    private fun volume(stream: String, percent: Int) {
        val s = when (stream) {
            "ring" -> AudioManager.STREAM_RING
            "notification" -> AudioManager.STREAM_NOTIFICATION
            "alarm" -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }
        if (s == AudioManager.STREAM_RING || s == AudioManager.STREAM_NOTIFICATION) need(Access.DND)
        audio().setStreamVolume(s, (audio().getStreamMaxVolume(s) * percent.coerceIn(0, 100) + 50) / 100, 0)
    }

    private fun notify(title: String, text: String) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) error("bildirim izni kapalı")
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("macros", "Makro bildirimleri", NotificationManager.IMPORTANCE_DEFAULT))
        val n = NotificationCompat.Builder(context, "macros").setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).build()
        try { nm.notify(nextNotification.incrementAndGet(), n) } catch (_: SecurityException) { error("bildirim izni kapalı") }
    }

    private fun open(intent: Intent) {
        need(Access.OVERLAY)
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun flashlight(on: Boolean) {
        val cm = context.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: error("cihazda flaş yok")
        cm.setTorchMode(id, on)
    }

    private suspend fun speak(text: String) {
        val ready = CompletableDeferred<Int>()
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
        } finally { tts.shutdown() }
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
