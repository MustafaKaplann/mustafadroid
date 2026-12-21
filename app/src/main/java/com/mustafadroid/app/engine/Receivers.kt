package com.mustafadroid.app.engine

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.mustafadroid.app.core.Event
import java.time.LocalDateTime

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val planned = intent.getStringExtra(Engine.EXTRA_TIME)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        Engine.refresh()
        planned?.let(Engine::onAlarm)
    }
}

class BootReceiver : BroadcastReceiver() {
    private val expected = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in expected) Engine.refresh()
    }
}

class NotificationWatcher : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Kendi bildirimimiz sonsuz döngü kurmasın; sürekli ve grup özeti bildirimleri de olay sayılmaz.
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        Engine.fire(Event("notification", mapOf(
            "app_package" to sbn.packageName,
            "not_title" to n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            "not_text" to n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
        )))
    }
}
