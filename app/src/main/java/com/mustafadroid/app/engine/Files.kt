package com.mustafadroid.app.engine

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi

/** İndirilenler/mustafadroid içindeki metin dosyaları. Depolama izni istemez; yalnız kendi yazdığı dosyaları görür. */
class Files(context: Context) {
    private val resolver = context.contentResolver

    private fun check() { if (Build.VERSION.SDK_INT < 29) error("dosya işlemleri Android 10 ve sonrasında çalışır") }

    /** Ad klasör dışına çıkamaz. */
    private fun clean(name: String): String {
        val n = name.trim().replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trimStart('.').take(100)
        if (n.isEmpty()) error("dosya adı boş")
        return if ('.' in n) n else "$n.txt"
    }

    @RequiresApi(29)
    private fun find(name: String): Uri? {
        val base = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        return resolver.query(base, arrayOf(MediaStore.Downloads._ID), "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH}=?",
            arrayOf(name, FOLDER), null)?.use { if (it.moveToFirst()) ContentUris.withAppendedId(base, it.getLong(0)) else null }
    }

    fun write(name: String, text: String, append: Boolean) {
        check()
        if (Build.VERSION.SDK_INT < 29) return
        val n = clean(name)
        val uri = find(n) ?: resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, n)
            put(MediaStore.Downloads.MIME_TYPE, if (n.endsWith(".txt")) "text/plain" else "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, FOLDER)
        }) ?: error("dosya oluşturulamadı")
        val out = resolver.openOutputStream(uri, if (append) "wa" else "wt") ?: error("dosya açılamadı")
        out.use { it.write((if (append) text + "\n" else text).encodeToByteArray()) }
    }

    fun read(name: String): String {
        check()
        if (Build.VERSION.SDK_INT < 29) return ""
        val uri = find(clean(name)) ?: error("dosya bulunamadı: $name")
        return resolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(MAX)
            var n = 0
            while (n < MAX) { val r = input.read(buf, n, MAX - n); if (r < 0) break; n += r }
            buf.decodeToString(0, n)
        } ?: error("dosya açılamadı")
    }

    fun uri(name: String): Uri { check(); return if (Build.VERSION.SDK_INT < 29) Uri.EMPTY else find(clean(name)) ?: error("dosya bulunamadı: $name") }

    fun delete(name: String) {
        check()
        if (Build.VERSION.SDK_INT < 29) return
        if (resolver.delete(find(clean(name)) ?: error("dosya bulunamadı: $name"), null, null) == 0) error("dosya silinemedi")
    }

    private companion object { const val FOLDER = "Download/mustafadroid/"; const val MAX = 256 * 1024 }
}
