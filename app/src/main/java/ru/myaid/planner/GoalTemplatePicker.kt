package ru.myaid.planner

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun GoalTemplatePicker(templates: List<GoalTemplate>, busy: Boolean, onSelect: (GoalTemplate) -> Unit,
    onForget: (String) -> Unit, onClose: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var removingKey by rememberSaveable { mutableStateOf<String?>(null) }
    val visible = remember(templates, query) { templates.filter { it.title.contains(query.trim(), ignoreCase = true) } }
    val removing = templates.find { it.key == removingKey }
    if (removing != null) {
        AlertDialog(onDismissRequest = { removingKey = null }, title = { Text("Забыть цель «${removing.title}»?") },
            text = { Text("Созданные по ней записи сохранятся.") },
            confirmButton = { TextButton(enabled = !busy, onClick = {
                removingKey = null
                onForget(removing.key)
            }) { Text("Забыть") } },
            dismissButton = { TextButton(onClick = { removingKey = null }) { Text("Отмена") } })
        return
    }
    AlertDialog(onDismissRequest = onClose, title = { Text("Сохранённые цели") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (templates.isEmpty()) Text("Включите «Запомнить цель» при сохранении записи.")
            else {
                OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Поиск по названию") })
                if (visible.isEmpty()) Text("Целей с таким названием нет.")
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                    items(visible, key = { it.key }) { template ->
                        ListItem(headlineContent = { Text(template.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.clickable(enabled = !busy) { onSelect(template) },
                            trailingContent = { IconButton(enabled = !busy, onClick = { removingKey = template.key }) {
                                Icon(Icons.Default.DeleteOutline, "Забыть цель «${template.title}»")
                            } })
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } })
}
