package dev.suriya.synccore

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.CommitBuilder
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.FileMode
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.lib.ObjectInserter
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.RefUpdate
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.lib.TreeFormatter
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Builds the first two commits of a brand-new, empty repository. GitHub's Git Data API can't
 * create commits in an empty repository, so this pushes with JGit, the same way Noty uses libgit2:
 *  - `main`: one commit with an empty tree and no parent, message `Noetic storage`.
 *  - `<workspace>`: [files] (paths from the repository root) on top of it.
 */
class JGitBootstrap(
    private val cacheDir: File,
    private val remoteUrl: (owner: String, repo: String) -> String = { o, r -> "https://github.com/$o/$r.git" },
) {

    fun bootstrap(
        owner: String,
        repo: String,
        workspace: String,
        token: String,
        files: Map<String, String>,
        message: String,
    ) {
        AndroidSystemReader.install()
        val dir = File(cacheDir, "bootstrap-${UUID.randomUUID()}")
        try {
            val repository = FileRepositoryBuilder().setGitDir(File(dir, ".git")).build()
            repository.create()
            repository.use { r ->
                val ident = PersonIdent(owner, "$owner@users.noreply.github.com")
                val storage: ObjectId
                val workspaceCommit: ObjectId
                r.newObjectInserter().use { ins ->
                    val emptyTree = ins.insert(TreeFormatter())
                    storage = ins.insert(commit(emptyTree, null, ident, "Noetic storage"))
                    val root = writeTree(ins, files.mapValues { it.value.toByteArray(Charsets.UTF_8) })
                    workspaceCommit = ins.insert(commit(root, storage, ident, message))
                    ins.flush()
                }
                setRef(r, "refs/heads/main", storage)
                setRef(r, "refs/heads/$workspace", workspaceCommit)

                // main first, then the workspace, as Noty does.
                push(r, owner, repo, token, "refs/heads/main")
                push(r, owner, repo, token, "refs/heads/$workspace")
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Writes nested trees for [files]. */
    private fun writeTree(ins: ObjectInserter, files: Map<String, ByteArray>): ObjectId {
        val blobs = files.filterKeys { '/' !in it }
        val dirs = files.filterKeys { '/' in it }.entries.groupBy({ it.key.substringBefore('/') }) {
            it.key.substringAfter('/') to it.value
        }
        val entries = ArrayList<Triple<String, FileMode, ObjectId>>()
        blobs.forEach { (name, bytes) -> entries += Triple(name, FileMode.REGULAR_FILE, ins.insert(Constants.OBJ_BLOB, bytes)) }
        dirs.forEach { (name, children) -> entries += Triple(name, FileMode.TREE, writeTree(ins, children.toMap())) }
        // Git orders entries by bytes, comparing a tree's name as if it ended in '/'.
        entries.sortBy { (name, mode, _) -> if (mode == FileMode.TREE) "$name/" else name }
        val formatter = TreeFormatter()
        entries.forEach { (name, mode, id) -> formatter.append(name, mode, id) }
        return ins.insert(formatter)
    }

    private fun push(r: Repository, owner: String, repo: String, token: String, ref: String) {
        val results = Git(r).push()
            .setRemote(remoteUrl(owner, repo))
            .setRefSpecs(RefSpec("$ref:$ref"))
            .setCredentialsProvider(UsernamePasswordCredentialsProvider("x-access-token", token))
            .call()
        for (result in results) {
            for (update in result.remoteUpdates) {
                if (update.status != RemoteRefUpdate.Status.OK && update.status != RemoteRefUpdate.Status.UP_TO_DATE) {
                    throw IOException("Push of ${update.remoteName} was rejected: ${update.status} ${update.message ?: ""}")
                }
            }
        }
    }

    private fun commit(tree: ObjectId, parent: ObjectId?, ident: PersonIdent, message: String) = CommitBuilder().apply {
        setTreeId(tree)
        if (parent != null) setParentId(parent)
        author = ident
        committer = ident
        this.message = message
    }

    private fun setRef(r: Repository, name: String, id: ObjectId) {
        val update = r.updateRef(name)
        update.setNewObjectId(id)
        update.setForceUpdate(true)
        when (update.update()) {
            RefUpdate.Result.NEW, RefUpdate.Result.FORCED, RefUpdate.Result.NO_CHANGE, RefUpdate.Result.FAST_FORWARD -> Unit
            else -> throw IOException("Couldn't create $name locally")
        }
    }
}
