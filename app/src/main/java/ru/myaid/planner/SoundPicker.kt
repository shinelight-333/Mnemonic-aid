package ru.myaid.planner

import android.media.MediaPlayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
internal fun SoundPicker(selectedId: String, enabled: Boolean, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun stop() { player?.release(); player = null; playing = null }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) stop() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); stop() }
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Звук напоминания", style = MaterialTheme.typography.titleMedium)
        Text("Нажмите ▶, чтобы прослушать. Громкость зависит от уровня уведомлений на телефоне.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ReminderSounds.all.forEachIndexed { index, sound ->
            if (ReminderSounds.all.getOrNull(index - 1)?.group != sound.group) {
                Text(sound.group.label, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
            }
            Row(Modifier.fillMaxWidth().selectable(selectedId == sound.id, enabled, Role.RadioButton) {
                stop(); onSelect(sound.id)
            }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selectedId == sound.id, onClick = null, enabled = enabled)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(sound.title, style = MaterialTheme.typography.titleSmall)
                    Text(sound.description, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {
                    val wasPlaying = playing == sound.id
                    stop(); error = null
                    if (!wasPlaying) {
                        try {
                            val next = checkNotNull(MediaPlayer.create(context, sound.resource, ReminderSounds.attributes, 0))
                            player = next; playing = sound.id
                            next.setOnCompletionListener { if (player === it) stop() }
                            next.setOnErrorListener { failed, _, _ ->
                                if (player === failed) { stop(); error = "Не удалось воспроизвести звук" }
                                true
                            }
                            next.start()
                        } catch (_: Exception) { stop(); error = "Не удалось воспроизвести звук" }
                    }
                }, enabled = enabled) {
                    Icon(if (playing == sound.id) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        if (playing == sound.id) "Остановить: ${sound.title}" else "Прослушать: ${sound.title}")
                }
            }
        }
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
    }
}
