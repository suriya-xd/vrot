package dev.suriya.synccore

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Holds the GitHub sign-in. Hands out a valid access token, refreshing it shortly before
 * `expires_in` runs out, as Noty does. A rejected refresh clears the sign-in.
 */
class AuthManager(
    private val tokens: TokenStore,
    private val logins: LoginStore,
    val deviceFlow: DeviceFlow,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    val signedIn: Flow<Boolean> = tokens.hasTokens

    suspend fun isSignedIn(): Boolean = tokens.load() != null

    /** A token that is good for at least a few more minutes. Throws [AuthRequiredException]. */
    suspend fun accessToken(): String = mutex.withLock {
        val current = tokens.load() ?: throw AuthRequiredException()
        val expiresAt = current.accessExpiresAt
        if (expiresAt == null || now() < expiresAt - REFRESH_MARGIN_MS) return current.accessToken
        val refresh = current.refreshToken ?: throw AuthRequiredException()
        when (val result = deviceFlow.refresh(refresh)) {
            is RefreshResult.Renewed -> {
                // Both old tokens stop working once this succeeds, so keep the new pair.
                val renewed = result.tokens.copy(refreshToken = result.tokens.refreshToken ?: refresh)
                tokens.save(renewed)
                renewed.accessToken
            }
            RefreshResult.SignInNeeded -> {
                tokens.clear()
                throw AuthRequiredException()
            }
        }
    }

    /** Stores a fresh sign-in and the account's login. */
    suspend fun completeSignIn(newTokens: Tokens): String {
        val login = deviceFlow.fetchLogin(newTokens.accessToken)
        tokens.save(newTokens)
        logins.setLogin(login)
        return login
    }

    suspend fun signOut() {
        tokens.clear()
        logins.setLogin(null)
    }

    private companion object {
        const val REFRESH_MARGIN_MS = 5 * 60 * 1000L
    }
}
