# mustafadroid

Android cihazlarda otomasyon uygulaması: "şu olursa, şu şartla, şunu yap".

- **Dil:** Kotlin + Jetpack Compose
- **Durum:** 0.13.0 derlendi; kilit ekranı kaydırması emülatörde (Android 9) denendi, görüşme kaydı hiç denenmedi, telefonda henüz çalıştırılmadı. Telefonda denenen son sürüm: 0.3.0

Yapılan her iş `kayitlar/` klasöründe tutulur: [günlük](kayitlar/GUNLUK.md), [kararlar](kayitlar/KARARLAR.md), [güvenlik](kayitlar/GUVENLIK.md), [incelemeler](kayitlar/INCELEMELER.md).

## Derleme

JDK 21 ve Android SDK 36 gerekir; SDK yolu `local.properties` içindeki `sdk.dir` ile verilir.

```
./gradlew testDebugUnitTest assembleDebug lintDebug
```

## Saat uygulaması (`saat/`)

Wear OS 3 ve sonrası için küçük bir yardımcı uygulama. Telefonla eşleşmiş Bluetooth üzerinden konuşur; ortak dil `ortak/` klasöründe. Saatte geliştirici seçenekleri ve kablosuz hata ayıklama açıldıktan sonra bilgisayardan kurulur:

```
adb install mustafadroid-saat.apk
adb shell appops set com.mustafadroid.app SYSTEM_ALERT_WINDOW allow
adb shell appops set com.mustafadroid.app WRITE_SETTINGS allow
```

Son iki satır yalnız uygulama açma, kadrana dönme ve parlaklık için gerekir. `adb` birden çok cihaz görüyorsa saati `-s` ile seç. Kurulumdan sonra uygulama saatte bir kez açılıp izin verilmeli.
