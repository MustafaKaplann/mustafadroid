package com.mustafadroid.app.core

// 0.8.0: yapay zekâ, betik, internetten tetikleme, eklentiler ve ek cihazlar.

private const val AI = "Adres, anahtar ve model Ayarlar'dan bir kez girilir. Yazdığın içerik o hizmete gider, ücreti sana yazılır."
private const val PICTURE = "Resmin adresi, ör. {file_uri} (boş: şu anki ekran)"
private fun plugin(of: Kind) = Field("plugin", "Eklenti", FieldKind.PLUGIN, of = of)
private val light = Field("color", "Renk", FieldKind.CHOICE, "blue", listOf("blue" to "Mavi", "green" to "Yeşil", "red" to "Kırmızı", "yellow" to "Sarı", "white" to "Beyaz"))

internal fun Catalog.smartTriggers(): List<Def> {
    val web = "Dosya ve web"
    val extra = "Ek cihaz ve uygulama"
    return listOf(
        trigger("webhook", "İnternetten tetiklenince", web, text("topic", "Gizli konu adı (16-58 harf, rakam, - veya _)"), text("server", "ntfy sunucusu", default = "https://ntfy.sh"), text("contains", "Mesaj şunu içersin (boş: hepsi)", required = false),
            hint = "Dünyanın her yerinden SUNUCU/KONU adresine gönderilen mesaj makroyu başlatır. Hesap istemez. Konu adını bilen herkes tetikleyebilir, sunucuyu işleten mesajı okuyabilir; tahmin edilemeyecek bir ad seç, gizli bilgi yollama. Mesaj: {webhook_text}, başlık: {webhook_title}. Uykuda gecikebilir."),
        trigger("mcp", "Yapay zekâ asistanı isteyince (MCP)", web, text("tool", "Aracın adı (İngilizce harf, rakam, _), ör. isik_ac"), text("description", "Ne işe yarar? Asistan buna bakıp karar verir"), text("inputs", "İstediği bilgiler, virgülle, ör. oda, parlaklik", required = false),
            text("key", "Gizli anahtar"), number("port", "Port", "8765", 1024L..65_535L),
            hint = "Bilgisayarındaki yapay zekâ asistanı bu makroyu bir araç olarak kullanır. Adres: http://TELEFONUN-IP-ADRESİ:PORT/mcp, başlık: Authorization: Bearer ANAHTAR. Yalnız aynı ağdan çalışır, istek şifresizdir. Bilgiler {oda} gibi gelir. Geri alınamayan işleri bağlama."),
        trigger("plugin", "Eklenti durumu (Tasker / Locale)", extra, plugin(Kind.TRIGGER), onOff("Sağlanınca", "Bitince"), hint = "Tasker veya Locale eklentisi olan uygulamalar listelenir. Eklenti haber vermezse yaklaşık dakikada bir sorulur."),
        trigger("spotify", "Spotify", extra, state("track" to "Şarkı değişince", "play" to "Çalmaya başlayınca", "pause" to "Durunca"), hint = "Spotify ayarlarında \"Cihaz Yayın Durumu\" (Device Broadcast Status) açık olmalı. Şarkı {track_title}, sanatçı {track_artist}."),
        trigger("android_auto", "Android Auto", extra, onOff("Bağlanınca", "Ayrılınca"), hint = "Yaklaşık 20 saniyede fark edilir."),
        trigger("dock", "Dok veya yuva", extra, onOff("Takılınca", "Çıkarılınca")),
        trigger("work_profile", "İş profili", extra, onOff("Açılınca", "Duraklatılınca"), hint = "Yaklaşık 20 saniyede fark edilir."),
        trigger("watch", "Akıllı saat (Bluetooth)", extra, onOff("Bağlanınca", "Kopunca"), access = Access.BLUETOOTH, hint = "Telefonla eşleşmiş ve kendini saat olarak tanıtan cihazlar. Yaklaşık 20 saniyede fark edilir."),
        trigger("watch_button", "Saatteki düğmeye basılınca", extra, text("text", "Düğmenin yazısı"), access = Access.BLUETOOTH,
            hint = "Wear OS saate Drive'daki mustafadroid-saat.apk kurulmalı. Düğme, saatteki mustafadroid uygulamasında görünür."),
        trigger("voice_command", "Asistan sesli komutu", extra, text("contains", "Söylenen şunu içersin (boş: hepsi)", required = false),
            hint = "Google Asistan'a \"Mustafa Droid'de ışıkları kapat ara\" veya \"Mustafa Droid'de ışıkları kapat çal\" gibi söylenir. Asistanın bunu uygulamaya iletmesi telefona, dile ve sürüme bağlıdır; Gemini'ye geçmiş telefonlarda büyük ihtimalle çalışmaz. Kapatma gibi önemli işleri bağlama. Söylenen: {voice_text}."),
        trigger("fingerprint", "Parmak izi okuyucuda kaydırınca", extra, Field("dir", "Yön", FieldKind.CHOICE, "down", listOf("down" to "Aşağı", "up" to "Yukarı", "left" to "Sola", "right" to "Sağa")), access = Access.ACCESSIBILITY,
            hint = "Yalnız okuyucusu kaydırmayı algılayan telefonlarda (çoğunlukla arkadaki okuyucu) çalışır. Güncellemeden sonra erişilebilirlik iznini kapatıp açman gerekebilir."),
    )
}

internal fun Catalog.smartActions(): List<Def> {
    val ai = "Yapay zekâ"
    val web = "Web ve ağ"
    val extra = "Ek cihaz ve uygulama"
    val screen = "Ekran"
    return listOf(
        action("ai_ask", "Yapay zekâya sor", ai, text("text", "Soru veya istek"), text("uri", "Eklenecek resmin adresi (isteğe bağlı)", required = false), variable(), hint = AI),
        action("ai_text", "Metni özetle, çevir veya düzelt", ai, Field("task", "Ne yapsın", FieldKind.CHOICE, "summary", listOf("summary" to "Özetle", "rewrite" to "Yeniden yaz", "proofread" to "Yazım yanlışlarını düzelt", "translate" to "Çevir")),
            text("text", "Metin"), text("extra", "Hedef dil ya da üslup, ör. İngilizce, resmî", required = false), variable(), hint = AI),
        action("ai_image", "Resmi anlat veya yazısını oku", ai, Field("task", "Ne yapsın", FieldKind.CHOICE, "read", listOf("read" to "Üstündeki yazıyı oku", "describe" to "Resmi anlat")), text("uri", PICTURE, required = false),
            text("find", "Şu metin var mı? (doldurursan sonuç evet/hayır olur)", required = false), variable(), hint = "$AI Ekranı okumak için erişilebilirlik izni ve Android 11 gerekir; ekrandaki her şey gönderilir."),
        action("ai_audio", "Ses kaydını yazıya dök", ai, text("uri", "Ses dosyasının adresi, ör. {file_uri}"), variable(), hint = "$AI Yalnız OpenAI uyumlu adreslerde ve Ayarlar'a ses modeli yazılınca çalışır."),
        action("ai_macro", "Makroyu yapay zekâya anlattır", ai, this.macro, variable(), hint = "$AI Anahtar, parola ve konu adları gönderilmez."),
        action("voice_input", "Sesle yazdır", ai, text("text", "Ne sorsun", required = false), variable(), access = overlay, hint = "Telefonun konuşma tanıma penceresi açılır; çoğu telefonda Google'ınkidir."),
        action("voice_search", "Sesli aramayı aç", ai, access = overlay),
        action("javascript", "JavaScript çalıştır", "Akış", text("script", "Kod. Sonucu return ile ver, ör. return girdi.length"), text("input", "Koda verilecek metin (kodda: girdi)", required = false), number("seconds", "En çok kaç saniye", "5", 1L..60L), variable(required = false),
            hint = "Kod internete, dosyalara ve telefona erişemez. Değişkenlerin v.ad olarak gelir; kodun içinde {…} doldurulmaz."),
        action("java", "Java kodu çalıştır", "Akış", text("script", "Kod. Sonucu return ile ver, ör. return Build.MODEL;"), text("input", "Koda verilecek metin (kodda: girdi)", required = false), number("seconds", "En çok kaç saniye", "10", 1L..300L),
            Field("thread", "Nerede çalışsın", FieldKind.CHOICE, "back", listOf("back" to "Arka planda", "main" to "Ana iş parçacığında (en çok 3 saniye)")), variable(required = false),
            hint = "Kod, uygulamanın bütün izinleriyle çalışır: SMS okuyabilir, dosya silebilir. Yalnız anladığın kodu yapıştır. Hazır adlar: context, girdi, accessibility, log(…), getVar(ad), setVar(ad, değer), fill(\"{battery}\"). Java'nın büyük bölümü anlaşılır; sınıf tanımlama ve soyut sınıftan türetme yoktur. Kodun içinde {…} doldurulmaz."),

        action("qr_read", "Karekodu oku", screen, text("uri", PICTURE, required = false), variable(), hint = "Telefonda çözülür, hiçbir yere gönderilmez. Ekranı okumak için erişilebilirlik izni ve Android 11 gerekir. Kod bulunamazsa sonuç boş kalır."),
        action("edge_light", "Kenar ışığı", screen, light, number("width", "Kalınlık", "8", 2L..40L), number("seconds", "Kaç saniye (0: kapatılana kadar)", "5", 0L..86_400L), access = overlay),
        action("camera_ring", "Kamera deliğinin çevresinde ışık", screen, light, number("width", "Kalınlık", "5", 2L..30L), number("seconds", "Kaç saniye (0: kapatılana kadar)", "5", 0L..86_400L), access = overlay, hint = "Kamera deliği olan telefonlarda, Android 10 ve sonrasında çalışır."),
        action("light_off", "Kenar ve kamera ışığını kapat", screen, access = overlay),

        action("webhook_reply", "İnternetten gelen isteğe yanıt ver", web, text("text", "Yanıt"), hint = "\"İnternetten tetiklenince\" ile kullanılır. Yanıt, konu adının sonuna -yanit eklenmiş konuya yazılır; isteyen oradan okur. Gizli bilgi yazma."),
        action("mcp_reply", "Yapay zekâ asistanına yanıt ver", web, text("text", "Yanıt"), Field("ok", "Sonuç", FieldKind.CHOICE, "yes", listOf("yes" to "Oldu", "no" to "Olmadı")), hint = "\"Yapay zekâ asistanı isteyince\" ile kullanılır; 60 saniye içinde verilmeli."),
        action("plugin_run", "Eklenti çalıştır (Tasker / Locale)", extra, plugin(Kind.ACTION), hint = "Tasker veya Locale eklentisi olan uygulamalar listelenir."),
        action("notify_ask", "Bildirimle sor (saatte de görünür)", extra, text("title", "Başlık", required = false), text("text", "Soru"), text("options", "Düğmeler, virgülle, en çok 3", default = "Evet, Hayır", required = false),
            Field("reply", "Yazarak veya konuşarak yanıt", FieldKind.CHOICE, "no", listOf("no" to "Olmasın", "yes" to "Olsun")), number("seconds", "En çok kaç saniye beklesin", "300", 5L..3600L), variable(),
            hint = "Bağlı akıllı saat telefonun bildirimlerini gösteriyorsa saatten de yanıtlanır. Yanıt gelmezse sonuç boş kalır."),
        action("watch_do", "Akıllı saati yönet", extra, Field("what", "Ne yapsın", FieldKind.CHOICE, "vibrate", listOf("vibrate" to "Titreştir", "find" to "Saatimi bul (20 saniye çalar)", "speak" to "Metni sesli oku", "sound" to "Bildirim sesi çal", "wake" to "Ekranı uyandır",
            "open" to "Uygulama aç", "home" to "Saat kadranına dön", "brightness" to "Ekran parlaklığını ayarla", "auto_on" to "Otomatik parlaklığı aç", "auto_off" to "Otomatik parlaklığı kapat")),
            text("text", "Okunacak metin veya açılacak uygulamanın paket adı", required = false), number("level", "Titreşim sayısı (1-10) veya parlaklık (%)", "2", 1L..100L), access = listOf(Access.BLUETOOTH),
            hint = "Wear OS saate Drive'daki mustafadroid-saat.apk kurulmalı. Uygulama açma, kadrana dönme ve parlaklık için saatte ek izin gerekir. Saate bildirim göndermek için \"Bildirimle sor\" yeter."),
        action("routine", "Samsung rutini", extra, text("name", "Rutinin adı (elle başlatılan)"), Field("mode", "Ne yapsın", FieldKind.CHOICE, "start", listOf("start" to "Başlat", "stop" to "Bitir", "toggle" to "Çalışıyorsa bitir, değilse başlat")),
            hint = "Yalnız Samsung telefonlarda. Samsung bu yolu yeni sürümlerinde kapattı; olmazsa \"Uygulama kısayolu çalıştır\" eyleminden rutinin kısayolunu seç."),
        action("car_mode", "Araba modu", extra, onOff("Aç", "Kapat")),
        action("led", "Bildirim ışığı (LED)", extra, onOff("Aç", "Kapat"), access = listOf(Access.HELPER), hint = "Yalnız bildirim LED'i olan telefonlarda işe yarar. Bilgisayar yardımcısı çalışmalı."),
    )
}

internal fun Catalog.smartConstraints(): List<Def> {
    val extra = "Ek cihaz ve uygulama"
    return listOf(
        constraint("android_auto", "Android Auto", extra, onOff("Bağlı", "Bağlı değil")),
        constraint("dock", "Dok veya yuva", extra, onOff("Takılı", "Takılı değil")),
        constraint("work_profile", "İş profili", extra, onOff("Açık", "Kapalı veya yok")),
        constraint("watch", "Akıllı saat (Bluetooth)", extra, onOff("Bağlı", "Bağlı değil"), access = Access.BLUETOOTH),
        constraint("edge_light", "Kenar ışığı", "Ekran", onOff("Yanıyor", "Yanmıyor")),
        constraint("camera_ring", "Kamera çevresindeki ışık", "Ekran", onOff("Yanıyor", "Yanmıyor")),
    )
}

/** Tek tek alanların kendine özgü kuralları. Sorun yoksa null. */
internal fun specialRule(type: String, key: String, v: String): String? = when {
    type in setOf("http_request", "mcp") && key == "key" && v.length < 8 -> "Gizli anahtar en az 8 karakter olmalı"
    type == "webhook" && key == "topic" && !Regex("[-_A-Za-z0-9]{16,58}").matches(v) -> "Konu adı 16-58 karakter olmalı; yalnız İngilizce harf, rakam, - ve _"
    type == "webhook" && key == "server" -> UrlPolicy.error(v)
    type == "mcp" && key == "tool" && !Regex("[A-Za-z0-9_.-]{1,64}").matches(v) -> "Aracın adında yalnız İngilizce harf, rakam, _, - ve . olabilir"
    type == "mcp" && key == "inputs" && Mcp.inputs(v).any { !Regex("[A-Za-z0-9_]{1,40}").matches(it) } -> "Bilgi adlarında yalnız İngilizce harf, rakam ve _ olabilir"
    else -> null
}
