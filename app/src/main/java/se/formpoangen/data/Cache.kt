package se.formpoangen.data

import android.content.Context
import org.json.JSONObject

/** Enkel diskcache för råa API-svar, med tidsstämpel. */
class Cache(context: Context) {
    private val prefs = context.getSharedPreferences("api_cache", Context.MODE_PRIVATE)

    fun get(key: String, maxAgeMs: Long): String? {
        val raw = prefs.getString(key, null) ?: return null
        return try {
            val o = JSONObject(raw)
            if (System.currentTimeMillis() - o.getLong("t") > maxAgeMs) null else o.getString("b")
        } catch (e: Exception) {
            null
        }
    }

    fun put(key: String, body: String) {
        val o = JSONObject().put("t", System.currentTimeMillis()).put("b", body)
        prefs.edit().putString(key, o.toString()).apply()
    }

    /** Tar bort poster äldre än två dygn så att cachen inte växer i evighet. */
    fun prune() {
        val now = System.currentTimeMillis()
        val editor = prefs.edit()
        prefs.all.forEach { (k, v) ->
            val t = try { JSONObject(v as String).getLong("t") } catch (e: Exception) { 0L }
            if (now - t > 48 * HOUR) editor.remove(k)
        }
        editor.apply()
    }

    fun clear() = prefs.edit().clear().apply()

    companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
