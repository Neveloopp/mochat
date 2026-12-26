package com.neveloopp.mochat

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

private fun open(c: Context) = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

private fun channel(c: Context, id: String, name: String, level: Int) =
    c.getSystemService(NotificationManager::class.java).also { it.createNotificationChannel(NotificationChannel(id, name, level)) }

fun notifyMessage(c: Context, chat: String, title: String, text: String) {
    channel(c, "messages", "Mensajes", NotificationManager.IMPORTANCE_HIGH).notify(chat.hashCode(),
        Notification.Builder(c, "messages").setSmallIcon(R.drawable.ic_mark).setContentTitle(if (Privacy.get("hidePreview")) "Mochat" else title).setContentText(if (Privacy.get("hidePreview")) "Mensaje nuevo" else text)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open(c)).setAutoCancel(true).build())
}

class LinkService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        channel(this, "link", "Segundo plano", NotificationManager.IMPORTANCE_MIN)
        val note = Notification.Builder(this, "link").setSmallIcon(R.drawable.ic_mark)
            .setContentTitle("Mochat activo").setContentIntent(open(this)).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, note)
        return START_STICKY
    }
}
