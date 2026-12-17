package dev.suriya.synccore

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.Base64

data class RepoInfo(val defaultBranch: String?, val empty: Boolean, val isPrivate: Boolean)

/** The REST calls the app makes against `{owner}/{repo}` (SPEC 2.2–2.4, 7.3). */
class GitHubRepoApi(
    private val http: GitHubHttp,
    val owner: String,
    val repo: String,
) : GitApi {
    private val json = Json { ignoreUnknownKeys = true }

    private fun repoUrl(vararg segments: String): HttpUrl {
        val b = GitHubHttp.API.toHttpUrl().newBuilder().addPathSegment("repos").addPathSegment(owner).addPathSegment(repo)
        segments.forEach { b.addPathSegment(it) }
        return b.build()
    }

    private fun parse(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

    private suspend fun reply(method: String, url: HttpUrl, body: JsonObject? = null, accept: String = GitHubHttp.JSON_ACCEPT) =
        http.send(method, url, body, accept)

    private fun ok(r: HttpReply, what: String): String = with(http) { r.ok(what) }

    // ---- Repository and branches ----

    /** The repository, or null on 404. */
    suspend fun repository(): RepoInfo? {
        val r = reply("GET", repoUrl())
        if (r.status == 404) return null
        val o = parse(ok(r, "Reading the notes repository"))
        return RepoInfo(
            defaultBranch = o["default_branch"]?.jsonPrimitive?.content,
            empty = (o["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L) == 0L,
            // Missing counts as public, so the private-repo guard fails closed.
            isPrivate = o["private"]?.jsonPrimitive?.content == "true",
        )
    }

    /** Every branch name. An empty repository has none. */
    suspend fun branches(): List<String> {
        val names = mutableListOf<String>()
        var page = 1
        while (true) {
            val url = repoUrl("branches").newBuilder()
                .addQueryParameter("per_page", "100").addQueryParameter("page", page.toString()).build()
            val r = reply("GET", url)
            if (r.status == 404 || r.status == 409) return names // 409: "Git Repository is empty."
            val arr = json.parseToJsonElement(ok(r, "Listing workspaces")).jsonArray
            arr.forEach { names += it.jsonObject["name"]!!.jsonPrimitive.content }
            if (arr.size < 100) return names
            page++
        }
    }

    /** `POST /user/repos` with the same body Noty sends (SPEC 2.3, step 1). */
    suspend fun createRepository() {
        val url = GitHubHttp.API.toHttpUrl().newBuilder().addPathSegment("user").addPathSegment("repos").build()
        val body = buildJsonObject {
            put("name", repo)
            put("description", "Notes synced with Noetic. Managed by the app: each branch is a workspace.")
            put("private", true)
            put("auto_init", false)
            put("has_issues", false)
            put("has_wiki", false)
            put("has_projects", false)
        }
        ok(reply("POST", url, body), "Creating the notes repository")
    }

    suspend fun createBranch(branch: String, sha: String) {
        val body = buildJsonObject { put("ref", "refs/heads/$branch"); put("sha", sha) }
        ok(reply("POST", repoUrl("git", "refs"), body), "Creating the workspace")
    }

    suspend fun forceBranch(branch: String, sha: String) {
        val body = buildJsonObject { put("sha", sha); put("force", true) }
        ok(reply("PATCH", repoUrl("git", "refs", "heads", branch), body), "Moving $branch")
    }

    /** Contents API create: the one write GitHub accepts on an empty repository. Returns the commit. */
    suspend fun putFile(path: String, content: String, message: String): String {
        val b = GitHubHttp.API.toHttpUrl().newBuilder().addPathSegment("repos").addPathSegment(owner)
            .addPathSegment(repo).addPathSegment("contents")
        path.split('/').forEach { b.addPathSegment(it) }
        val body = buildJsonObject {
            put("message", message)
            put("content", Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8)))
        }
        val o = parse(ok(reply("PUT", b.build(), body), "Creating $path"))
        return o["commit"]!!.jsonObject["sha"]!!.jsonPrimitive.content
    }

    // ---- GitApi ----

    override suspend fun branchHead(branch: String): String? {
        val r = reply("GET", repoUrl("git", "ref", "heads", branch))
        if (r.status == 404 || r.status == 409) return null
        val o = parse(ok(r, "Reading the workspace"))
        return o["object"]!!.jsonObject["sha"]!!.jsonPrimitive.content
    }

    override suspend fun commitTree(commitSha: String): String {
        val o = parse(ok(reply("GET", repoUrl("git", "commits", commitSha)), "Reading a commit"))
        return o["tree"]!!.jsonObject["sha"]!!.jsonPrimitive.content
    }

    override suspend fun readFile(path: String, ref: String): String? {
        val b = repoUrl("contents").newBuilder()
        path.split('/').forEach { b.addPathSegment(it) }
        val r = reply("GET", b.addQueryParameter("ref", ref).build(), accept = GitHubHttp.RAW_ACCEPT)
        if (r.status == 404) return null
        return ok(r, "Reading $path")
    }

    override suspend fun listTree(treeSha: String, recursive: Boolean): List<TreeItem> {
        val url = repoUrl("git", "trees", treeSha).newBuilder()
            .apply { if (recursive) addQueryParameter("recursive", "1") }.build()
        val o = parse(ok(reply("GET", url), "Reading the app folder"))
        if (o["truncated"]?.jsonPrimitive?.boolean == true) {
            throw GitHubException(0, "The app folder is too large to list in one request")
        }
        return (o["tree"] as JsonArray).map {
            val e = it.jsonObject
            TreeItem(e["path"]!!.jsonPrimitive.content, e["type"]!!.jsonPrimitive.content, e["sha"]!!.jsonPrimitive.content)
        }
    }

    override suspend fun createTree(baseTree: String?, files: List<FileWrite>): String {
        val body = buildJsonObject {
            if (baseTree != null) put("base_tree", baseTree)
            put("tree", buildJsonArray {
                files.forEach { f ->
                    add(buildJsonObject {
                        put("path", f.path)
                        put("mode", "100644")
                        put("type", "blob")
                        put("content", f.content)
                    })
                }
            })
        }
        val o = parse(ok(reply("POST", repoUrl("git", "trees"), body), "Writing files"))
        return o["sha"]!!.jsonPrimitive.content
    }

    override suspend fun createCommit(message: String, tree: String, parents: List<String>): String {
        val body = buildJsonObject {
            put("message", message)
            put("tree", tree)
            put("parents", buildJsonArray { parents.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }
        val o = parse(ok(reply("POST", repoUrl("git", "commits"), body), "Creating a commit"))
        return o["sha"]!!.jsonPrimitive.content
    }

    override suspend fun updateBranch(branch: String, sha: String): Boolean {
        val body = buildJsonObject { put("sha", sha); put("force", false) }
        val r = reply("PATCH", repoUrl("git", "refs", "heads", branch), body)
        if (r.status == 422) return false
        if (r.status == 404) throw WorkspaceMissingException()
        ok(r, "Updating the workspace")
        return true
    }
}
