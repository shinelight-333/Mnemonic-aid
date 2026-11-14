package ru.myaid.planner

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import java.util.concurrent.Executors

object Reminders {
    const val CHANNEL = "task_reminders"
    const val FIRE = "ru.myaid.planner.REMIND"
    const val DONE = "ru.myaid.planner.DONE"
    const val SNOOZE = "ru.myaid.planner.SNOOZE"
    private val executor = Executors.newSingleThreadExecutor()

    fun background(block: () -> Unit) = executor.execute(block)

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Напоминания о задачах", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Уведомления в выбранное вами время"
            }
        )
    }

    fun notificationsAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        return NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun exactAllowed(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun intent(context: Context, id: String, action: String) = Intent(context, ReminderReceiver::class.java)
        .setAction(action).setData("myday://task/$id/$action".toUri()).putExtra("id", id)

    private fun pending(context: Context, task: Task, action: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0, intent(context, task.id, action).putExtra("planned", task.reminderAt() ?: 0L),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun cancel(context: Context, task: Task) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context, task, FIRE))
        NotificationManagerCompat.from(context).cancel(task.id, 0)
    }

    fun schedule(context: Context, task: Task) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val alarm = pending(context, task, FIRE)
        manager.cancel(alarm)
        val at = TaskRules.notificationTime(task, System.currentTimeMillis()) ?: return
        try {
            if (exactAllowed(context)) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        }
    }

    fun reschedule(context: Context) {
        createChannel(context)
        val store = TaskStore.get(context)
        synchronized(store) { store.all().forEach { schedule(context, it) } }
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun notify(context: Context, task: Task): Boolean {
        createChannel(context)
        if (!notificationsAllowed(context)) return false
        val open = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java).setData("myday://open/${task.id}".toUri())
                .putExtra("taskId", task.id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(task.title)
            .setContentText(task.note.ifBlank { "Пора заняться этой задачей" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(task.note.ifBlank { "Пора заняться этой задачей" }))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, "Выполнено", pending(context, task, DONE))
            .addAction(0, "Через 30 минут", pending(context, task, SNOOZE))
            .build()
        NotificationManagerCompat.from(context).notify(task.id, 0, notification)
        return true
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val pending = goAsync()
        Reminders.background {
            try {
                val store = TaskStore.get(context)
                synchronized(store) {
                    val task = store.get(id) ?: return@synchronized
                    if (task.deletedAt != null || task.status != TaskStatus.OPEN) return@synchronized
                    if (task.reminderAt() != intent.getLongExtra("planned", 0L)) return@synchronized
                    when (intent.action) {
                        Reminders.FIRE -> {
                            if (task.reminderAt() != intent.getLongExtra("planned", 0L) ||
                                task.notifiedFor == task.reminderAt()) return@synchronized
                            if (Reminders.notify(context, task)) store.save(task.copy(notifiedFor = task.reminderAt()))
                        }
                        Reminders.DONE -> {
                            store.save(task.complete())
                            Reminders.cancel(context, task)
                        }
                        Reminders.SNOOZE -> {
                            val snoozed = task.copy(snoozedUntil = System.currentTimeMillis() + 30 * 60 * 1000L,
                                notifiedFor = null)
                            store.save(snoozed)
                            Reminders.cancel(context, task)
                            Reminders.schedule(context, snoozed)
                        }
                    }
                }
            } catch (error: Exception) { Log.e("MyDay", "Reminder failed", error) }
            finally { pending.finish() }
        }
    }
}

class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) return
        val pending = goAsync()
        Reminders.background {
            try { Reminders.reschedule(context) }
            catch (error: Exception) { Log.e("MyDay", "Reminder reschedule failed", error) }
            finally { pending.finish() }
        }
    }
}
