package com.koel.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.koel.app.R
import com.koel.app.ui.MainActivity

/**
 * Says so when calls couldn't be copied out (usually a full phone), instead of failing
 * silently. Gone again once every copy is saved.
 */
object CopyProblems {

    private const val CHANNEL = "koel.copies"
    private const val NOTIF_ID = 3

    /** Shows how many calls are still waiting for their copy, or clears the notice at 0. */
    fun show(context: Context, waiting: Int) {
        val mgr = context.getSystemService(NotificationManager::class.java)
        if (waiting == 0) {
            mgr.cancel(NOTIF_ID)
            return
        }
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL, "Copies that couldn't be saved", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val title = if (waiting == 1) "1 call couldn't be copied" else "$waiting calls couldn't be copied"
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setContentTitle(title)
            .setContentText("Check the phone has free space. Koel tries again after each call.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Check the phone has free space. The calls are safe in Koel, which tries again " +
                        "after each call and keeps them until their copy is saved.",
                ),
            )
            .setSmallIcon(R.drawable.ic_stat_koel)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        mgr.notify(NOTIF_ID, n)
    }
}
