package dev.suriya.synccore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSec: Long,
    val intervalSec: Long,
)

@Serializable
data class Tokens(
    val accessToken: String,
    val refreshToken: String? = null,
    /** Epoch millis when [accessToken] expires; null if it doesn't. */
    val accessExpiresAt: Long? = null,
    val refreshExpiresAt: Long? = null,
)

sealed interface PollResult {
    data class Approved(val tokens: Tokens) : PollResult
    data class Pending(val intervalSec: Long) : PollResult
    data class SlowDown(val intervalSec: Long) : PollResult
    data object Expired : PollResult
    data object Denied : PollResult
    data class Failed(val message: String) : PollResult
}

sealed interface RefreshResult {
    data class Renewed(val tokens: Tokens) : RefreshResult
    /** `bad_refresh_token`: only signing in again helps. */
    data object SignInNeeded : RefreshResult
}

/** GitHub device flow against Noty's OAuth App (SPEC 2.1), mirroring Noty's `github_auth.rs`. */
class DeviceFlow(
    private val clientId: String,
    private val client: OkHttpClient = GitHubHttp.defaultClient(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val SCOPES = "repo,read:user"
        private const val DEVICE_CODE_URL = "https://github.com/login/device/code"
        private const val TOKEN_URL = "https://github.com/login/oauth/access_token"
    }

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun postForm(url: String, form: Map<String, String>): JsonObject = withContext(Dispatchers.IO) {
        val body = FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        val request = Request.Builder().url(url).post(body)
            .header("Accept", "application/json")
            .header("User-Agent", SyncCore.userAgent)
            .build()
        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            if (!resp.isSuccessful && parsed?.get("error") == null) {
                throw IOException("GitHub returned HTTP ${resp.code}")
            }
            parsed ?: throw IOException("GitHub sent a response that couldn't be read")
        }
    }

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }
    private fun JsonObject.num(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull

    suspend fun start(): DeviceCode {
        val o = postForm(DEVICE_CODE_URL, mapOf("client_id" to clientId, "scope" to SCOPES))
        o.text("error")?.let { throw IOException(o.text("error_description") ?: it) }
        return DeviceCode(
            deviceCode = o.text("device_code") ?: throw IOException("GitHub's sign-in response was missing the device code"),
            userCode = o.text("user_code") ?: throw IOException("GitHub's sign-in response was missing the code"),
            verificationUri = o.text("verification_uri") ?: "https://github.com/login/device",
            expiresInSec = o.num("expires_in") ?: 900,
            intervalSec = o.num("interval") ?: 5,
        )
    }

    suspend fun poll(deviceCode: String): PollResult {
        val o = postForm(
            TOKEN_URL,
            mapOf(
                "client_id" to clientId,
                "device_code" to deviceCode,
                "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
            ),
        )
        o.text("access_token")?.let { return PollResult.Approved(tokensFrom(o, it)) }
        val interval = o.num("interval")
        return when (val err = o.text("error")) {
            "authorization_pending" -> PollResult.Pending(interval ?: 5)
            "slow_down" -> PollResult.SlowDown(interval ?: 10)
            "expired_token" -> PollResult.Expired
            "access_denied" -> PollResult.Denied
            null -> PollResult.Failed("Unexpected response from GitHub")
            else -> PollResult.Failed(o.text("error_description") ?: err)
        }
    }

    /** Exchanges a refresh token for a new pair. Throws [IOException] for network/server problems. */
    suspend fun refresh(refreshToken: String): RefreshResult {
        val o = postForm(
            TOKEN_URL,
            mapOf("client_id" to clientId, "grant_type" to "refresh_token", "refresh_token" to refreshToken.trim()),
        )
        o.text("access_token")?.let { return RefreshResult.Renewed(tokensFrom(o, it)) }
        return when (val err = o.text("error")) {
            "bad_refresh_token", "unauthorized" -> RefreshResult.SignInNeeded
            null -> throw IOException("GitHub sent an unexpected answer while renewing the sign-in")
            else -> throw IOException("GitHub couldn't renew the sign-in ($err)")
        }
    }

    private fun tokensFrom(o: JsonObject, access: String): Tokens {
        val t = now()
        return Tokens(
            accessToken = access,
            refreshToken = o.text("refresh_token"),
            accessExpiresAt = o.num("expires_in")?.let { t + it * 1000 },
            refreshExpiresAt = o.num("refresh_token_expires_in")?.let { t + it * 1000 },
        )
    }

    /** `GET /user` → login. */
    suspend fun fetchLogin(accessToken: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("${GitHubHttp.API}/user")
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", GitHubHttp.JSON_ACCEPT)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", SyncCore.userAgent)
            .build()
        client.newCall(request).execute().use { resp ->
            if (resp.code == 401) throw AuthRequiredException()
            if (!resp.isSuccessful) throw IOException("Couldn't read your GitHub account (HTTP ${resp.code})")
            json.parseToJsonElement(resp.body!!.string()).jsonObject["login"]!!.jsonPrimitive.content
        }
    }
}
