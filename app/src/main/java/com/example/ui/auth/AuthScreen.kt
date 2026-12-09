package com.example.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.normalizePhoneToE164
import com.example.data.signInWithPhoneAndPassword
import com.example.data.signUpWithPhoneAndPassword
import com.example.ui.theme.L10n
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.str
import kotlinx.coroutines.CoroutineScope

@Composable
fun AuthScreen(
    appScope: CoroutineScope = rememberCoroutineScope(),
    onAuthPending: (displayName: String, e164Phone: String, password: String) -> Unit = { _, _, _ -> },
    onAuthFailed: () -> Unit = {},
    onAuthSuccess: (displayName: String, e164Phone: String, password: String) -> Unit
) {
    val appLanguage = LocalAppLanguage.current

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Login, 1 = Sign Up
    var displayName by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var confirmPasswordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun submit() {
        errorMessage = null
        val isSignUp = selectedTab == 1
        val normalized = normalizePhoneToE164(phoneInput)
        if (normalized == null) {
            errorMessage = L10n.t(
                appLanguage,
                "Please enter a valid phone number (e.g. 017XXXXXXXX or +88017XXXXXXXX).",
                "সঠিক ফোন নম্বর লিখুন (যেমন 017XXXXXXXX বা +88017XXXXXXXX)।"
            )
            return
        }

        if (isSignUp) {
            if (displayName.trim().isEmpty()) {
                errorMessage = L10n.t(appLanguage, "Please enter your name.", "আপনার নাম লিখুন।")
                return
            }
            if (passwordInput.length < 6) {
                errorMessage = L10n.t(
                    appLanguage,
                    "Password must be at least 6 characters.",
                    "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।"
                )
                return
            }
            if (passwordInput != confirmPasswordInput) {
                errorMessage = L10n.t(appLanguage, "Passwords do not match.", "পাসওয়ার্ড দুটি মিলছে না।")
                return
            }
            isLoading = true
            onAuthPending(displayName.trim(), normalized, passwordInput)
            signUpWithPhoneAndPassword(
                displayName = displayName,
                e164Phone = normalized,
                password = passwordInput,
                confirmPassword = confirmPasswordInput,
                scope = appScope,
                onSuccess = { cleanName, e164, pwd ->
                    isLoading = false
                    onAuthSuccess(cleanName, e164, pwd)
                },
                onError = { msg ->
                    isLoading = false
                    errorMessage = msg
                    onAuthFailed()
                }
            )
        } else {
            if (passwordInput.isEmpty()) {
                errorMessage = L10n.t(appLanguage, "Please enter your password.", "আপনার পাসওয়ার্ড লিখুন।")
                return
            }
            isLoading = true
            onAuthPending("", normalized, passwordInput)
            signInWithPhoneAndPassword(
                e164Phone = normalized,
                password = passwordInput,
                scope = appScope,
                onSuccess = { e164, pwd ->
                    isLoading = false
                    onAuthSuccess("", e164, pwd)
                },
                onError = { msg ->
                    isLoading = false
                    errorMessage = msg
                    onAuthFailed()
                }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .systemBarsPadding()
            .imePadding()
            .padding(22.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(28.dp)
                ),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_mew_logo),
                    contentDescription = "Mew Chat Logo",
                    modifier = Modifier
                        .size(92.dp)
                        .clip(RoundedCornerShape(24.dp)),
                    contentScale = ContentScale.Crop
                )

                Text(
                    text = stringResource(id = R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = str("End-to-End Encrypted Messenger", "এন্ড-টু-এন্ড এনক্রিপ্টেড মেসেঞ্জার"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                TabRow(
                    selectedTabIndex = selectedTab,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            errorMessage = null
                        },
                        text = { Text(str("Login", "লগইন")) },
                        modifier = Modifier.testTag("auth_tab_login")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            errorMessage = null
                        },
                        text = { Text(str("Sign Up", "সাইন আপ")) },
                        modifier = Modifier.testTag("auth_tab_signup")
                    )
                }

                AnimatedVisibility(visible = selectedTab == 1) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { if (it.length <= 30) displayName = it },
                        label = { Text(str("Name", "নাম")) },
                        placeholder = { Text(str("Enter your name", "আপনার নাম লিখুন")) },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_name_input")
                    )
                }

                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { if (it.length <= 20) phoneInput = it },
                    label = { Text(str("Phone number", "ফোন নম্বর")) },
                    placeholder = { Text("017XXXXXXXX or +880...") },
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Next
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_phone_input")
                )

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = { if (it.length <= 64) passwordInput = it },
                    label = { Text(str("Password", "পাসওয়ার্ড")) },
                    placeholder = {
                        Text(
                            if (selectedTab == 1) str("At least 6 characters", "কমপক্ষে ৬ অক্ষর")
                            else str("Enter password", "পাসওয়ার্ড লিখুন")
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password"
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (selectedTab == 1) ImeAction.Next else ImeAction.Done
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_password_input")
                )

                AnimatedVisibility(visible = selectedTab == 1) {
                    OutlinedTextField(
                        value = confirmPasswordInput,
                        onValueChange = { if (it.length <= 64) confirmPasswordInput = it },
                        label = { Text(str("Confirm password", "পাসওয়ার্ড নিশ্চিত করুন")) },
                        placeholder = { Text(str("Re-enter password", "আবার পাসওয়ার্ড লিখুন")) },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { confirmPasswordVisible = !confirmPasswordVisible }) {
                                Icon(
                                    imageVector = if (confirmPasswordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (confirmPasswordVisible) "Hide password" else "Show password"
                                )
                            }
                        },
                        visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_confirm_password_input")
                    )
                }

                Button(
                    onClick = { submit() },
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("auth_submit_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    )
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Text(
                            text = if (selectedTab == 1) str("Sign Up", "সাইন আপ করুন") else str("Login", "লগইন করুন"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
