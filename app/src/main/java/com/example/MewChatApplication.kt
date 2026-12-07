package com.example

import android.app.Application
import com.example.firebase.configureAppCheck
import com.example.firebase.ensureFirebaseInitialized

class MewChatApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching {
            ensureFirebaseInitialized(this)
            configureAppCheck(this, null)
        }
    }
}
