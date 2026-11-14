package ru.myaid.planner

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlannerState(val tasks: List<Task> = emptyList(), val loaded: Boolean = false, val error: String? = null)

class PlannerModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val store = TaskStore.get(context)
    private val mutable = MutableStateFlow(PlannerState())
    val state = mutable.asStateFlow()

    fun refresh() = work {
        Reminders.reschedule(context)
    }

    private fun work(block: () -> Unit) {
        viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) { block(); store.all() }
                mutable.value = PlannerState(entries, loaded = true)
            } catch (error: Exception) {
                mutable.value = mutable.value.copy(loaded = true, error = error.message ?: "Не удалось сохранить данные")
            }
        }
    }

    fun clearError() { mutable.value = mutable.value.copy(error = null) }

    fun save(task: Task) = work {
        store.get(task.id)?.let { Reminders.cancel(context, it) }
        store.save(task)
        Reminders.schedule(context, task)
    }

    fun update(id: String, change: (Task) -> Task) = work {
        synchronized(store) {
            val old = store.get(id) ?: return@synchronized
            val updated = change(old)
            store.save(updated)
            Reminders.cancel(context, old)
            Reminders.schedule(context, updated)
        }
    }

    fun export(uri: Uri, onSuccess: () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val data = BackupCodec.encode(store.all()).toByteArray(Charsets.UTF_8)
                    require(data.size <= BackupCodec.MAX_BYTES) { "Копия больше 5 МБ" }
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
                }
                onSuccess()
            } catch (error: Exception) { mutable.value = mutable.value.copy(error = "Не удалось создать копию: ${error.message}") }
        }
    }

    fun readBackup(uri: Uri, onReady: (List<Task>) -> Unit) {
        viewModelScope.launch {
            try {
                val tasks = withContext(Dispatchers.IO) {
                    val output = ByteArrayOutputStream()
                    checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            require(output.size() + read <= BackupCodec.MAX_BYTES) { "Копия больше 5 МБ" }
                            output.write(buffer, 0, read)
                        }
                    }
                    BackupCodec.decode(output.toString("UTF-8"))
                }
                onReady(tasks)
            } catch (error: Exception) { mutable.value = mutable.value.copy(error = "Копия не загружена: ${error.message}") }
        }
    }

    fun restore(tasks: List<Task>) = work {
        // Keep a local safety copy before replacement; the import is a single SQLite transaction.
        context.openFileOutput("before-restore.json", Application.MODE_PRIVATE).use {
            it.write(BackupCodec.encode(store.all()).toByteArray(Charsets.UTF_8))
        }
        val old = store.all()
        store.replaceAll(tasks)
        old.forEach { Reminders.cancel(context, it) }
        Reminders.reschedule(context)
    }
}
