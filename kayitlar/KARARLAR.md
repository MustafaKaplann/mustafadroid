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
