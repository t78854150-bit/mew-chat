package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.firebase.configureAppCheck
import com.example.notifications.NotificationHelper
import com.example.ui.navigation.MewChatApp

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)

        setContent {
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
                lockRequiredTrigger = lockTrigger
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        NotificationHelper.cancelChatNotification(this)
    }
}
