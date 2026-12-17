package com.suriya.wellness.reports

import android.util.Log
import dev.suriya.synccore.AuthManager
import dev.suriya.synccore.AuthRequiredException
import dev.suriya.synccore.FileWrite
import dev.suriya.synccore.GitHubHttp
import dev.suriya.synccore.GitHubRepoApi
import dev.suriya.synccore.JGitBootstrap
import dev.suriya.synccore.WorkspaceName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

/** The two settings this needs. Implement on the app's DataStore-backed settings store. */
interface WorkspaceSettings {
    suspend fun login(): String?
    suspend fun workspace(): String?
    /** Save the branch name. Called before any network write; never changed afterwards. */
    suspend fun lockWorkspace(branch: String)
}

/** What `GET /repos/{login}/noetic-notes` found. */
sealed interface RepoState {
    /** 404: Noty hasn't created it yet. */
    data object Missing : RepoState
    /** Exists with no branches: an earlier bootstrap was cut short. */
    data object Empty : RepoState
    /** [workspaces] excludes `main`. */
    data class Existing(val workspaces: List<String>, val isPrivate: Boolean) : RepoState
}

/**
 * First-run choice of the `noetic-notes` workspace, shared by Cents and Crax. The repo normally
 * exists already (Noty made it), so this just picks the branch. Only if it's missing does it ask
 * for a name and create it the way Noty would: JGit first, the REST fallback if JGit fails.
 *
 * @param appName used in commit messages, e.g. "Cents: create workspace".
 * @param seedFiles extra files for a NEW workspace, e.g. a hub note under `<root>/`.
 */
class WorkspaceSetup(
    private val http: GitHubHttp,
    private val auth: AuthManager,
    private val settings: WorkspaceSettings,
    private val jgit: JGitBootstrap,
    private val repoName: String,
    private val appName: String,
    private val seedFiles: Map<String, String> = emptyMap(),
) {
    suspend fun api(): GitHubRepoApi {
        val login = settings.login() ?: throw AuthRequiredException()
        return GitHubRepoApi(http, login, repoName)
    }

    suspend fun inspect(): RepoState {
        val api = api()
        val repo = api.repository() ?: return RepoState.Missing
        val branches = api.branches()
        if (branches.isEmpty()) return RepoState.Empty
        return RepoState.Existing(branches.filterNot { it == WorkspaceName.STORAGE_BRANCH }.sortedBy { it.lowercase() }, repo.isPrivate)
    }

    suspend fun useExisting(branch: String) = settings.lockWorkspace(branch)

    /** Validates [rawName], locks it before any network write, then builds the workspace. */
    suspend fun create(rawName: String, existing: List<String>): String {
        val name = settings.workspace() ?: when (val v = WorkspaceName.validate(rawName, existing)) {
            is WorkspaceName.Result.Ok -> v.branch
            is WorkspaceName.Result.Invalid -> throw IllegalArgumentException(v.message)
        }
        settings.lockWorkspace(name)
        build(name)
        return name
    }

    /** Recreates the locked workspace after "Workspace missing". */
    suspend fun setUpAgain() {
        val name = settings.workspace() ?: throw IllegalStateException("No workspace has been chosen yet")
        build(name)
    }

    private val newWorkspaceFiles get() = mapOf(FORMAT_PATH to FORMAT_JSON) + seedFiles

    private suspend fun build(workspace: String) {
        val api = api()
        if (api.repository() == null) {
            api.createRepository()
            // GitHub creates repositories asynchronously; wait until it answers for the new one.
            for (attempt in 0 until 10) {
                if (api.repository() != null) break
                delay(1000)
            }
            bootstrapEmpty(api, workspace)
            return
        }
        val branches = api.branches()
        when {
            workspace in branches -> Unit
            branches.isEmpty() -> bootstrapEmpty(api, workspace)
            WorkspaceName.STORAGE_BRANCH in branches -> createFromMain(api, workspace)
            else -> throw IOException("Your notes repository has no main branch, so $appName can't add a workspace to it. Open Noty first.")
        }
    }

    private suspend fun bootstrapEmpty(api: GitHubRepoApi, workspace: String) {
        val token = auth.accessToken()
        try {
            withContext(Dispatchers.IO) {
                jgit.bootstrap(api.owner, api.repo, workspace, token, newWorkspaceFiles, "$appName: create workspace")
            }
        } catch (e: AuthRequiredException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "JGit bootstrap failed, finishing with the REST API", e)
            val branches = api.branches()
            when {
                workspace in branches -> Unit
                WorkspaceName.STORAGE_BRANCH in branches -> createFromMain(api, workspace)
                branches.isEmpty() -> restBootstrap(api, workspace)
                else -> throw IOException("Setting up the notes repository failed: ${e.message}")
            }
        }
    }

    /**
     * Fallback: the Contents API is the one write GitHub accepts on an empty repository; after it
     * the Git Data API works. Forcing `main` is safe only because this repository was created
     * moments ago.
     */
    private suspend fun restBootstrap(api: GitHubRepoApi, workspace: String) {
        api.putFile(FORMAT_PATH, FORMAT_JSON, "Noetic storage")
        val emptyTree = runCatching { api.createTree(null, emptyList()) }.getOrDefault(EMPTY_TREE_SHA)
        val storage = api.createCommit("Noetic storage", emptyTree, emptyList())
        if (api.repository()?.defaultBranch == WorkspaceName.STORAGE_BRANCH) api.forceBranch(WorkspaceName.STORAGE_BRANCH, storage)
        else api.createBranch(WorkspaceName.STORAGE_BRANCH, storage)
        createFromMain(api, workspace)
    }

    private suspend fun createFromMain(api: GitHubRepoApi, workspace: String) {
        val main = api.branchHead(WorkspaceName.STORAGE_BRANCH) ?: throw IOException("The main branch is missing")
        val tree = api.createTree(null, newWorkspaceFiles.map { (p, c) -> FileWrite(p, c) })
        val commit = api.createCommit("$appName: create workspace", tree, listOf(main))
        api.createBranch(workspace, commit)
    }

    companion object {
        private const val TAG = "WorkspaceSetup"
        const val FORMAT_PATH = ".noetic/format.json"
        const val FORMAT_JSON = "{\"version\":1}\n"
        const val EMPTY_TREE_SHA = "4b825dc642cb6eb9a060e54bf8d69288fbee4904"
    }
}
