package com.mustafadroid.app.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.mustafadroid.app.core.*
import com.mustafadroid.app.ui.HomeActivity

/** Takvim, kişiler, kronometre ve uygulamanın kendisini yöneten eylemler. Eylem burada karşılandıysa true. */
class ManageActions(private val context: Context, private val device: DeviceActions) {
    private val store get() = Engine.store

    fun perform(a: Item, setVar: (String, String) -> Unit): Boolean {
        fun result(value: String) = setVar(a["var"].trim(), value)
        when (a.type) {
            "stopwatch" -> stopwatch(a, ::result)
            "calendar_add" -> Engine.facts.personal.add(a, with(device) { a.number("minutes", 1L..10_080L) })
            "calendar_get" -> result(Engine.facts.personal.list(a, with(device) { a.number("days", 1L..90L) }))
            "contacts_get" -> result(Engine.facts.personal.contacts(a["contains"]))

            "macro_cancel" -> Engine.cancel(a["macro"])
            "macro_delete" -> { store.macros.value.firstOrNull { it.id == a["macro"] } ?: error("makro bulunamadı"); Engine.delete(a["macro"]) }
            "trigger_state" -> {
                val m = store.macros.value.firstOrNull { it.id == a["macro"] } ?: error("makro bulunamadı")
                if (m.triggers.none { it.type == a["trigger"] }) error("makroda bu tetikleyici yok")
                store.save(m.copy(triggers = m.triggers.map { if (it.type == a["trigger"]) it.copy(enabled = a["state"] == "on") else it }))
            }
            "category_state" -> Engine.setCategory(a["name"].trim(), a["state"] == "on")
            "mode_set" -> Engine.setMode(a["name"].trim())
            "app_state" -> Engine.setPaused(true)
            "macros_export" -> device.files.write(a["name"], Backup.encode(store.macros.value), append = false)
            "macros_import" -> { val list = Backup.decode(device.files.read(a["name"])); store.saveAll(list); store.addLog("${list.size} makro kapalı olarak eklendi") }
            "log_export" -> device.files.write(a["name"], store.log.value.joinToString("\n"), append = false)
            "log_clear" -> store.clearLog()
            "open_app" -> device.open(Intent(context, HomeActivity::class.java).putExtra(HomeActivity.EXTRA_TAB, a["page"].toIntOrNull() ?: 0))
            "app_setting" -> a["key"].let { store.set(it.substringBefore('_'), it.substringAfter('_')) }
            "service_text" -> store.set("service_text", a["text"])
            "service_icon" -> store.set("service_icon", a["icon"])
            "app_icon" -> appIcon(a["icon"])
            else -> return false
        }
        return true
    }

    private fun stopwatch(a: Item, result: (String) -> Unit) {
        val name = a["name"].trim()
        val now = System.currentTimeMillis()
        val w = Engine.stopwatch(name)
        when (a["op"]) {
            "stop" -> Engine.setStopwatch(name, w.stop(now))
            "reset" -> Engine.setStopwatch(name, Stopwatch())
            "restart" -> Engine.setStopwatch(name, Stopwatch().start(now))
            "read" -> if (a["var"].isBlank()) error("sonucun yazılacağı değişken seçilmemiş") else result("${w.elapsed(now) / 1000}")
            else -> Engine.setStopwatch(name, w.start(now))
        }
    }

    /** Ana ekrandaki simge bir etkinlik takma adıdır; önce yenisi açılır ki uygulama simgesiz kalmasın. */
    private fun appIcon(icon: String) {
        val names = mapOf("default" to "MainActivity", "dark" to "IconDark", "green" to "IconGreen", "red" to "IconRed")
        val chosen = names[icon] ?: error("simge bulunamadı")
        fun set(name: String, state: Int) = context.packageManager.setComponentEnabledSetting(ComponentName(context, "com.mustafadroid.app.ui.$name"), state, PackageManager.DONT_KILL_APP)
        set(chosen, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        names.values.filter { it != chosen }.forEach { set(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
    }
}
