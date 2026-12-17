package com.suriya.wellness.reports

import dev.suriya.synccore.FileWrite
import dev.suriya.synccore.GitApi
import dev.suriya.synccore.GitBlob
import dev.suriya.synccore.TreeItem
import dev.suriya.synccore.UpdateNeededException
import dev.suriya.synccore.WorkspaceMissingException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** An in-memory GitHub: commits are full snapshots (path → content). */
private class FakeGitApi(initial: Map<String, String> = mapOf(".noetic/format.json" to "{\"version\":1}\n")) : GitApi {
    val commits = mutableMapOf<String, Map<String, String>>()
    val parents = mutableMapOf<String, List<String>>()
    val messages = mutableMapOf<String, String>()
    val trees = mutableMapOf<String, Map<String, String>>()
    val branches = mutableMapOf<String, String>()
    var counter = 0
    /** Runs once just before the next updateBranch, to simulate Noty pushing meanwhile. */
    var beforeUpdate: (() -> Unit)? = null

    init {
        branches["notes"] = commit(initial, emptyList(), "init")
    }

    fun commit(files: Map<String, String>, parentList: List<String>, msg: String): String {
        val id = "c${counter++}"
        commits[id] = files
        parents[id] = parentList
        messages[id] = msg
        return id
    }

    private fun tree(files: Map<String, String>): String {
        val id = "t${counter++}"
        trees[id] = files
        return id
    }

    fun head(branch: String = "notes") = commits.getValue(branches.getValue(branch))

    override suspend fun branchHead(branch: String) = branches[branch]
    override suspend fun commitTree(commitSha: String) = tree(commits.getValue(commitSha))
    override suspend fun readFile(path: String, ref: String) = commits.getValue(ref)[path]

    override suspend fun listTree(treeSha: String, recursive: Boolean): List<TreeItem> {
        val files = trees.getValue(treeSha)
        if (!recursive) {
            return files.keys.map { it.substringBefore('/') to (if ('/' in it) "tree" else "blob") }.distinct().map { (name, type) ->
                val sub = files.filterKeys { it.startsWith("$name/") }.mapKeys { it.key.removePrefix("$name/") }
                TreeItem(name, type, if (type == "tree") tree(sub) else GitBlob.sha(files.getValue(name)))
            }
        }
        return files.map { (p, c) -> TreeItem(p, "blob", GitBlob.sha(c)) }
    }

    override suspend fun createTree(baseTree: String?, files: List<FileWrite>): String =
        tree((baseTree?.let { trees.getValue(it) } ?: emptyMap()) + files.associate { it.path to it.content })

    override suspend fun createCommit(message: String, tree: String, parents: List<String>) = commit(trees.getValue(tree), parents, message)

    override suspend fun updateBranch(branch: String, sha: String): Boolean {
        beforeUpdate?.let { beforeUpdate = null; it() }
        val current = branches[branch] ?: return false
        if (parents[sha]?.contains(current) != true) return false // not a fast-forward (422)
        branches[branch] = sha
        return true
    }
}

class CommitEngineTest {
    private val path = ReportFiles.path(java.time.LocalDate.of(2026, 12, 16))

    @Test
    fun `uploads a new report in one commit and keeps other files`() = runTest {
        val api = FakeGitApi(mapOf(".noetic/format.json" to "{\"version\":1}\n", "Journal/today.md" to "mine"))
        val engine = CommitEngine(api, "notes", ReportFiles.FOLDER)
        engine.write(emptyList(), "Vrot: report 2026-12-16", createOnly = listOf(FileWrite(path, "# report\n")))
        assertEquals("# report\n", api.head()[path])
        assertEquals("mine", api.head()["Journal/today.md"])
        assertEquals("Vrot: report 2026-12-16", api.messages[api.branches["notes"]])
    }

    @Test
    fun `a repeat makes no new commit and never overwrites an edited report`() = runTest {
        val api = FakeGitApi()
        val engine = CommitEngine(api, "notes", ReportFiles.FOLDER)
        val first = engine.write(emptyList(), "m", createOnly = listOf(FileWrite(path, "# report\n")))
        assertEquals(first, engine.write(emptyList(), "m", createOnly = listOf(FileWrite(path, "# report\n"))))
        // The owner edited the note in Noty: a different report for that day doesn't replace it.
        api.branches["notes"] = api.commit(api.head() + (path to "edited"), listOf(first), "Noty")
        engine.write(emptyList(), "m", createOnly = listOf(FileWrite(path, "# other\n")))
        assertEquals("edited", api.head()[path])
    }

    @Test
    fun `rebuilds on top when Noty pushed meanwhile`() = runTest {
        val api = FakeGitApi()
        api.beforeUpdate = {
            val head = api.branches.getValue("notes")
            api.branches["notes"] = api.commit(api.head() + ("Ideas.md" to "new"), listOf(head), "Noty")
        }
        CommitEngine(api, "notes", ReportFiles.FOLDER).write(emptyList(), "m", createOnly = listOf(FileWrite(path, "r")))
        assertEquals("r", api.head()[path])
        assertEquals("new", api.head()["Ideas.md"])
    }

    @Test
    fun `stops on a newer notes format or a missing workspace`() = runTest {
        val newer = FakeGitApi(mapOf(".noetic/format.json" to "{\"version\":2}\n"))
        assertThrows<UpdateNeededException> { CommitEngine(newer, "notes", ReportFiles.FOLDER).write(emptyList(), "m", listOf(FileWrite(path, "r"))) }
        val api = FakeGitApi()
        assertThrows<WorkspaceMissingException> { CommitEngine(api, "gone", ReportFiles.FOLDER).write(emptyList(), "m", listOf(FileWrite(path, "r"))) }
    }

    @Test
    fun `only writes inside the vrot folder`() = runTest {
        val e = assertThrows<IllegalArgumentException> {
            CommitEngine(FakeGitApi(), "notes", ReportFiles.FOLDER).write(emptyList(), "m", listOf(FileWrite("Other/x.md", "r")))
        }
        assertTrue(e.message!!.contains("outside vrot/"))
    }

    @Test
    fun `blob sha matches git hash-object`() {
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", GitBlob.sha("hello\n"))
    }
}
