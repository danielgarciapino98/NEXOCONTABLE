package com.example.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object NexoNotificationHelper {
  const val CHANNEL_ID = "nexo_alerts_channel"
  const val NOTIF_ID_LICENSE = 2001
  const val NOTIF_ID_OUT_OF_STOCK = 2002
  const val NOTIF_ID_LOW_STOCK = 2003
  const val NOTIF_ID_APP_UPDATE = 2004

  fun hasPermission(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
      PackageManager.PERMISSION_GRANTED
  }

  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      if (manager.getNotificationChannel(CHANNEL_ID) == null) {
        val channel = NotificationChannel(
          CHANNEL_ID,
          "Alertas de inventario y licencia",
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
          description = "Avisos importantes de productos agotados, stock bajo y estado de licencia."
        }
        manager.createNotificationChannel(channel)
      }
    }
  }

  fun postAlert(
    context: Context,
    notificationId: Int,
    title: String,
    message: String,
  ) {
    if (!hasPermission(context)) return
    ensureChannel(context)
    val launchIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      notificationId,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(message)
      .setStyle(NotificationCompat.BigTextStyle().bigText(message))
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setAutoCancel(true)
      .setContentIntent(pendingIntent)
      .build()

    runCatching {
      NotificationManagerCompat.from(context).notify(notificationId, notification)
    }
  }

  fun cancelAlert(context: Context, notificationId: Int) {
    runCatching {
      NotificationManagerCompat.from(context).cancel(notificationId)
    }
  }

  fun cancelAll(context: Context) {
    runCatching {
      NotificationManagerCompat.from(context).cancel(NOTIF_ID_LICENSE)
      NotificationManagerCompat.from(context).cancel(NOTIF_ID_OUT_OF_STOCK)
      NotificationManagerCompat.from(context).cancel(NOTIF_ID_LOW_STOCK)
    }
  }
}
