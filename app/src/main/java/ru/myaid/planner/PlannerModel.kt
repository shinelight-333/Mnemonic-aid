package ru.myaid.planner

import android.app.Application
import android.net.Uri
import android.util.AtomicFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class PlannerState(val tasks: List<Task> = emptyList(), val loaded: Boolean = false,
    val busy: Boolean = false, val error: String? = null)

class PlannerModel(application: Application) : AndroidViewModel(application) {
    private val context get() = getApplication<Application>()
    private val store = TaskStore.get(context)
    private val mutable = MutableStateFlow(PlannerState())
    private val operations = Mutex()
    val state = mutable.asStateFlow()

    init {
        // Notification actions write through the same store, including while
        // this activity is visible. Refresh those changes without waiting for
        // another onResume, and without rescheduling already handled alarms.
        viewModelScope.launch {
            store.changes.drop(1).collect {
                operations.withLock {
                    try {
                        val entries = withContext(Dispatchers.IO) { store.all() }
                        mutable.value = mutable.value.copy(tasks = entries, loaded = true)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        mutable.value = mutable.value.copy(error = error.message ?: "Не удалось обновить записи")
                    }
                }
            }
        }
    }

    fun refresh() = work {
        Reminders.reschedule(context)
    }

    private fun work(onSuccess: () -> Unit = {}, block: () -> Unit) {
        viewModelScope.launch {
            operations.withLock {
                mutable.value = mutable.value.copy(busy = true, error = null)
                try {
                    val entries = withContext(Dispatchers.IO) {
                        synchronized(store) { block(); store.all() }
                    }
                    mutable.value = PlannerState(entries, loaded = true)
                    onSuccess()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    mutable.value = mutable.value.copy(busy = false,
                        error = error.message ?: "Не удалось сохранить данные")
                }
            }
        }
    }

    fun clearError() { mutable.value = mutable.value.copy(error = null) }

    fun save(task: Task, onSuccess: () -> Unit) = work(onSuccess) {
        val old = store.get(task.id)
        // Apply text edits to the current record: notification actions may have
        // completed it while the editor was open.
        val updated = old?.edit(task.title, task.note, task.date, task.time, task.significant) ?: task
        require(updated.deletedAt == null) { "Запись уже перемещена в корзину" }
        BackupCodec.parseTask(BackupCodec.taskJson(updated))
        store.save(updated)
        old?.let { Reminders.cancel(context, it) }
        Reminders.schedule(context, updated)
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

    fun export(uri: Uri, recovery: Boolean = false, onSuccess: () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val data = if (recovery) context.openFileInput("before-restore.json").use { it.readBytes() }
                        else BackupCodec.encode(store.all()).toByteArray(Charsets.UTF_8)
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

    fun hasRecoveryCopy() = context.getFileStreamPath("before-restore.json").exists()

    fun restore(tasks: List<Task>, onSuccess: () -> Unit) = work(onSuccess) {
        BackupCodec.decode(BackupCodec.encode(tasks))
        // Keep a local safety copy before replacement; the import is a single SQLite transaction.
        val old = store.all()
        val safetyCopy = AtomicFile(context.getFileStreamPath("before-restore.json"))
        val output = safetyCopy.startWrite()
        try {
            output.write(BackupCodec.encode(old).toByteArray(Charsets.UTF_8))
            safetyCopy.finishWrite(output)
        } catch (error: Exception) {
            safetyCopy.failWrite(output)
            throw error
        }
        store.replaceAll(tasks)
        old.forEach { Reminders.cancel(context, it) }
        Reminders.reschedule(context)
    }
}
