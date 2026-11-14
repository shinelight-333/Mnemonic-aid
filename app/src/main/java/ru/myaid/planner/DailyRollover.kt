package ru.myaid.planner

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.time.ZoneId

object DailyRollover {
    const val ACTION = "ru.myaid.planner.CLOSE_DAY"

    fun schedule(context: Context) {
        val at = DailyRules.nextMidnight(System.currentTimeMillis(), ZoneId.systemDefault())
        val alarm = PendingIntent.getBroadcast(context, 0,
            Intent(context, DayEndReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager = context.getSystemService(AlarmManager::class.java)
        manager.cancel(alarm)
        try {
            if (Reminders.exactAllowed(context)) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } catch (_: SecurityException) { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm) }
    }
}

class DayEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DailyRollover.ACTION) return
        val pending = goAsync()
        Reminders.background {
            try { TaskStore.get(context).closeDays() }
            catch (error: Exception) { Log.e("MyDay", "Could not close day", error) }
            finally {
                try { DailyRollover.schedule(context) }
                catch (error: Exception) { Log.e("MyDay", "Could not schedule day end", error) }
                finally { pending.finish() }
            }
        }
    }
}
