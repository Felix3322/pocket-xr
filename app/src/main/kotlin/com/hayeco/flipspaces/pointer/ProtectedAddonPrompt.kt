package com.hayeco.flipspaces.pointer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Activity
import android.content.Context
import android.content.Intent
import com.hayeco.flipspaces.Log
import com.hayeco.flipspaces.R
import com.hayeco.flipspaces.platform.AddonInstaller
import com.hayeco.flipspaces.platform.AddonLink

/**
 * 1.6.45 (Mike: "why didnt it just give me a button to click to easily install it instead of a text notification to
 * install it?"): an app that protects its video plays full screen on the glasses, where only the add-on's pointer can
 * click. 1.6.19 said so in a toast. Now it is a phone notification with the button that does it: Install add-on
 * (downloads it and opens Android's install prompt, [AddonInstaller.install]) when the add-on is not there, Set up (the
 * pointer service's own setup, [AccessibilityPrompt.settingsIntent]) when it is there but its pointer is off.
 */
object ProtectedAddonPrompt {
    private const val TAG = "FlipSpaces/Panel"
    private const val CHANNEL = "accessibility_prompt"
    private const val NOTIFICATION_ID = 33
    private const val ACTION_INSTALL = "com.hayeco.flipspaces.action.INSTALL_ADDON"

    /** Shows the notification for [label], full screen on the glasses without the add-on's pointer. */
    fun show(context: Context, label: String) {
        val app = context.applicationContext
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        val installed = AddonLink.isInstalled(app)
        runCatching {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, app.getString(R.string.sys_notif_channel_setup), NotificationManager.IMPORTANCE_HIGH))
            val action = if (installed) {
                PendingIntent.getActivity(app, NOTIFICATION_ID, AccessibilityPrompt.settingsIntent(app), PendingIntent.FLAG_IMMUTABLE)
            } else {
                PendingIntent.getActivity(app, NOTIFICATION_ID, Intent(ACTION_INSTALL).setClass(app, InstallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            }
            val button = app.getString(if (installed) R.string.sys_pointer_prompt_action else R.string.core_addon_install)
            val n = Notification.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(label)
                .setStyle(Notification.BigTextStyle().bigText(app.getString(R.string.protected_full_screen_no_addon, label)))
                .setContentIntent(action)
                .addAction(Notification.Action.Builder(null, button, action).build())
                .setAutoCancel(true)
                .build()
            manager.notify(NOTIFICATION_ID, n)
        }.onSuccess {
            Log.i(TAG, "$label full screen: a phone notification offers ${if (installed) "the pointer's setup (the add-on is there, its pointer is off)" else "to install the add-on"}")
        }.onFailure {
            Log.w(TAG, "$label full screen: the add-on notification was not shown: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /**
     * The notification's Install add-on button: the same download and install prompt as the setup screens. An activity
     * with nothing to show, not a receiver: from Android 12 a notification may not start screens through a receiver, and
     * the install needs Android's own screens ("Install unknown apps", the install prompt).
     */
    class InstallActivity : Activity() {
        override fun onCreate(savedInstanceState: android.os.Bundle?) {
            super.onCreate(savedInstanceState)
            if (intent?.action == ACTION_INSTALL) {
                Log.i(TAG, "Install add-on pressed in the notification")
                getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
                AddonInstaller.install(this)
            }
            finish()
        }
    }
}
