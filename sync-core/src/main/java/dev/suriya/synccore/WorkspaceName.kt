package dev.suriya.synccore

/**
 * Workspace-name rules, the same as Noty's `workspace_branch_name` (SPEC 2.2): runs of whitespace
 * become `-`; not empty, not `main`/`HEAD` in any case, no leading `-`, no `/`, a valid git
 * branch name, and not an existing workspace (ignoring case).
 */
object WorkspaceName {
    sealed interface Result {
        data class Ok(val branch: String) : Result
        data class Invalid(val message: String) : Result
    }

    const val STORAGE_BRANCH = "main"

    fun validate(name: String, existing: Collection<String> = emptyList()): Result {
        val cleaned = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString("-")
        if (cleaned.isEmpty()) return Result.Invalid("Give the workspace a name.")
        if (cleaned.equals(STORAGE_BRANCH, ignoreCase = true) || cleaned.equals("HEAD", ignoreCase = true)) {
            return Result.Invalid("\"$cleaned\" is reserved. Pick a different name.")
        }
        if (cleaned.startsWith('-') || cleaned.contains('/') || !isValidBranchName(cleaned)) {
            return Result.Invalid("Workspace names can use letters, numbers, spaces, dashes and underscores.")
        }
        if (existing.any { it.equals(cleaned, ignoreCase = true) }) {
            return Result.Invalid("A workspace named \"$cleaned\" already exists.")
        }
        return Result.Ok(cleaned)
    }

    /** `git check-ref-format --branch` rules for a single-component name. */
    fun isValidBranchName(name: String): Boolean {
        if (name.isEmpty() || name == "@") return false
        if (name.startsWith('.') || name.endsWith('.') || name.endsWith(".lock")) return false
        if (name.contains("..") || name.contains("@{")) return false
        for (c in name) {
            if (c.code < 0x20 || c.code == 0x7F) return false
            if (c in " ~^:?*[\\") return false
        }
        return true
    }
}
