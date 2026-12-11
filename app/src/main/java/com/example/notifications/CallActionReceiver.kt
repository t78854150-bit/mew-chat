package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.CallRepository
import com.example.firebase.ensureFirebaseInitialized
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val callId = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ID).orEmpty()
        val action = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ACTION).orEmpty()
        if (callId.isBlank()) return

        val appCtx = context.applicationContext
        NotificationHelper.cancelCallNotification(appCtx, callId)
        if (action != NotificationHelper.CALL_ACTION_DECLINE) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching { ensureFirebaseInitialized(appCtx) }
                if (Firebase.auth.currentUser != null) {
                    CallRepository(appCtx).declineCall(callId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
