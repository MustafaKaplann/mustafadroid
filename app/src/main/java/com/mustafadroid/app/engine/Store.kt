package com.mustafadroid.app.engine

import android.content.Context
import android.util.AtomicFile
import com.mustafadroid.app.core.Macro
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Makrolar, değişkenler ve günlük. Yalnızca uygulamanın özel klasöründe tutulur. */
class Store(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val macroSer = ListSerializer(Macro.serializer())
    private val varSer = MapSerializer(String.serializer(), String.serializer())
    private val logSer = ListSerializer(String.serializer())
    private val notes = mutableListOf<String>()

    private val _macros = MutableStateFlow(read("macros", macroSer, emptyList()))
    private val _vars = MutableStateFlow(read("vars", varSer, emptyMap()))
    private val _log = MutableStateFlow(read("log", logSer, emptyList()))
    private val _paused = MutableStateFlow(File(context.filesDir, "paused").exists())
    val macros = _macros.asStateFlow()
    /** Ana anahtar: açıkken hiçbir makro kendiliğinden çalışmaz. */
    val paused = _paused.asStateFlow()
    val vars = _vars.asStateFlow()
    val log = _log.asStateFlow()

    private val _settings = MutableStateFlow(read("settings", varSer, emptyMap()))
    /** Uygulama ayarları, etkin mod, kapalı gruplar ve kronometreler. */
    val settings = _settings.asStateFlow()

    /** Boş değer ayarı siler. */
    @Synchronized fun set(key: String, value: String) {
        _settings.value = if (value.isEmpty()) _settings.value - key else _settings.value + (key to value)
        write("settings", varSer, _settings.value)
    }

    init { notes.forEach(::addLog) }

    @Synchronized fun save(macro: Macro) {
        val old = _macros.value
        _macros.value = if (old.any { it.id == macro.id }) old.map { if (it.id == macro.id) macro else it } else old + macro
        write("macros", macroSer, _macros.value)
    }

    @Synchronized fun saveAll(list: List<Macro>) {
        _macros.value = _macros.value + list
        write("macros", macroSer, _macros.value)
    }

    /** Makro kimliği → son çalışma anı (epoch ms). */
    private var runs = read("runs", varSer, emptyMap())
    @Synchronized fun lastRun(id: String): Long? = runs[id]?.toLongOrNull()
    @Synchronized fun setLastRun(id: String, at: Long) {
        runs = runs + (id to "$at")
        write("runs", varSer, runs)
    }

    @Synchronized fun setPaused(paused: Boolean) {
        File(context.filesDir, "paused").let { if (paused) it.createNewFile() else it.delete() }
        _paused.value = paused
    }

    @Synchronized fun setEnabled(id: String, enabled: Boolean) {
        _macros.value = _macros.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        write("macros", macroSer, _macros.value)
    }

    @Synchronized fun delete(id: String) {
        _macros.value = _macros.value.filterNot { it.id == id }
        runs = runs - id
        write("runs", varSer, runs)
        write("macros", macroSer, _macros.value)
    }

    @Synchronized fun setVar(name: String, value: String) {
        _vars.value = _vars.value + (name to value)
        write("vars", varSer, _vars.value)
    }

    @Synchronized fun removeVar(name: String) {
        _vars.value = _vars.value - name
        write("vars", varSer, _vars.value)
    }

    @Synchronized fun addLog(message: String) {
        val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM HH:mm:ss"))
        _log.value = (listOf("$time  $message") + _log.value).take(_settings.value["log"]?.toIntOrNull() ?: 300)
        write("log", logSer, _log.value)
    }

    @Synchronized fun clearLog() {
        _log.value = emptyList()
        write("log", logSer, _log.value)
    }

    private fun file(name: String) = File(context.filesDir, "$name.json")

    private fun <T> read(name: String, ser: KSerializer<T>, empty: T): T {
        val f = file(name)
        val atomic = AtomicFile(f)
        val text = try { atomic.readFully().decodeToString() } catch (_: java.io.FileNotFoundException) { return empty }
        return runCatching { json.decodeFromString(ser, text) }.getOrElse {
            // Bozuk dosyanın üzerine yazma; kurtarılabilsin diye kenara al.
            f.copyTo(File(context.filesDir, "$name.bozuk-${System.currentTimeMillis()}.json"))
            notes += "$name dosyası okunamadı, yedeği saklandı"
            empty
        }
    }

    private fun <T> write(name: String, ser: KSerializer<T>, value: T) {
        val atomic = AtomicFile(file(name))
        val out = atomic.startWrite()
        try {
            out.write(json.encodeToString(ser, value).encodeToByteArray())
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            throw e
        }
    }
}
