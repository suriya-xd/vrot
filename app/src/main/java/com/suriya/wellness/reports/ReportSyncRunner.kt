package com.suriya.wellness.reports

import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.usage.UsageAccess
import dev.suriya.synccore.AuthManager
import dev.suriya.synccore.AuthRequiredException
import dev.suriya.synccore.FileWrite
import dev.suriya.synccore.GitHubHttp
import dev.suriya.synccore.GitHubRepoApi
import dev.suriya.synccore.UpdateNeededException
import dev.suriya.synccore.WorkspaceMissingException
import dev.suriya.synccore.friendlyNetworkMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Uploads a report for each finished day not yet in the workspace, as `vrot/DD-Month-YY.md`.
 * Reports are written once (create-only): a day is only reported after it ends, so its numbers
 * are final, and an edit the owner makes to the note in Noty is never overwritten.
 */
@Singleton
class ReportSyncRunner @Inject constructor(
    private val store: ReportsStore,
    private val auth: AuthManager,
    private val http: GitHubHttp,
    private val builder: ReportBuilder,
    private val usageAccess: UsageAccess,
    private val clock: Clock,
    @Named(REPO_NAME) private val repoName: String,
) {
    enum class Outcome { SUCCESS, PAUSED, RETRY }

    private val mutex = Mutex()

    suspend fun run(): Outcome = mutex.withLock {
        val s = store.current()
        if (!s.enabled) return Outcome.PAUSED
        val workspace = s.workspace ?: return Outcome.PAUSED
        val login = s.login
        if (login == null || !auth.isSignedIn()) return pause(ReportProblem.SIGN_IN_NEEDED)

        val days = ReportDays.pending(s.from, s.uploadedThrough, today())
        if (days.isEmpty()) {
            store.synced(clock.nowMillis())
            return Outcome.SUCCESS
        }
        // Without usage access a finished day would be reported as empty, and reports are never rewritten.
        if (!usageAccess.granted()) return pause(ReportProblem.USAGE_ACCESS)

        val api = GitHubRepoApi(http, login, repoName)
        try {
            val repo = api.repository() ?: throw WorkspaceMissingException()
            // Screen time is personal: never into a public repository.
            if (!repo.isPrivate) return pause(ReportProblem.REPO_PUBLIC)
            val engine = CommitEngine(api, workspace, root = ReportFiles.FOLDER)
            days.chunked(BATCH).forEach { batch ->
                val files = builder.build(batch.first(), batch.last()).map { FileWrite(ReportFiles.path(it.date), ReportWriter.markdown(it)) }
                engine.write(overwrite = emptyList(), message = ReportFiles.commitMessage(batch), createOnly = files)
                store.setUploadedThrough(batch.last())
            }
            store.synced(clock.nowMillis())
            Outcome.SUCCESS
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthRequiredException) {
            pause(ReportProblem.SIGN_IN_NEEDED)
        } catch (e: WorkspaceMissingException) {
            pause(ReportProblem.WORKSPACE_MISSING)
        } catch (e: UpdateNeededException) {
            pause(ReportProblem.UPDATE_NEEDED)
        } catch (e: Exception) {
            store.setProblem(ReportProblem.RETRYING, friendlyNetworkMessage(e))
            Outcome.RETRY
        }
    }

    private suspend fun pause(problem: ReportProblem): Outcome {
        store.setProblem(problem)
        return Outcome.PAUSED
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone()).toLocalDate()

    companion object {
        const val REPO_NAME = "reportsRepoName"
        private const val BATCH = 50
    }
}
