package com.kipu.app.navigation

import android.net.Uri
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DeepLinkResult {
    data object ConfirmEmail : DeepLinkResult
    data object InvalidOrConsumed : DeepLinkResult
}

@Singleton
class AuthDeepLinkHandler @Inject constructor() {

    private val consumedTokens = mutableSetOf<String>()

    /**
     * Parses and validates deep links according to auth-session-contract.
     * Accepted path: /auth/confirm.
     * Replays and unexpected paths are rejected.
     */
    fun handleDeepLink(uri: Uri?): DeepLinkResult {
        if (uri == null) return DeepLinkResult.InvalidOrConsumed
        return handleDeepLink(uri.toString())
    }

    @Synchronized
    fun handleDeepLink(uriString: String?): DeepLinkResult {
        if (uriString.isNullOrBlank()) return DeepLinkResult.InvalidOrConsumed
        return try {
            val javaUri = java.net.URI(uriString)
            if (javaUri.scheme != "https" || javaUri.host != "kipu.app" || javaUri.path?.trimEnd('/') != "/auth/confirm") {
                return DeepLinkResult.InvalidOrConsumed
            }
            val queryParams = javaUri.rawQuery.orEmpty().split("&").mapNotNull {
                val parts = it.split("=", limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap()
            val fragmentParams = javaUri.rawFragment.orEmpty().split("&").mapNotNull {
                val parts = it.split("=", limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap()
            val replayToken = queryParams["code"] ?: queryParams["token_hash"]
                ?: fragmentParams["access_token"]
            val replayKey = replayToken?.let { token ->
                MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
                    .joinToString("") { byte -> "%02x".format(byte) }
            }

            if (replayKey.isNullOrEmpty() || !consumedTokens.add(replayKey)) {
                DeepLinkResult.InvalidOrConsumed
            } else {
                DeepLinkResult.ConfirmEmail
            }
        } catch (_: Exception) {
            DeepLinkResult.InvalidOrConsumed
        }
    }
}
