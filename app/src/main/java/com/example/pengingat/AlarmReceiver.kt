package com.example.pengingat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", 0)
        val title = i.getStringExtra("title") ?: ""
        val list = Store.load(c)
        val item = list.find { it.id == id }
        val hm = SimpleDateFormat("HH:mm", Locale("id", "ID"))
        if (i.getBooleanExtra("pre", false)) {
            if (item != null && item.state == 0)
                note(c, id, "⏳ $title", "Dimulai pukul ${hm.format(Date(item.time))} · ${item.lead} menit lagi")
            return
        }
        if (item != null && item.state != 0) return
        // Kegiatan berulang: jadwalkan kemunculan berikutnya
        if (item != null && item.repeat != 0 && item.time <= System.currentTimeMillis() + 1000) {
            val old = item.time
            item.time = Store.next(item); if (item.end > 0) item.end += item.time - old
            Store.schedule(c, item); Store.save(c, list)
        }
        if (item == null || item.alarm) {
            ContextCompat.startForegroundService(c, Intent(c, AlarmService::class.java).putExtra("id", id).putExtra("title", title))
        } else {
            note(c, id, "⏰ $title", "Waktunya kegiatan Anda")
            Hist.add(c, title, System.currentTimeMillis())
        }
    }

    private fun note(c: Context, id: Long, title: String, text: String) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("pre", "Pengingat", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(id.toInt(), Notification.Builder(c, "pre").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).build())
    }
}
