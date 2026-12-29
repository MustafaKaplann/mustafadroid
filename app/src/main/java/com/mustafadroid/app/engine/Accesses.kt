package com.mustafadroid.app.engine

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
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
    }

    fun reason(a: Access) = when (a) {
        Access.NOTIFICATION_LISTENER -> "Bildirim tetikleyicisi, yanıtlama ve temizleme için. İçerik cihazdan çıkmaz; HTTP eyleminde sen kullanırsan gider."
        Access.USAGE -> "Hangi uygulamanın açık olduğunu bilmek için."
        Access.WRITE_SETTINGS -> "Parlaklık, ekran süresi ve döndürme için."
        Access.OVERLAY -> "Arka plandayken uygulama, pencere veya sayfa açabilmek için."
        Access.DND -> "Telefonu sessize alıp sesini açabilmek için."
        Access.BLUETOOTH -> "Bağlanan cihazı tanımak ve Bluetooth'u açıp kapatmak için."
        Access.PHONE_STATE -> "Telefon çalınca veya görüşme bitince makro başlatmak için. Arayan numara okunmaz."
        Access.CALL -> "\"Telefonla ara\" eylemi için."
    }

    /** Ayar ekranı yerine sistem penceresiyle istenen izin; değilse null. */
    fun runtime(a: Access): String? = when (a) {
        Access.BLUETOOTH -> if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_CONNECT else null
        Access.PHONE_STATE -> Manifest.permission.READ_PHONE_STATE
        Access.CALL -> Manifest.permission.CALL_PHONE
        else -> null
    }

    @Suppress("DEPRECATION")
    fun granted(c: Context, a: Access): Boolean = when (a) {
        Access.NOTIFICATION_LISTENER -> c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c)
        Access.USAGE -> c.getSystemService(AppOpsManager::class.java)
            .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
        Access.WRITE_SETTINGS -> Settings.System.canWrite(c)
        Access.OVERLAY -> Settings.canDrawOverlays(c)
        Access.DND -> c.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        Access.BLUETOOTH, Access.PHONE_STATE, Access.CALL ->
            runtime(a)?.let { ContextCompat.checkSelfPermission(c, it) == PackageManager.PERMISSION_GRANTED } ?: true
    }

    fun settings(c: Context, a: Access): Intent {
        val pkg = "package:${c.packageName}".toUri()
        return when (a) {
            Access.NOTIFICATION_LISTENER -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            Access.USAGE -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            Access.WRITE_SETTINGS -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg)
            Access.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
            Access.DND -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            Access.BLUETOOTH, Access.PHONE_STATE, Access.CALL -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        }
    }
}
