@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ru.myaid.planner

import android.app.DatePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal val Russian: Locale = Locale.forLanguageTag("ru-RU")
internal fun LocalDate.label(): String = format(DateTimeFormatter.ofPattern("d MMMM yyyy", Russian))
internal fun LocalTime.label(): String = format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))

internal fun chooseDate(context: Context, initial: LocalDate, onSelected: (LocalDate) -> Unit) {
    DatePickerDialog(context, { _, year, month, day -> onSelected(LocalDate.of(year, month + 1, day)) },
        initial.year, initial.monthValue - 1, initial.dayOfMonth).apply {
        datePicker.minDate = LocalDate.of(1900, 1, 1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        datePicker.maxDate = LocalDate.of(2100, 12, 31).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.show()
}

@Composable
internal fun TaskEditor(
    original: Task?, initialDay: LocalDate?, today: LocalDate, busy: Boolean,
    notificationsAllowed: Boolean, error: String?, templates: List<GoalTemplate>, onForget: (String) -> Unit,
    onSave: (Task, Boolean) -> Unit,
    onClose: () -> Unit, onNotifications: () -> Unit,
) {
    val context = LocalContext.current
    val newId = rememberSaveable { UUID.randomUUID().toString() }
    var title by rememberSaveable { mutableStateOf(original?.title.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(original?.note.orEmpty()) }
    var folder by rememberSaveable { mutableStateOf(when {
        (original?.folder == Folder.THOUGHTS) || (original == null && initialDay == null) -> "thoughts"
        (original?.date ?: initialDay) == today -> "today"
        else -> "plans"
    }) }
    var dayText by rememberSaveable { mutableStateOf((original?.date ?: initialDay ?: today).toString()) }
    var timeText by rememberSaveable { mutableStateOf((original?.time ?: LocalTime.of(9, 0)).label()) }
    var remind by rememberSaveable { mutableStateOf(original?.time != null) }
    var significant by rememberSaveable { mutableStateOf(original?.significant ?: false) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var changed by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var folderMenu by remember { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    var pickingGoal by rememberSaveable { mutableStateOf(false) }
    var rememberGoal by rememberSaveable { mutableStateOf(false) }
    val close = { if (!busy) { if (changed) discard = true else onClose() } }
    BackHandler(onBack = close)

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { TopAppBar(title = { Text(if (original == null) "Новая запись" else "Изменить запись") },
            navigationIcon = { IconButton(onClick = close, enabled = !busy) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
            } }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (original == null && templates.isNotEmpty()) {
                OutlinedButton(onClick = { pickingGoal = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Из сохранённых целей")
                }
            }
            OutlinedTextField(value = title, onValueChange = { if (it.length <= 250) { title = it; changed = true } },
                label = { Text("Название") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                isError = attempted && title.isBlank(), enabled = !busy,
                supportingText = if (attempted && title.isBlank()) ({ Text("Добавьте название записи") }) else null)
            OutlinedTextField(value = note, onValueChange = { if (it.length <= 50_000) { note = it; changed = true } },
                label = { Text("Подробности") }, modifier = Modifier.fillMaxWidth(), minLines = 4,
                maxLines = 12, enabled = !busy)
            Text("Раздел", style = MaterialTheme.typography.labelLarge)
            Box {
                OutlinedButton(onClick = { folderMenu = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(when (folder) { "thoughts" -> "Нужно обдумать"; "plans" -> "Плановые цели"; else -> "Сегодня" })
                }
                DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                    listOf("today" to "Сегодня", "thoughts" to "Нужно обдумать", "plans" to "Плановые цели").forEach { (key, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            folder = key; folderMenu = false; changed = true
                            if (key == "today") dayText = today.toString()
                        })
                    }
                }
            }
            if (folder != "thoughts") {
                OutlinedButton(onClick = {
                    chooseDate(context, LocalDate.parse(dayText)) {
                        dayText = it.toString(); folder = if (it == today) "today" else "plans"; changed = true
                    }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Дата: ${LocalDate.parse(dayText).label()}") }
                EditorSwitch("Напомнить", "Уведомление в выбранное время", remind, !busy) { remind = it; changed = true }
                if (remind) {
                    OutlinedButton(onClick = { pickingTime = true }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth()) { Text("Время: $timeText") }
                    if (LocalDate.parse(dayText).atTime(LocalTime.parse(timeText)).isBefore(java.time.LocalDateTime.now())) {
                        Text("Это время уже прошло. Чтобы получить новое напоминание, выберите будущее время.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (!notificationsAllowed) {
                        Text("Уведомления выключены. Запись сохранится, но напоминание не появится.",
                            style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onNotifications) { Text("Разрешить уведомления") }
                    }
                }
            }
            EditorSwitch("Значимая цель", "После выполнения сохранится в разделе «Выполнено»", significant, !busy) {
                significant = it; changed = true
            }
            val knownTitle = templates.any { it.title.equals(title.trim(), ignoreCase = true) }
            EditorSwitch(if (knownTitle) "Обновить сохранённую цель" else "Запомнить цель",
                if (knownTitle) "Заменить шаблон с этим названием" else "Использовать снова при создании записи",
                rememberGoal, !busy) { rememberGoal = it; changed = true }
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = {
                attempted = true
                if (title.isNotBlank()) {
                    val day = if (folder == "thoughts") null else if (folder == "today") today else LocalDate.parse(dayText)
                    val time = if (day != null && remind) LocalTime.parse(timeText) else null
                    val seed = original ?: Task(id = newId, title = title.trim()).moveTo(day)
                    onSave(seed.edit(title, note, day, time, significant), rememberGoal)
                }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Сохраняем…" else "Сохранить") }
            TextButton(onClick = close, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Отмена") }
        }
    }
    if (pickingTime) ReminderTimePicker(LocalTime.parse(timeText), onSelect = {
        timeText = it.label()
        changed = true
        pickingTime = false
    }, onClose = { pickingTime = false })
    if (pickingGoal) GoalTemplatePicker(templates, busy, onSelect = { template ->
        title = template.title
        note = template.note
        timeText = (template.time ?: LocalTime.of(9, 0)).label()
        remind = template.time != null
        significant = template.significant
        rememberGoal = false
        changed = true
        pickingGoal = false
    }, onForget = onForget, onClose = { pickingGoal = false })
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Выйти без сохранения?") },
        text = { Text("Изменения в этой записи ещё не сохранены.") },
        confirmButton = { TextButton(onClick = onClose) { Text("Выйти") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Продолжить") } })
}

@Composable
private fun EditorSwitch(title: String, subtitle: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = change, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = title })
    }
}
