package com.spark.clone

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent

class NotifService : NotificationListenerService() {
    companion object {
        var instance: NotifService? = null
        var packages: Set<String> = emptySet()
        var onChange: (() -> Unit)? = null

        fun connected(): Boolean = instance != null

        fun nowPlaying(ctx: Context): String? {
            if (!connected()) return null
            return try {
                val msm = ctx.getSystemService(MediaSessionManager::class.java)
                val list = msm.getActiveSessions(ComponentName(ctx, NotifService::class.java))
                val c = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: return null
                val m = c.metadata ?: return null
                val t = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return null
                val a = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
                if (a.isNullOrEmpty()) t else "$t \u2022 $a"
            } catch (e: Exception) {
                null
            }
        }
    }

    override fun onListenerConnected() {
        instance = this
        refresh(true)
    }

    override fun onListenerDisconnected() {
        instance = null
        packages = emptySet()
        onChange?.invoke()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val known = sbn.packageName in packages
        if (known == sbn.isOngoing) refresh(isMedia(sbn))
        else if (isMedia(sbn)) onChange?.invoke()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        refresh(isMedia(sbn))
    }

    private fun isMedia(sbn: StatusBarNotification): Boolean = sbn.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)

    private fun refresh(force: Boolean) {
        val next: Set<String> = try {
            activeNotifications.filter { !it.isOngoing }.map { it.packageName }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
        if (!force && next == packages) return
        packages = next
        onChange?.invoke()
    }
}

class LockService : AccessibilityService() {
    companion object {
        var instance: LockService? = null

        fun lock(): Boolean {
            val s = instance ?: return false
            return s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        }
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}
}
