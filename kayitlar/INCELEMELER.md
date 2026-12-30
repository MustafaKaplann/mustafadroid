# İncelemeler

Her inceleme: neye bakıldı, ne bulundu, ne görülemedi.

## I-001 · MacroDroid ön araştırması (2026-12-22)
- **Kaynaklar:** macrodroid.com, gizlilik politikası, arama özetleri.
- **Bulgu:** Makro = tetikleyici + eylem + kısıt. Site 350'den fazla parça olduğunu söylüyor. Ücretsiz sürüm, arama özetindeki Play kaydına göre reklamlı ve 5 makroyla sınırlı.
- **Görülemeyen:** Play Store yorumları, veri güvenliği bölümü, resmî wiki.

## I-002 · MacroDroid.apk içerik listesi (2026-12-22)
- **Dosya:** 99.667.427 bayt. SHA-256 değeri GUVENLIK, G-003'te.
- **Bulgu:** 8 adet `classes*.dex`, arm64-v8a yerel kütüphaneleri (aralarında `libquickjs.so`), `assets` içinde `macrodroid-full-llm-schema.yaml` ve `macrodroidhome.html`.
- **Görülemeyen:** Kod, manifest ve izinler henüz incelenmedi.

## I-003 · REA aracı (2026-12-22)
- **Kaynak:** github.com/morluto/rea, MIT lisanslı, npm sürümü 7.2.0.
- **Bulgu:** APK'yı inceler, uygulamaya çevirmez. Android için JADX eklentisi 0.8.0 ve JDK 17+ ister; Windows doğrulaması JDK 21 ile yapılmış. Node 24.22.1 veya üstü gerekir.
- **Not:** Kullanım koşulları ticari yazılımın korunan kodunu ve varlıklarını kopyalamayı desteklemiyor.

## I-004 · MacroDroid 6.3.6 APK incelemesi (2026-12-22)
- **Araçlar:** REA 7.2.0 + JADX 0.8.0 (manifest), apksigner, dex dosyalarında ad taraması. APK çalıştırılmadı.
- **Kimlik:** `com.arlosoft.macrodroid`, sürüm 6.3.6 (903000007), en düşük Android 7 (API 24), hedef API 36.
- **Büyüklük:** 67.710 sınıf, 9.919 kaynak, 121 izin, 221 ekran, 111 servis, 96 alıcı, 15 sağlayıcı.
- **Özellikler:** ada göre 154 tetikleyici, 239 eylem, 93 kısıt sınıfı. Bu sınıfların adları gizlenmemiş.
- **Yapı:** makro = tetikleyici listesi (herhangi biri yeter) + düz eylem listesi (eğer/tekrar açma-kapama eylemleriyle) + kısıtlar. Değişkenler makroya özel veya genel olabiliyor. Kaynak: uygulamadaki `macrodroid-full-llm-schema.yaml`.
- **Reklam ve analiz bileşenleri:** ByteDance, Yandex, AppMetrica, InMobi, Facebook, Google/Firebase. Bizim uygulamada hiçbiri yok.
- **İncelenmeyen:** yöntem gövdeleri, ekran görünümleri, yerel kütüphaneler ve çalışma anındaki davranış.

## I-005 · Yeni tasarımın Gemini ile eleştirisi (2026-12-30)
- **Araç:** Antigravity CLI, `gemini-4-neon-high`, salt okuma. Altı ekran görüntüsü gösterildi (örnek makrolar, kişisel veri yok). İlk çağrı boş döndü, ikincisi 10 madde verdi.
- **Uygulandı:** Kaydet düğmesinden sarının kaldırılması, metin kutusu etiketinin arkasındaki yama, eylem ekleme durağının köşeli olması, grup içindeki yanıltıcı arama metni, izin kartlarında dar metin sütunu, ekle düğmesinin kartı örtmesi.
- **Uygulanmadı:** "Duraklar kartlarla çakışıyor" (görüntüde çakışma yok), tabela saatlerini soldurmak ve tabelayı tek satıra indirmek (tasarımın ana öğesi), günlük satırlarını hatla bağlamak.
- **Görülemeyen:** Hareket, dokunma ve gerçek telefondaki görünüm.

## I-006 · MacroDroid herkese açık şablon mağazası (2026-12-30)
- **Soru (Mustafa):** İnsanların paylaştığı şablonlara erişilebiliyor mu?
- **Sonuç:** Evet. https://templates.macrodroid.com giriş istemeden açılıyor; giriş yalnız şablonu telefona göndermek için gerekiyor. Sayfanın kullandığı liste `GET /api/templates` (`orderBy`, `categoryId`, `searchTerm`, `start`, `pageSize`); 26 kategori var.
- **İçerik:** Her kayıtta ad, açıklama, yıldız ve makronun tamamı var (`json` alanı, URL kodlamalı JSON: `m_triggerList`, `m_actionList`, `m_constraintList`). En çok yıldızlı 20 şablon denendi, 20'si de okundu.
- **Sınır:** Toplu indirme yapılmadı. `macrodroid.com/robots.txt` yapay zekâ eğitimini kapatıyor (`ai-train=no, use=reference`) ve AI tarayıcılarını engelliyor; şablon alt adresinde robots dosyası yok. Şablonlar yazarlarına ait: fikir ve eksik özellik bulmak için bakılır, uygulamaya kopyalanmaz.
- **Bizde durum:** `Backup.decode` yalnız mustafadroid yedeğini açıyor; MacroDroid makrosu içe aktarılamıyor.
