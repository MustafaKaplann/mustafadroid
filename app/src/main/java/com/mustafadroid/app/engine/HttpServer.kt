package com.mustafadroid.app.engine

import com.mustafadroid.app.BuildConfig
import com.mustafadroid.app.core.*
import kotlinx.coroutines.*
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Ev ağından gelen istekleri dinler. Yalnız kullanan makro varken açıktır; anahtarsız istek reddedilir. */
class HttpServer(private val scope: CoroutineScope) {
    private class Listener(val socket: ServerSocket, val job: Job)
    private val open = HashMap<Int, Listener>()

    @Synchronized fun update(ports: Set<Int>) {
        (open.keys - ports).toList().forEach { p -> open.remove(p)?.let { it.socket.close(); it.job.cancel() } }
        for (p in ports - open.keys) runCatching {
            val s = ServerSocket(p)
            open[p] = Listener(s, scope.launch(Dispatchers.IO) {
                while (isActive) { val c = runCatching { s.accept() }.getOrNull() ?: break; if (active.incrementAndGet() > 8) { active.decrementAndGet(); c.close() } else launch { try { serve(c, p) } finally { active.decrementAndGet() } } }
            })
        }.onFailure { Engine.store.addLog("Hata, HTTP sunucusu $p: ${it.message}") }
    }
    private val active = java.util.concurrent.atomic.AtomicInteger()

    private suspend fun serve(c: Socket, port: Int) = c.use {
        runCatching {
            if (!HttpRequest.isLocal(c.inetAddress)) return@use
            c.soTimeout = 10_000
            val r = HttpRequest.read(c.getInputStream().buffered()) ?: return@use answer(c, 400, "istek anlaşılamadı")
            val (code, body) = if (HttpRequest.samePath(r.path, "mcp") && Engine.items("mcp").any { it["port"].trim().toIntOrNull() == port }) assistant(r, port) else handle(r, port)
            answer(c, code, body)
        }
    }

    private suspend fun handle(r: HttpRequest, port: Int): Pair<Int, String> {
        val key = r.query["key"] ?: r.headers["x-key"].orEmpty()
        val items = Engine.items("http_request").filter { it["port"].toIntOrNull() == port && HttpRequest.samePath(it["path"], r.path) && HttpRequest.sameKey(it["key"], key) }
        if (items.isEmpty()) { delay(500); return 403 to "yol veya anahtar yanlış" } // Bekleme, anahtar denemeyi yavaşlatır.
        val id = UUID.randomUUID().toString()
        val reply = CompletableDeferred<Pair<Int, String>>()
        replies[id] = reply
        try {
            Engine.fire(Event("http_request", (r.query - "key") + mapOf("http_body" to r.body, "http_id" to id, "item_ids" to items.joinToString(",") { it.id })))
            val waits = Engine.active().any { m -> m.actions.any { it.type == "http_reply" } && m.triggers.flatMap { it.withChildren() }.any { t -> items.any { it.id == t.id } } }
            return if (waits) withTimeoutOrNull(10_000) { reply.await() } ?: (504 to "makro yanıt vermedi") else 200 to "tamam"
        } finally { replies.remove(id) }
    }

    /** Yapay zekâ asistanının isteği: araçları listeler ya da birini çalıştırıp sonucunu bekler. */
    private suspend fun assistant(r: HttpRequest, port: Int): Pair<Int, String> {
        val key = r.headers["authorization"].orEmpty().let { if (it.startsWith("Bearer ", ignoreCase = true)) it.substring(7).trim() else r.headers["x-key"].orEmpty() }
        val items = Engine.items("mcp").filter { it["port"].trim().toIntOrNull() == port && HttpRequest.sameKey(it["key"].trim(), key) }
        if (items.isEmpty()) { delay(500); return 403 to "anahtar yanlış" }
        val out = Mcp.handle(r, items.distinctBy { it["tool"].trim() }.map { Mcp.Tool(it["tool"].trim(), it["description"], Mcp.inputs(it["inputs"])) }, BuildConfig.VERSION_NAME)
        val call = out.call ?: return out.status to out.body
        val chosen = items.filter { it["tool"].trim() == call.tool }.map { it.id }
        val id = UUID.randomUUID().toString()
        val reply = CompletableDeferred<Pair<Int, String>>()
        replies[id] = reply
        try {
            Engine.fire(Event("mcp", call.args + mapOf("http_id" to id, "item_ids" to chosen.joinToString(","))))
            val waits = Engine.active().any { m -> m.actions.any { it.type == "mcp_reply" } && m.triggers.flatMap { it.withChildren() }.any { it.id in chosen } }
            val (failed, text) = if (waits) withTimeoutOrNull(60_000) { reply.await() } ?: (1 to "Makro yanıt vermedi") else 0 to "Makro başlatıldı"
            return 200 to call.finish(text, failed == 1)
        } finally { replies.remove(id) }
    }

    private fun answer(c: Socket, code: Int, body: String) {
        val data = body.encodeToByteArray()
        val type = if (body.trimStart().firstOrNull() in listOf('{', '[')) "application/json" else "text/plain"
        c.getOutputStream().apply { write("HTTP/1.1 $code Yanit\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${data.size}\r\nConnection: close\r\n\r\n".encodeToByteArray()); write(data); flush() }
    }

    companion object {
        private val replies = ConcurrentHashMap<String, CompletableDeferred<Pair<Int, String>>>()
        fun reply(id: String, code: Int, body: String) { (replies[id] ?: error("yanıt bekleyen istek yok")).complete(code to body) }
    }
}
