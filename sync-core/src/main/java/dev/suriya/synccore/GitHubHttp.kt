package dev.suriya.synccore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Turns low-level network failures into a sentence a person can act on. */
fun friendlyNetworkMessage(e: Throwable): String = when (e) {
    is java.net.UnknownHostException ->
        "Couldn't reach GitHub. Check that the phone is online and that ${SyncCore.appName} is allowed to use the network (app settings, VPN or firewall apps, Private DNS)."
    is java.net.SocketTimeoutException, is java.net.ConnectException ->
        "GitHub didn't answer in time. Check the connection and try again."
    is javax.net.ssl.SSLException -> "A secure connection to GitHub couldn't be made. Check the phone's date and time, then try again."
    else -> e.message ?: "Something went wrong while talking to GitHub."
}

/** A GitHub API reply that isn't a success. */
open class GitHubException(val status: Int, message: String) : IOException(message)

/** 401, or the token couldn't be refreshed: the user must sign in again. */
class AuthRequiredException(message: String = "Sign in needed") : IOException(message)

data class HttpReply(val status: Int, val body: String)

/**
 * The one HTTP client for api.github.com. Every request sends the headers from SPEC 2.1.
 * [token] supplies a valid access token, refreshing it first when needed.
 */
class GitHubHttp(
    private val token: suspend () -> String,
    val client: OkHttpClient = defaultClient(),
) {
    companion object {
        const val API = "https://api.github.com"
        const val JSON_ACCEPT = "application/vnd.github+json"
        const val RAW_ACCEPT = "application/vnd.github.raw+json"
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        /** One shared client, so connections and the DNS fallback are reused. */
        private val shared: OkHttpClient by lazy {
            val base = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
            base.newBuilder().dns(FallbackDns(base)).build()
        }

        fun defaultClient(): OkHttpClient = shared

    }

    suspend fun send(
        method: String,
        url: HttpUrl,
        body: JsonElement? = null,
        accept: String = JSON_ACCEPT,
    ): HttpReply {
        val bearer = token()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearer")
            .header("Accept", accept)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", SyncCore.userAgent)
            .method(method, body?.toString()?.toRequestBody(JSON_TYPE) ?: if (method == "GET") null else ByteArray(0).toRequestBody(null))
            .build()
        val reply = withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { HttpReply(it.code, it.body?.string().orEmpty()) }
        }
        if (reply.status == 401) throw AuthRequiredException()
        return reply
    }

    /** Throws for anything that isn't 2xx, with GitHub's message when it sent one. */
    fun HttpReply.ok(what: String): String {
        if (status in 200..299) return body
        throw GitHubException(status, "$what failed (HTTP $status)${messageOf(body)?.let { ": $it" } ?: ""}")
    }

    private fun messageOf(body: String): String? =
        Regex("\"message\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1)
}
