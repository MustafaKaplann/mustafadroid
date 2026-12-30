# mustafadroid

Android cihazlarda otomasyon uygulaması: "şu olursa, şu şartla, şunu yap".

- **Dil:** Kotlin + Jetpack Compose
- **Durum:** 0.3.0 derlendi; 0.2.0 telefonda denendi, 0.3.0 cihazda henüz denenmedi

Yapılan her iş `kayitlar/` klasöründe tutulur: [günlük](kayitlar/GUNLUK.md), [kararlar](kayitlar/KARARLAR.md), [güvenlik](kayitlar/GUVENLIK.md), [incelemeler](kayitlar/INCELEMELER.md).

## Derleme

JDK 21 ve Android SDK 36 gerekir; SDK yolu `local.properties` içindeki `sdk.dir` ile verilir.

```
./gradlew testDebugUnitTest assembleDebug lintDebug
```
