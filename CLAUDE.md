# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

mustafadroid, MacroDroid benzeri bir Android otomasyon uygulamasıdır: makro = tetikleyiciler (biri yeter) + eylemler (sırayla) + kısıtlar. Kotlin + Jetpack Compose. Arayüz, kod yorumları, hata iletileri, kayıtlar ve commit iletileri Türkçedir.

- `app/` (`:app`): telefon uygulaması, minSdk 26, targetSdk 36. Aşağıda aksi yazmıyorsa anlatılan budur.
- `saat/` (`:saat`): küçük Wear OS yardımcısı, minSdk 30. Google kütüphanesi kullanmaz.
- `ortak/`: modül değil; iki uygulamanın da kaynak klasörü olarak derlediği `WatchLink` (Bluetooth ileti biçimi). Değişirse iki APK da yenilenmelidir.

## Komutlar

JDK 21 ve Android SDK 36 gerekir. Bu bilgisayarda araçlar proje dışında, `C:\Users\Mustafa\mustafadroid-tools` altındadır. `JAVA_HOME` tanımlı değildir ve PATH'teki Java 26'dır; Gradle'dan önce JDK 21'i göster:

```bash
export JAVA_HOME="C:/Users/Mustafa/mustafadroid-tools/jdk21"        # PowerShell: $env:JAVA_HOME = "..."
./gradlew testDebugUnitTest assembleDebug lintDebug                 # tam kontrol
./gradlew :app:testDebugUnitTest --tests "com.mustafadroid.app.CoreTest.nestedLoops"   # tek test
```

- SDK yolu `local.properties` içindeki `sdk.dir` ile verilir (repoda yok).
- APK: `app/build/outputs/apk/debug/app-debug.apk`, saat için `saat/build/outputs/apk/debug/saat-debug.apk`. Lint raporu: her modülde `build/reports/lint-results-debug.txt`.
- Lint'teki "daha yeni sürüm var" uyarıları bilinçlidir: bağımlılıklar SDK 36 ile uyum için sabit tutuluyor.
- Yeni kütüphane eklemek (indirmek) Mustafa'nın iznine bağlıdır; karekod okuyucu, Java yorumlayıcısı ve saat bağlantısı bu yüzden kütüphanesiz yazıldı (K-013, K-014, K-015). ML Kit ve saat kütüphaneleri reddedildi (K-016, K-017). İndirme gerekmediğini `--offline` ile doğrula.

## Mimari

- **`core`**: Android'e bağımlı olmayan saf Kotlin. Bütün kurallar burada ve testlerin tamamı burayı kapsar (tek istisna `ortak/` içindeki `WatchLink`). Android içe aktarımı ekleme; cihaza ihtiyaç duyan mantığı `Host` arayüzü veya `DeviceState.fact` üzerinden geçir.
- **`engine`**: cihaz tarafı. Test kapsamı yok; değişiklik telefonda denenmeden "çalışıyor" sayılmaz. Telefonda denenen son sürüm README'deki durum satırındadır.
- **`ui`**: Compose ekranları. Düzenleyici formları (`Fields.kt`) `Catalog` tanımlarından üretilir; yeni parça için genelde ekran kodu gerekmez.
  - Tasarım dili metro hattıdır (K-019): renkler `Theme.kt` içindeki `palette`'ten gelir, sabit renk yazma; sarı (`lamp`) yalnız açık/seçili/çalışan şey içindir. Hat ve duraklar `Route.kt`, ortak parçalar `Common.kt`, ikonlar `Icons.kt`.
  - Tam ekran katmanlar `FullScreen` ile aynı pencerede açılır, ayrı `Dialog` değildir. Genişliği yazıya bağlı alanlarda sabit dp kullanma; büyük yazı boyutunda kırpılır.

**Veri modeli.** Tetikleyici, eylem ve kısıtın hepsi aynı `Item(type, params: Map<String, String>)` biçimindedir; anlamını `Catalog` içindeki `Def` verir. `type` adları ve parametre anahtarları telefondaki JSON'a ve yedeklere yazılır: yeniden adlandırma kayıtlı makroları bozar, `Macro`/`Item` alanları varsayılan değerle eklenmelidir. İç içe parçalar (tetikleyici ve kısıt grubu, `wait_event`, "Eğer" içindeki kısıtlar) `items`/`when` parametresinde JSON metni olarak durur ve `Nested` ile okunur; tetikleyicileri tararken `m.triggers` yerine grupların içini de veren `Engine.items`/`uses` kullan.

**Olay akışı.** `EngineService` (ön plan servisi), alıcılar, `NotificationWatcher`, `UiService` (erişilebilirlik) ve giriş ekranları `Engine.fire(Event)` çağırır → `Rules.matches` tetikleyiciyi, `Rules.allows` kısıtları denetler → `Engine.start` makroyu coroutine olarak başlatır → `Runner` eylemleri yürütür.
- Zaman tetikleyicileri ayrı yoldan gider: `Engine.scheduleNext`, `Rules.nextTime` ile takvim ve uyku anlarının en yakınına tek bir kesin alarm kurar; `AlarmReceiver` planlanan dakikayla `Engine.onAlarm` → `Rules.dueAt` çağırır. Kronometrenin ayrı, saniyelik alarmı vardır.
- `Runner` akış eylemlerini (`Blocks` ile eşleşen eğer/tekrar) ve hesap eylemlerini (`compute`) kendisi yapar; kalanı `Host.perform` olur. `Engine` içindeki `MacroHost` olay bekleme, kilit ve makro çağırmayı karşılar, gerisini `DeviceActions.perform`'a verir; o da tanımadığını sırayla `ManageActions`, `PhoneActions`, `ScreenActions`, `SystemActions` ve `SmartActions`'a sorar (karşılayan `true` döndürür). Eylem hatası istisnayla bildirilir; `Runner` günlüğe yazıp sonraki eyleme geçer.
- `Engine` bir singleton'dır ve durumu `Store` tutar (StateFlow + uygulamanın özel klasöründe JSON). Makro listesi veya ana anahtar değişince `Engine.refresh()` servisi, alarmı, yüzen düğmeleri ve `Entrances` içindeki dışa açık ekranları (NFC, paylaşma, bağlantı, asistan) yeniden ayarlar. Etkin makro kalmayınca servis kendini durdurur; dışarıdan durdurmak başlatmayla yarışıp çökmeye yol açabilir.
- Pil harcayan veya geniş yetkili dinleyiciler (algılayıcı, konum, uygulama takibi, erişilebilirlik olayları, HTTP sunucusu, ntfy, saat bağlantısı) yalnız `Engine.uses(...)`/`items(...)` onları kullanan etkin makro bulunca açılır.
- Sistemin haber vermediği durumlar `Watchers` içinde yaklaşık 20 saniyede bir yoklanır.
- Sistem aynı durumu tekrar tekrar bildirebildiği için `EngineService.changed()` yalnız gerçek değişimde olay üretir; ilk değerler `onCreate` içindeki listeden okunur.
- Kabuk yetkisi isteyen eylemler `HelperClient` ile, kullanıcının `adb` ile başlattığı ayrı süreçteki `HelperMain`'e gider (Shizuku yerine, K-012). Bu süreçte `Engine` ve uygulama durumu yoktur.

**Yeniden adlandırılamayan sınıflar.** `Entrances.update` sınıf adlarını metin olarak tutar. Manifestteki `.ui.MainActivity` gerçek ekran değil, `HomeActivity`'nin takma adıdır; adı değişirse ana ekrandaki simge silinir.

### Yeni parça eklerken

1. Uygun `Catalog*.kt` dosyasına tanım (hepsi `Catalog.all` içinde birleşir). Alana özel doğrulama `specialRule` içindedir.
2. Karşılığı:
   - Tetikleyici: `Rules.matches` dalı ve olayı üreten `engine` kodu. Dışa açık ekrandan geliyorsa `Entrances` listesi. Zamanlıysa bunun yerine `dueAt`/`nextTime`; ayrıca `CoreTest.everyCatalogPartIsHandled` içindeki `scheduled` kümesi.
   - Eylem: `DeviceActions` veya uygun `*Actions` sınıfının `perform`'u; cihaz gerekmiyorsa `Runner.compute`. Akış eylemiyse `Runner.run`, `Blocks`, `Catalog.flow` ve `Editor.kt` içindeki `closers`.
   - Kısıt: `Rules.allows` dalı ve değeri veren `DeviceFacts.read` (makroyla ilgiliyse `Engine.fact`). Bilinmeyen veya okunamayan durum makroyu serbest bırakmamalı.
3. İkon: `Icons.kt` içindeki `glyph()`; eklenmezse grubun ikonu görünür. Yeni grup için `groupGlyph()`.
4. Yeni izin gerekiyorsa `Access`, `Accesses` ve manifest. Yeni sihirli metin değeri için `MagicText.known`.

`everyCatalogPartIsHandled` testi karşılıksız tetikleyici ve kısıtı yakalar, karşılıksız **eylemi yakalamaz**: o, telefonda "bilinmeyen eylem" hatası verir. Eylem adlarını koda karşı ayrıca tara.

### Korunması gereken önlemler

Bildirim, SMS ve ekran metni güvenilmeyen girdidir ve sihirli metinle eylemlere akar. Gerekçeler `kayitlar/GUVENLIK.md` içindedir.

- `MagicText.fill` tek geçişlidir; gelen değer yeniden yorumlanmaz, adres içine girerse kodlanır. Yapısı bozulabilecek alanlar (`items`, `when`, `script`, `plugin`) `MagicText.raw` ile hiç doldurulmaz; böyle yeni bir alan bu kümeye eklenmelidir.
- `UrlPolicy`: şifresiz http yalnız yerel ağa. `PhoneNumber`: `*` ve `#` içeren operatör kodları reddedilir.
- `LoopGuard`: çok sık başlayan makro kapatılır, SMS dakikada 5 ile sınırlıdır.
- `Backup.decode`: yüklenen makrolar kapalı ve yeni kimlikle gelir.
- Dışa açık girişler (HTTP, MCP, ntfy, bağlantı, saat) yalnız kullanan makro varken açıktır. HTTP ve MCP yerel ağla sınırlıdır ve anahtar ister.
- Okunan içerik (SMS, ekran, pano, doğrulama kodu) ve yapay zekâ anahtarı günlüğe yazılmaz; anahtar yedeğe de girmez.
- Hiçbir izin zorunlu değildir; `Catalog.accesses` izni yalnız seçili ayar gerçekten gerektiriyorsa ister.

## Kayıtlar

Yapılan her iş `kayitlar/` klasörüne yazılır (K-004), başarısız denemeler ve cihazda denenmeyenler dahil. Eski kayıt silinmez; durumu güncellenir veya yeni kayıt ona bağlanır.

- `GUNLUK.md`: tarih sırasıyla yapılanlar, en yeni en altta.
- `KARARLAR.md` (K-…), `GUVENLIK.md` (G-…), `INCELEMELER.md` (I-…): numaralı kayıtlar. Şifre, anahtar ve jeton yazılmaz.
- `OZELLIK-ENVANTERI.md`: MacroDroid özellikleri; karşılığı eklenen satır `[x]` olur. `KALANLAR.md`: kalanların gruplanmış hâli.

MacroDroid özelliklerini ekleme hedefi (K-010, K-011) 0.10.0 ile kapandı; `KALANLAR.md` içindekiler ya zaten karşılanıyor ya da bilerek dışarıda (K-016). Özellik ve davranış yakın tutulur, kod ve ikonlar yeniden yazılır; MacroDroid'in kodu kopyalanmaz (K-002).

## Sürüm çıkarma

- `app/build.gradle.kts` içinde `versionCode` ve `versionName` artırılır; README'deki durum satırı güncellenir. Saat uygulamasının sürümü ayrıdır (`saat/build.gradle.kts`), yalnız `saat/` veya `ortak/` değişince artar ve `cikti/mustafadroid-saat-<sürüm>.apk` olarak saklanır.
- APK `cikti/mustafadroid-<sürüm>.apk` olarak saklanır (repoya girmez), SHA-256 değeri günlüğe yazılır ve Drive'daki `mustafadroid/mustafadroid.apk` dosyasının üzerine yazılır (K-009).
- İki uygulama da aynı kimliği (`com.mustafadroid.app`) taşır ve hep aynı debug anahtarıyla imzalanır; imza değişirse telefondaki sürümün üstüne kurulamaz.
- APK'lar, imza anahtarları ve ham analiz çıktıları repoya yüklenmez (K-005).
