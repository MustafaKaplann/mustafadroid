package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import com.mustafadroid.app.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

@SuppressLint("StaticFieldLeak") // Yalnızca applicationContext tutulur.
object Engine {
    const val EXTRA_TIME = "planned"
    private lateinit var context: Context
    lateinit var store: Store private set
    private lateinit var actions: DeviceActions
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = ConcurrentHashMap<String, Job>()

    fun init(app: Context) {
        context = app.applicationContext
        store = Store(context)
        actions = DeviceActions(context)
        scope.launch { store.macros.map { list -> list.filter { it.enabled } }.distinctUntilChanged().collect { refresh() } }
    }

    /** Servisi ve sıradaki alarmı etkin makrolara göre ayarlar. */
    @Synchronized fun refresh() {
        val active = store.macros.value.filter { it.enabled }
        // Etkin makro kalmayınca servis kendini kapatır; buradan durdurmak başlatmayla yarışıp çökmeye yol açabilir.
        if (active.isNotEmpty()) runCatching { context.startForegroundService(Intent(context, EngineService::class.java)) }.onFailure { store.addLog("Servis başlatılamadı: ${it.message}") }
        scheduleNext(active)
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
        val candidates = store.macros.value.filter { m -> m.enabled && m.triggers.any { it.enabled && matches(it) } }
        if (candidates.isEmpty()) return
        val state = deviceState()
        for (m in candidates) if (m.constraints.all { Rules.allows(it, state) }) start(m, event)
    }

    fun setEnabled(id: String, enabled: Boolean) {
        store.setEnabled(id, enabled)
        if (!enabled) running[id]?.cancel()
    }

    fun delete(id: String) {
        store.delete(id)
        running[id]?.cancel()
    }

    /** Tetikleyici ve kısıtlara bakmadan dener. */
    fun test(macro: Macro) = start(macro, Event("test"))

    private fun start(macro: Macro, event: Event) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mustafadroid:macro")
            try {
                lock.acquire(10 * 60_000L)
                store.addLog("${macro.name}: başladı")
                Runner.run(macro.actions, event, MacroHost(macro.name))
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
            return
        }
        job.invokeOnCompletion { running.remove(macro.id, job) }
        job.start()
    }

    private class MacroHost(val name: String) : Host {
        override suspend fun perform(action: Item) = actions.perform(action, ::setVar)
        override fun values(): Map<String, String> {
            val now = LocalDateTime.now()
            return mapOf(
                "battery" to deviceState().battery.toString(),
                "time" to now.format(DateTimeFormatter.ofPattern("HH:mm")),
                "date" to now.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")),
                "macro_name" to name,
            )
        }
        override fun getVars() = store.vars.value
        override fun setVar(name: String, value: String) = store.setVar(name, value)
        override fun log(message: String) = store.addLog("$name: $message")
    }

    fun deviceState(): DeviceState {
        val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return DeviceState(
            now = LocalDateTime.now(),
            battery = b?.let(::batteryPercent) ?: 0,
            charging = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            screenOn = context.getSystemService(PowerManager::class.java).isInteractive,
        )
    }

    fun batteryPercent(i: Intent): Int =
        i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
}
