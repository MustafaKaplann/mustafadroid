package com.mustafadroid.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Makroların dosyaya yazılıp geri okunması. */
object Backup {
    @Serializable private data class Content(val app: String, val version: Int, val macros: List<Macro>)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    fun encode(macros: List<Macro>): String = json.encodeToString(Content("mustafadroid", 1, macros))

    /** Gelen makrolar kapalı ve yeni kimlikle döner: hiçbiri kendiliğinden çalışmaz, var olanın üzerine yazmaz. */
    fun decode(text: String): List<Macro> {
        val c = try { json.decodeFromString<Content>(text) } catch (_: Exception) { error("Bu dosya bir mustafadroid yedeği değil") }
        if (c.app != "mustafadroid") error("Bu dosya bir mustafadroid yedeği değil")
        if (c.version > 1) error("Yedek daha yeni bir sürümden; önce uygulamayı güncelle")
        val copies = c.macros.map { it to it.duplicate(enabled = false) }
        val ids = copies.associate { (old, new) -> old.id to new.id }
        // Birbirini çağıran makrolar yeni kimlikleri göstermeli.
        return copies.map { (_, m) ->
            fun List<Item>.linked() = map { i -> i.copy(params = i.params.mapValues { (_, v) -> ids.entries.fold(v) { t, (old, new) -> t.replace(old, new) } }) }
            m.copy(triggers = m.triggers.linked(), actions = m.actions.linked(), constraints = m.constraints.linked())
        }
    }
}

class Template(val description: String, private val build: () -> Macro) {
    val macro: Macro get() = build()
}

/** Hazır örnekler. Düzenleyicide taslak olarak açılır, kaydedilmeden çalışmaz. */
object Templates {
    private fun part(kind: Kind, type: String, vararg p: Pair<String, String>): Item {
        val base = Catalog.create(Catalog.find(kind, type) ?: error("yok: $type"))
        return base.copy(params = base.params + p)
    }
    private fun t(type: String, vararg p: Pair<String, String>) = part(Kind.TRIGGER, type, *p)
    private fun a(type: String, vararg p: Pair<String, String>) = part(Kind.ACTION, type, *p)
    private fun c(type: String, vararg p: Pair<String, String>) = part(Kind.CONSTRAINT, type, *p)

    val all = listOf(
        Template("Her gece 23:00'te telefonu titreşime alır.") {
            Macro("Gece titreşime al", triggers = listOf(t("time", "time" to "23:00")), actions = listOf(a("ringer", "mode" to "vibrate")))
        },
        Template("Hafta içi 07:30'da sesi yeniden açar.") {
            Macro("Sabah sesi aç", triggers = listOf(t("time", "time" to "07:30", "days" to "12345")), actions = listOf(a("ringer", "mode" to "normal")))
        },
        Template("Şarjdayken pil %80'i geçince haber verir.") {
            Macro("Şarj yeter", triggers = listOf(t("battery", "op" to "above", "level" to "80")), constraints = listOf(c("charging")),
                actions = listOf(a("notify", "title" to "Şarjdan çıkarabilirsin", "text" to "Pil %{battery}"), a("sound")))
        },
        Template("Pil %20'nin altına düşünce sesli uyarır.") {
            Macro("Pil azaldı", triggers = listOf(t("battery")), actions = listOf(a("speak", "text" to "Pil yüzde {battery}. Şarja tak.")))
        },
        Template("Telefonu ters koyunca sessize alır.") {
            Macro("Ters çevirince sessiz", triggers = listOf(t("flip", "state" to "down")), actions = listOf(a("ringer", "mode" to "silent"), a("vibrate", "ms" to "150")))
        },
        Template("Telefonu sallayınca feneri açar, yeniden sallayınca kapatır.") {
            Macro("Sallayınca fener", triggers = listOf(t("shake")), actions = listOf(a("flashlight", "state" to "toggle")))
        },
        Template("Bluetooth cihazı bağlanınca medya sesini %50 yapar.") {
            Macro("Kulaklık sesi", triggers = listOf(t("bluetooth")), actions = listOf(a("wait", "seconds" to "3"), a("volume", "level" to "50")))
        },
        Template("Kulaklık takılıyken gelen bildirimleri sesli okur.") {
            Macro("Bildirimi kulağıma oku", triggers = listOf(t("notification")), constraints = listOf(c("headphones")),
                actions = listOf(a("speak", "text" to "{app_name}. {not_title}. {not_text}")))
        },
        Template("Kısayola basınca not ister ve \"notlar\" değişkenine ekler.") {
            Macro("Hızlı not", triggers = listOf(t("manual")), actions = listOf(
                a("input", "text" to "Notun ne?", "var" to "not"),
                a("if", "left" to "{v=not}", "op" to "!=", "right" to ""),
                a("set_var", "name" to "notlar", "value" to "{v=notlar}\n{date} {time}  {v=not}"),
                a("toast", "text" to "Not eklendi"),
                a("endif")))
        },
    )
}
