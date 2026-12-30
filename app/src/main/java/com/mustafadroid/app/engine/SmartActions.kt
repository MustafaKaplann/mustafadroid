package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.speech.RecognizerIntent
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.graphics.scale
import androidx.core.net.toUri
import com.mustafadroid.app.R
import com.mustafadroid.app.core.*
import com.mustafadroid.ortak.WatchLink
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Yapay zekâ, betik, karekod, eklenti ve ek cihaz eylemleri. Eylem burada karşılandıysa true. */
class SmartActions(private val context: Context, private val device: DeviceActions) {
    private val resolver = context.contentResolver
    /** Ücret kullanıcıya yazılıyor; döngüye giren bir makro faturayı şişirmesin. */
    private val perMinute = LoopGuard(limit = 10, windowMs = 60_000, resetOnBlock = false)
    private val perDay = LoopGuard(limit = 200, windowMs = 86_400_000, resetOnBlock = false)

    suspend fun perform(a: Item, event: Event, fill: (String) -> String, setVar: (String, String) -> Unit): Boolean {
        fun result(value: String) { if (a["var"].isNotBlank()) setVar(a["var"].trim(), value) }
        fun number(key: String, range: LongRange) = with(device) { a.number(key, range) }
        val on = a["state"] == "on"
        when (a.type) {
            "ai_ask" -> result(ask(a["text"].ifBlank { error("soru boş") }, a["uri"].takeIf { it.isNotBlank() }?.let { picture(it, 1568) }))
            "ai_text" -> result(ask(Ai.prompt(a["task"], a["text"].ifBlank { error("metin boş") }, a["extra"])))
            "ai_image" -> {
                val find = a["find"].trim()
                val text = ask(Ai.imagePrompt(if (find.isEmpty()) a["task"] else "read"), picture(a["uri"], 1568)).let { if (it.trim('.', ' ') == "YOK") "" else it }
                result(if (find.isEmpty()) text else if (text.contains(find, ignoreCase = true)) "evet" else "hayır")
            }
            "ai_audio" -> result(transcribe(address(a["uri"])))
            "ai_macro" -> {
                val m = Engine.store.macros.value.firstOrNull { it.id == a["macro"] } ?: error("makro bulunamadı")
                result(ask(Ai.prompt("macro", Ai.describe(m) { kind, v -> if (kind == FieldKind.APP) Engine.appName(v) else Engine.store.macros.value.firstOrNull { it.id == v }?.name ?: v }, "")))
            }
            "voice_input" -> {
                device.need(Access.OVERLAY)
                if (Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) == null) error("telefonda konuşma tanıma uygulaması yok")
                result(Prompts.show(context, "voice", "", a["text"]))
            }
            "voice_search" -> device.open(listOf(RecognizerIntent.ACTION_WEB_SEARCH, Intent.ACTION_VOICE_COMMAND).map(::Intent).firstOrNull { it.resolveActivity(context.packageManager) != null } ?: error("telefonda sesli arama yok"))
            "javascript" -> result(Script.run(context, a["script"], a["input"], Engine.store.vars.value, number("seconds", 1L..60L)))
            "java" -> result(JavaRun.run(context, a["script"], a["input"], number("seconds", 1L..300L), a["thread"] == "main", fill, setVar))
            "watch_do" -> {
                val what = a["what"]
                if (what in setOf("speak", "open") && a["text"].isBlank()) error(if (what == "open") "uygulamanın paket adı boş" else "okunacak metin boş")
                WatchBridge.send(context, WatchLink.Message(what, a["text"].trim().take(4000), number("level", 1L..100L).toInt()))
            }
            "routine" -> Routines.run(context, a["name"].trim().ifEmpty { error("rutinin adı boş") }, a["mode"])

            "qr_read" -> {
                val b = picture(a["uri"], 2000)
                result(withContext(Dispatchers.Default) { val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); QrRead.read(px, b.width, b.height) }.orEmpty())
            }
            "edge_light" -> { device.need(Access.OVERLAY); Engine.layers.edge(lights.getValue(a["color"]), number("width", 2L..40L).toInt(), number("seconds", 0L..86_400L)) }
            "camera_ring" -> { device.need(Access.OVERLAY); Engine.layers.ring(lights.getValue(a["color"]), number("width", 2L..30L).toInt(), number("seconds", 0L..86_400L)) }
            "light_off" -> { Engine.layers.hide("edge"); Engine.layers.hide("ring") }

            "webhook_reply" -> {
                val topic = event.data["webhook_topic"]; val server = event.data["webhook_server"]
                if (topic == null || server == null) error("bu makroyu internetten gelen bir istek başlatmadı")
                val (code, _) = post("$server/$topic-yanit", mapOf("Content-Type" to "text/plain; charset=utf-8"), 20_000) { it.write(a["text"].encodeToByteArray()) }
                if (code !in 200..299) error("sunucu $code döndürdü")
            }
            "mcp_reply" -> HttpServer.reply(event.data["http_id"] ?: error("bu makroyu bir yapay zekâ asistanı başlatmadı"), if (a["ok"] == "no") 1 else 0, a["text"])
            "plugin_run" -> Plugins.fire(context, a["plugin"])
            "notify_ask" -> result(Asks.show(context, a["title"], a["text"], a["options"].split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3), a["reply"] == "yes", number("seconds", 5L..3600L)))
            "car_mode" -> carMode(on)
            "led" -> HelperClient.run("settings put system notification_light_pulse ${if (on) 1 else 0}")
            else -> return false
        }
        return true
    }

    private val lights = mapOf("blue" to 0xFF3D8BFF.toInt(), "green" to 0xFF34D058.toInt(), "red" to 0xFFFF4D4D.toInt(), "yellow" to 0xFFFFD23D.toInt(), "white" to 0xFFFFFFFF.toInt())

    @SuppressLint("WrongConstant") // 0: ana ekrana dönmeden.
    private fun carMode(on: Boolean) = context.getSystemService(UiModeManager::class.java).let { if (on) it.enableCarMode(0) else it.disableCarMode(0) }

    private fun address(u: String): Uri = if (u.trim().startsWith("content://")) u.trim().toUri() else device.files.uri(u.trim().ifEmpty { error("dosya adresi boş") })

    /** Boş adres: ekranın kendisi. */
    private suspend fun picture(uri: String, max: Int): Bitmap {
        val b = if (uri.isBlank()) device.screen().screenshot() else withContext(Dispatchers.IO) {
            val u = address(uri)
            if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, u)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val side = maxOf(info.size.width, info.size.height)
                if (side > max) d.setTargetSize((info.size.width * max / side).coerceAtLeast(1), (info.size.height * max / side).coerceAtLeast(1))
            } else {
                fun open() = resolver.openInputStream(u) ?: error("resim açılamadı")
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                open().use { BitmapFactory.decodeStream(it, null, o) }
                val step = BitmapFactory.Options().apply { inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / inSampleSize > max * 2) inSampleSize *= 2 }
                open().use { BitmapFactory.decodeStream(it, null, step) } ?: error("resim okunamadı")
            }
        }
        val side = maxOf(b.width, b.height)
        return if (side <= max) b else b.scale((b.width * max / side).coerceAtLeast(1), (b.height * max / side).coerceAtLeast(1))
    }

    private fun config(): Ai.Config {
        val s = Engine.store.settings.value
        val c = Ai.Config(s["ai_format"] ?: "claude", s["ai_address"].orEmpty(), s["ai_key"]?.let { KeyBox.open(it) ?: error("yapay zekâ anahtarı okunamadı; Ayarlar'dan yeniden gir") }.orEmpty(), s["ai_model"].orEmpty(), s["ai_audio"].orEmpty())
        Ai.problem(c)?.let { error(it) }
        val now = SystemClock.elapsedRealtime()
        if (!perMinute.allow("ai", now)) error("dakikada en çok 10 yapay zekâ isteği gönderilir, gönderilmedi")
        if (!perDay.allow("ai", now)) error("günde en çok 200 yapay zekâ isteği gönderilir, gönderilmedi")
        return c
    }

    private suspend fun ask(prompt: String, image: Bitmap? = null): String {
        val c = config()
        val data = image?.let { b -> withContext(Dispatchers.Default) { Base64.getEncoder().encodeToString(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()) } }
        val r = Ai.ask(c, prompt, data)
        val (code, text) = post(r.url, r.headers + ("Content-Type" to "application/json"), 180_000) { it.write(r.body.encodeToByteArray()) }
        if (code !in 200..299) error(Ai.failure(code, text, c.key))
        return Ai.answer(c.format, text)
    }

    private suspend fun transcribe(uri: Uri): String {
        val c = config()
        if (c.format == "claude") error("Claude ses dosyası almıyor; Ayarlar'da OpenAI uyumlu bir adres seç")
        if (c.audioModel.isBlank()) error("ses modeli girilmemiş; Ayarlar'dan ekle")
        val data = withContext(Dispatchers.IO) { (resolver.openInputStream(uri) ?: error("ses dosyası açılamadı")).use { it.readNBytesCompat(MAX_AUDIO + 1) } }
        if (data.size > MAX_AUDIO) error("ses dosyası 25 MB'tan büyük")
        val mark = "mustafadroid-${UUID.randomUUID()}"
        val name = nameOf(context, uri).replace(Regex("[\"\\r\\n]"), "_")
        val (code, text) = post(Ai.audioUrl(c), Ai.bearer(c) + ("Content-Type" to "multipart/form-data; boundary=$mark"), 180_000) { o ->
            o.write("--$mark\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n${c.audioModel.trim()}\r\n--$mark\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\nContent-Type: ${resolver.getType(uri) ?: "application/octet-stream"}\r\n\r\n".encodeToByteArray())
            o.write(data)
            o.write("\r\n--$mark--\r\n".encodeToByteArray())
        }
        if (code !in 200..299) error(Ai.failure(code, text, c.key))
        return Ai.transcript(text)
    }

    private suspend fun post(url: String, headers: Map<String, String>, wait: Int, write: (java.io.OutputStream) -> Unit): Pair<Int, String> = withContext(Dispatchers.IO) {
        UrlPolicy.error(url)?.let { error(it) }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15_000; c.readTimeout = wait
            c.instanceFollowRedirects = false // Anahtar başka bir adrese taşınmasın.
            headers.forEach(c::setRequestProperty)
            c.outputStream.use(write)
            val code = c.responseCode
            code to (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readNBytesCompat(1024 * 1024).decodeToString() }.orEmpty()
        } finally { c.disconnect() }
    }

    private companion object { const val MAX_AUDIO = 25 * 1024 * 1024 }
}

/** Anahtarı, telefonun güvenli deposundan çıkmayan bir anahtarla şifreler. Dosyalar kopyalansa da başka cihazda açılamaz. */
object KeyBox {
    private const val NAME = "mustafadroid-ai"
    private fun key(): SecretKey {
        (KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(NAME, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun seal(text: String): String = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, key()); Base64.getEncoder().encodeToString(iv + doFinal(text.encodeToByteArray())) }
    fun open(sealed: String): String? = runCatching {
        val b = Base64.getDecoder().decode(sealed)
        Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)); doFinal(b, 12, b.size - 12) }.decodeToString()
    }.getOrNull()
}

/** Kullanıcının kodu, ağı ve dosyaları kapalı bir sayfada çalışır. */
private object Script {
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun run(context: Context, script: String, input: String, vars: Map<String, String>, seconds: Long): String = withContext(Dispatchers.Main) {
        val ready = CompletableDeferred<Unit>()
        val out = CompletableDeferred<String>()
        val web = WebView(context)
        try {
            web.settings.apply { javaScriptEnabled = true; blockNetworkLoads = true; allowFileAccess = false; allowContentAccess = false }
            web.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) { ready.complete(Unit) }
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true
                // true dönülmezse sistem bütün uygulamayı kapatır.
                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean { out.completeExceptionally(IllegalStateException("kod çalışırken durdu")); return true }
            }
            web.loadDataWithBaseURL(null, "<!DOCTYPE html><meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'\"><title>.</title>", "text/html", "utf-8", null)
            val code = "(function(){try{var girdi=${JsonPrimitive(input)};var v=${JsonObject(vars.mapValues { JsonPrimitive(it.value) })};" +
                "var r=(function(){$script\n})();return JSON.stringify({ok:r===undefined||r===null?'':typeof r==='string'?r:JSON.stringify(r)})}catch(e){return JSON.stringify({err:String(e)})}})()"
            val done = withTimeoutOrNull(seconds * 1000 + 3000) { ready.await(); web.evaluateJavascript(code) { out.complete(it.orEmpty()) }; withTimeoutOrNull(seconds * 1000) { out.await() } }
            if (done == null) {
                // Sonsuz döngüdeki kod kendiliğinden durmaz.
                if (Build.VERSION.SDK_INT >= 29) web.webViewRenderProcess?.terminate()
                error("kod $seconds saniyede bitmedi")
            }
            val o = runCatching { Json.parseToJsonElement(Json.parseToJsonElement(done).jsonPrimitive.content).jsonObject }.getOrNull() ?: error("kodda yazım hatası var")
            o["err"]?.let { error("kod hata verdi: ${it.jsonPrimitive.content.take(300)}") }
            o["ok"]?.jsonPrimitive?.contentOrNull.orEmpty().also { if (it.length > 200_000) error("kodun sonucu çok uzun") }
        } finally { web.destroy() }
    }
}

/** Düğmeli ve yanıt kutulu bildirim. Bağlı saat bildirimleri gösteriyorsa düğmeler orada da çıkar. */
object Asks {
    const val ACTION = "com.mustafadroid.app.ANSWER"
    private const val CHANNEL = "ask"
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<String>>()

    suspend fun show(c: Context, title: String, text: String, options: List<String>, reply: Boolean, seconds: Long): String {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) error("uygulamanın bildirimleri kapalı")
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sorular", NotificationManager.IMPORTANCE_HIGH))
        val id = UUID.randomUUID().toString()
        val answer = CompletableDeferred<String>()
        waiting[id] = answer
        try {
            fun pending(n: Int, value: String, open: Boolean) = PendingIntent.getBroadcast(c, id.hashCode() + n, Intent(c, RunReceiver::class.java).setAction(ACTION).putExtra("id", id).putExtra("value", value),
                PendingIntent.FLAG_UPDATE_CURRENT or if (!open) PendingIntent.FLAG_IMMUTABLE else if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val b = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle(title.ifBlank { "Soru" }).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_REMINDER).setAutoCancel(true).setDeleteIntent(pending(9, "", false))
            options.forEachIndexed { i, o -> b.addAction(0, o, pending(i, o, false)) }
            // Yazılan yanıtın intent'e eklenebilmesi için yalnız bu düğme değiştirilebilir.
            if (reply) b.addAction(NotificationCompat.Action.Builder(0, "Yanıtla", pending(8, "", true)).addRemoteInput(RemoteInput.Builder("text").setLabel("Yanıt").build()).build())
            nm.notify(id, 7, b.build())
            return withTimeoutOrNull(seconds * 1000) { answer.await() }.orEmpty()
        } finally { waiting.remove(id); nm.cancel(id, 7) }
    }

    fun answered(intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence("text")?.toString() ?: intent.getStringExtra("value").orEmpty()
        intent.getStringExtra("id")?.let { waiting[it]?.complete(text) }
    }
}
