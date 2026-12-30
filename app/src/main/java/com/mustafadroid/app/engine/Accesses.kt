package com.mustafadroid.app.engine

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.mustafadroid.app.core.Access

object Accesses {
    fun title(a: Access) = when (a) {
        Access.NOTIFICATION_LISTENER -> "Bildirimleri okuma"
        Access.USAGE -> "Kullanım erişimi"
        Access.WRITE_SETTINGS -> "Sistem ayarlarını değiştirme"
        Access.OVERLAY -> "Diğer uygulamaların üzerinde gösterme"
        Access.DND -> "Rahatsız Etmeyin erişimi"
        Access.BLUETOOTH -> "Yakındaki cihazlar (Bluetooth)"
        Access.PHONE_STATE -> "Telefon durumu"
        Access.CALL -> "Arama yapma"
        Access.ANSWER -> "Aramayı açma ve kapatma"
        Access.LOCATION -> "Konum (her zaman)"
        Access.SMS_RECEIVE -> "SMS alma"
        Access.SMS_SEND -> "SMS gönderme"
        Access.ACCESSIBILITY -> "Erişilebilirlik (ekranı kullanma)"
        Access.CALENDAR -> "Takvim"
        Access.CONTACTS -> "Kişiler"
        Access.CALL_LOG -> "Arama kaydı"
        Access.SMS_READ -> "SMS okuma"
        Access.MEDIA -> "Fotoğraf ve videolar"
        Access.CAMERA -> "Kamera"
        Access.MICROPHONE -> "Mikrofon"
        Access.ACTIVITY -> "Fiziksel aktivite (adım)"
        Access.BEACON -> "Yakındaki cihazları tarama"
    }

    fun reason(a: Access) = when (a) {
        Access.NOTIFICATION_LISTENER -> "Bildirim tetikleyicisi, yanıtlama ve temizleme için. İçerik cihazdan çıkmaz; HTTP eyleminde sen kullanırsan gider."
        Access.USAGE -> "Hangi uygulamanın açık olduğunu bilmek için."
        Access.WRITE_SETTINGS -> "Parlaklık, ekran süresi ve döndürme için."
        Access.OVERLAY -> "Arka plandayken uygulama, pencere veya sayfa açabilmek için."
        Access.DND -> "Telefonu sessize alıp sesini açabilmek için."
        Access.BLUETOOTH -> "Bağlanan cihazı tanımak ve Bluetooth'u açıp kapatmak için."
        Access.PHONE_STATE -> "Telefon çalınca veya görüşme bitince makro başlatmak için. Arayan numara yalnız Arama kaydı iznini de verirsen okunur."
        Access.CALL -> "\"Telefonla ara\" eylemi için."
        Access.ANSWER -> "Gelen aramayı açmak veya reddetmek için."
        Access.LOCATION -> "Yere göre çalışan makrolar ve Wi-Fi adını tanımak için. İki adım: önce konuma izin ver, sonra \"Her zaman\"ı seç. Konumun cihazdan çıkmaz; HTTP eyleminde sen kullanırsan gider."
        Access.SMS_RECEIVE -> "Gelen SMS'in göndereni ve metniyle makro başlatmak için. Eski mesajların okunmaz."
        Access.SMS_SEND -> "\"SMS gönder\" eylemi için. Ücretli olabilir."
        Access.ACCESSIBILITY -> "Ekrana dokunma, ekranı okuma ve ses tuşu için. Çok geniş bir yetki; yalnız bu parçaları kullanıyorsan ver. Ayarlarda Yüklü uygulamalar altında mustafadroid'i aç."
        Access.CALENDAR -> "Takvim olayına göre makro başlatmak, olayları okumak ve eklemek için."
        Access.CONTACTS -> "Kişilerin adını ve numarasını makroda kullanmak için."
        Access.CALL_LOG -> "Arayan numarayı tanımak ve arama kaydını silmek için. Kayıt cihazdan çıkmaz; HTTP eyleminde sen kullanırsan gider."
        Access.SMS_READ -> "Senin gönderdiğin SMS'i fark etmek için. Yalnız makro açıkken gönderilen yeni mesajlar okunur."
        Access.MEDIA -> "Yeni fotoğraf, video ve ekran görüntüsünü fark etmek ve son fotoğrafı açmak için."
        Access.CAMERA -> "\"Fotoğraf çek\" ve \"Video çek\" eylemleri için."
        Access.MICROPHONE -> "Ses ve video kaydı ile ses düzeyi ölçümü için. Yalnız eylem çalışırken açılır."
        Access.ACTIVITY -> "Yürüdüğünü veya koştuğunu adımdan anlamak için."
        Access.BEACON -> "Eşleşmemiş Bluetooth cihazlarının yakında olduğunu anlamak için."
    }

    /** Ayar ekranı yerine sistem penceresiyle istenen izinler; yoksa boş. Konumda sıradaki adımı verir. */
    fun runtime(c: Context, a: Access): List<String> = when (a) {
        Access.BLUETOOTH -> if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyList()
        Access.PHONE_STATE -> listOf(Manifest.permission.READ_PHONE_STATE)
        Access.CALL -> listOf(Manifest.permission.CALL_PHONE)
        Access.ANSWER -> listOf(Manifest.permission.ANSWER_PHONE_CALLS)
        Access.SMS_RECEIVE -> listOf(Manifest.permission.RECEIVE_SMS)
        Access.SMS_SEND -> listOf(Manifest.permission.SEND_SMS)
        Access.CALENDAR -> listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        Access.CONTACTS -> listOf(Manifest.permission.READ_CONTACTS)
        Access.CALL_LOG -> listOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)
        Access.SMS_READ -> listOf(Manifest.permission.READ_SMS)
        Access.MEDIA -> if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        Access.CAMERA -> listOf(Manifest.permission.CAMERA)
        Access.MICROPHONE -> listOf(Manifest.permission.RECORD_AUDIO)
        Access.ACTIVITY -> if (Build.VERSION.SDK_INT >= 29) listOf(Manifest.permission.ACTIVITY_RECOGNITION) else emptyList()
        Access.BEACON -> if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else emptyList()
        // Android 12, kesin konumu yaklaşık konumla birlikte istemeyi; 11 ise arka planı ayrı istemeyi şart koşuyor.
        Access.LOCATION -> if (!foregroundLocation(c)) listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            else if (Build.VERSION.SDK_INT >= 29) listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else emptyList()
        else -> emptyList()
    }

    private fun has(c: Context, permission: String) = ContextCompat.checkSelfPermission(c, permission) == PackageManager.PERMISSION_GRANTED
    fun foregroundLocation(c: Context) = has(c, Manifest.permission.ACCESS_FINE_LOCATION)

    @Suppress("DEPRECATION")
    fun granted(c: Context, a: Access): Boolean = when (a) {
        Access.NOTIFICATION_LISTENER -> c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c)
        Access.USAGE -> c.getSystemService(AppOpsManager::class.java)
            .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
        Access.WRITE_SETTINGS -> Settings.System.canWrite(c)
        Access.OVERLAY -> Settings.canDrawOverlays(c)
        Access.DND -> c.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        Access.LOCATION -> foregroundLocation(c) && (Build.VERSION.SDK_INT < 29 || has(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION))
        Access.ACCESSIBILITY -> Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':')
            .any { ComponentName.unflattenFromString(it) == ComponentName(c, UiService::class.java) }
        Access.BLUETOOTH, Access.PHONE_STATE, Access.CALL, Access.ANSWER, Access.SMS_RECEIVE, Access.SMS_SEND, Access.CALENDAR, Access.CONTACTS, Access.CALL_LOG, Access.SMS_READ, Access.MEDIA, Access.CAMERA, Access.MICROPHONE, Access.ACTIVITY, Access.BEACON -> runtime(c, a).all { has(c, it) }
    }

    fun settings(c: Context, a: Access): Intent {
        val pkg = "package:${c.packageName}".toUri()
        return when (a) {
            Access.NOTIFICATION_LISTENER -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            Access.USAGE -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            Access.WRITE_SETTINGS -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg)
            Access.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
            Access.DND -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            Access.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            Access.BLUETOOTH, Access.PHONE_STATE, Access.CALL, Access.ANSWER, Access.LOCATION, Access.SMS_RECEIVE, Access.SMS_SEND, Access.CALENDAR, Access.CONTACTS, Access.CALL_LOG, Access.SMS_READ, Access.MEDIA, Access.CAMERA, Access.MICROPHONE, Access.ACTIVITY, Access.BEACON -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        }
    }
}
