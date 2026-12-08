package ru.myaid.planner

import java.time.LocalTime

data class GoalTemplate(val title: String, val note: String, val time: LocalTime?, val significant: Boolean) {
    val key get() = title.trim().lowercase()

    init {
        require(title.isNotBlank() && title.length <= 250) { "Некорректное название сохранённой цели" }
        require(note.length <= 50_000) { "Слишком длинные подробности цели" }
    }
}
