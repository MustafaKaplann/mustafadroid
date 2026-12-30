package com.mustafadroid.app.core

// 0.6.0: ekranı okuma ve kullanma, kendi ekranlarımız, menüler ve başlatma yolları.

private const val SHOT = "Android 11 ve sonrası gerekir."
private val x = Field("x", "Yatay (%)", FieldKind.NUMBER, "50", range = 0L..100L)
private val y = Field("y", "Dikey (%)", FieldKind.NUMBER, "50", range = 0L..100L)
private val side = Field("side", "Yer", FieldKind.CHOICE, "top", listOf("top" to "Üst", "center" to "Orta", "bottom" to "Alt"))
private val colors = listOf("blue" to "Mavi", "green" to "Yeşil", "red" to "Kırmızı", "yellow" to "Sarı", "white" to "Beyaz")
private val color = Field("color", "Renk", FieldKind.CHOICE, "blue", colors)
private fun sceneName(required: Boolean = true) = Field("name", if (required) "Ekranın adı" else "Ekranın adı (boş: hepsi)", required = required)

internal fun Catalog.screenTriggers(): List<Def> {
    val ui = "Ekran"
    val by = "Elle"
    return listOf(
        trigger("keyboard", "Klavye", ui, onOff("Açılınca", "Kapanınca"), access = Access.ACCESSIBILITY),
        trigger("ui_click", "Bir şeye dokununca", ui, Field("package", "Uygulama (boş: hepsi)", FieldKind.APP, required = false), text("contains", "Dokunulan yazı şunu içersin"), access = Access.ACCESSIBILITY,
            hint = "Dokunulan düğme veya satırın yazısı: {clicked_text}"),
        trigger("toast", "Kısa mesaj (toast) belirince", ui, Field("package", "Uygulama (boş: hepsi)", FieldKind.APP, required = false), text("contains", "Metin şunu içersin (boş: hepsi)", required = false), access = Access.ACCESSIBILITY,
            hint = "Mesajın metni: {toast_text}"),
        trigger("volume_long", "Ses tuşuna uzun basınca", ui, Field("key", "Tuş", FieldKind.CHOICE, "up", listOf("up" to "Ses artırma", "down" to "Ses azaltma")), access = Access.ACCESSIBILITY,
            hint = "Bu makro açıkken tuşun kısa basışı ses düzeyini bir adım değiştirir, basılı tutmak sesi sürekli değiştirmez."),
        trigger("swipe", "Kenardan kaydırınca", ui, Field("edge", "Kenar", FieldKind.CHOICE, "left", listOf("left" to "Sol", "right" to "Sağ")),
            Field("part", "Kenarın neresi", FieldKind.CHOICE, "top", listOf("top" to "Üst", "center" to "Orta", "bottom" to "Alt")),
            Field("lock", "Nerede", FieldKind.CHOICE, "off", listOf("off" to "Kilit açıkken", "on" to "Yalnız kilit ekranında"), required = false), access = Access.OVERLAY,
            hint = "Kenarın o bölümüne ince, görünmez bir şerit konur; şeridin altına dokunulamaz. Hareketle gezinme açıksa \"geri\" hareketiyle karışabilir."),

        trigger("scene", "Kendi ekranım", by, sceneName(), Field("what", "Ne zaman", FieldKind.CHOICE, "button", listOf("button" to "Düğmeye basılınca", "on" to "Açılınca", "off" to "Kapanınca")),
            text("text", "Düğme yazısı (boş: hepsi)", required = false), hint = "Ekranı \"Kendi ekranımı göster\" eylemiyle hazırlarsın. Basılan düğme: {button}"),
        trigger("drawer", "Çekmece", by, onOff("Açılınca", "Kapanınca")),
        trigger("drawer_item", "Çekmecedeki düğme", by, text("text", "Düğme yazısı"), access = Access.OVERLAY, hint = "Ekranın sağ kenarına ince bir tutamaç koyar. İçeri doğru çekince çekmece açılır; bu tetikleyicili makrolar orada sıralanır."),
        trigger("overlay_click", "Ekran üstündeki öğeye dokununca", by, Field("what", "Neye", FieldKind.CHOICE, "text", listOf("text" to "Yazı", "bar" to "Çubuk", "animation" to "Animasyon")),
            Field("how", "Nasıl", FieldKind.CHOICE, "tap", listOf("tap" to "Dokununca", "long" to "Uzun basınca")), access = Access.OVERLAY, hint = "Bu makro açıkken öğe dokunuşları alttaki uygulamaya geçirmez."),
        trigger("overlay_text", "Ekran üstündeki yazı", by, onOff("Görününce", "Gizlenince")),
        trigger("power_menu", "Cihaz denetimleri düğmesi", by, text("text", "Düğme yazısı"), hint = "Android 11 ve sonrası. Bildirim panelindeki veya kilit ekranındaki \"Cihazlar\" bölümünü açıp mustafadroid'i seçerek düğmeyi eklersin. Düğme yalnız kilit açıkken çalışır."),
        trigger("assistant", "Asistan tuşu", by, hint = "Ana ekran veya güç tuşuna uzun basınca ya da asistan hareketiyle çalışır. Önce Ayarlar > Varsayılan uygulamalar > Cihaz asistanı bölümünden mustafadroid'i seçmelisin; o zaman eski asistanın açılmaz."),
        trigger("icon_shortcut", "Uygulama simgesine uzun basınca", by, text("text", "Menüde görünecek yazı"), hint = "En çok dört tanesi görünür."),
    )
}

internal fun Catalog.screenActions(): List<Def> {
    val use = "Ekranı kullan"
    val show = "Ekranda göster"
    val seconds = number("seconds", "Kaç saniye (0: gizlenene kadar)", "10", 0L..86_400L)
    return listOf(
        action("pixel_color", "Ekrandaki noktanın rengini al", use, x, y, variable(), access = this.ui, hint = "$SHOT Sonuç #RRGGBB biçimindedir."),
        action("find_image", "Ekranda resim ara", use, Field("image", "Aranacak resim", FieldKind.IMAGE), number("tolerance", "Ne kadar fark kabul edilsin (0-60)", "20", 0L..60L), variable(label = "Yerini (\"x,y\" yüzde) şu değişkene yaz"),
            access = this.ui, hint = "$SHOT Resmi bu telefonun ekran görüntüsünden kesmelisin; boyutu farklıysa bulunmaz. Bulunamazsa değişken boş kalır."),
        action("pick_point", "Dokunduğum yeri al", use, number("seconds", "En çok kaç saniye beklesin", "30", 1L..300L), variable(label = "Yeri (\"x,y\" yüzde) şu değişkene yaz"), access = overlay, hint = "Bir sonraki dokunuşu yakalar; dokunuş uygulamaya gitmez."),
        action("view_text", "Kimliğiyle öğenin yazısını oku", use, text("id", "Öğe kimliği, ör. com.whatsapp:id/entry"), variable(), access = this.ui, hint = "Kimlikleri \"Ekranın yapısını al\" gösterir."),
        action("ui_layout", "Ekranın yapısını al", use, variable(), access = this.ui, hint = "Sonuç bir liste olur; her satırda kimlik, metin, tur, x ve y bulunur. Şifre kutuları okunmaz."),
        action("launch_press", "Uygulamayı aç ve bir yazıya dokun", use, Field("package", "Uygulama", FieldKind.APP), text("text", "Dokunulacak yazı"), number("seconds", "En çok kaç saniye beklesin", "15", 1L..120L), access = overlay + this.ui),
        action("force_stop", "Uygulamayı zorla durdur", use, Field("package", "Uygulama", FieldKind.APP), access = overlay + this.ui, hint = "Uygulama bilgisi ekranını açıp \"Durmaya zorla\" düğmesine basar; ekran açık ve kilitsiz olmalı."),
        action("keep_awake", "Ekranı açık tut", "Cihaz ayarları", onOff("Açık tut", "Bırak"), number("minutes", "En çok kaç dakika", "30", 1L..1440L), access = overlay),
        action("rotate_force", "Ekran yönünü zorla", "Cihaz ayarları", Field("mode", "Yön", FieldKind.CHOICE, "landscape", listOf("landscape" to "Yatay", "portrait" to "Dikey", "reverse" to "Ters yatay", "off" to "Bırak")), access = overlay),
        action("qr_make", "Karekod oluştur", "Dosya", text("text", "Metin veya bağlantı"), variable(label = "Resmin adresini şu değişkene yaz", required = false), hint = "Resimler/mustafadroid klasörüne kaydeder. Android 10 ve sonrası gerekir."),

        action("scene_show", "Kendi ekranımı göster", show, sceneName(), text("title", "Başlık", required = false), Field("items", "Ekrandaki öğeler", FieldKind.ITEMS, of = Kind.ELEMENT),
            Field("mode", "Görünüm", FieldKind.CHOICE, "window", listOf("window" to "Pencere", "full" to "Tam ekran")), Field("wait", "Kapanana kadar bekle", FieldKind.CHOICE, "no", listOf("yes" to "Evet", "no" to "Hayır")), access = overlay,
            hint = "Düğmeye basılınca \"Kendi ekranım\" tetikleyicisi çalışır; yazı kutusu, anahtar ve kaydırıcı değerlerini değişkene yazar."),
        action("scene_hide", "Kendi ekranımı kapat", show, sceneName(false)),
        action("dialogs_clear", "Açık soru pencerelerini kapat", show, hint = "\"Soru sor\", \"Metin iste\" ve benzerleri boş cevapla kapanır."),
        action("drawer", "Çekmeceyi aç veya kapat", show, onOff("Aç", "Kapat"), access = overlay),
        action("overlay_bar", "Ekran kenarında çubuk göster", show, percent("level", "Doluluk (%)", "50"), color, Field("side", "Yer", FieldKind.CHOICE, "top", listOf("top" to "Üst", "bottom" to "Alt")), seconds, access = overlay),
        action("animation", "Ekranda resim veya animasyon göster", show, Field("image", "Resim (GIF olabilir)", FieldKind.IMAGE), number("size", "Genişlik (ekranın %'si)", "40", 5L..100L), side, seconds, access = overlay),
        action("overlay_remove", "Çubuğu veya animasyonu gizle", show, Field("what", "Hangisi", FieldKind.CHOICE, "bar", listOf("bar" to "Çubuk", "animation" to "Animasyon"))),
        action("floating_config", "Yüzen düğmeyi ayarla", show, text("text", "Düğmenin yazısı (tetikleyicideki)"), onOff("Göster", "Gizle"), number("size", "Boyut (%)", "100", 50L..300L), number("alpha", "Görünürlük (%)", "100", 20L..100L), access = overlay),
        action("bubble", "Balon bildirimi", show, text("title", "Başlık"), text("text", "Metin"), hint = "Android 11 ve sonrası. Telefonun bildirim ayarında balonlar kapalıysa sıradan bildirim olarak gelir."),
        action("dim", "Ekranı karart", show, percent("level", "Karartma (%, 0: kaldır)", "50"), access = overlay, hint = "En düşük parlaklıktan da karanlık olur. En çok %80; daha fazlasında Android alttaki uygulamaya dokunmayı engelliyor."),
        action("block_touch", "Dokunmayı engelle", show, number("seconds", "Kaç saniye (0: kaldır)", "60", 0L..600L), access = overlay, hint = "Arka arkaya beş kez hızlı dokununca engel kalkar."),
        action("chart", "Grafik çiz", show, text("values", "Sayılar (liste değişkeni, ör. {v=liste}, veya virgülle)"), Field("type", "Tür", FieldKind.CHOICE, "line", listOf("line" to "Çizgi", "bar" to "Sütun")), text("title", "Başlık", required = false),
            variable(label = "Resmin adresini şu değişkene yaz", required = false), hint = "Resimler/mustafadroid klasörüne kaydeder; adresi kendi ekranındaki resim öğesinde kullanabilirsin. Android 10 ve sonrası gerekir."),
        action("tile_set", "Hızlı ayar kutucuğunu ayarla", show, onOff("Açık göster", "Kapalı göster"), text("text", "Yazısı", required = false, default = "mustafadroid")),
        action("widget_set", "Ana ekran aracının yazısını değiştir", show, text("text", "Yazı (boş: yalnız simge)", required = false)),
        action("authenticate", "Kimliği doğrula", show, text("text", "Açıklama", required = false, default = "Devam etmek için doğrula"), variable(label = "Sonucu (evet/hayır) şu değişkene yaz (boş: doğrulanmazsa makro durur)", required = false), access = overlay,
            hint = "Parmak izi, desen veya PIN ile telefonun kendi doğrulama ekranını açar."),
        action("file_pick", "Dosya seçtir", "Dosya", variable(label = "Dosyanın adresini şu değişkene yaz"), access = overlay),
    )
}

internal fun Catalog.screenConstraints(): List<Def> = listOf(
    constraint("scene", "Kendi ekranım", "Ekran", sceneName(), onOff("Görünüyor", "Görünmüyor")),
    constraint("drawer", "Çekmece", "Ekran", onOff()),
    constraint("overlay_text", "Ekran üstündeki yazı", "Ekran", onOff("Görünüyor", "Görünmüyor")),
    constraint("floating", "Yüzen düğme", "Ekran", text("text", "Düğme yazısı"), onOff("Görünüyor", "Görünmüyor")),
    constraint("tile", "Hızlı ayar kutucuğu", "Ekran", onOff()),
)

/** "Kendi ekranımı göster" eyleminin içindekiler. */
internal fun Catalog.elements(): List<Def> {
    fun element(type: String, title: String, vararg f: Field) = Def(Kind.ELEMENT, type, title, "Ekran öğesi", f.toList())
    val label = text("label", "Yanındaki yazı")
    val into = variable(label = "Değeri şu değişkende tut")
    return listOf(
        element("text", "Yazı", text("text", "Metin"), Field("size", "Boyut", FieldKind.CHOICE, "normal", listOf("small" to "Küçük", "normal" to "Normal", "large" to "Büyük"))),
        element("button", "Düğme", text("text", "Düğme yazısı"), Field("close", "Basınca ekran kapansın", FieldKind.CHOICE, "yes", listOf("yes" to "Evet", "no" to "Hayır"))),
        element("input", "Yazı kutusu", label, into),
        element("switch", "Anahtar", label, into),
        element("slider", "Kaydırıcı", label, into, number("max", "En yüksek değer", "100", 1L..100_000L)),
        element("progress", "İlerleme çubuğu", text("value", "Doluluk (0-100)", default = "50")),
        element("image", "Resim", Field("image", "Resim", FieldKind.IMAGE, required = false), text("uri", "ya da resmin adresi, ör. {v=grafik}", required = false)),
    )
}
