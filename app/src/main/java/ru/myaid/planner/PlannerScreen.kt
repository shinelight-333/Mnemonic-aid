@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ru.myaid.planner

import android.Manifest
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class Section(val id: String, val title: String, val shortTitle: String, val icon: ImageVector)
private val Sections = listOf(
    Section("today", "Сегодня", "Сегодня", Icons.Filled.WbSunny),
    Section("thoughts", "Нужно обдумать", "Нужно\nобдумать", Icons.Filled.Lightbulb),
    Section("plans", "Плановые цели", "Плановые\nцели", Icons.Filled.CalendarMonth),
    Section("archive", "Выполнено", "Выполнено", Icons.Filled.CheckCircle),
)

@Composable
fun PlannerScreen(model: PlannerModel, requestedTask: String?, resumeCount: Int, consumeRequest: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var screen by rememberSaveable { mutableStateOf("today") }
    var selectedText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var newDay by rememberSaveable { mutableStateOf<String?>(null) }
    var movingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<List<Task>?>(null) }
    var rules by rememberSaveable { mutableStateOf(false) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    val notifications = remember(resumeCount, permissionRevision) { Reminders.notificationsAllowed(context) }
    val exact = remember(resumeCount) { Reminders.exactAllowed(context) }
    val active = state.tasks.filter { it.deletedAt == null }
    val selected = LocalDate.parse(selectedText)

    fun message(text: String) { scope.launch { snackbar.showSnackbar(text) } }
    fun openSettings(intent: Intent) {
        try { context.startActivity(intent) }
        catch (_: ActivityNotFoundException) { message("Откройте настройки приложения «Мой день» в настройках телефона") }
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionRevision++; model.refresh()
    }
    val permission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.export(uri) { message("Резервная копия сохранена") }
    }
    val exportRecovery = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.export(uri, recovery = true) { message("Копия перед восстановлением сохранена") }
    }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.readBackup(uri) { pendingRestore = it }
    }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { today = LocalDate.now(); delay(30_000) }
        }
    }
    LaunchedEffect(requestedTask, state.loaded) {
        if (requestedTask != null && state.loaded) {
            if (active.any { it.id == requestedTask }) editingId = requestedTask
            else message("Эта запись находится в корзине или больше не существует")
            consumeRequest()
        }
    }
    LaunchedEffect(state.error) {
        if (state.error != null && state.loaded && editingId == null) {
            snackbar.showSnackbar(state.error!!); model.clearError()
        }
    }

    val editing = active.find { it.id == editingId }
    if (editingId != null && state.loaded && (editingId == "new" || editing != null)) {
        key(editingId) {
            TaskEditor(original = editing, initialDay = newDay?.let(LocalDate::parse), today = today,
                busy = state.busy, notificationsAllowed = notifications, error = state.error,
                onSave = { task -> model.save(task) {
                    editingId = null
                    screen = if (task.date == null) "thoughts" else if (task.date == today) "today" else "plans"
                    task.date?.let { selectedText = it.toString() }
                    message("Запись сохранена")
                } }, onClose = { editingId = null; model.clearError() }, onNotifications = permission)
        }
        return
    }

    val section = Sections.find { it.id == screen }
    val title = section?.title ?: when (screen) {
        "settings" -> "Настройки"; "trash" -> "Корзина"
        "done" -> "Выполненные задачи"; "missed" -> "Не выполнено"; else -> "Мой день"
    }
    BackHandler(enabled = screen != "today" || editingId != null) {
        if (editingId != null) editingId = null else screen = if (screen == "trash") "settings" else "today"
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { TopAppBar(title = { Column {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (screen == "today") Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Russian)),
                style = MaterialTheme.typography.bodySmall)
        } }, navigationIcon = {
            if (section == null) IconButton(onClick = { screen = if (screen == "trash") "settings" else "today" }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
            }
        }, actions = {
            if (section != null) IconButton(onClick = { screen = "settings" }) { Icon(Icons.Filled.Settings, "Настройки") }
        }) },
        bottomBar = {
            if (section != null) NavigationBar {
                Sections.forEach { item -> NavigationBarItem(selected = screen == item.id, onClick = { screen = item.id },
                    icon = { Icon(item.icon, item.title) }, label = { Text(item.shortTitle, style = MaterialTheme.typography.labelSmall) }) }
            }
        },
        floatingActionButton = {
            if (screen in listOf("today", "thoughts", "plans") && state.loaded && !state.busy) {
                ExtendedFloatingActionButton(onClick = {
                    newDay = when (screen) { "thoughts" -> null; "plans" -> selected.toString(); else -> today.toString() }
                    model.clearError(); editingId = "new"
                }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Запись") })
            }
        },
    ) { padding ->
        if (!state.loaded) Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            if (state.error == null) CircularProgressIndicator()
            else Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Не удалось открыть записи", style = MaterialTheme.typography.titleMedium)
                Text(state.error!!, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { model.refresh() }, enabled = !state.busy) { Text("Повторить") }
            }
        }
        else LazyColumn(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            when (screen) {
                "settings" -> item {
                    SettingsContent(notifications, exact, state.busy, model.hasRecoveryCopy(),
                        onPermission = permission,
                        onNotificationSettings = { openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) },
                        onExact = {
                            if (Build.VERSION.SDK_INT >= 31) openSettings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                "package:${context.packageName}".toUri()))
                        }, onAppSettings = { openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            "package:${context.packageName}".toUri())) },
                        onExport = { export.launch("my-day-$today.json") },
                        onImport = { importBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                        onRecovery = { exportRecovery.launch("my-day-before-restore.json") },
                        onTrash = { screen = "trash" }, onRules = { rules = true })
                }
                "trash" -> {
                    val deleted = state.tasks.filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }
                    item { Text("Удалённые записи сохраняются здесь. Их можно вернуть вместе с датой и отметкой выполнения.",
                        style = MaterialTheme.typography.bodyMedium) }
                    if (deleted.isEmpty()) item { EmptyState("Корзина пуста", "Здесь появятся удалённые записи.") }
                    items(deleted, key = { it.id }) { task ->
                        OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
                            Text(task.title, style = MaterialTheme.typography.titleSmall)
                            TextButton(enabled = !state.busy, onClick = { model.update(task.id) {
                                it.copy(deletedAt = null)
                            } }) { Text("Восстановить") }
                        } }
                    }
                }
                else -> {
                    if (screen == "today") {
                        item { Counters(TaskRules.counts(active), { screen = "done" }, { screen = "missed" }) { rules = true } }
                        if (active.any { it.time != null && it.status == TaskStatus.OPEN } && (!notifications || !exact)) item {
                            OutlinedCard(onClick = { screen = "settings" }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (!notifications) "Разрешите уведомления, чтобы получать напоминания →"
                                    else "Для напоминаний в выбранную минуту разрешите точные сигналы →",
                                    modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (screen == "plans") item { WeekCalendar(selected, active) {
                        selectedText = it.coerceIn(LocalDate.of(1900, 1, 1), LocalDate.of(2100, 12, 31)).toString()
                    } }
                    val entries = when (screen) {
                        "today" -> TaskRules.today(active, today)
                        "thoughts" -> active.filter { it.folder == Folder.THOUGHTS }.sortedByDescending { it.createdAt }
                        "plans" -> active.filter { it.folder == Folder.TASKS && it.date == selected }
                            .sortedWith(compareBy<Task> { it.status != TaskStatus.OPEN }.thenBy { it.time ?: LocalTime.MAX })
                        "archive" -> active.filter { it.inArchive() }.sortedByDescending { it.completedAt }
                        "done" -> active.filter { it.folder == Folder.TASKS && it.status == TaskStatus.DONE }.sortedByDescending { it.completedAt }
                        "missed" -> active.filter { it.status == TaskStatus.MISSED }.sortedByDescending { it.date }
                        else -> emptyList()
                    }
                    if (screen == "thoughts") item { Text("Мысли, которым пока не нужна дата", style = MaterialTheme.typography.bodyMedium) }
                    if (screen == "archive") item { Text("Завершённые значимые цели", style = MaterialTheme.typography.bodyMedium) }
                    if (entries.isEmpty()) item { EmptyState(when (screen) {
                        "archive" -> "Большие дела ещё впереди"; "thoughts" -> "Место для ваших мыслей"
                        "done" -> "Пока нет выполненных задач"; "missed" -> "Нет отметок «Не выполнил»"; else -> "На этот день записей нет"
                    }, if (screen in listOf("today", "plans", "thoughts")) "Нажмите «Запись», чтобы добавить первую."
                        else "Здесь появятся записи с соответствующей отметкой.") }
                    items(entries, key = { it.id }) { task ->
                        TaskCard(task, today, state.busy, { editingId = task.id; model.clearError() },
                            { movingId = task.id }, { model.update(task.id, it) })
                    }
                    if (screen == "today") {
                        val overdue = active.filter { it.isOverdue(today) }.sortedBy { it.date }
                        if (overdue.isNotEmpty()) item { Text("Осталось с прошлых дней · ${overdue.size}",
                            style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp)) }
                        items(overdue, key = { it.id }) { task ->
                            TaskCard(task, today, state.busy, { editingId = task.id; model.clearError() },
                                { movingId = task.id }, { model.update(task.id, it) })
                        }
                    }
                }
            }
        }
    }
    active.find { it.id == movingId }?.let { task -> MoveDialog(task, today, onMove = { day ->
        movingId = null
        model.update(task.id) { it.moveTo(day) }
        screen = if (day == null) "thoughts" else if (day == today) "today" else "plans"
        day?.let { selectedText = it.toString() }
    }, onDismiss = { movingId = null }) }
    pendingRestore?.let { imported -> AlertDialog(onDismissRequest = { if (!state.busy) pendingRestore = null },
        title = { Text("Восстановить резервную копию?") },
        text = { Text("Записей в копии: ${imported.size}. Текущие записи будут заменены. Перед заменой приложение сохранит отдельную копию; её можно выгрузить в настройках.") },
        confirmButton = { TextButton(enabled = !state.busy, onClick = { model.restore(imported) {
            pendingRestore = null; message("Резервная копия восстановлена")
        } }) { Text("Восстановить") } },
        dismissButton = { TextButton(enabled = !state.busy, onClick = { pendingRestore = null }) { Text("Отмена") } }) }
    if (rules) AlertDialog(onDismissRequest = { rules = false }, title = { Text("Как считаются задачи") },
        text = { Text("Зелёный счётчик — выполненные задачи, красный — задачи с отметкой «Не выполнил». Считаются все даты.\n\nПросроченные задачи ждут вашего решения: оставить отметку на прежней дате или перенести.\n\nПри переносе или возврате в работу прежняя отметка снимается со счётчика. Мысли и записи в корзине не считаются.\n\nВ разделе «Выполнено» сохраняются только значимые цели.") },
        confirmButton = { TextButton(onClick = { rules = false }) { Text("Понятно") } })
}

@Composable
private fun EmptyState(title: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Counters(counts: TaskCounts, done: () -> Unit, missed: () -> Unit, rules: () -> Unit) {
    val dark = isSystemInDarkTheme()
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Всего по задачам", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            IconButton(onClick = rules) { Icon(Icons.Filled.Info, "Как считаются задачи") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(onClick = done, modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(
                containerColor = if (dark) Color(0xFF203D2D) else Color(0xFFE7F2E9),
                contentColor = if (dark) Color(0xFFA4DFBB) else Color(0xFF286747))) {
                Column(Modifier.padding(16.dp)) { Text(counts.done.toString(), style = MaterialTheme.typography.headlineMedium); Text("Выполнено") }
            }
            Card(onClick = missed, modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
                Column(Modifier.padding(16.dp)) { Text(counts.missed.toString(), style = MaterialTheme.typography.headlineMedium); Text("Не выполнил") }
            }
        }
    }
}

@Composable
private fun SettingsContent(notifications: Boolean, exact: Boolean, busy: Boolean, recovery: Boolean,
    onPermission: () -> Unit, onNotificationSettings: () -> Unit, onExact: () -> Unit, onAppSettings: () -> Unit,
    onExport: () -> Unit, onImport: () -> Unit, onRecovery: () -> Unit, onTrash: () -> Unit, onRules: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Напоминания", style = MaterialTheme.typography.titleMedium)
        Text(if (notifications) "Уведомления включены" else "Уведомления выключены")
        if (!notifications) Button(onClick = onPermission) { Text("Разрешить уведомления") }
        OutlinedButton(onClick = onNotificationSettings) { Text("Настройки уведомлений") }
        Text(if (exact) "Точные напоминания разрешены" else "Без разрешения Android может задерживать напоминания",
            style = MaterialTheme.typography.bodyMedium)
        if (!exact) OutlinedButton(onClick = onExact) { Text("Разрешить точные напоминания") }
        Text("На Redmi проверьте настройки фоновой работы и автозапуска приложения, если напоминания задерживаются. После принудительной остановки откройте «Мой день» снова.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onAppSettings) { Text("Открыть настройки приложения") }
        HorizontalDivider()
        Text("Мои данные", style = MaterialTheme.typography.titleMedium)
        Text("Записи хранятся только на этом телефоне. Сохраняйте резервную копию перед переустановкой или переносом на другой телефон.",
            style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = onExport, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Сохранить резервную копию") }
        OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Восстановить из файла") }
        if (recovery) OutlinedButton(onClick = onRecovery, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Сохранить копию до восстановления") }
        TextButton(onClick = onTrash) { Text("Корзина") }
        HorizontalDivider()
        TextButton(onClick = onRules) { Text("Правила задач и счётчиков") }
        Text("Мой день · 0.1.0\nЛичный блокнот без регистрации и интернета", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
