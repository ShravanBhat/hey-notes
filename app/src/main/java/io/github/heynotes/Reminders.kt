package io.github.heynotes

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

interface ReminderScheduler { fun schedule(note: Note) }

class AlarmReminders(private val context: Context) : ReminderScheduler {
    override fun schedule(note: Note) {
        val intent = Intent(context, ReminderReceiver::class.java).putExtra("id", note.id)
        val pending = PendingIntent.getBroadcast(context, note.id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.cancel(pending)
        if (!note.done && note.remindAt > System.currentTimeMillis()) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, note.remindAt, pending)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = SqliteNoteStore(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            store.all().forEach(AlarmReminders(context)::schedule)
            return
        }
        val note = store.find(intent.getLongExtra("id", -1))?.takeUnless { it.done } ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("remind", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(1000 + note.id.toInt(), Notification.Builder(context, "remind")
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Reminder").setContentText(note.text)
            .setContentIntent(open).setAutoCancel(true).build())
    }
}
