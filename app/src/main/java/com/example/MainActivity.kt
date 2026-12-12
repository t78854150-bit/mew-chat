package com.example

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.firebase.configureAppCheck
import com.example.notifications.NotificationHelper
import com.example.ui.navigation.MewChatApp
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.MewChatTheme

private const val CRASH_PREFS = "mew_crash_diag"
private const val CRASH_TRACE_KEY = "last_crash_trace"

private class MewUncaughtHandler(
    private val appContext: Context,
    private val delegate: Thread.UncaughtExceptionHandler?
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        runCatching {
            val summary = buildString {
                appendLine("${throwable::class.java.simpleName}: ${throwable.message}")
                appendLine()
                append(throwable.stackTraceToString().take(1800))
            }
            appContext.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(CRASH_TRACE_KEY, summary)
                .commit()
        }
        delegate?.uncaughtException(thread, throwable)
    }
}

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        val currentHandler = Thread.getDefaultUncaughtExceptionHandler()
        if (currentHandler !is MewUncaughtHandler) {
            Thread.setDefaultUncaughtExceptionHandler(
                MewUncaughtHandler(applicationContext, currentHandler)
            )
        }

        super.onCreate(savedInstanceState)
        handleSendIntent(intent)
        runCatching { configureAppCheck(this, intent) }
        runCatching { enableEdgeToEdge() }
        runCatching { NotificationHelper.ensureChannels(this) }

        val crashPrefs = getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
        val previousCrash = crashPrefs.getString(CRASH_TRACE_KEY, null)

        setContent {
            var crashReport by remember { mutableStateOf(previousCrash) }

            if (!crashReport.isNullOrBlank()) {
                MewChatTheme(appTheme = AppThemeStyle.DARK) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .systemBarsPadding()
                            .padding(20.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "App Crash Report",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Please screenshot this message if the app keeps closing:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = crashReport.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                crashPrefs.edit().remove(CRASH_TRACE_KEY).apply()
                                crashReport = null
                            }
                        ) {
                            Text("Continue")
                        }
                    }
                }
                return@setContent
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            var isForeground by remember { mutableStateOf(true) }
            var backgroundedAtMs by remember { mutableLongStateOf(0L) }
            var lockTrigger by remember { mutableLongStateOf(0L) }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> {
                            isForeground = true
                            val awayMs = if (backgroundedAtMs > 0L) {
                                System.currentTimeMillis() - backgroundedAtMs
                            } else 0L
                            if (awayMs >= 30_000L) {
                                lockTrigger = System.currentTimeMillis()
                            }
                            backgroundedAtMs = 0L
                        }

                        Lifecycle.Event.ON_STOP -> {
                            isForeground = false
                            backgroundedAtMs = System.currentTimeMillis()
                        }

                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            MewChatApp(
                isForeground = isForeground,
                lockRequiredTrigger = lockTrigger,
                onCallActiveStateChanged = { hasCall ->
                    updateCallWakeFlags(hasCall)
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSendIntent(intent)
        runCatching { NotificationHelper.cancelChatNotification(this) }
    }

    private fun updateCallWakeFlags(active: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(active)
            setTurnScreenOn(active)
        } else {
            @Suppress("DEPRECATION")
            if (active) {
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            } else {
                window.clearFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            }
        }
        if (active) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun handleSendIntent(intent: Intent?) {
        val notifCallId = intent?.getStringExtra(NotificationHelper.EXTRA_CALL_ID)
        val notifCallAction = intent?.getStringExtra(NotificationHelper.EXTRA_CALL_ACTION)
        if (!notifCallId.isNullOrBlank()) {
            updateCallWakeFlags(true)
            if (!notifCallAction.isNullOrBlank()) {
                runCatching { com.example.notifications.IncomingCallService.stop(this, notifCallId) }
                com.example.data.SharedIntentHandler.emitCallAction(notifCallId, notifCallAction)
            } else {
                com.example.data.SharedIntentHandler.emitIncomingCall(notifCallId)
            }
        }
        val notifRoomId = intent?.getStringExtra(NotificationHelper.EXTRA_ROOM_ID)
        if (!notifRoomId.isNullOrBlank() && notifCallId.isNullOrBlank()) {
            com.example.data.SharedIntentHandler.emitOpenRoom(notifRoomId)
        }
        if (intent?.action == Intent.ACTION_SEND &&
            (intent.type?.startsWith("text/") == true || intent.hasExtra(Intent.EXTRA_TEXT))
        ) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
                ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }
            if (!sharedText.isNullOrBlank()) {
                com.example.data.SharedIntentHandler.emitShare(sharedText)
            }
        }
    }
}
