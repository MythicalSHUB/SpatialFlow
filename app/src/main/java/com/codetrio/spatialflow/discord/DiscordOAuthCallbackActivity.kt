package com.codetrio.spatialflow.discord

import android.app.Activity
import android.content.Intent
import android.os.Bundle

class DiscordOAuthCallbackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
        finish()
    }

    private fun handleIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (!DiscordOAuthRepository.isCallbackRedirect(uri.scheme, uri.host, uri.path)) {
            return
        }
        DiscordAuthCoordinator.emit(uri)
        DiscordOAuthRepository.completeFromRedirectAsync(applicationContext, uri)
    }
}
