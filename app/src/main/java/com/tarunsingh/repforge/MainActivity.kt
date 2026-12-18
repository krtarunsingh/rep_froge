package com.tarunsingh.repforge

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tarunsingh.repforge.data.*
import com.tarunsingh.repforge.model.*
import com.tarunsingh.repforge.ui.*
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model: RepForgeModel = viewModel()
            val settings by model.settings.collectAsStateWithLifecycle()
            val dark = settings.theme == "Dark" || settings.theme == "System" && isSystemInDarkTheme()
            androidx.compose.runtime.SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            ForgeTheme(dark) { RepForge(model, settings) }
        }
    }
}

class RepForgeModel(app: Application) : AndroidViewModel(app) {
    val store = TrainingStore(app)
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val state = store.state.stateIn(viewModelScope, SharingStarted.Eagerly, TrainingState())
    private val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val notices = messages.asSharedFlow()

    init {
        run { store.initialize() }
        viewModelScope.launch {
            combine(state.map { it.profile to it.ready }.distinctUntilChanged(), settings) { (profile, ready), prefs ->
                if (ready) ReminderReceiver.schedule(app, profile, prefs)
            }.collect()
        }
    }

    fun run(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                messages.emit(failure.message ?: "RepForge could not save the change.")
            }
        }
    }

    fun notice(message: String) { messages.tryEmit(message) }
    fun setting(change: (Settings) -> Settings) = run { store.saveSettings(change) }
    fun plan(plan: Plan) = run { store.savePlan(plan) }
    fun start(plan: Plan, open: () -> Unit) = run {
        store.start(plan, settings.value, LocalDate.now(), System.currentTimeMillis())
        state.first { it.active != null }
        open()
    }
    fun session(id: String, change: (Session) -> Session) = run { store.changeSession(id, transform = change) }
    fun editHistory(id: String, change: (Session) -> Session) = run { store.changeSession(id, finished = true, transform = change) }
}

