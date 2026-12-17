package dev.suriya.synccore

/** A file or folder in a git tree, with its path relative to the tree that was listed. */
data class TreeItem(val path: String, val type: String, val sha: String)

/** A text file to write, by its path from the repository root. */
data class FileWrite(val path: String, val content: String)

/** The newer `.noetic/format.json` version was found: Noty's format moved on. */
class UpdateNeededException(val version: Int) : Exception("Notes format $version is newer than this app understands")

/** The workspace branch, or the whole repository, is gone. */
class WorkspaceMissingException : Exception("Workspace missing")

/**
 * The Git Data API calls the upload algorithm needs (SPEC 7.3), against one repository.
 * The real implementation is [GitHubRepoApi]; tests use a fake.
 */
interface GitApi {
    /** Head commit of `refs/heads/<branch>`, or null on 404 (branch or repository missing). */
    suspend fun branchHead(branch: String): String?

    /** Tree of a commit. */
    suspend fun commitTree(commitSha: String): String

    /** A file's text at a ref, or null when it doesn't exist. */
    suspend fun readFile(path: String, ref: String): String?

    /** Entries of a tree; with [recursive], every file and folder under it. */
    suspend fun listTree(treeSha: String, recursive: Boolean): List<TreeItem>

    /** A new tree on top of [baseTree] (or from nothing) with [files] written as blobs. */
    suspend fun createTree(baseTree: String?, files: List<FileWrite>): String

    suspend fun createCommit(message: String, tree: String, parents: List<String>): String

    /** Moves the branch to [sha] without forcing. False when it isn't a fast-forward (422). */
    suspend fun updateBranch(branch: String, sha: String): Boolean
}
