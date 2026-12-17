package com.suriya.wellness.reports

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.suriya.synccore.LoginStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Why uploads are paused or retrying. */
enum class ReportProblem { SIGN_IN_NEEDED, WORKSPACE_MISSING, UPDATE_NEEDED, REPO_PUBLIC, USAGE_ACCESS, RETRYING }

/** The optional GitHub reports feature. Off until the owner turns it on in Settings. */
data class ReportsState(
    val enabled: Boolean = false,
    /** GitHub login of the signed-in account (the notes repository's owner). */
    val login: String? = null,
    /** The notes workspace (branch), locked once chosen. */
    val workspace: String? = null,
    /** First day to report: the last full day when reports were turned on. */
    val from: LocalDate? = null,
    /** Last day whose report is in the workspace. */
    val uploadedThrough: LocalDate? = null,
    val problem: ReportProblem? = null,
    val problemDetail: String? = null,
    val lastSyncAt: Long? = null,
)

@Singleton
class ReportsStore @Inject constructor(
    private val store: DataStore<Preferences>,
) : LoginStore, WorkspaceSettings {
    val state: Flow<ReportsState> = store.data.map { p ->
        ReportsState(
            enabled = p[ENABLED] ?: false,
            login = p[LOGIN],
            workspace = p[WORKSPACE],
            from = p[FROM].toDate(),
            uploadedThrough = p[UPLOADED_THROUGH].toDate(),
            problem = p[PROBLEM]?.let { name -> ReportProblem.entries.firstOrNull { it.name == name } },
            problemDetail = p[PROBLEM_DETAIL],
            lastSyncAt = p[LAST_SYNC],
        )
    }

    suspend fun current(): ReportsState = state.first()

    suspend fun isEnabled(): Boolean = current().enabled

    /** Turning on starts with the last full day; turning on again later resumes where it stopped. */
    suspend fun setEnabled(on: Boolean, today: LocalDate) {
        store.edit { p ->
            p[ENABLED] = on
            if (on && p[FROM] == null) p[FROM] = today.minusDays(1).toString()
        }
    }

    suspend fun setUploadedThrough(date: LocalDate) = store.edit { it[UPLOADED_THROUGH] = date.toString() }

    suspend fun setProblem(problem: ReportProblem, detail: String? = null) = store.edit { p ->
        p[PROBLEM] = problem.name
        if (detail != null) p[PROBLEM_DETAIL] = detail else p.remove(PROBLEM_DETAIL)
    }

    suspend fun clearProblem() = store.edit { p ->
        p.remove(PROBLEM)
        p.remove(PROBLEM_DETAIL)
    }

    suspend fun synced(at: Long) = store.edit { p ->
        p[LAST_SYNC] = at
        p.remove(PROBLEM)
        p.remove(PROBLEM_DETAIL)
    }

    override suspend fun setLogin(login: String?) {
        store.edit { p -> if (login != null) p[LOGIN] = login else p.remove(LOGIN) }
    }

    override suspend fun login(): String? = current().login

    override suspend fun workspace(): String? = current().workspace

    /** Never changed afterwards; signing out keeps it. */
    override suspend fun lockWorkspace(branch: String) {
        store.edit { p -> if (p[WORKSPACE] == null) p[WORKSPACE] = branch }
    }

    private fun String?.toDate(): LocalDate? = this?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private companion object {
        val ENABLED = booleanPreferencesKey("reportsEnabled")
        val LOGIN = stringPreferencesKey("reportsGithubLogin")
        val WORKSPACE = stringPreferencesKey("reportsWorkspace")
        val FROM = stringPreferencesKey("reportsFrom")
        val UPLOADED_THROUGH = stringPreferencesKey("reportsUploadedThrough")
        val PROBLEM = stringPreferencesKey("reportsProblem")
        val PROBLEM_DETAIL = stringPreferencesKey("reportsProblemDetail")
        val LAST_SYNC = longPreferencesKey("reportsLastSyncAt")
    }
}
