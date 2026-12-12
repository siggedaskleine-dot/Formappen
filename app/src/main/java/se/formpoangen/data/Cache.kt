package se.formpoangen.data

import android.content.Context
import java.io.File

/**
 * Diskcache för API-svar: en fil per nyckel i appens cache-mapp.
 * Filens ändringstid används som tidsstämpel.
 */
class Cache(context: Context) {
    private val dir = File(context.cacheDir, "api").apply { mkdirs() }

    private fun file(key: String) = File(dir, key.replace(Regex("[^A-Za-z0-9_\\-]"), "_"))

    fun get(key: String, maxAgeMs: Long): String? {
        val f = file(key)
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > maxAgeMs) return null
        return try { f.readText() } catch (e: Exception) { null }
    }

    fun put(key: String, body: String) {
        try {
            val tmp = File(dir, file(key).name + ".tmp")
            tmp.writeText(body)
            tmp.renameTo(file(key))
        } catch (e: Exception) {
            // Cachen är bara en optimering.
        }
    }

    /** Tar bort filer äldre än två dygn så att cachen inte växer i evighet. */
    fun prune() {
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { if (now - it.lastModified() > 48 * HOUR) it.delete() }
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
