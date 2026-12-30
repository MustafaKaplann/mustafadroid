# Kararlar

Her karar: ne seçildi, neden, kim karar verdi. Değişen karar silinmez; yeni karar eskisine bağlanır.

## K-001 · Dil: Kotlin + Jetpack Compose (2026-12-22)
- **Karar veren:** Claude önerdi, Mustafa onayladı.
- **Neden:** İşin neredeyse tamamı Android sistem özelliklerine dayanıyor. Rust'ta bunların her biri için Kotlin/Java köprüsü gerekir, hız kazancı hissedilmez.
- **Elenen seçenek:** Rust.

## K-002 · MacroDroid'den yararlanma biçimi (2026-12-22)
- **Mustafa:** Uygulamayı kendi cihazında kullanıp fikir üretecek; her şey olduğu gibi alınabilir.
- **Uygulama biçimi (Claude):** Özellikler, menü düzeni ve davranış MacroDroid'e olabildiğince yakın tutulur. Kod ve ikonlar yeniden yazılır.
- **Neden:** Derlenmiş kodu yamamak sıfırdan yazmaktan daha zor ve kırılgan olur; ayrıca MacroDroid telifli bir uygulamadır.

## K-003 · Araçlar proje dışında tutulur (2026-12-22)
- **Yer:** `C:\Users\Mustafa\mustafadroid-tools`
- **Neden:** Proje klasörü temiz kalsın, mevcut Node/Java kurulumu etkilenmesin.

## K-004 · Her şey kayıt altına alınır (2026-12-22)
- **Karar veren:** Mustafa.
- **Kapsam:** Değişiklikler, ayrıntılar, güvenlik açıkları, incelemeler ve yapılan her iş.

## K-005 · Repo gizli, MacroDroid dosyaları yüklenmez (2026-12-22)
- **Mustafa:** Repo açılıp değişiklikler commit ve push edilebilir.
- **Claude:** Repo gizli açıldı; APK'lar, ham analiz çıktıları ve imza anahtarları `.gitignore` ile dışarıda.

## K-006 · Uygulama açılışı "kullanım erişimi" ile algılanır (2026-12-22)
- **Karar veren:** Claude.
- **Neden:** Erişilebilirlik servisi bütün ekran içeriğini görebilir; bu iş için gereğinden geniş bir yetki. Bedeli: algılama yaklaşık 1,5 saniye gecikebilir.

## K-007 · En düşük Android 8 (API 26), hedef API 36 (2026-12-22)
- **Karar veren:** Claude. Bildirim kanalları ve ön plan servisi tek yoldan yazılabiliyor.

## K-008 · 0.2.0 kapsamı (2026-12-30)
- **Mustafa:** 0.1.0'ı kurdu, çok eksik buldu, devam edilmesini istedi.
- **Kapsam (Claude):** Öncelik, ek tehlikeli izin istemeden MacroDroid'e en çok yaklaştıran parçalar: cihaz durumları, pencereler, değişken ve akış eylemleri, hazır makrolar, yedekleme.
- **Bilerek dışarıda:** SMS okuma/gönderme ve erişilebilirlik (ekrana dokunma, ekran okuma). Bu izinler G-009'daki kurulum engelini büyütebilir; ayrı karar ister.
- **Sonraya kalan:** konum ve belirli Wi-Fi adı, gün doğumu/batımı, dosya yazma, yüzen düğme, ana ekran aracı, takvim.

## K-009 · APK'lar Drive üzerinden iletilir (2026-12-30)
- **Karar veren:** Mustafa.
- **Uygulama biçimi (Claude):** Her sürüm aynı adla `Drive / mustafadroid / mustafadroid.apk` dosyasının üzerine yazılır; sürümlü kopya `cikti/` içinde kalır. Hep aynı anahtarla imzalanır ki üstüne kurulabilsin.

## K-010 · MacroDroid'de ne varsa eklenecek (2026-12-30)
- **Karar veren:** Mustafa. K-008'de dışarıda tutulan SMS ve erişilebilirlik de buna dahil.
- **Uygulama biçimi (Claude):** Android'in izin verdiği her şey sürüm sürüm eklenir. Root, özel donanım (saat, Pebble, araç) veya üreticinin sunucusunu gerektiren parçalar ayrıca işaretlenir.
- **Sıra (öneri):** 0.4.0'da takvim, kişiler, kronometre, dizi/sözlük, "şu olana kadar bekle", hava durumu, kamera ve ses kaydı, ekran görüntüsünden metin okuma ve ADB izniyle açılan gizli ayarlar.

## K-011 · Kalan iki listenin tamamı yapılacak (2026-12-30)
- **Karar veren:** Mustafa. "Telefonda yapılabilecekler" (215) ve "ek bir şey isteyenler" (88) listeleri.
- **Uygulama (Claude):** ücretli hizmete bağlanılmaz ve hesap açılmaz; yapay zekâ parçaları kullanıcının kendi adres ve anahtarıyla çalışır. Ek uygulama veya cihaz isteyen parçalar o varken çalışacak biçimde yazılır.

## K-012 · Shizuku yerine kendi yardımcımız (2026-12-30)
- **Karar veren:** Claude, K-011 kapsamında.
- **Neden:** Shizuku kütüphanesi indirme ve ayrı bir uygulama isterdi. Aynı işi yapan küçük yardımcı uygulamanın içinde; bilgisayardan tek `adb` komutuyla başlar.
- **Bedeli:** Telefon her yeniden başladığında komut bir kez daha çalıştırılır.

## K-013 · Karekod okuyucusu ve internet tetikleyicisi (2026-12-30)
- **Karar veren:** Claude, K-011 kapsamında.
- **Karekod:** Kütüphane indirmemek için okuyucu kendimiz yazdık.
- **İnternetten tetikleme:** Kendi sunucumuz veya hesap gerekmesin diye ntfy kullanıldı; adres değiştirilebilir, isteyen kendi sunucusunu yazar.
- **Çevrimdışı yazı okuma (OCR):** Kütüphane indirmek gerekiyor; Mustafa'nın iznine bırakıldı.

## K-014 · Kalan 7 özellik ve çevrimdışı yazı okuma (2026-12-30)
- **Karar veren:** Mustafa'nın kararı bekleniyor.
- **Saat özellikleri (7):** Ayrı saat uygulaması, `play-services-wearable` ve saat kütüphanelerinin indirilmesi, denemek için Wear OS saat gerekir.
- **Çevrimdışı yazı okuma (OCR):** Kütüphane indirilmesi gerekir. O zamana kadar yazı okuma internetten, kullanıcının anahtarıyla çalışır.
- **Java:** Kütüphane indirmemek için yorumlayıcı kendimiz yazdık (Claude, K-011 kapsamında).

## K-015 · Saat haberleşmesi (2026-12-30)
- **Karar veren:** Claude, K-011 kapsamında.
- **Karar:** Google'ın saat kütüphanesi yerine Android'in kendi Bluetooth bağlantısı kullanıldı; indirme gerekmedi. K-014'teki 7 özellikten ikisi böylece yapıldı, beşi hâlâ Mustafa'nın indirme iznini bekliyor.
- **Kimlik:** Saat uygulaması telefondakiyle aynı kimliği ve imzayı taşır; ileride Google'ın haberleşme yolu eklenirse bu şart.

## K-016 · Kalan 5 saat özelliği kapsam dışı (2026-12-30)
- **Karar veren:** Mustafa ("saat yok, atla").
- **Karar:** Kadran bilgisi, kadrana dokunma, saat panosu, adım/uyku/egzersiz olayları ve düşme algılama yapılmayacak. Saat kütüphaneleri indirilmeyecek.
- **Sonuç:** İki hedef listedeki 303 özelliğin 298'i yazıldı, 5'i kapsam dışı; yazılacak özellik kalmadı. K-014'ün saat kısmı kapandı, çevrimdışı yazı okuma (OCR) kararı açık.

## K-017 · ML Kit eklenmeyecek (2026-12-30)
- **Karar veren:** Mustafa.
- **Karar:** Çevrimdışı yazı okuma için ML Kit indirilmeyecek. Resimden ve ekrandan yazı okuma, isteyen için kendi yapay zekâ anahtarıyla internetten çalışmaya devam eder. K-014 kapandı.

## K-018 · Hazır makrolar (2026-12-30)
- **Karar veren:** Sayı ve seçim Claude'da (Mustafa bıraktı).
- **Karar:** 10 makro. Ölçü: günlük bir derdi çözsün, yeni kütüphane istemesin, telefonda kendiliğinden çalışmaya başlamasın. Uzun süreler telefon uyusa da kaçmasın diye kronometre tetikleyicisiyle sayılıyor (uyku zamanlayıcısı hariç; müzik çalarken telefon zaten uyanık).

## K-019 · Metro hattı tasarımı (2026-12-30)
- **Karar veren:** Claude; Mustafa tasarımı tamamen bıraktı.
- **Karar:** Makro bir hat, parçalar durak olarak gösterilir. Tür hem renk hem biçimle ayrılır (daire, içi boş daire, köşeli durak); böylece renk körlüğünde de okunur. Sarı bir süs rengi değildir: açık, seçili, çalışan ve tabeladaki saatler dışında kullanılmaz.
- **Yazı tipleri:** Başlıkta National Park, metinde Barlow. İkisi de SIL Open Font License 1.1; lisans metinleri `app/src/main/assets/lisanslar` içinde, uygulamada Ayarlar'ın altında anılır.
- **İkonlar:** Hazır paket yerine kendi çizimimiz (`ui/Icons.kt`).
- **Reddedilen:** Telefonun duvar kâğıdından renk alma (Material You); tür renkleri anlam taşıdığı için sabit kalmalı.

## K-020 · Mağaza fikirlerinden hazır makro (2026-12-30)
- **Karar veren:** Mustafa. MacroDroid mağazasında beğendiklerini söyler, Claude aynı işi yapan makroyu bizde yazar. Şablonun kendisi kopyalanmaz (I-006).
- **Görüşme kaydı:** Telefonun kendi kaydedicisi olmadığı için mikrofon yolu seçildi. Android görüşmenin sesini yalnız önceden yüklü, özel izinli uygulamalara veriyor; erişilebilirlik servisine mikrofon istisnası var. Hangi kaynağın çalıştığı telefonda ölçülecek, sonuca göre "Görüşmeyi kaydet" ayarlanacak ya da kaldırılacak.
