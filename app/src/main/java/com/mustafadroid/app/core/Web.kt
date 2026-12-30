package com.mustafadroid.app.core

import kotlinx.serialization.json.*
import java.net.InetAddress
import java.net.URLDecoder

/** Telefondaki küçük HTTP sunucusuna gelen istek. */
class HttpRequest(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: String) {
    companion object {
        const val MAX_BODY = 256 * 1024

        /** Bozuk veya çok büyük istekte null. */
        fun read(input: java.io.InputStream): HttpRequest? {
            fun line(): String? {
                val b = StringBuilder()
                while (true) { val c = input.read(); if (c < 0) return null; if (c == '\n'.code) return b.toString().trimEnd('\r'); b.append(c.toChar()); if (b.length > 8192) return null }
            }
            val first = line()?.split(' ') ?: return null
            if (first.size != 3 || !first[2].startsWith("HTTP/")) return null
            val headers = HashMap<String, String>()
            while (true) { val l = line() ?: return null; if (l.isEmpty()) break; if (headers.size > 100) return null; headers[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':', "").trim() }
            val size = headers["content-length"]?.let { it.toIntOrNull() ?: return null } ?: 0
            if (size !in 0..MAX_BODY) return null
            val data = ByteArray(size)
            var n = 0
            while (n < size) { val r = input.read(data, n, size - n); if (r < 0) return null; n += r }
            fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
            val query = first[1].substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate { decode(it.substringBefore('=')) to decode(it.substringAfter('=', "")) }
            return HttpRequest(first[0].uppercase(), decode(first[1].substringBefore('?')), query, headers, data.decodeToString())
        }

        fun samePath(a: String, b: String) = a.trim().trim('/').equals(b.trim().trim('/'), ignoreCase = true)

        /** Yalnız ev ağından gelen bağlantılar kabul edilir. */
        fun isLocal(a: InetAddress) = a.isSiteLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || (a.address.size == 16 && a.address[0].toInt() and 0xFE == 0xFC)

        /** Süresi anahtarın doğru harf sayısını ele vermez. */
        fun sameKey(a: String, b: String) = a.isNotEmpty() && java.security.MessageDigest.isEqual(a.encodeToByteArray(), b.encodeToByteArray())
    }
}

/** Klasörün iki hâli arasındaki farklar: ad ile "added", "changed" veya "removed". Değer, değişince farklılaşan herhangi bir metindir. */
fun fileChanges(old: Map<String, String>, now: Map<String, String>): List<Pair<String, String>> =
    now.mapNotNull { (k, v) -> if (k !in old) k to "added" else if (old[k] != v) k to "changed" else null } + (old.keys - now.keys).map { it to "removed" }

/** Hızlı ayar kutucuğunun yazısından açık mı kapalı mı olduğu. Anlaşılmıyorsa null. */
fun switchState(label: String): String? {
    val words = label.lowercase(java.util.Locale.forLanguageTag("tr")).split(Regex("[^\\p{L}]+"))
    return when {
        words.any { it in setOf("kapalı", "off") } -> "off"
        words.any { it in setOf("açık", "on", "bağlı", "connected") } -> "on"
        else -> null
    }
}

/** ntfy akışının bir satırı. */
object Ntfy {
    class Message(val id: String, val time: Long, val title: String, val text: String)
    /** Yalnız gerçek mesajlar; bağlantı ve canlılık satırlarında null. */
    fun parse(line: String): Message? = runCatching {
        val o = Json.parseToJsonElement(line).jsonObject
        fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (s("event") != "message") null else Message(s("id"), s("time").toLong(), s("title"), s("message"))
    }.getOrNull()
}
