package com.stepwise.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.account.AccountManager
import com.stepwise.app.data.account.UserAccount
import com.stepwise.app.data.settings.AppSettings
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.reminder.VoiceAlarm
import com.stepwise.app.reminder.WaterReminderController
import com.stepwise.app.security.AppRestart
import com.stepwise.app.ui.MainScaffold
import com.stepwise.app.ui.auth.LockScreen
import com.stepwise.app.ui.auth.LoginScreen
import com.stepwise.app.ui.onboarding.OnboardingScreen
import com.stepwise.app.ui.theme.StepWiseTheme
import com.stepwise.app.ui.water.WaterReminderDialog
import com.stepwise.app.widget.StepWiseWidget
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: android.content.Context,
    settingsRepository: SettingsRepository,
    val accounts: AccountManager,
    private val repository: StepWiseRepository,
) : ViewModel() {
    val activeUser: StateFlow<UserAccount?> = accounts.activeUser
    val settings: StateFlow<AppSettings?> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _locked = MutableStateFlow(accounts.activeUser.value?.lockEnabled == true)
    val locked: StateFlow<Boolean> = _locked

    val showWaterReminder = MutableStateFlow(false)
    val openWorkout = MutableStateFlow(false)

    private var stoppedAt = 0L

    fun onAppStopped() {
        stoppedAt = SystemClock.elapsedRealtime()
    }

    /** Locks again when the app comes back after more than a minute away. */
    fun onAppStarted() {
        val user = accounts.activeUser.value ?: return
        if (user.lockEnabled && stoppedAt > 0 && SystemClock.elapsedRealtime() - stoppedAt > LOCK_AFTER_MS) {
            _locked.value = true
        }
    }

    fun unlock() {
        _locked.value = false
    }

    fun drinkFromReminder() = viewModelScope.launch {
        WaterReminderController.drank(context)
        StepWiseWidget.refresh(context)
    }

    fun skipFromReminder() = viewModelScope.launch { WaterReminderController.skip(context) }

    companion object {
        private const val LOCK_AFTER_MS = 60_000L
    }
}

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            val user by viewModel.activeUser.collectAsStateWithLifecycle()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val locked by viewModel.locked.collectAsStateWithLifecycle()
            val showWater by viewModel.showWaterReminder.collectAsStateWithLifecycle()
            val openWorkout by viewModel.openWorkout.collectAsStateWithLifecycle()
            val u = user
            val s = settings
            StepWiseTheme(
                themeMode = s?.themeMode ?: "system",
                dynamicColor = s?.dynamicColor ?: true,
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when {
                        u == null -> LoginScreen(viewModel.accounts)
                        locked -> LockScreen(
                            user = u,
                            onUnlocked = { viewModel.unlock() },
                            onSwitchUser = {
                                viewModel.accounts.signOut()
                                AppRestart.restart(this@MainActivity)
                            },
                        )
                        s == null -> Box(Modifier.fillMaxSize())
                        !s.onboarded -> OnboardingScreen(userName = u.firstName)
                        else -> {
                            MainScaffold(
                                openWorkout = openWorkout,
                                onWorkoutOpened = { viewModel.openWorkout.value = false },
                            )
                            if (showWater) {
                                WaterReminderDialog(
                                    onDrink = { viewModel.drinkFromReminder() },
                                    onSkip = {
                                        viewModel.skipFromReminder()
                                        viewModel.showWaterReminder.value = false
                                    },
                                    onDismiss = { viewModel.showWaterReminder.value = false },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        // Opening the app counts as answering: Droppy stops talking.
        VoiceAlarm.stop()
        viewModel.onAppStarted()
    }

    /** Any button press while the app is open silences the voice. The key still does its normal job. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) VoiceAlarm.stop()
        return super.dispatchKeyEvent(event)
    }

    /** So does touching the screen anywhere in the app. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) VoiceAlarm.stop()
        return super.dispatchTouchEvent(ev)
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppStopped()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_WATER_REMINDER, false) == true) {
            VoiceAlarm.stop()
            viewModel.showWaterReminder.value = true
            intent.removeExtra(EXTRA_WATER_REMINDER)
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_WORKOUT, false) == true) {
            viewModel.openWorkout.value = true
            intent.removeExtra(EXTRA_OPEN_WORKOUT)
        }
    }

    companion object {
        const val EXTRA_WATER_REMINDER = "open_water_reminder"
        const val EXTRA_OPEN_WORKOUT = "open_workout"
    }
}
