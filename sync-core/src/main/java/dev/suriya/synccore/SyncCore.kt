package dev.suriya.synccore

/** Per-app settings for the shared sync code. Set once in `Application.onCreate`. */
object SyncCore {
    /** Sent as `User-Agent` on every GitHub request. */
    @Volatile var userAgent: String = "Noetic"

    /** Used in messages shown to the user. */
    @Volatile var appName: String = "the app"
}

/** Where the signed-in account's login is kept (the app's settings store). */
interface LoginStore {
    suspend fun setLogin(login: String?)
}
