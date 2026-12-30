package com.mustafadroid.app.engine

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.mustafadroid.app.core.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.util.concurrent.ConcurrentHashMap

/** Tasker ve Locale'in ortak eklenti düzeni: eklentinin kendi ayar ekranı açılır, verdiği paket saklanır ve aynen geri gönderilir. */
object Plugins {
    private const val BASE = "com.twofortyfouram.locale.intent."
    private const val BUNDLE = "${BASE}extra.BUNDLE"
    private const val TASKER = "net.dinglisch.android.tasker."
    private const val PASS = "${TASKER}extras.PASS_THROUGH_DATA"
    private const val EVENT = "${TASKER}ACTION_EDIT_EVENT"
    private const val REQUEST = "${BASE}action.REQUEST_QUERY"

    /** Kurulu bir eklentinin ayar ekranı. */
    class Choice(val name: String, val screen: ComponentName, val event: Boolean)

    @Suppress("DEPRECATION") // Bayraklı yenisi yalnız Android 13'te var.
    fun list(c: Context, kind: Kind): List<Choice> {
        val pm = c.packageManager
        fun find(action: String, event: Boolean) = pm.queryIntentActivities(Intent(action), 0).filter { it.activityInfo.exported }
            .map { Choice("${it.loadLabel(pm)} (${it.activityInfo.applicationInfo.loadLabel(pm)})", ComponentName(it.activityInfo.packageName, it.activityInfo.name), event) }
        return (if (kind == Kind.ACTION) find("${BASE}action.EDIT_SETTING", false) else find("${BASE}action.EDIT_CONDITION", false) + find(EVENT, true)).sortedBy { it.name.lowercase() }
    }

    fun edit(p: Choice, kind: Kind, current: String): Intent {
        val i = Intent(if (kind == Kind.ACTION) "${BASE}action.EDIT_SETTING" else if (p.event) EVENT else "${BASE}action.EDIT_CONDITION").setComponent(p.screen).putExtra("${BASE}extra.BREADCRUMB", "mustafadroid")
        val o = runCatching { Json.parseToJsonElement(current).jsonObject }.getOrNull()
        if (o?.text("screen") == p.screen.flattenToString()) i.putExtra(BUNDLE, unpack(o["bundle"]!!.jsonObject)).putExtra("${BASE}extra.BLURB", o.text("blurb"))
        return i
    }

    /** Ayar ekranının sonucu. Vazgeçildiyse null. */
    @Suppress("DEPRECATION")
    fun chosen(c: Context, p: Choice, kind: Kind, code: Int, data: Intent?): String? {
        if (code != Activity.RESULT_OK || data == null) return null
        val b = data.getBundleExtra(BUNDLE) ?: error("eklenti ayar vermedi")
        val found = c.packageManager.queryBroadcastReceivers(Intent(if (kind == Kind.ACTION) "${BASE}action.FIRE_SETTING" else "${BASE}action.QUERY_CONDITION").setPackage(p.screen.packageName), PackageManager.MATCH_DISABLED_COMPONENTS)
            .firstOrNull { it.activityInfo.exported } ?: error("eklentinin çalıştırılacak parçası bulunamadı")
        return buildJsonObject {
            put("name", p.name); put("blurb", data.getStringExtra("${BASE}extra.BLURB").orEmpty().take(200)); put("screen", p.screen.flattenToString()); put("event", p.event)
            put("target", ComponentName(found.activityInfo.packageName, found.activityInfo.name).flattenToString()); put("bundle", pack(b))
        }.toString().also { if (it.length > 60_000) error("eklentinin ayarı çok büyük") }
    }

    private fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

    /** Türler korunmalı; eklenti yazdığı türde okur. */
    @Suppress("DEPRECATION")
    private fun pack(b: Bundle): JsonObject = buildJsonObject {
        for (k in b.keySet()) {
            fun put(type: String, v: JsonElement) { put(k, buildJsonArray { add(type); add(v) }) }
            when (val v = b.get(k)) {
                null -> Unit
                is String -> put("s", JsonPrimitive(v)); is Boolean -> put("b", JsonPrimitive(v)); is Int -> put("i", JsonPrimitive(v)); is Long -> put("l", JsonPrimitive(v))
                is Double -> put("d", JsonPrimitive(v.toString())); is Float -> put("f", JsonPrimitive(v.toString())); is Bundle -> put("n", pack(v))
                is IntArray -> put("ia", JsonArray(v.map(::JsonPrimitive))); is LongArray -> put("la", JsonArray(v.map(::JsonPrimitive))); is BooleanArray -> put("ba", JsonArray(v.map(::JsonPrimitive)))
                is Array<*> -> put("sa", JsonArray(v.map { JsonPrimitive(it as? String ?: error("bu eklentinin ayarı saklanamıyor")) }))
                is List<*> -> if (v.all { it is Int }) put("il", JsonArray(v.map { JsonPrimitive(it as Int) })) else put("sl", JsonArray(v.map { JsonPrimitive(it as? String ?: error("bu eklentinin ayarı saklanamıyor")) }))
                else -> error("bu eklentinin ayarı saklanamıyor")
            }
        }
    }

    private fun unpack(o: JsonObject): Bundle = Bundle().apply {
        for ((k, e) in o) {
            val v = e.jsonArray[1]
            when (e.jsonArray[0].jsonPrimitive.content) {
                "s" -> putString(k, v.jsonPrimitive.content); "b" -> putBoolean(k, v.jsonPrimitive.boolean); "i" -> putInt(k, v.jsonPrimitive.int); "l" -> putLong(k, v.jsonPrimitive.long)
                "d" -> putDouble(k, v.jsonPrimitive.content.toDouble()); "f" -> putFloat(k, v.jsonPrimitive.content.toFloat()); "n" -> putBundle(k, unpack(v.jsonObject))
                "ia" -> putIntArray(k, v.jsonArray.map { it.jsonPrimitive.int }.toIntArray()); "la" -> putLongArray(k, v.jsonArray.map { it.jsonPrimitive.long }.toLongArray()); "ba" -> putBooleanArray(k, v.jsonArray.map { it.jsonPrimitive.boolean }.toBooleanArray())
                "sa" -> putStringArray(k, v.jsonArray.map { it.jsonPrimitive.content }.toTypedArray()); "il" -> putIntegerArrayList(k, ArrayList(v.jsonArray.map { it.jsonPrimitive.int })); "sl" -> putStringArrayList(k, ArrayList(v.jsonArray.map { it.jsonPrimitive.content }))
            }
        }
    }

    private fun parse(json: String) = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: error("eklenti seçilmemiş")

    /** Yalnız seçilen eklentiye gider; başka uygulama göremez. */
    private fun intent(c: Context, o: JsonObject, action: String): Intent {
        val target = ComponentName.unflattenFromString(o.text("target")) ?: error("eklenti kaydı bozuk")
        if (runCatching { c.packageManager.getApplicationInfo(target.packageName, 0) }.isFailure) error("eklenti telefonda kurulu değil")
        return Intent(BASE + "action." + action).setComponent(target).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES).putExtra(BUNDLE, unpack(o.getValue("bundle").jsonObject)).putExtra("${BASE}extra.BLURB", o.text("blurb"))
    }

    fun fire(c: Context, json: String) { val o = parse(json); c.sendBroadcast(intent(c, o, "FIRE_SETTING")) }

    /** on, off ya da bilinmiyorsa null. */
    private suspend fun query(c: Context, json: String, pass: Bundle?): String? {
        val done = CompletableDeferred<Int>()
        val i = intent(c, parse(json), "QUERY_CONDITION")
        if (pass != null) i.putExtra(PASS, pass)
        c.sendOrderedBroadcast(i, null, object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { done.complete(resultCode) } }, null, 18, null, null)
        return when (withTimeoutOrNull(12_000) { done.await() }) { 16 -> "on"; 17 -> "off"; else -> null }
    }

    /** Eklenti tetikleyicilerini izler; yalnız kullanan makro varken açıktır. */
    class Watch(private val context: Context, private val scope: CoroutineScope) {
        private val states = ConcurrentHashMap<String, String>()
        private var job: Job? = null
        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                // Bu isteği her uygulama yollayabilir; durum yine de seçilen eklentinin kendisine sorulur.
                val screen = runCatching { intent.getStringExtra("${BASE}extra.ACTIVITY") }.getOrNull() ?: return
                val pass = runCatching { intent.getBundleExtra(PASS) }.getOrNull()
                used().filter { parse(it).text("screen").let(ComponentName::unflattenFromString)?.className == screen }.forEach { scope.launch { check(it, pass, asked = true) } }
            }
        }
        private fun used() = Engine.items("plugin").map { it["plugin"] }.filter { p -> p.isNotBlank() && runCatching { parse(p) }.isSuccess }.toSet()

        private suspend fun check(json: String, pass: Bundle?, asked: Boolean) = runCatching {
            val event = parse(json)["event"]?.jsonPrimitive?.booleanOrNull == true
            if (event && !asked) return@runCatching
            val now = query(context, json, pass) ?: return@runCatching
            val old = states.put(json, now)
            // Olay türündeki eklentilerde her haber ayrı bir olaydır.
            if (if (event) now == "on" else old != null && old != now) Engine.fire(Event("plugin", mapOf("plugin" to json, "state" to now)))
        }.onFailure { if (it is CancellationException) throw it; if (states.put("hata:$json", "${it.message}") != "${it.message}") Engine.store.addLog("Hata, eklenti: ${it.message}") }

        fun start() {
            ContextCompat.registerReceiver(context, receiver, android.content.IntentFilter(REQUEST), ContextCompat.RECEIVER_EXPORTED)
            job = scope.launch { while (isActive) { val u = used(); states.keys.removeIf { it.removePrefix("hata:") !in u }; u.forEach { check(it, null, asked = false) }; delay(60_000) } }
        }
        fun stop() { context.unregisterReceiver(receiver); job?.cancel(); states.clear() }
    }
}
