package com.mustafadroid.app.core

enum class Kind(val title: String) { TRIGGER("Tetikleyiciler"), ACTION("Eylemler"), CONSTRAINT("Kısıtlar") }

enum class FieldKind { TEXT, NUMBER, TIME, DAYS, CHOICE, APP }

/** Bir özelliğin çalışması için kullanıcının vermesi gereken özel erişim. */
enum class Access { NOTIFICATION_LISTENER, USAGE, WRITE_SETTINGS, OVERLAY, DND }

data class Field(
    val key: String,
    val label: String,
    val kind: FieldKind = FieldKind.TEXT,
    val default: String = "",
    val options: List<Pair<String, String>> = emptyList(),
    val required: Boolean = true,
    val range: LongRange = 0L..Int.MAX_VALUE.toLong(),
)

data class Def(
    val kind: Kind,
    val type: String,
    val title: String,
    val fields: List<Field> = emptyList(),
    val access: Access? = null,
)

/** Uygulamanın bildiği bütün parçalar. Düzenleme ekranı buradan üretilir. */
object Catalog {
    private val onOff = listOf("on" to "Açık", "off" to "Kapalı")
    private val days = Field("days", "Günler", FieldKind.DAYS, "1234567")
    private fun percent(key: String, label: String, default: String) =
        Field(key, label, FieldKind.NUMBER, default, range = 0L..100L)

    val all: List<Def> = listOf(
        // Tetikleyiciler
        Def(Kind.TRIGGER, "time", "Belirli saatte", listOf(Field("time", "Saat (SS:DD)", FieldKind.TIME, "08:00"), days)),
        Def(Kind.TRIGGER, "interval", "Düzenli aralıkla", listOf(Field("minutes", "Kaç dakikada bir", FieldKind.NUMBER, "30", range = 1L..1440L))),
        Def(Kind.TRIGGER, "battery", "Pil seviyesi", listOf(
            Field("op", "Yön", FieldKind.CHOICE, "below", listOf("below" to "Altına düşünce", "above" to "Üstüne çıkınca")),
            percent("level", "Seviye (%)", "20"))),
        Def(Kind.TRIGGER, "power", "Şarj", listOf(
            Field("state", "Durum", FieldKind.CHOICE, "on", listOf("on" to "Şarja takılınca", "off" to "Şarjdan çıkınca")))),
        Def(Kind.TRIGGER, "screen", "Ekran", listOf(
            Field("state", "Durum", FieldKind.CHOICE, "on", listOf("on" to "Ekran açılınca", "off" to "Ekran kapanınca", "unlocked" to "Kilit açılınca")))),
        Def(Kind.TRIGGER, "headset", "Kablolu kulaklık", listOf(
            Field("state", "Durum", FieldKind.CHOICE, "on", listOf("on" to "Takılınca", "off" to "Çıkarılınca")))),
        Def(Kind.TRIGGER, "notification", "Bildirim gelince", listOf(
            Field("package", "Uygulama (boş: hepsi)", FieldKind.APP, required = false),
            Field("contains", "Şu metni içersin (boş: fark etmez)", required = false)), Access.NOTIFICATION_LISTENER),
        Def(Kind.TRIGGER, "app_opened", "Uygulama açılınca", listOf(Field("package", "Uygulama", FieldKind.APP)), Access.USAGE),

        // Eylemler
        Def(Kind.ACTION, "notify", "Bildirim göster", listOf(Field("title", "Başlık"), Field("text", "Metin", required = false))),
        Def(Kind.ACTION, "toast", "Kısa mesaj göster", listOf(Field("text", "Metin"))),
        Def(Kind.ACTION, "speak", "Sesli oku", listOf(Field("text", "Metin"))),
        Def(Kind.ACTION, "vibrate", "Titreşim", listOf(Field("ms", "Süre (milisaniye)", FieldKind.NUMBER, "400", range = 1L..10_000L))),
        Def(Kind.ACTION, "volume", "Ses seviyesi", listOf(
            Field("stream", "Ses türü", FieldKind.CHOICE, "music", listOf("music" to "Medya", "ring" to "Zil", "notification" to "Bildirim", "alarm" to "Alarm")),
            percent("level", "Seviye (%)", "50")), Access.DND),
        Def(Kind.ACTION, "ringer", "Zil modu", listOf(
            Field("mode", "Mod", FieldKind.CHOICE, "normal", listOf("normal" to "Sesli", "vibrate" to "Titreşim", "silent" to "Sessiz"))), Access.DND),
        Def(Kind.ACTION, "brightness", "Ekran parlaklığı", listOf(percent("level", "Seviye (%)", "50")), Access.WRITE_SETTINGS),
        Def(Kind.ACTION, "flashlight", "El feneri", listOf(Field("state", "Durum", FieldKind.CHOICE, "on", onOff))),
        Def(Kind.ACTION, "launch_app", "Uygulama aç", listOf(Field("package", "Uygulama", FieldKind.APP)), Access.OVERLAY),
        Def(Kind.ACTION, "open_url", "Web sayfası aç", listOf(Field("url", "Adres", default = "https://")), Access.OVERLAY),
        Def(Kind.ACTION, "clipboard", "Panoya kopyala", listOf(Field("text", "Metin"))),
        Def(Kind.ACTION, "http", "HTTP isteği", listOf(
            Field("method", "Yöntem", FieldKind.CHOICE, "GET", listOf("GET" to "GET", "POST" to "POST", "PUT" to "PUT", "DELETE" to "DELETE")),
            Field("url", "Adres (yerel ağ dışında https)", default = "https://"),
            Field("body", "Gövde", required = false),
            Field("var", "Yanıtı şu değişkene yaz", required = false))),
        Def(Kind.ACTION, "set_var", "Değişken ata", listOf(Field("name", "Değişken adı"), Field("value", "Değer", required = false))),
        Def(Kind.ACTION, "wait", "Bekle", listOf(Field("seconds", "Süre (saniye)", FieldKind.NUMBER, "5", range = 1L..3600L))),
        Def(Kind.ACTION, "if", "Eğer", listOf(
            Field("left", "Değer", default = "{battery}"),
            Field("op", "Karşılaştırma", FieldKind.CHOICE, "=", listOf("=" to "eşit", "!=" to "eşit değil", ">" to "büyük", "<" to "küçük", "contains" to "içeriyor")),
            Field("right", "Karşılaştırılan", required = false))),
        Def(Kind.ACTION, "else", "Değilse"),
        Def(Kind.ACTION, "endif", "Eğer sonu"),
        Def(Kind.ACTION, "loop", "Tekrarla", listOf(Field("count", "Kaç kez", FieldKind.NUMBER, "3", range = 1L..1000L))),
        Def(Kind.ACTION, "endloop", "Tekrar sonu"),
        Def(Kind.ACTION, "log", "Günlüğe yaz", listOf(Field("text", "Metin"))),

        // Kısıtlar
        Def(Kind.CONSTRAINT, "time_range", "Saat aralığı", listOf(
            Field("from", "Başlangıç (SS:DD)", FieldKind.TIME, "09:00"), Field("to", "Bitiş (SS:DD)", FieldKind.TIME, "18:00"))),
        Def(Kind.CONSTRAINT, "days", "Haftanın günleri", listOf(days)),
        Def(Kind.CONSTRAINT, "charging", "Şarj durumu", listOf(
            Field("state", "Durum", FieldKind.CHOICE, "on", listOf("on" to "Şarjda", "off" to "Şarjda değil")))),
        Def(Kind.CONSTRAINT, "screen_state", "Ekran durumu", listOf(Field("state", "Durum", FieldKind.CHOICE, "on", onOff))),
        Def(Kind.CONSTRAINT, "battery_level", "Pil seviyesi", listOf(
            Field("op", "Koşul", FieldKind.CHOICE, "above", listOf("above" to "Şundan fazla", "below" to "Şundan az")),
            percent("level", "Seviye (%)", "20"))),
    )

    private val byKey = all.associateBy { it.kind to it.type }
    fun find(kind: Kind, type: String): Def? = byKey[kind to type]
    fun create(def: Def) = Item(def.type, def.fields.associate { it.key to it.default })

    /** İlk hatayı döndürür; sorun yoksa null. */
    fun validate(def: Def, params: Map<String, String>): String? {
        for (f in def.fields) {
            val v = params[f.key].orEmpty().trim()
            if (v.isEmpty()) { if (f.required) return "${f.label} boş olamaz"; continue }
            when (f.kind) {
                FieldKind.NUMBER -> if (v.toLongOrNull()?.let { it in f.range } != true)
                    return "${f.label}: ${f.range.first} ile ${f.range.last} arasında olmalı"
                FieldKind.TIME -> if (parseTime(v) == null) return "${f.label}: örnek 08:30"
                FieldKind.CHOICE -> if (f.options.none { it.first == v }) return "${f.label}: geçersiz seçim"
                else -> Unit
            }
        }
        return null
    }

    fun validate(macro: Macro): String? {
        if (macro.name.isBlank()) return "Makroya bir ad ver"
        if (macro.triggers.isEmpty()) return "En az bir tetikleyici ekle"
        if (macro.actions.isEmpty()) return "En az bir eylem ekle"
        for ((kind, items) in listOf(Kind.TRIGGER to macro.triggers, Kind.ACTION to macro.actions, Kind.CONSTRAINT to macro.constraints))
            for (i in items) {
                val def = find(kind, i.type) ?: return "Bilinmeyen parça: ${i.type}"
                validate(def, i.params)?.let { return "${def.title}: $it" }
            }
        return Blocks.parse(macro.actions.filter { it.enabled }).error
    }

    fun summary(kind: Kind, item: Item): String {
        val def = find(kind, item.type) ?: return ""
        return def.fields.mapNotNull { f ->
            val v = item[f.key]
            when {
                v.isBlank() -> null
                f.kind == FieldKind.CHOICE -> f.options.firstOrNull { it.first == v }?.second ?: v
                f.kind == FieldKind.DAYS -> daysText(v)
                else -> v
            }
        }.joinToString(" · ")
    }

    val dayNames = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")
    private fun daysText(v: String) =
        if (v.length == 7) "Her gün" else v.toList().sorted().mapNotNull { dayNames.getOrNull(it - '1') }.joinToString(", ")
}
