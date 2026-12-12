package com.example.notifications

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.data.CallRepository
import com.example.data.CallSession
import com.example.data.CallStatus
import com.example.data.CallType
import com.example.firebase.ensureFirebaseInitialized
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class IncomingCallService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ringtone: Ringtone? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var timeoutJob: Job? = null
    private var callListener: ListenerRegistration? = null
    private var currentCallId: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action.orEmpty()
        val callId = intent?.getStringExtra(EXTRA_CALL_ID).orEmpty()

        if (action == ACTION_STOP) {
            if (callId.isBlank() || callId == currentCallId || currentCallId.isBlank()) {
                stopAndRelease()
            }
            return START_NOT_STICKY
        }

        if (callId.isBlank()) {
            stopAndRelease()
            return START_NOT_STICKY
        }

        val roomId = intent?.getStringExtra(EXTRA_ROOM_ID).orEmpty()
        val callerName = intent?.getStringExtra(EXTRA_CALLER_NAME).orEmpty().ifBlank { "Mew Friend" }
        val callType = CallType.fromRaw(intent?.getStringExtra(EXTRA_CALL_TYPE))

        if (currentCallId == callId && ringtone != null) {
            return START_NOT_STICKY
        }

        currentCallId = callId
        activeCallId = callId

        val notif = NotificationHelper.buildIncomingCallNotification(
            context = applicationContext,
            callId = callId,
            roomId = roomId,
            callerName = callerName,
            callType = callType,
            useSilentLiveChannel = true
        )

        val notifId = NotificationHelper.callNotificationId(callId)
        val promoted = runCatching {
            val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
            } else {
                0
            }
            ServiceCompat.startForeground(this, notifId, notif, serviceType)
            true
        }.getOrDefault(false)

        if (!promoted) {
            NotificationHelper.showIncomingCallNotification(
                context = applicationContext,
                callId = callId,
                roomId = roomId,
                callerName = callerName,
                callType = callType
            )
            stopSelf()
            return START_NOT_STICKY
        }

        // Also notify via NotificationManagerCompat so heads-up + FullScreenIntent triggers on OEM ROMs
        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(notifId, notif)
        }

        acquireWakeLock()
        startLoopingRingtoneAndVibration()
        observeCallStatusForAutoStop(callId)
        startSafetyTimeout(callId)

        return START_NOT_STICKY
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "mewchat:incoming_call_ring"
            ).apply {
                setReferenceCounted(false)
                acquire(50_000L)
            }
        }
    }

    private fun startLoopingRingtoneAndVibration() {
        stopRingtoneAndVibration()
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val rt = RingtoneManager.getRingtone(applicationContext, uri)
                if (rt != null) {
                    rt.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        rt.isLooping = true
                    }
                    rt.play()
                    ringtone = rt
                }
            }
        }

        if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
            runCatching {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                    vm.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                if (vibrator.hasVibrator()) {
                    val pattern = longArrayOf(0, 700, 900)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(pattern, 0)
                    }
                }
            }
        }
    }

    private fun stopRingtoneAndVibration() {
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.cancel()
        }
    }

    private fun observeCallStatusForAutoStop(callId: String) {
        callListener?.remove()
        serviceScope.launch {
            runCatching {
                ensureFirebaseInitialized(applicationContext)
                if (Firebase.auth.currentUser == null) return@launch
                CallRepository(applicationContext).markCallRinging(callId)
                val db = FirebaseFirestore.getInstance(
                    applicationContext.getString(R.string.firestore_database_id)
                )
                callListener = db.collection("calls").document(callId)
                    .addSnapshotListener { snap, err ->
                        if (err != null) return@addSnapshotListener
                        if (snap == null || !snap.exists()) {
                            stopAndRelease()
                            return@addSnapshotListener
                        }
                        val session = snap.toObject(CallSession::class.java)
                        if (session == null || session.resolvedStatus() != CallStatus.RINGING) {
                            stopAndRelease()
                        }
                    }
            }
        }
    }

    private fun startSafetyTimeout(callId: String) {
        timeoutJob?.cancel()
        timeoutJob = serviceScope.launch {
            delay(48_000L)
            if (currentCallId == callId) {
                stopAndRelease()
            }
        }
    }

    private fun stopAndRelease() {
        val id = currentCallId
        currentCallId = ""
        if (activeCallId == id) {
            activeCallId = ""
        }
        timeoutJob?.cancel()
        callListener?.remove()
        callListener = null
        stopRingtoneAndVibration()
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        if (id.isNotBlank()) {
            NotificationHelper.cancelCallNotification(applicationContext, id)
        }
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onDestroy() {
        val id = currentCallId
        currentCallId = ""
        if (activeCallId == id) {
            activeCallId = ""
        }
        timeoutJob?.cancel()
        callListener?.remove()
        callListener = null
        stopRingtoneAndVibration()
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "com.example.notifications.ACTION_START_RINGING"
        private const val ACTION_STOP = "com.example.notifications.ACTION_STOP_RINGING"
        private const val EXTRA_CALL_ID = "extra_call_id"
        private const val EXTRA_ROOM_ID = "extra_room_id"
        private const val EXTRA_CALLER_NAME = "extra_caller_name"
        private const val EXTRA_CALL_TYPE = "extra_call_type"

        @Volatile
        private var activeCallId: String = ""

        fun isRingingCall(callId: String): Boolean =
            callId.isNotBlank() && activeCallId == callId

        fun startRinging(
            context: Context,
            callId: String,
            roomId: String,
            callerName: String,
            callType: CallType
        ) {
            if (callId.isBlank()) return
            if (activeCallId == callId) return
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, IncomingCallService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CALL_ID, callId)
                putExtra(EXTRA_ROOM_ID, roomId)
                putExtra(EXTRA_CALLER_NAME, callerName)
                putExtra(EXTRA_CALL_TYPE, callType.name)
            }
            val started = runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
                true
            }.getOrDefault(false)
            if (!started) {
                NotificationHelper.showIncomingCallNotification(
                    context = appCtx,
                    callId = callId,
                    roomId = roomId,
                    callerName = callerName,
                    callType = callType
                )
            }
        }

        fun stop(context: Context, callId: String? = null) {
            val targetId = callId?.trim().orEmpty()
            if (targetId.isNotBlank() && activeCallId.isNotBlank() && targetId != activeCallId) {
                return
            }
            activeCallId = ""
            val appCtx = context.applicationContext
            NotificationHelper.cancelCallNotification(appCtx, targetId.ifBlank { null })
            val intent = Intent(appCtx, IncomingCallService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_CALL_ID, targetId)
            }
            runCatching {
                appCtx.startService(intent)
            }.onFailure {
                runCatching { appCtx.stopService(Intent(appCtx, IncomingCallService::class.java)) }
            }
        }
    }
}
