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
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@SuppressLint("StaticFieldLeak") // Yalnızca applicationContext tutulur.
object Engine {
    const val EXTRA_TIME = "planned"
    const val EXTRA_WATCH = "watch"
    private lateinit var context: Context
    lateinit var store: Store private set
    private lateinit var actions: DeviceActions
    lateinit var facts: DeviceFacts private set
    private val guard = LoopGuard()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = ConcurrentHashMap<String, Job>()
    private val _live = MutableStateFlow(emptySet<String>())
    /** Şu an çalışan makroların kimlikleri; ekranda göstermek için. */
    val live = _live.asStateFlow()

    /** Bir olayı bekleyen makrolar. */
    private class Waiter(val items: List<Item>) { val done = CompletableDeferred<Map<String, String>>() }
    private val waits = ConcurrentHashMap<String, Waiter>()
    private val groups = GroupTracker()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val _changes = MutableStateFlow(0)
    /** Dinlenmesi gereken tetikleyiciler makro listesi değişmeden değişince artar. */
    val changes = _changes.asStateFlow()

    fun init(app: Context) {
        context = app.applicationContext
        store = Store(context)
        actions = DeviceActions(context)
        facts = DeviceFacts(context, scope)
        overlays = Overlays(context)
        layers = Layers(context)
        scope.launch { combine(store.macros, store.paused, store.settings) { _, _, _ -> active() }.distinctUntilChanged().collect { refresh() } }
        scope.launch { fire(Event("app_started")) }
    }

    fun idle() = active().isEmpty() && waits.isEmpty()

    private fun offGroups() = store.settings.value["off_groups"].orEmpty().lines().filter { it.isNotEmpty() }.toSet()
    fun categoryEnabled(name: String) = name.trim().lowercase() !in offGroups()
    fun setCategory(name: String, enabled: Boolean) {
        val key = name.trim().lowercase()
        store.set("off_groups", (if (enabled) offGroups() - key else offGroups() + key).joinToString("\n"))
        if (!enabled) store.macros.value.filter { it.category.trim().lowercase() == key }.forEach { running[it.id]?.cancel() }
    }

    fun mode() = store.settings.value["mode"].orEmpty()
    fun setMode(name: String) {
        val old = mode()
        if (old.equals(name, ignoreCase = true)) return
        store.set("mode", name)
        if (old.isNotEmpty()) fire(Event("mode", mapOf("mode" to old, "state" to "off")))
        if (name.isNotEmpty()) fire(Event("mode", mapOf("mode" to name, "state" to "on")))
    }

    fun stopwatch(name: String) = Stopwatch.parse(store.settings.value["sw:$name"])
    fun setStopwatch(name: String, w: Stopwatch) { store.set("sw:$name", if (w == Stopwatch()) "" else w.toString()); refresh() }

    /** Alarm gecikmiş olabilir: planlanan an ile şimdi arasında dolan bütün süreler bildirilir. */
    fun onStopwatch(planned: Long) {
        val now = System.currentTimeMillis()
        items("stopwatch").distinctBy { it["name"].trim() to it["level"].trim() }.forEach { t ->
            val w = stopwatch(t["name"].trim())
            val at = w.since + (t["level"].toLongOrNull() ?: return@forEach) * 1000 - w.total
            if (w.running && at in planned..now) fire(Event("stopwatch", mapOf("name" to t["name"].trim(), "level" to t["level"].trim())))
        }
    }

    suspend fun weather(place: String) = actions.weather(place)

    /** Ekran kapanınca uyku sayacı başlar; bildirimle ekranın yanıp sönmesi sayacı bozmaz, kilidin açılması bozar. */
    @Volatile private var screenOff: LocalDateTime? = null
    private val asleep = ConcurrentHashMap.newKeySet<String>()
    fun screenOff() { if (screenOff == null) { screenOff = LocalDateTime.now(); if (uses("sleep")) refresh() } }
    fun awake() {
        if (screenOff == null) return
        screenOff = null
        val woke = items("sleep").filter { it.id in asleep }
        asleep.clear()
        woke.filter { it["state"] == "off" }.forEach { fire(Event("sleep", mapOf("item_id" to it.id))) }
        if (uses("sleep")) refresh()
    }

    fun cancel(id: String) { running[id]?.cancel() }

    /** Kendiliğinden çalışabilecek makrolar. */
    fun active(): List<Macro> = if (store.paused.value) emptyList() else store.macros.value.filter { it.enabled && (it.category.isBlank() || categoryEnabled(it.category)) }

    lateinit var overlays: Overlays private set
    lateinit var layers: Layers private set

    /** Son okunan pano metni; yalnız bellekte tutulur. */
    @Volatile var clip: String? = null
    private var clipAt = 0L
    /** Aynı kopyalama hem dokunuştan hem kısa mesajdan fark edilebilir; bir kez sayılır. */
    fun copied() {
        synchronized(this) { val now = SystemClock.elapsedRealtime(); if (now - clipAt < 2000) return; clipAt = now }
        scope.launch {
            delay(400)
            runCatching { layers.clipboard() }.onSuccess { if (it.isNotEmpty()) fire(Event("clipboard", mapOf("clip_text" to it))) }.onFailure { store.addLog("Hata, pano: ${it.message}") }
        }
    }

    /** İç içe parçaların metni ancak gösterilirken dolar. */
    fun fill(text: String, event: Event, macroName: String) = deviceState(event, macroName).fill(text)

    fun setVar(name: String, value: String) {
        val old = store.vars.value[name]
        store.setVar(name, value)
        if (old != value) fire(Event("variable", mapOf("var_name" to name, "var_value" to value)))
    }

    /** Dinlenmesi gereken bütün tetikleyiciler: etkin makrolarınki, grupların içindekiler ve beklenen olaylar. */
    private fun watched(): List<Item> = (active().flatMap { it.triggers } + waits.values.flatMap { it.items }).flatMap { it.withChildren() }
    fun items(type: String): List<Item> = watched().filter { it.type == type }
    fun uses(vararg types: String) = watched().any { it.type in types }

    /** Servisi ve sıradaki alarmı etkin makrolara göre ayarlar. */
    @Synchronized fun refresh() {
        // Etkin makro kalmayınca servis kendini kapatır; buradan durdurmak başlatmayla yarışıp çökmeye yol açabilir.
        if (!idle()) runCatching { context.startForegroundService(Intent(context, EngineService::class.java)) }.onFailure { store.addLog("Servis başlatılamadı: ${it.message}") }
        scheduleNext()
        overlays.setButtons(items("floating").map { it["text"] }.filter { it.isNotBlank() }.toSet())
        layers.update()
        Entrances.update(context)
    }

    private fun calendarEvents(now: LocalDateTime) = facts.personal.events(now.minusDays(1), now.plusDays(3))

    private fun scheduleNext() {
        val am = context.getSystemService(AlarmManager::class.java)
        val now = LocalDateTime.now()
        val calendar = items("calendar")
        val times = if (calendar.isEmpty()) emptyList() else {
            // Yarından sonrası için gece yeniden bakılır.
            val events = calendarEvents(now)
            calendar.flatMap { t -> events.mapNotNull { it.moment(t) } }.filter { it > now } + now.toLocalDate().plusDays(1).atTime(0, 5)
        }
        val next = (times + screenOff?.let { off -> items("sleep").mapNotNull { sleepMoment(off, it) }.filter { it > now } }.orEmpty() + listOfNotNull(Rules.nextTime(watched(), now))).minOrNull()
        val ms = System.currentTimeMillis()
        val watch = items("stopwatch").mapNotNull { t -> t["level"].toLongOrNull()?.let { stopwatch(t["name"].trim()).reaches(it, ms) } }.minOrNull()
        val watchIntent = PendingIntent.getBroadcast(context, 2, Intent(context, AlarmReceiver::class.java).putExtra(EXTRA_WATCH, watch ?: 0L), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (watch == null) am.cancel(watchIntent) else wake(am, watch, watchIntent)
        val intent = Intent(context, AlarmReceiver::class.java).putExtra(EXTRA_TIME, next?.toString())
        val pi = PendingIntent.getBroadcast(context, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (next == null) { am.cancel(pi); return }
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        wake(am, at, pi)
    }

    private fun wake(am: AlarmManager, at: Long, pi: PendingIntent) {
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun onAlarm(planned: LocalDateTime) {
        dispatch(Event("time")) { Rules.dueAt(it, planned) }
        screenOff?.let { off ->
            items("sleep").filter { sleepMoment(off, it) == planned }.forEach { asleep += it.id; if (it["state"] == "on") fire(Event("sleep", mapOf("item_id" to it.id))) }
        }
        if (uses("calendar")) calendarEvents(planned).forEach { e -> dispatch(Event("calendar", e.data())) { it.type == "calendar" && e.moment(it) == planned } }
    }

    fun fire(event: Event) = dispatch(event) { Rules.matches(it, event) }

    private fun dispatch(event: Event, matches: (Item) -> Boolean) {
        waits.values.forEach { w -> if (w.items.any { it.enabled && matches(it) }) w.done.complete(event.data) }
        val now = SystemClock.elapsedRealtime()
        for (m in active()) {
            val on = m.triggers.filter { it.enabled }
            // Gruptaki her olay sayılmalı; bu yüzden makro doğrudan başlasa da bakılır.
            val group = on.filter { it.type == "trigger_group" }.filter { g -> g.withChildren().filter(matches).map { groups.hit(g, it, now) }.any { it } }.firstOrNull()
            val hit = on.firstOrNull { it.type != "trigger_group" && matches(it) } ?: group ?: continue
            val e = event.copy(data = event.data + ("trigger_type" to hit.type))
            if (Rules.allows(m, deviceState(e, m.name))) start(m, e)
        }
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
        if (!paused) fire(Event("app_started"))
    }

    /** Kullanıcının veya başka makronun açık isteği: tetikleyici, kısıt ve açık/kapalı durumuna bakılmaz. */
    fun runNow(id: String, event: Event): Deferred<String>? =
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

    private fun start(macro: Macro, event: Event): Deferred<String>? {
        if (!guard.allow(macro.id, SystemClock.elapsedRealtime())) {
            setEnabled(macro.id, false)
            store.addLog("${macro.name}: çok sık çalıştığı için kapatıldı. Birbirini tetikleyen makrolar olabilir")
            return null
        }
        val job = scope.async(start = CoroutineStart.LAZY) {
            val host = MacroHost(macro, event)
            val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mustafadroid:macro")
            try {
                lock.acquire(10 * 60_000L)
                store.addLog("${macro.name}: başladı")
                val result = Runner.run(macro.actions, event, host)
                store.addLog("${macro.name}: bitti")
                result
            } catch (e: CancellationException) {
                store.addLog("${macro.name}: durduruldu")
                throw e
            } catch (e: Exception) {
                store.addLog("${macro.name}: hata, ${e.message}")
                ""
            } finally {
                host.release()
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
            _live.update { it - macro.id }
            if (cause == null) fire(Event("macro_finished", mapOf("macro_id" to macro.id)))
        }
        _live.update { it + macro.id }
        job.start()
        return job
    }

    private fun fact(name: String): String? {
        val id = name.substringAfter(':')
        return when (name.substringBefore(':')) {
            "macro_enabled" -> store.macros.value.firstOrNull { it.id == id }?.let { if (it.enabled) "on" else "off" }
            "macro_running" -> if (running.containsKey(id)) "on" else "off"
            "scene" -> if (layers.sceneShown(id)) "on" else "off"
            "drawer" -> if (layers.has("drawer")) "on" else "off"
            "overlay_text" -> if (overlays.textShown) "on" else "off"
            "floating" -> if (overlays.shown(id)) "on" else "off"
            "edge_light" -> if (layers.has("edge")) "on" else "off"
            "camera_ring" -> if (layers.has("ring")) "on" else "off"
            "clipboard" -> clip
            "helper" -> if (HelperClient.live) "on" else "off"
            "tile" -> store.settings.value["tile_state"] ?: "off"
            "app_enabled" -> if (store.paused.value) "off" else "on"
            "mode" -> mode()
            "category_enabled" -> if (categoryEnabled(id)) "on" else "off"
            "trigger_enabled" -> store.macros.value.firstOrNull { it.id == id.substringBefore(':') }?.triggers?.filter { it.type == id.substringAfter(':') }
                ?.takeIf { it.isNotEmpty() }?.let { l -> if (l.any { it.enabled }) "on" else "off" }
            "stopwatch" -> "${stopwatch(id).elapsed(System.currentTimeMillis()) / 1000}"
            "since_run" -> store.lastRun(id)?.let { ((System.currentTimeMillis() - it).coerceAtLeast(0) / 60_000).toString() }
            else -> facts.read(name)
        }
    }

    private class MacroHost(val macro: Macro, val event: Event) : Host {
        private val held = HashMap<String, Mutex>()

        override suspend fun perform(action: Item): Map<String, String> {
            when (action.type) {
                "wait_event" -> return waitFor(action)
                "lock" -> action["name"].trim().let { if (it !in held) held[it] = locks.getOrPut(it) { Mutex() }.also { m -> m.lock() } }
                "unlock" -> held.remove(action["name"].trim())?.unlock() ?: error("bu kilit alınmamış")
                "macro_run" -> runOther(action)
                else -> actions.perform(action, event, { fill(it, event, macro.name) }, ::setVar)
            }
            return emptyMap()
        }

        fun release() { held.values.forEach { it.unlock() }; held.clear() }

        private suspend fun waitFor(a: Item): Map<String, String> {
            val id = java.util.UUID.randomUUID().toString()
            val w = Waiter(Nested.decode(a["items"]))
            waits[id] = w
            fun changed() { _changes.update { it + 1 }; refresh() }
            val data = try {
                changed()
                withTimeoutOrNull((a["seconds"].trim().toLongOrNull() ?: 60).coerceIn(1, 86_400) * 1000) { w.done.await() }
            } finally { waits.remove(id); changed() }
            if (a["var"].isNotBlank()) setVar(a["var"].trim(), if (data != null) "evet" else "hayır")
            else if (data == null) throw StopMacro("beklenen olay olmadı")
            return data.orEmpty()
        }

        private suspend fun runOther(a: Item) {
            val inputs = a["inputs"].lines().filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=') }
            val job = runNow(a["macro"], Event("macro", inputs))
            if (a["wait"] != "yes" && a["var"].isBlank()) return
            job?.join() // await, durdurulan makronun iptalini bu makroya da taşırdı.
            @OptIn(ExperimentalCoroutinesApi::class)
            if (a["var"].isNotBlank()) setVar(a["var"].trim(), if (job == null || job.isCancelled) "" else job.getCompleted())
        }

        override fun values() = values(macro.name)
        override fun allows(constraints: List<Item>): Boolean { val s = deviceState(event, macro.name); return constraints.all { Rules.allows(it, s, macro.id) } }
        override fun failed(title: String, message: String) {
            super.failed(title, message)
            if (event.type != "macro_error") fire(Event("macro_error", mapOf("macro_id" to macro.id, "failed_macro" to macro.name, "error" to "$title: $message")))
        }
        override fun getVars() = store.vars.value
        override fun setVar(name: String, value: String) = Engine.setVar(name, value)
        override fun removeVar(name: String) = store.removeVar(name)
        override fun log(message: String) = store.addLog("${macro.name}: $message")
    }

    /** Sihirli metin değerleri. */
    private fun values(name: String): Map<String, String> {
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
                "wifi" to yesNo(facts.read("wifi") == "on"), "mode" to mode(),
            )
        }
    fun deviceState(event: Event = Event(""), macroName: String = ""): DeviceState {
        val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return DeviceState(
            now = LocalDateTime.now(),
            battery = b?.let(::batteryPercent) ?: 0,
            charging = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            screenOn = context.getSystemService(PowerManager::class.java).isInteractive,
            vars = store.vars.value,
            fact = ::fact,
            event = event,
            fill = { if ('{' in it) MagicText.fill(it, values(macroName) + event.data, store.vars.value) else it },
        )
    }

    fun batteryPercent(i: Intent): Int =
        i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
}
