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
