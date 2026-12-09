package com.example.ui.lock

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.data.LocalPreferencesRepository
import com.example.ui.theme.L10n
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.str
import kotlinx.coroutines.launch

enum class LockMode {
    UNLOCK,
    CREATE,
    VERIFY_TO_DISABLE,
    VERIFY_TO_CHANGE
}

@Composable
fun AppLockOverlay(
    mode: LockMode,
    biometricEnabled: Boolean,
    prefsRepo: LocalPreferencesRepository,
    onSuccess: () -> Unit,
    onCancel: (() -> Unit)? = null,
    onForgotResetSignOut: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appLanguage = LocalAppLanguage.current

    var buffer by remember(mode) { mutableStateOf("") }
    var firstPin by remember(mode) { mutableStateOf("") }
    var confirming by remember(mode) { mutableStateOf(false) }
    var errorMsg by remember(mode) { mutableStateOf("") }

    val title = when (mode) {
        LockMode.CREATE -> if (confirming) {
            str("Confirm your 4-digit PIN", "আপনার ৪ সংখ্যার পিন নিশ্চিত করুন")
        } else {
            str("Create a 4-digit PIN", "৪ সংখ্যার পিন তৈরি করুন")
        }
        LockMode.VERIFY_TO_DISABLE -> str("Enter current PIN to disable", "লক বন্ধ করতে বর্তমান পিন দিন")
        LockMode.VERIFY_TO_CHANGE -> str("Enter current PIN", "বর্তমান পিন দিন")
        LockMode.UNLOCK -> str("Unlock Mew Chat", "Mew Chat আনলক করুন")
    }

    fun triggerBiometric() {
        val activity = context as? FragmentActivity ?: return
        val bm = BiometricManager.from(activity)
        val canAuth = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) return

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
            }
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Mew Chat")
            .setSubtitle("Verify your fingerprint or face")
            .setNegativeButtonText("Use PIN")
            .build()
        prompt.authenticate(promptInfo)
    }

    LaunchedEffect(mode, biometricEnabled) {
        if (mode == LockMode.UNLOCK && biometricEnabled) {
            triggerBiometric()
        }
    }

    fun onKey(key: String) {
        errorMsg = ""
        if (key == "DEL") {
            if (buffer.isNotEmpty()) buffer = buffer.dropLast(1)
            return
        }
        if (buffer.length >= 4) return
        buffer += key
        if (buffer.length < 4) return

        val entered = buffer
        buffer = ""

        scope.launch {
            when (mode) {
                LockMode.CREATE -> {
                    if (!confirming) {
                        firstPin = entered
                        confirming = true
                    } else if (entered == firstPin) {
                        prefsRepo.setPin(entered)
                        onSuccess()
                    } else {
                        confirming = false
                        firstPin = ""
                        errorMsg = L10n.t(appLanguage, "PINs didn't match. Try again.", "পিন দুটি মেলেনি। আবার চেষ্টা করুন।")
                    }
                }
                LockMode.UNLOCK, LockMode.VERIFY_TO_DISABLE, LockMode.VERIFY_TO_CHANGE -> {
                    if (prefsRepo.verifyPin(entered)) {
                        onSuccess()
                    } else {
                        errorMsg = L10n.t(appLanguage, "Wrong PIN", "ভুল পিন")
                    }
                }
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (onCancel != null) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .testTag("lock_cancel_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel")
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_mew_logo),
                    contentDescription = "Mew Chat",
                    modifier = Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(18.dp)),
                    contentScale = ContentScale.Crop
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(18.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(4) { idx ->
                        val filled = idx < buffer.length
                        Box(
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                                )
                                .border(
                                    2.dp,
                                    if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    CircleShape
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorMsg,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.height(22.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf(
                        if (mode == LockMode.UNLOCK && biometricEnabled) "BIO" else "",
                        "0",
                        "DEL"
                    )
                )
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            row.forEach { item ->
                                when (item) {
                                    "" -> Spacer(modifier = Modifier.size(72.dp))
                                    "BIO" -> Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .clickable { triggerBiometric() }
                                            .testTag("lock_biometric_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Fingerprint,
                                            contentDescription = "Unlock with biometric",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                    "DEL" -> Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surface)
                                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                            .clickable { onKey("DEL") }
                                            .testTag("lock_backspace_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.Backspace,
                                            contentDescription = "Delete digit"
                                        )
                                    }
                                    else -> Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surface)
                                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                            .clickable { onKey(item) }
                                            .testTag("lock_key_$item"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = item,
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (mode == LockMode.UNLOCK && onForgotResetSignOut != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(
                        onClick = {
                            scope.launch {
                                prefsRepo.clearPin()
                                onForgotResetSignOut()
                            }
                        },
                        modifier = Modifier.testTag("lock_forgot_button")
                    ) {
                        Text(str("Forgot PIN? Sign out & reset", "পিন ভুলে গেছেন? সাইন আউট ও রিসেট"))
                    }
                }
            }
        }
    }
}
