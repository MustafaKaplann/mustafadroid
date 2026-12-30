package com.mustafadroid.app.engine

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri
import com.mustafadroid.app.core.JavaCode
import kotlinx.coroutines.*

/** "Java kodu çalıştır" eylemi. Kod uygulamanın kendi yetkileriyle çalışır. */
object JavaRun {
    suspend fun run(c: Context, code: String, input: String, seconds: Long, main: Boolean, fill: (String) -> String, setVar: (String, String) -> Unit): String {
        // Ana iş parçacığı uzun süre meşgul kalırsa Android uygulamayı kapatmayı önerir.
        val limit = if (main) minOf(seconds, 3) else seconds
        val names = mapOf("context" to c, "appContext" to c, "girdi" to input, "input" to input, "accessibility" to UiService.live, "magicText" to Magic(fill), "variableSetter" to Vars(setVar))
        val functions = mapOf<String, (List<Any?>) -> Any?>(
            "log" to { a -> Engine.store.addLog("Java: ${a.joinToString(" ") { JavaCode.text(it) }.take(2000)}"); null },
            "print" to { a -> Engine.store.addLog("Java: ${a.joinToString(" ") { JavaCode.text(it) }.take(2000)}"); null },
            "getVar" to { a -> Engine.store.vars.value[a.single().toString().trim()] },
            "setVar" to { a -> setVar(a[0].toString().trim(), JavaCode.text(a[1])); null },
            "fill" to { a -> fill(a.single().toString()) },
        )
        val done = CompletableDeferred<Result<String>>()
        val job = Runnable {
            done.complete(runCatching { JavaCode.text(JavaCode(names, functions, c.classLoader) { Engine.store.addLog("Hata, Java kodu (sonradan): $it") }.run(code, limit * 1000)) })
        }
        val worker = if (main) null else Thread(null, { Looper.prepare(); job.run() }, "java-kodu", 4L * 1024 * 1024).apply { isDaemon = true; start() }
        if (main) Handler(Looper.getMainLooper()).post(job)
        try {
            val r = withTimeoutOrNull(limit * 1000 + 1000) { done.await() } ?: error("kod $limit saniyede bitmedi")
            val text = r.getOrElse { error(it.message ?: it.javaClass.simpleName) }
            if (text.length > 200_000) error("kodun sonucu çok uzun")
            return text
        } finally { worker?.interrupt() }
    }

    /** MacroDroid için yazılmış kodlardaki adlar. */
    class Magic(private val fill: (String) -> String) {
        fun evaluateString(s: String) = fill(s)
        fun evaluateInt(s: String) = fill(s).trim().toDouble().toInt()
        fun evaluateDecimal(s: String) = fill(s).trim().toDouble()
        fun evaluateBoolean(s: String) = fill(s).trim().lowercase() in setOf("true", "evet")
    }
    class Vars(private val set: (String, String) -> Unit) {
        fun setString(name: String, v: String?) = set(name, v.orEmpty())
        fun setInt(name: String, v: Long) = set(name, "$v")
        fun setDecimal(name: String, v: Double) = set(name, "$v")
        fun setBoolean(name: String, v: Boolean) = set(name, if (v) "evet" else "hayır")
        fun setArray(name: String, v: Any?) = set(name, JavaCode.text(v))
        fun setDict(name: String, v: Any?) = set(name, JavaCode.text(v))
    }
}

/** Samsung Modlar ve Rutinler. Resmî bir arayüz değildir; Samsung yeni sürümlerde kapattı. */
object Routines {
    private const val ROOT = "content://com.samsung.android.app.routines"
    private val current = "$ROOT.externalprovider".toUri()
    private val old = "$ROOT.domainmodel.routinetestprovider".toUri()

    suspend fun run(c: Context, name: String, mode: String) = withContext(Dispatchers.IO) {
        if (runCatching { c.packageManager.getPackageInfo("com.samsung.android.app.routines", 0) }.isFailure) error("telefonda Samsung Modlar ve Rutinler yok")
        val external = list(c, "$current/routine_list?routine_type=normal&condition_type=manual".toUri())
        val found = external?.takeIf { it.isNotEmpty() } ?: list(c, "$old/routine_uuid_list?condition_type=manual".toUri()) ?: external
            ?: error("Samsung bu sürümde rutinleri başka uygulamalara kapatmış; \"Uygulama kısayolu çalıştır\" eylemini dene")
        val id = found.firstOrNull { it.first.trim().equals(name, ignoreCase = true) }?.second
            ?: error(if (found.isEmpty()) "elle başlatılan rutin bulunamadı" else "\"$name\" rutini yok; bulunanlar: ${found.joinToString { it.first }.take(300)}")
        fun call(to: Uri, method: String, key: String) = c.contentResolver.call(to, method, null, Bundle().apply { putLong(key, id) })
        // Çağrı sonucunu bildirmiyor; rutinin gerçekten başladığı buradan anlaşılamaz.
        try { call(current, when (mode) { "stop" -> "end_manual_routine"; "toggle" -> "toggle_manual_routine"; else -> "start_manual_routine" }, "uuid") } catch (e: Exception) {
            if (mode == "toggle") error("Samsung bu sürümde değiştirmeye izin vermiyor; Başlat veya Bitir seç")
            runCatching { call(old, if (mode == "stop") "stop_routine" else "run_routine", "_uuid") }.getOrElse { error("Samsung bu isteği reddetti: ${it.message}") }
        }
    }

    /** Ad ve kimlik; kapalıysa null. */
    private fun list(c: Context, from: Uri): List<Pair<String, Long>>? = runCatching {
        c.contentResolver.query(from, null, null, null, null)?.use { q ->
            fun column(vararg n: String) = n.map(q::getColumnIndex).firstOrNull { it >= 0 } ?: error("beklenmeyen yanıt")
            val title = column("name", "title"); val id = column("uuid", "_uuid")
            generateSequence { if (q.moveToNext()) q.getString(title).orEmpty() to q.getLong(id) else null }.toList()
        }
    }.getOrNull()
}
