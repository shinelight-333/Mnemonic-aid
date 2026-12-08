package ru.myaid.planner

import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.widget.NumberPicker
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.time.LocalTime

@Composable
internal fun ReminderTimePicker(initial: LocalTime, onSelect: (LocalTime) -> Unit, onClose: () -> Unit) {
    var hour by rememberSaveable { mutableIntStateOf(initial.hour) }
    var minute by rememberSaveable { mutableIntStateOf(initial.minute) }
    AlertDialog(onDismissRequest = onClose, title = { Text("Время напоминания") }, text = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically) {
            TimeWheel("Часы", 23, hour) { hour = it }
            Text(":", style = MaterialTheme.typography.headlineSmall)
            TimeWheel("Минуты", 59, minute) { minute = it }
        }
    }, confirmButton = { TextButton(onClick = { onSelect(LocalTime.of(hour, minute)) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } })
}

@Composable
private fun TimeWheel(label: String, maximum: Int, selected: Int, onChange: (Int) -> Unit) {
    val theme = if (isSystemInDarkTheme()) android.R.style.Theme_Material else android.R.style.Theme_Material_Light
    val change by rememberUpdatedState(onChange)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        key(theme) {
            AndroidView(modifier = Modifier.width(80.dp).height(144.dp), factory = { context ->
                NumberPicker(ContextThemeWrapper(context, theme)).apply {
                    minValue = 0
                    maxValue = maximum
                    displayedValues = Array(maximum + 1) { it.toString().padStart(2, '0') }
                    wrapSelectorWheel = true
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    contentDescription = label
                    value = selected
                    setOnValueChangedListener { _, _, next -> change(next) }
                }
            })
        }
    }
}
