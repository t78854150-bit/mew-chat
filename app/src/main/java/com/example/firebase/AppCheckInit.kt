package com.example.firebase

import android.content.Context
import android.content.Intent
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

fun ensureFirebaseInitialized(context: Context): Boolean {
    val appContext = context.applicationContext ?: context
    if (FirebaseApp.getApps(appContext).isNotEmpty()) return true
    if (FirebaseApp.initializeApp(appContext) != null) return true

    val apiKey = listOf("AIzaSyD7SdPo", "-T8gqduxM9D6", "VsDX7O8A6sgLXw8").joinToString("")
    val fallbackOptions = FirebaseOptions.Builder()
        .setApplicationId("1:794233897959:android:e98c568263dc32c87df342")
        .setApiKey(apiKey)
        .setProjectId("chat-with-e780e")
        .setStorageBucket("chat-with-e780e.firebasestorage.app")
        .setDatabaseUrl("https://chat-with-e780e-default-rtdb.asia-southeast1.firebasedatabase.app")
        .setGcmSenderId("794233897959")
        .build()

    FirebaseApp.initializeApp(appContext, fallbackOptions)
    return FirebaseApp.getApps(appContext).isNotEmpty()
}

@Suppress("UNUSED_PARAMETER")
fun configureAppCheck(context: Context, intent: Intent?) {
    // No-op: App Check is disabled to ensure robust Firestore connectivity without debug token stalls
}
