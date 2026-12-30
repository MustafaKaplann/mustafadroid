package com.mustafadroid.app.engine

import android.os.SystemClock
import com.mustafadroid.app.core.*
import kotlinx.coroutines.*
import java.net.HttpURLConnection
import java.net.URL

/** ntfy konularını dinler. Telefon bağlantıyı kendisi açar; dışarıya kapı açılmaz. Yalnız kullanan makro varken bağlıdır. */
class Webhooks(private val scope: CoroutineScope) {
    private class Line(val server: String, val topic: String) { @Volatile var open: HttpURLConnection? = null; lateinit var job: Job }
    private val lines = HashMap<Pair<String, String>, Line>()

    @Synchronized fun update(wanted: Set<Pair<String, String>>) {
        (lines.keys - wanted).toList().forEach { k -> lines.remove(k)?.let { l -> l.job.cancel(); scope.launch(Dispatchers.IO + NonCancellable) { runCatching { l.open?.disconnect() } } } }
        for (k in wanted - lines.keys) lines[k] = Line(k.first, k.second).also { l -> l.job = scope.launch(Dispatchers.IO) { listen(l) } }
    }

    private suspend fun listen(l: Line) {
        var last = "${System.currentTimeMillis() / 1000}" // Dinlemeden önceki mesajlar sayılmaz.
        var wait = 5_000L
        var told = ""
        while (currentCoroutineContext().isActive) {
            val from = SystemClock.elapsedRealtime()
            val problem = try {
                val c = URL("${l.server}/${l.topic}/json?since=$last").openConnection() as HttpURLConnection
                l.open = c
                try {
                    c.connectTimeout = 15_000; c.readTimeout = 180_000 // Sunucu boşta da düzenli satır yollar.
                    c.instanceFollowRedirects = false
                    if (c.responseCode != 200) "sunucu ${c.responseCode} döndürdü" else {
                        told = ""
                        c.inputStream.bufferedReader().use { r ->
                            while (currentCoroutineContext().isActive) {
                                val m = Ntfy.parse(r.readLine() ?: break) ?: continue
                                if (m.id == last) continue
                                last = m.id
                                // Uzun bir kopukluktan sonra eski istekler çalışmaya kalkmasın.
                                if (System.currentTimeMillis() / 1000 - m.time > 600) { Engine.store.addLog("İnternetten gelen 10 dakikadan eski mesaj atlandı"); continue }
                                Engine.fire(Event("webhook", mapOf("webhook_server" to l.server, "webhook_topic" to l.topic, "webhook_text" to m.text, "webhook_title" to m.title)))
                            }
                        }
                        null
                    }
                } finally { c.disconnect() }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { "bağlanılamadı" }
            // İnternet gidip geldikçe günlük dolmasın.
            if (problem != null && problem != told) { told = problem; Engine.store.addLog("İnternetten tetikleme: $problem, yeniden denenecek") }
            wait = if (SystemClock.elapsedRealtime() - from > 60_000) 5_000L else minOf(wait * 2, 300_000L)
            delay(wait)
        }
    }
}
