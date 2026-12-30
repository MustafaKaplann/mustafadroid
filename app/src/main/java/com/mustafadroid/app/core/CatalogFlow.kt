package com.mustafadroid.app.core

// 0.4.0: akış ve değişkenler, takvim ve süre, makro yönetimi.

private fun items(of: Kind, label: String, required: Boolean = true, single: Boolean = false, key: String = "items") =
    Field(key, label, FieldKind.ITEMS, required = required, of = of, single = single)
private fun Catalog.watchName() = text("name", "Kronometrenin adı", default = "kronometre")
private fun Catalog.modeName() = text("name", "Mod adı, ör. Ev")
private fun Catalog.groupName() = text("name", "Makro grubunun adı")
private val triggerType = Field("trigger", "Tetikleyici türü", FieldKind.TRIGGER_TYPE)
private val calendarFilter = arrayOf(Field("contains", "Başlık şunu içersin (boş: hepsi)", required = false), Field("calendar", "Takvim adı şunu içersin (boş: hepsi)", required = false))
private const val CONTACT_HINT = "Sonuç bir liste olur. \"Her biri için tekrarla\" ile gezebilirsin."

internal fun Catalog.flowTriggers() = listOf(
    trigger("calendar", "Takvim olayı", "Zaman", onOff("Başlayınca", "Bitince"), number("minutes", "Kaç dakika önce (0: tam o an)", "0", 0L..1440L), *calendarFilter,
        access = Access.CALENDAR),
    trigger("stopwatch", "Kronometre süreye ulaşınca", "Zaman", watchName(), number("level", "Saniye", "60", 1L..360_000L), hint = "Kronometreyi \"Kronometre\" eylemi başlatır."),
    trigger("trigger_group", "Hepsi olunca (tetikleyici grubu)", "Grup ve düzen", items(Kind.TRIGGER, "Tetikleyiciler"), number("seconds", "Kaç saniye içinde", "60", 1L..86_400L),
        Field("ordered", "Sıra", FieldKind.CHOICE, "no", listOf("no" to "Fark etmez", "yes" to "Yazıldığı sırayla")), hint = "Gruptaki bütün tetikleyiciler bu süre içinde gerçekleşince makro bir kez çalışır."),
    trigger("note", "Açıklama veya ayraç", "Grup ve düzen", text("text", "Metin", required = false), hint = "Hiçbir şey yapmaz; listeyi düzenli tutmak içindir."),
    trigger("mode", "Mod değişince", "Elle", Field("state", "Durum", FieldKind.CHOICE, "on", listOf("on" to "Bu moda geçince", "off" to "Bu moddan çıkınca")), modeName()),
    trigger("app_started", "mustafadroid başlayınca", "Elle", hint = "Uygulama süreci her başladığında: telefon açılışı, güncelleme ve ana anahtarın yeniden açılması dahil."),
    trigger("macro_error", "Makroda hata olunca", "Elle", Field("macro", "Makro (boş: hepsi)", FieldKind.MACRO, required = false),
        hint = "{failed_macro} ve {error} değerlerini kullanabilirsin. Bu makronun kendi hataları yeniden tetiklemez."),
)

internal fun Catalog.flowActions(): List<Def> {
    val lists = "Liste ve sözlük"
    val manage = "Makro yönetimi"
    val result = variable(required = false)
    return listOf(
        action("foreach", "Her biri için tekrarla", "Akış", text("list", "Liste, sözlük veya satırlar", default = "{v=liste}"), variable("item", "Sıradaki değeri şu değişkene yaz"),
            variable("key", "Sırasını veya anahtarını şu değişkene yaz (isteğe bağlı)", required = false)),
        action("wait_event", "Şu olana kadar bekle", "Akış", items(Kind.TRIGGER, "Beklenen olay (birden çoksa biri yeter)"), number("seconds", "En fazla kaç saniye", "60", 1L..86_400L),
            variable("var", "Oldu mu? (evet/hayır) şu değişkene yaz", required = false), hint = "Değişken yazmazsan süre dolunca makro durur."),
        action("group", "Eylem grubu", "Akış", text("text", "Grubun adı"), hint = "Grubu listede kapatıp açabilir, tek seferde devre dışı bırakabilirsin."),
        action("endgroup", "Grup sonu", "Akış"),
        action("label", "Etiket", "Akış", text("name", "Etiketin adı")),
        action("goto", "Etikete git", "Akış", text("name", "Etiketin adı"), hint = "Bir tekrarın veya eğerin dışından içine gidilemez."),
        action("return", "Sonuç döndürüp bitir", "Akış", text("value", "Sonuç", required = false), hint = "Bu makroyu \"Başka makroyu çalıştır\" ile çağıran makro sonucu alır."),
        action("lock", "Kilidi al", "Akış", text("name", "Kilidin adı", default = "kilit"), hint = "Aynı kilidi başka makro tutuyorsa bırakana kadar bekler. Makro bitince kendiliğinden bırakılır."),
        action("unlock", "Kilidi bırak", "Akış", text("name", "Kilidin adı", default = "kilit")),
        action("macro_cancel", "Çalışan makroyu durdur", "Akış", macro),
        action("note", "Açıklama veya ayraç", "Akış", text("text", "Metin", required = false)),

        action("list", "Liste işlemi", lists, variable("name", "Listenin değişken adı"), Field("op", "İşlem", FieldKind.CHOICE, "add", listOf(
            "add" to "Ekle", "get" to "Oku", "set" to "Değiştir", "remove" to "Sıradan sil", "remove_value" to "Değeri sil", "count" to "Say", "find" to "Sırasını bul",
            "sort" to "Sırala", "sort_down" to "Tersten sırala", "reverse" to "Ters çevir", "shuffle" to "Karıştır", "unique" to "Tekrarları sil", "split" to "Metni böl", "join" to "Birleştir", "clear" to "Boşalt")),
            text("value", "Değer veya ayraç", required = false), Field("index", "Sıra (1'den başlar)", required = false), variable("var", "Okunan sonucu şu değişkene yaz", required = false),
            hint = "Oku, say, sırasını bul ve birleştir sonuç verir; diğerleri listeyi değiştirir."),
        action("dict", "Sözlük işlemi", lists, variable("name", "Sözlüğün değişken adı"), Field("op", "İşlem", FieldKind.CHOICE, "set", listOf(
            "set" to "Yaz", "get" to "Oku", "has" to "Var mı", "remove" to "Sil", "keys" to "Anahtarlar", "values" to "Değerler", "count" to "Say", "clear" to "Boşalt")),
            text("key", "Anahtar", required = false), text("value", "Değer", required = false), variable("var", "Okunan sonucu şu değişkene yaz", required = false),
            hint = "Değişkende JSON olarak durur; {v=ad} yazınca JSON metni gelir."),
        action("clear_vars", "Değişkenleri toplu sil", lists, text("prefix", "Adı şununla başlayanlar (boş: hepsi)", required = false), hint = "Geri alınamaz."),
        action("crypto", "Şifrele veya çöz", "Değişkenler ve metin", Field("op", "İşlem", FieldKind.CHOICE, "encrypt",
            listOf("encrypt" to "Parolayla şifrele", "decrypt" to "Parolayla çöz", "sha256" to "SHA-256 özeti", "base64" to "Base64'e çevir", "unbase64" to "Base64'ten çevir")),
            text("text", "Metin"), text("password", "Parola (şifreleme için)", required = false), variable(), hint = "Buraya yazdığın parola makronun içinde açık durur. Daha güvenlisi: parolayı \"Metin iste\" ile sormak."),

        action("stopwatch", "Kronometre", "Takvim, kişiler ve süre", watchName(), Field("op", "İşlem", FieldKind.CHOICE, "start",
            listOf("start" to "Başlat", "stop" to "Durdur", "reset" to "Sıfırla", "restart" to "Sıfırdan başlat", "read" to "Saniyeyi oku")), result),
        action("calendar_add", "Takvime olay ekle", "Takvim, kişiler ve süre", text("title", "Başlık"), text("date", "Tarih (GG.AA.YYYY)", default = "{date}"), text("time", "Saat (SS:DD)", default = "{time}"),
            number("minutes", "Süre (dakika)", "60", 1L..10_080L), text("text", "Açıklama", required = false), text("location", "Yer", required = false),
            Field("calendar", "Takvim adı (boş: ilk uygun)", required = false), access = listOf(Access.CALENDAR)),
        action("calendar_get", "Takvim olaylarını oku", "Takvim, kişiler ve süre", number("days", "Önümüzdeki kaç gün", "1", 1L..90L), *calendarFilter, variable(), access = listOf(Access.CALENDAR),
            hint = "$CONTACT_HINT Her olayda baslik, baslangic, bitis, yer ve takvim bulunur."),
        action("contacts_get", "Kişileri oku", "Takvim, kişiler ve süre", text("contains", "Ad veya numara şunu içersin (boş: hepsi)", required = false), variable(), access = listOf(Access.CONTACTS),
            hint = "$CONTACT_HINT Her kişide ad ve numara bulunur."),

        action("trigger_state", "Tetikleyiciyi aç veya kapat", manage, macro, triggerType, onOff("Aç", "Kapat"), hint = "Makrodaki bu türden bütün tetikleyicileri etkiler."),
        action("category_state", "Makro grubunu aç veya kapat", manage, groupName(), onOff("Aç", "Kapat"), hint = "Makroların kendi açık/kapalı durumu değişmez."),
        action("mode_set", "Mod seç", manage, Field("name", "Mod adı (boş: hiçbiri)", required = false), hint = "Aynı anda tek mod etkindir, ör. Ev, İş, Araba."),
        action("macro_delete", "Makroyu sil", manage, macro, hint = "Geri alınamaz."),
        action("app_state", "Bütün makroları durdur", manage, hint = "Ana anahtarı kapatır. Yeniden açmak için uygulamaya girmen gerekir."),
        action("macros_export", "Makroları dosyaya yedekle", manage, text("name", "Dosya adı", default = "yedek-{year}-{month}-{day}.json"), hint = "İndirilenler/mustafadroid klasörüne yazar."),
        action("macros_import", "Makroları dosyadan yükle", manage, text("name", "Dosya adı"), hint = "Yalnız uygulamanın kendi yazdığı yedekler. Gelen makrolar kapalı eklenir."),
        action("log_export", "Günlüğü dosyaya yaz", manage, text("name", "Dosya adı", default = "gunluk.txt"), hint = "İndirilenler/mustafadroid klasörüne yazar."),
        action("log_clear", "Günlüğü temizle", manage),
        action("open_app", "mustafadroid'i aç", manage, Field("page", "Ekran", FieldKind.CHOICE, "0", listOf("0" to "Makrolar", "1" to "Değişkenler", "2" to "Günlük", "3" to "İzinler")), access = listOf(Access.OVERLAY)),
        action("app_setting", "Uygulama ayarını değiştir", manage, Field("key", "Ayar", FieldKind.CHOICE, "theme_dark", listOf(
            "theme_system" to "Tema: telefona uy", "theme_light" to "Tema: açık", "theme_dark" to "Tema: koyu", "log_100" to "Günlük: 100 satır", "log_300" to "Günlük: 300 satır", "log_1000" to "Günlük: 1000 satır"))),
        action("service_text", "Sabit bildirimin yazısını değiştir", manage, text("text", "Yazı (boş: varsayılan)", required = false)),
        action("service_icon", "Durum çubuğu simgesini değiştir", manage, Field("icon", "Simge", FieldKind.CHOICE, "default",
            listOf("default" to "Varsayılan", "star" to "Yıldız", "home" to "Ev", "work" to "İş", "car" to "Araba", "sleep" to "Uyku", "alert" to "Uyarı"))),
        action("app_icon", "Uygulama simgesini değiştir", manage, Field("icon", "Simge", FieldKind.CHOICE, "default",
            listOf("default" to "Varsayılan", "dark" to "Koyu", "green" to "Yeşil", "red" to "Kırmızı")), hint = "Ana ekranındaki simge kaybolabilir; uygulama listesinden yeniden eklersin."),
    )
}

internal fun Catalog.flowConstraints(): List<Def> {
    val run = "Makro ve mod"
    return listOf(
        constraint("group", "Kısıt grubu", "Grup ve düzen", items(Kind.CONSTRAINT, "Kısıtlar"),
            Field("mode", "Koşul", FieldKind.CHOICE, "any", listOf("any" to "Biri sağlansın", "all" to "Hepsi sağlansın", "none" to "Hiçbiri sağlanmasın"))),
        constraint("note", "Açıklama veya ayraç", "Grup ve düzen", text("text", "Metin", required = false)),
        constraint("compare", "İki değeri karşılaştır", "Uygulama ve değişken", *condition.toTypedArray()),
        constraint("calendar", "Takvimde olay var", "Zaman", *calendarFilter, onOff("Şu an var", "Şu an yok"), access = Access.CALENDAR),
        constraint("stopwatch", "Kronometre", "Zaman", watchName(), levelOp, number("level", "Saniye", "60", 0L..360_000L)),
        constraint("mode", "Mod", run, modeName(), onOff("Bu moddayım", "Bu modda değilim")),
        constraint("category_enabled", "Makro grubu açık mı", run, groupName(), onOff()),
        constraint("trigger_enabled", "Tetikleyici açık mı", run, macro, triggerType, onOff()),
        constraint("app_enabled", "Ana anahtar", run, onOff()),
        constraint("by_trigger", "Şu tetikleyici başlattı", run, triggerType),
        constraint("invoked", "Makro nasıl başladı", run, Field("how", "Başlatan", FieldKind.CHOICE, "trigger", listOf("trigger" to "Tetikleyici", "manual" to "Elle",
            "shortcut" to "Kısayol", "button" to "Bildirim düğmesi", "macro" to "Başka makro", "test" to "Deneme"))),
    )
}
