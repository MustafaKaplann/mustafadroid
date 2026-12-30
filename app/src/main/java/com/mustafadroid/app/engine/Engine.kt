package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import com.mustafadroid.app.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@SuppressLint("StaticFieldLeak") // Yalnızca applicationContext tutulur.
object Engine {
    const val EXTRA_TIME = "planned"
    private lateinit var context: Context
    lateinit var store: Store private set
    private lateinit var actions: DeviceActions
    lateinit var facts: DeviceFacts private set
    private val guard = LoopGuard()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = ConcurrentHashMap<String, Job>()

    fun init(app: Context) {
        context = app.applicationContext
        store = Store(context)
        actions = DeviceActions(context)
        facts = DeviceFacts(context)
        overlays = Overlays(context)
        scope.launch { store.macros.combine(store.paused) { _, _ -> active() }.distinctUntilChanged().collect { refresh() } }
    }

    /** Kendiliğinden çalışabilecek makrolar. */
    fun active(): List<Macro> = if (store.paused.value) emptyList() else store.macros.value.filter { it.enabled }

    lateinit var overlays: Overlays private set

    /** Etkin makrolardaki bu türden açık tetikleyiciler. */
    fun items(type: String): List<Item> = active().flatMap { m -> m.triggers.filter { it.enabled && it.type == type } }

    /** Etkin makrolarda bu tetikleyicilerden biri var mı? */
    fun uses(vararg types: String) = active().any { m -> m.triggers.any { it.enabled && it.type in types } }

    /** Servisi ve sıradaki alarmı etkin makrolara göre ayarlar. */
    @Synchronized fun refresh() {
        val active = active()
        // Etkin makro kalmayınca servis kendini kapatır; buradan durdurmak başlatmayla yarışıp çökmeye yol açabilir.
        if (active.isNotEmpty()) runCatching { context.startForegroundService(Intent(context, EngineService::class.java)) }.onFailure { store.addLog("Servis başlatılamadı: ${it.message}") }
        scheduleNext(active)
        overlays.setButtons(items("floating").map { it["text"] }.filter { it.isNotBlank() }.toSet())
        Entrances.update(context)
    }

    private fun scheduleNext(active: List<Macro>) {
        val am = context.getSystemService(AlarmManager::class.java)
        val next = Rules.nextTime(active.flatMap { it.triggers }.filter { it.enabled }, LocalDateTime.now())
        val intent = Intent(context, AlarmReceiver::class.java).putExtra(EXTRA_TIME, next?.toString())
        val pi = PendingIntent.getBroadcast(context, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (next == null) { am.cancel(pi); return }
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun onAlarm(planned: LocalDateTime) = dispatch(Event("time")) { Rules.dueAt(it, planned) }

    fun fire(event: Event) = dispatch(event) { Rules.matches(it, event) }

    private fun dispatch(event: Event, matches: (Item) -> Boolean) {
        val candidates = active().filter { m -> m.triggers.any { it.enabled && matches(it) } }
        if (candidates.isEmpty()) return
        val state = deviceState()
        for (m in candidates) if (Rules.allows(m, state)) start(m, event)
    }

    fun setEnabled(id: String, enabled: Boolean) {
        change(id, enabled)
        if (!enabled) running[id]?.cancel()
    }

    private fun change(id: String, enabled: Boolean) {
        val before = store.macros.value.firstOrNull { it.id == id }?.enabled ?: return
        store.setEnabled(id, enabled)
        if (before != enabled) fire(Event("macro_state", mapOf("macro_id" to id, "state" to if (enabled) "on" else "off")))
    }

    fun delete(id: String) {
        store.delete(id)
        running[id]?.cancel()
    }

    fun setPaused(paused: Boolean) {
        store.setPaused(paused)
        if (paused) running.values.forEach { it.cancel() }
        store.addLog(if (paused) "Bütün makrolar durduruldu" else "Makrolar yeniden açıldı")
    }

    /** Kullanıcının veya başka makronun açık isteği: tetikleyici, kısıt ve açık/kapalı durumuna bakılmaz. */
    fun runNow(id: String, event: Event): Job? =
        start(store.macros.value.firstOrNull { it.id == id } ?: run { store.addLog("Çalıştırılacak makro bulunamadı"); return null }, event)

    /** Bir makro kendini kapatırsa kalan eylemleri yine de tamamlanır. */
    fun changeState(id: String, state: String) {
        val m = store.macros.value.firstOrNull { it.id == id } ?: error("makro bulunamadı")
        change(id, when (state) { "on" -> true; "off" -> false; else -> !m.enabled })
    }

    fun appName(pkg: String): String = runCatching {
        context.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(pkg, 0)).toString() }
    }.getOrDefault(pkg)

    /** Tetikleyici ve kısıtlara bakmadan dener. */
    fun test(macro: Macro) { start(macro, Event("test")) }

    private fun start(macro: Macro, event: Event): Job? {
        if (!guard.allow(macro.id, SystemClock.elapsedRealtime())) {
            setEnabled(macro.id, false)
            store.addLog("${macro.name}: çok sık çalıştığı için kapatıldı. Birbirini tetikleyen makrolar olabilir")
            return null
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mustafadroid:macro")
            try {
                lock.acquire(10 * 60_000L)
                store.addLog("${macro.name}: başladı")
                Runner.run(macro.actions, event, MacroHost(macro.name, event))
                store.addLog("${macro.name}: bitti")
            } catch (e: CancellationException) {
                store.addLog("${macro.name}: durduruldu")
                throw e
            } catch (e: Exception) {
                store.addLog("${macro.name}: hata, ${e.message}")
            } finally {
                if (lock.isHeld) lock.release()
            }
        }
        if (running.putIfAbsent(macro.id, job) != null) {
            job.cancel()
            store.addLog("${macro.name}: zaten çalışıyor, atlandı")
            return null
        }
        if (store.macros.value.any { it.id == macro.id }) store.setLastRun(macro.id, System.currentTimeMillis())
        job.invokeOnCompletion { cause ->
            running.remove(macro.id, job)
            if (cause == null) fire(Event("macro_finished", mapOf("macro_id" to macro.id)))
        }
        job.start()
        return job
    }

    private fun fact(name: String): String? {
        val id = name.substringAfter(':')
        return when (name.substringBefore(':')) {
            "macro_enabled" -> store.macros.value.firstOrNull { it.id == id }?.let { if (it.enabled) "on" else "off" }
            "macro_running" -> if (running.containsKey(id)) "on" else "off"
            "since_run" -> store.lastRun(id)?.let { ((System.currentTimeMillis() - it).coerceAtLeast(0) / 60_000).toString() }
            else -> facts.read(name)
        }
    }

    private class MacroHost(val name: String, val event: Event) : Host {
        override suspend fun perform(action: Item) = actions.perform(action, event, ::setVar)
        override fun values(): Map<String, String> {
            val s = deviceState()
            fun time(pattern: String) = s.now.format(DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag("tr")))
            fun yesNo(b: Boolean) = if (b) "evet" else "hayır"
            return mapOf(
                "battery" to s.battery.toString(), "charging" to yesNo(s.charging),
                "time" to time("HH:mm"), "date" to time("dd.MM.yyyy"), "weekday" to time("EEEE"),
                "hour" to s.now.hour.toString(), "minute" to s.now.minute.toString(), "day" to s.now.dayOfMonth.toString(),
                "month" to s.now.monthValue.toString(), "year" to s.now.year.toString(),
                "macro_name" to name, "device" to Build.MODEL,
                "storage_free" to "%.1f".format(Locale.ROOT, StatFs(context.filesDir.path).availableBytes / 1e9),
                "ringer" to when (facts.read("ringer")) { "silent" -> "sessiz"; "vibrate" -> "titreşim"; else -> "sesli" },
                "volume" to facts.volume("music").toString(), "ssid" to facts.read("ssid").orEmpty(), "battery_temp" to facts.read("battery_temp").orEmpty(),
                "wifi" to yesNo(facts.read("wifi") == "on"),
            )
        }
        override fun getVars() = store.vars.value
        override fun setVar(name: String, value: String) {
            val old = store.vars.value[name]
            store.setVar(name, value)
            if (old != value) fire(Event("variable", mapOf("var_name" to name, "var_value" to value)))
        }
        override fun removeVar(name: String) = store.removeVar(name)
        override fun log(message: String) = store.addLog("$name: $message")
    }

    fun deviceState(): DeviceState {
        val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return DeviceState(
            now = LocalDateTime.now(),
            battery = b?.let(::batteryPercent) ?: 0,
            charging = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            screenOn = context.getSystemService(PowerManager::class.java).isInteractive,
            vars = store.vars.value,
            fact = ::fact,
        )
    }

    fun batteryPercent(i: Intent): Int =
        i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
}
