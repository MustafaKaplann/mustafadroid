package com.mustafadroid.ortak

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** Telefon ve saat uygulamasının ortak dili. Her bağlantıda bir istek ve bir yanıt gider. */
object WatchLink {
    /** Telefonun ve saatin dinlediği Bluetooth hizmetleri. */
    val PHONE: UUID = UUID.fromString("6d1f0a52-3b8e-4c5b-9a57-2f0c7f6be101")
    val WATCH: UUID = UUID.fromString("6d1f0a52-3b8e-4c5b-9a57-2f0c7f6be102")
    private const val MAX = 64 * 1024
    private val json = Json { ignoreUnknownKeys = true }

    /** [what]: list, press, ok, error ya da saatin yapacağı iş. */
    @Serializable data class Message(val what: String, val text: String = "", val number: Int = 0, val list: List<String> = emptyList())

    fun write(out: OutputStream, m: Message) {
        val bytes = json.encodeToString(Message.serializer(), m).encodeToByteArray()
        require(bytes.size <= MAX) { "ileti çok uzun" }
        DataOutputStream(out).apply { writeInt(bytes.size); write(bytes); flush() }
    }
    fun read(input: InputStream): Message {
        val d = DataInputStream(input); val size = d.readInt()
        require(size in 1..MAX) { "beklenmeyen ileti" }
        return json.decodeFromString(Message.serializer(), ByteArray(size).also(d::readFully).decodeToString())
    }
}
