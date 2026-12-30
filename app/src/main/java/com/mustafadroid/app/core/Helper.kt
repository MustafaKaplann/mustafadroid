package com.mustafadroid.app.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Bilgisayardan başlatılan yardımcıyla konuşma. Yardımcı yalnız telefonun içinden bağlantı kabul eder.
 * Anahtar hiç gönderilmez: her istek, yardımcının o bağlantı için ürettiği sayıyla birlikte imzalanır; yanıt da imzalıdır.
 */
object Helper {
    const val PORT = 48_123
    const val PING = "@ping"
    class Reply(val code: Int, val text: String)

    fun newKey(): String = hex(ByteArray(24).also(SecureRandom()::nextBytes))
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun sign(key: String, vararg parts: String): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key.encodeToByteArray(), algorithm))
        // Uzunluk da imzalanır; parçaların sınırı kaydırılamaz.
        parts.forEach { p -> val b = p.encodeToByteArray(); update("${b.size}:".encodeToByteArray()); update(b) }
        doFinal()
    }

    private fun DataOutputStream.text(s: String) { val b = s.encodeToByteArray(); writeInt(b.size); write(b) }
    private fun DataInputStream.text(max: Int): String { val n = readInt(); if (n !in 0..max) error("ileti çok uzun"); return ByteArray(n).also(::readFully).decodeToString() }

    /** [run] komutu ve en çok kaç saniye süreceğini alır. [socket] kapanınca biter. */
    fun serve(socket: ServerSocket, key: String, run: (String, Int) -> Reply) {
        require(key.length >= 32)
        while (!socket.isClosed) {
            val c = try { socket.accept() } catch (_: java.io.IOException) { break }
            Thread { runCatching { c.use { answer(it, key, run) } } }.apply { isDaemon = true }.start()
        }
    }

    private fun answer(c: Socket, key: String, run: (String, Int) -> Reply) {
        c.soTimeout = 5_000
        val input = DataInputStream(c.getInputStream())
        val out = DataOutputStream(c.getOutputStream().buffered())
        val nonce = hex(ByteArray(16).also(SecureRandom()::nextBytes))
        out.text(nonce); out.flush()
        val mac = ByteArray(32).also(input::readFully)
        val seconds = input.readInt()
        val command = input.text(64 * 1024)
        if (!MessageDigest.isEqual(mac, sign(key, "istek", nonce, "$seconds", command))) return
        val r = runCatching { run(command, seconds.coerceIn(1, 300)) }.getOrElse { Reply(1, it.message ?: "komut çalışmadı") }
        out.write(sign(key, "yanit", nonce, "${r.code}", r.text)); out.writeInt(r.code); out.text(r.text); out.flush()
    }

    fun loopback(port: Int = PORT) = ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"))

    fun call(key: String, command: String, seconds: Int, port: Int = PORT): Reply = Socket().use { c ->
        try { c.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 1000) } catch (_: java.io.IOException) { error("bilgisayar yardımcısı çalışmıyor") }
        c.soTimeout = (seconds + 5) * 1000
        val input = DataInputStream(c.getInputStream())
        val out = DataOutputStream(c.getOutputStream().buffered())
        try {
            val nonce = input.text(64)
            out.write(sign(key, "istek", nonce, "$seconds", command)); out.writeInt(seconds); out.text(command); out.flush()
            val mac = ByteArray(32).also(input::readFully)
            val r = Reply(input.readInt(), input.text(512 * 1024))
            if (!MessageDigest.isEqual(mac, sign(key, "yanit", nonce, "${r.code}", r.text))) error("yardımcının yanıtı doğrulanamadı")
            r
        } catch (_: java.io.IOException) { error("yardımcı yanıt vermedi; anahtarı eski olabilir, komutu yeniden çalıştır") }
    }

    private val name = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
    /** Kabuk komutuna yalnız gerçek bir paket adı girebilir. */
    fun pkg(p: String): String = p.trim().also { if (!name.matches(it)) error("paket adı geçersiz") }
}
