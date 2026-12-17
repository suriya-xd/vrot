package dev.suriya.synccore

import org.eclipse.jgit.lib.Config
import org.eclipse.jgit.storage.file.FileBasedConfig
import org.eclipse.jgit.util.FS
import org.eclipse.jgit.util.SystemReader
import java.util.TimeZone

/**
 * JGit looks for user and system git config files and may try to run a `git` executable to find
 * them. Neither exists on Android, so this hands JGit empty in-memory configs instead.
 */
internal class AndroidSystemReader : SystemReader() {
    private class EmptyConfig(parent: Config?, fs: FS?) : FileBasedConfig(parent, null, fs) {
        override fun load() = Unit
        override fun isOutdated(): Boolean = false
        override fun save() = Unit
    }

    override fun getHostname(): String = "android"
    override fun getenv(variable: String?): String? = variable?.let { System.getenv(it) }
    override fun getProperty(key: String?): String? = key?.let { System.getProperty(it) }
    override fun openUserConfig(parent: Config?, fs: FS?): FileBasedConfig = EmptyConfig(parent, fs)
    override fun openSystemConfig(parent: Config?, fs: FS?): FileBasedConfig = EmptyConfig(parent, fs)
    override fun openJGitConfig(parent: Config?, fs: FS?): FileBasedConfig = EmptyConfig(parent, fs)
    override fun getCurrentTime(): Long = System.currentTimeMillis()
    override fun getTimezone(time: Long): Int = TimeZone.getDefault().getOffset(time) / (60 * 1000)

    companion object {
        @Volatile private var installed = false

        fun install() {
            if (installed) return
            synchronized(this) {
                if (!installed) {
                    SystemReader.setInstance(AndroidSystemReader())
                    installed = true
                }
            }
        }
    }
}
