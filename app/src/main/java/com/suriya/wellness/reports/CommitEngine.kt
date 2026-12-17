package com.suriya.wellness.reports

import dev.suriya.synccore.FileWrite
import dev.suriya.synccore.GitApi
import dev.suriya.synccore.GitBlob
import dev.suriya.synccore.UpdateNeededException
import dev.suriya.synccore.WorkspaceMissingException
import java.io.IOException

/**
 * One commit per sync via the Git Data API, the algorithm Cents and Crax share:
 * ref → commit → format check → list `<root>/` → tree (with `base_tree`) → commit → ref (no force).
 * If Noty or another app moved the branch meanwhile (422), rebuild on the new head.
 * Files already identical on the branch are skipped, so a repeat after a lost reply makes no
 * empty commit.
 *
 * @param root this app's top-level folder in the workspace, e.g. "Cents" or "Crax".
 */
class CommitEngine(
    private val api: GitApi,
    private val branch: String,
    private val root: String,
    private val maxAttempts: Int = 5,
) {
    companion object {
        const val FORMAT_PATH = ".noetic/format.json"
        const val SUPPORTED_FORMAT = 1
        private val VERSION = Regex("\"version\"\\s*:\\s*(\\d+)")
    }

    init {
        require(root.isNotBlank() && '/' !in root && !root.startsWith('.')) { "root must be one visible top-level folder" }
    }

    /**
     * Writes [overwrite] files when missing or changed, and [createOnly] files only when their
     * path is missing (visible notes the user may edit in Noty). Returns the commit the branch is
     * on afterwards: a new one, or the head if there was nothing to write.
     */
    suspend fun write(
        overwrite: List<FileWrite>,
        message: String,
        createOnly: List<FileWrite> = emptyList(),
    ): String {
        (overwrite + createOnly).forEach {
            require(it.path.startsWith("$root/")) { "${it.path} is outside $root/ — apps only write inside their own folder" }
        }
        repeat(maxAttempts) {
            val head = api.branchHead(branch) ?: throw WorkspaceMissingException()
            val baseTree = api.commitTree(head)
            val format = api.readFile(FORMAT_PATH, head)
            val version = format?.let { VERSION.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: SUPPORTED_FORMAT
            if (version > SUPPORTED_FORMAT) throw UpdateNeededException(version)

            val existing = existingFiles(baseTree)
            val changed = overwrite.filter { existing[it.path] != GitBlob.sha(it.content) } +
                createOnly.filter { it.path !in existing }
            if (changed.isEmpty()) return head

            val tree = api.createTree(baseTree, changed)
            val commit = api.createCommit(message, tree, listOf(head))
            if (api.updateBranch(branch, commit)) return commit
        }
        throw IOException("The notes branch kept changing while uploading. Will try again.")
    }

    /** Every blob under `<root>/`, by full path, with its blob SHA. Reads only this app's subtree. */
    private suspend fun existingFiles(baseTree: String): Map<String, String> {
        val dir = api.listTree(baseTree, recursive = false).firstOrNull { it.path == root && it.type == "tree" } ?: return emptyMap()
        return api.listTree(dir.sha, recursive = true).filter { it.type == "blob" }.associate { "$root/${it.path}" to it.sha }
    }
}
