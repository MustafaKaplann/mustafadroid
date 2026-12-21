package com.mustafadroid.app.engine

import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.mustafadroid.app.core.Access

object Accesses {
    fun title(a: Access) = when (a) {
        Access.NOTIFICATION_LISTENER -> "Bildirimleri okuma"
        Access.USAGE -> "Kullanım erişimi"
        Access.WRITE_SETTINGS -> "Sistem ayarlarını değiştirme"
        Access.OVERLAY -> "Diğer uygulamaların üzerinde gösterme"
        Access.DND -> "Rahatsız Etmeyin erişimi"
    }

    fun reason(a: Access) = when (a) {
        Access.NOTIFICATION_LISTENER -> "\"Bildirim gelince\" tetikleyicisi için. İçerik cihazdan çıkmaz; HTTP eyleminde sen kullanırsan gider."
        Access.USAGE -> "\"Uygulama açılınca\" tetikleyicisi için."
        Access.WRITE_SETTINGS -> "Ekran parlaklığını değiştirmek için."
        Access.OVERLAY -> "Arka plandayken uygulama veya web sayfası açabilmek için."
        Access.DND -> "Telefonu sessize alıp sesini açabilmek için."
    }

    @Suppress("DEPRECATION")
    fun granted(c: Context, a: Access): Boolean = when (a) {
        Access.NOTIFICATION_LISTENER -> c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c)
        Access.USAGE -> c.getSystemService(AppOpsManager::class.java)
            .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
        Access.WRITE_SETTINGS -> Settings.System.canWrite(c)
        Access.OVERLAY -> Settings.canDrawOverlays(c)
        Access.DND -> c.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    }

    fun settings(c: Context, a: Access): Intent {
        val pkg = "package:${c.packageName}".toUri()
        return when (a) {
            Access.NOTIFICATION_LISTENER -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            Access.USAGE -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            Access.WRITE_SETTINGS -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg)
            Access.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
            Access.DND -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        }
    }
}
