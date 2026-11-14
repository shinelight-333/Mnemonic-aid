package ru.myaid.planner

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import androidx.annotation.RawRes
import androidx.core.net.toUri

data class ReminderSound(val id: String, val title: String, val description: String,
    @param:RawRes @get:RawRes val resource: Int) {
    val channelId get() = "task_reminders_${id}_v1"

    // A named resource URI stays stable across updates; numeric resource IDs do not.
    fun uri(context: Context): Uri = "android.resource://${context.packageName}/raw/reminder_$id".toUri()
}

object ReminderSounds {
    val all = listOf(
        ReminderSound("bright", "Звонкий сигнал", "Чередование двух ярких тонов", R.raw.reminder_bright),
        ReminderSound("triple", "Тройной звонок", "Три отчётливых сигнала", R.raw.reminder_triple),
        ReminderSound("bell", "Колокольчик", "Переливчатый звон с затуханием", R.raw.reminder_bell),
        ReminderSound("rising", "Восходящий", "Четыре ноты с нарастанием высоты", R.raw.reminder_rising),
        ReminderSound("rhythm", "Ритм", "Короткие и длинные сигналы", R.raw.reminder_rhythm),
    )
    val attributes: AudioAttributes get() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    fun selected(context: Context): ReminderSound {
        val id = context.getSharedPreferences("reminders", Context.MODE_PRIVATE).getString("sound", "bright")
        return all.find { it.id == id } ?: all.first()
    }

    @android.annotation.SuppressLint("UseKtx") // Check commit's Boolean result; KTX edit returns Unit.
    fun select(context: Context, id: String) {
        val sound = all.first { it.id == id }
        ensureChannel(context, sound)
        check(context.getSharedPreferences("reminders", Context.MODE_PRIVATE).edit().putString("sound", id).commit()) {
            "Не удалось сохранить выбор звука"
        }
    }

    fun ensureChannel(context: Context, sound: ReminderSound = selected(context)) {
        // Android does not allow changing a registered channel's sound. Each of
        // the five choices therefore has its own stable, user-configurable channel.
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(sound.channelId, "Напоминания · ${sound.title}", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Напоминания о задачах: ${sound.title}"
                setSound(sound.uri(context), attributes)
            }
        )
    }
}
