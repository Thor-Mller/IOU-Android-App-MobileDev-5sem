package com.freaky.iou.ui

import com.freaky.iou.ui.data.Database
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)

        // Only update if a user is currently signed in
        if (FirebaseAuth.getInstance().currentUser != null) {
            serviceScope.launch {
                try {
                    Database.updateUserToken(token)
                } catch (e: Exception) {
                    // Log failure
                }
            }
        }
    }
}