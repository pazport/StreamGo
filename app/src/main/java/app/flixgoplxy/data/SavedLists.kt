package app.flixgoplxy.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * The last answer of each screen (Home rows, library lists, details), kept on the phone so the
 * screen can show it straight away next time while the server is asked again.
 * Small: about 1–2 KB a title. Anything not looked at for [MAX_AGE_MS] goes, and the oldest go
 * first once the whole lot passes [MAX_BYTES]. Cleared on sign-out and when switching user.
 */
object SavedLists {
    const val MAX_BYTES = 20L * 1024 * 1024
    const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false; encodeDefaults = false }
    @Volatile private var dir: File? = null

    fun attach(directory: File) {
        directory.mkdirs()
        dir = directory
        prune()
    }

    private fun fileFor(key: String): File? {
        val d = dir ?: return null
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(d, "$hash.json")
    }

    /** What was saved under [key], or null. Marks it as used, so it's kept longer. */
    fun <T> read(key: String, serializer: KSerializer<T>): T? {
        val f = fileFor(key)?.takeIf { it.exists() } ?: return null
        return runCatching { json.decodeFromString(serializer, f.readText()) }
            .onSuccess { f.setLastModified(System.currentTimeMillis()) }
            .onFailure { f.delete() }
            .getOrNull()
    }

    fun <T> write(key: String, serializer: KSerializer<T>, value: T) {
        val f = fileFor(key) ?: return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(json.encodeToString(serializer, value))
            tmp.renameTo(f)
        }
    }

    fun clear() {
        dir?.listFiles()?.forEach { it.delete() }
    }

    /** Drops what hasn't been used for a month, then the oldest until it's under the limit. */
    fun prune(now: Long = System.currentTimeMillis()) {
        val files = dir?.listFiles()?.toMutableList() ?: return
        files.removeAll { f -> (now - f.lastModified() > MAX_AGE_MS).also { if (it) f.delete() } }
        var total = files.sumOf { it.length() }
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_BYTES) break
            total -= f.length()
            f.delete()
        }
    }
}
