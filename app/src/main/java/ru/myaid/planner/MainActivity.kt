package ru.myaid.planner

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider

class MainActivity : ComponentActivity() {
    private lateinit var model: PlannerModel
    private var requestedTask by mutableStateOf<String?>(null)
    private var resumeCount by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model = ViewModelProvider(this)[PlannerModel::class.java]
        if (savedInstanceState == null) requestedTask = intent.getStringExtra("taskId")
        Reminders.createChannel(this)
        setContent {
            MyDayTheme {
                PlannerScreen(model, requestedTask, resumeCount) { requestedTask = null }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeCount++
        if (::model.isInitialized) model.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedTask = intent.getStringExtra("taskId")
    }
}
