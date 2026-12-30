package com.mustafadroid.app.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Parolayla şifreleme: PBKDF2-SHA256 + AES-256-GCM. Çıktı: base64(tuz 16 + iv 12 + şifreli metin). */
object Secrets {
    private const val ROUNDS = 120_000

    fun apply(op: String, text: String, password: String): String = when (op) {
        "encrypt" -> encrypt(text, password)
        "decrypt" -> decrypt(text, password)
        "sha256" -> MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).joinToString("") { "%02x".format(it) }
        "base64" -> Base64.getEncoder().encodeToString(text.encodeToByteArray())
        "unbase64" -> decode(text).decodeToString()
        else -> error("bilinmeyen işlem")
    }

    private fun decode(text: String) = try { Base64.getMimeDecoder().decode(text.trim()) } catch (_: IllegalArgumentException) { error("metin base64 değil") }

    private fun cipher(mode: Int, password: String, salt: ByteArray, iv: ByteArray): Cipher {
        if (password.isEmpty()) error("parola boş")
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
    }

    private fun encrypt(text: String, password: String): String {
        val head = ByteArray(28).also(SecureRandom()::nextBytes)
        val c = cipher(Cipher.ENCRYPT_MODE, password, head.copyOfRange(0, 16), head.copyOfRange(16, 28))
        return Base64.getEncoder().encodeToString(head + c.doFinal(text.encodeToByteArray()))
    }

    private fun decrypt(text: String, password: String): String {
        val b = decode(text)
        if (b.size < 44) error("şifreli metin eksik")
        return try {
            cipher(Cipher.DECRYPT_MODE, password, b.copyOfRange(0, 16), b.copyOfRange(16, 28)).doFinal(b, 28, b.size - 28).decodeToString()
        } catch (_: AEADBadTagException) { error("parola yanlış veya metin bozuk") }
    }
}
