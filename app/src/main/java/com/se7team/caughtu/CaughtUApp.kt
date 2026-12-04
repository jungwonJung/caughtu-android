package com.se7team.caughtu

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore

class CaughtUApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.USE_EMULATORS) { // before any other Firebase call
            // 10.0.2.2 = the host machine as seen from the Android emulator.
            Firebase.auth.useEmulator(EMULATOR_HOST, 9099)
            Firebase.firestore.useEmulator(EMULATOR_HOST, 8080)
        }
    }

    private companion object {
        const val EMULATOR_HOST = "10.0.2.2"
    }
}
