package com.vedantinvest.app

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

/**
 * Connects to the same Firebase project as the website (vedant-investment), so the app and
 * the website share one database, one set of files and one set of staff accounts.
 */
class VedantApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(this, firebaseOptions)
        }
    }

    companion object {
        // The website's public Firebase settings (src/config/firebase.ts). They identify the
        // project; access is controlled by firestore.rules and storage.rules, not by these.
        // Once an Android app is registered in the Firebase console, its own app ID can
        // replace applicationId here (see README).
        val firebaseOptions: FirebaseOptions = FirebaseOptions.Builder()
            .setApiKey("AIzaSyD_CQhbTFruOu5wArv7IpTBplIaVycT06M")
            .setApplicationId("1:988658699111:web:34908f9351fbd96aa83dc2")
            .setProjectId("vedant-investment")
            .setStorageBucket("vedant-investment.firebasestorage.app")
            .setGcmSenderId("988658699111")
            .build()
    }
}
