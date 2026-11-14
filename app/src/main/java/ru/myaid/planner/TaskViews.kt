package ru.myaid.planner

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek

@Composable
internal fun TaskCard(task: Task, today: LocalDate, busy: Boolean, onEdit: () -> Unit,
    onMove: () -> Unit, onChange: ((Task) -> Task) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                if (task.folder == Folder.TASKS && task.status != TaskStatus.MISSED) {
                    Checkbox(checked = task.status == TaskStatus.DONE, enabled = !busy,
                        onCheckedChange = { done -> onChange { if (done) it.complete() else it.reopen() } },
                        modifier = Modifier.semantics { contentDescription = "Выполнено: ${task.title}" })
                }
                Column(Modifier.weight(1f).clickable(enabled = !busy, onClick = onEdit).padding(vertical = 12.dp, horizontal = 4.dp)) {
                    Text(task.title, style = MaterialTheme.typography.titleSmall,
                        textDecoration = if (task.status == TaskStatus.DONE) TextDecoration.LineThrough else TextDecoration.None)
                    if (task.note.isNotBlank()) Text(task.note, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 5.dp))
                    if (task.date != null) {
                        Text(buildString {
                            append(task.date.label())
                            task.time?.let { append(" · "); append(it.label()) }
                        }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp))
                    }
                    if (task.snoozedUntil != null) Text("Отложено до " + Instant.ofEpochMilli(task.snoozedUntil)
                        .atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Russian)),
                        style = MaterialTheme.typography.bodySmall)
                    if (task.significant) Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Filled.Star, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("Значимая цель", style = MaterialTheme.typography.labelSmall)
                    }
                    if (task.status == TaskStatus.MISSED) Text("Не выполнил", color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                }
                Box {
                    IconButton(onClick = { menu = true }, enabled = !busy) { Icon(Icons.Filled.MoreVert, "Действия: ${task.title}") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Изменить") }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text("Перенести") }, onClick = { menu = false; onMove() })
                        if (task.status != TaskStatus.OPEN) DropdownMenuItem(text = { Text("Вернуть в работу") },
                            onClick = { menu = false; onChange { it.reopen() } })
                        if (task.folder == Folder.TASKS && task.status == TaskStatus.OPEN && task.date!! <= today) {
                            DropdownMenuItem(text = { Text("Не выполнил") }, onClick = { menu = false; onChange { it.miss() } })
                        }
                        DropdownMenuItem(text = { Text("В корзину") }, onClick = {
                            menu = false; onChange { it.copy(deletedAt = System.currentTimeMillis()) }
                        })
                    }
                }
            }
            if (task.isOverdue(today)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { onChange { it.miss() } }, enabled = !busy) { Text("Не выполнил") }
                    TextButton(onClick = onMove, enabled = !busy) { Text("Перенести") }
                }
            } else if (task.folder == Folder.THOUGHTS) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { onChange { it.moveTo(today) } }, enabled = !busy) { Text("В Сегодня") }
                    TextButton(onClick = onMove, enabled = !busy) { Text("Запланировать") }
                }
            }
        }
    }
}

@Composable
internal fun MoveDialog(task: Task, today: LocalDate, onMove: (LocalDate?) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Перенести запись") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(task.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = { onMove(today) }, modifier = Modifier.fillMaxWidth()) { Text("На сегодня") }
            TextButton(onClick = { onMove(today.plusDays(1)) }, modifier = Modifier.fillMaxWidth()) { Text("На завтра") }
            TextButton(onClick = { chooseDate(context, task.date ?: today, onMove) }, modifier = Modifier.fillMaxWidth()) { Text("Выбрать дату") }
            TextButton(onClick = { onMove(null) }, modifier = Modifier.fillMaxWidth()) { Text("Нужно обдумать") }
            if (task.status != TaskStatus.OPEN) Text("Запись вернётся в работу. Её прежняя отметка будет убрана из счётчика.",
                style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}

@Composable
internal fun WeekCalendar(selected: LocalDate, tasks: List<Task>, onSelected: (LocalDate) -> Unit) {
    val context = LocalContext.current
    val monday = selected.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = { chooseDate(context, selected, onSelected) }, modifier = Modifier.fillMaxWidth()) {
            Text("Календарь · ${selected.label()}")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { onSelected(selected.minusWeeks(1)) }) { Text("‹ Неделя") }
            TextButton(onClick = { onSelected(LocalDate.now()) }) { Text("Сегодня") }
            TextButton(onClick = { onSelected(selected.plusWeeks(1)) }) { Text("Неделя ›") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(7) { index ->
                val day = monday.plusDays(index.toLong())
                val count = tasks.count { it.date == day && it.status == TaskStatus.OPEN }
                Surface(onClick = { onSelected(day) }, modifier = Modifier.weight(1f).semantics {
                    contentDescription = "${day.label()}, задач в работе: $count"
                }, shape = RoundedCornerShape(12.dp),
                    color = if (day == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    contentColor = if (day == selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
                    Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(day.format(DateTimeFormatter.ofPattern("EE", Russian)), style = MaterialTheme.typography.labelSmall)
                        Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
                        Text(if (count > 0) "•" else " ", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
