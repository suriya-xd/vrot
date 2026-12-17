package dev.suriya.synccore

import java.security.MessageDigest

/** Git object ids, used to tell whether a `.data/` file changed without downloading it. */
object GitBlob {
    /** SHA-1 of `"blob <size>\0" + content`, the id git gives this file's contents. */
    fun sha(content: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        md.update("blob ${content.size}\u0000".toByteArray(Charsets.US_ASCII))
        md.update(content)
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha(text: String): String = sha(text.toByteArray(Charsets.UTF_8))
}
