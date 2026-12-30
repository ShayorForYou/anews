package com.shayor.anews.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Finds out whether there is a newer version. GitHub answers only sixty questions an hour to everyone behind the same address, and
 * whole mobile networks share one. So once a day a small file on the website is read, which comes from a cache without such a limit.
 * Only if that names a newer version is the page of the release looked up, since the website is out some minutes before the release.
 */
class Updates(context: Context, private val http: OkHttpClient) {
    private val file: SharedPreferences = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    val current: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    private val state = MutableStateFlow(file.getString("latest", null)?.takeIf { isNewer(it, current) })
    /** The version that can be had, or null if this is the newest. */
    val latest: StateFlow<String?> = state
    private val single = Mutex()

    /** Asks at most once a day, or again after an hour if there was no answer. */
    suspend fun check() = single.withLock {
        val now = System.currentTimeMillis()
        if (now in file.getLong("asked", 0)..<file.getLong("next", 0)) return@withLock
        val found = try {
            val named = http.fetch(Request.Builder().url("$SITE/version.json").build()) { JSONObject(it.body.string()).getString("version") }
            if (isNewer(named, current)) released()?.takeIf { isNewer(it, current) } else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@withLock file.edit().putLong("asked", now).putLong("next", now + HOUR).apply()
        }
        file.edit().putLong("asked", now).putLong("next", now + DAY).putString("latest", found).apply()
        state.value = found
    }

    /** The newest release leads to a page that has its version as the last part of the address. */
    private suspend fun released(): String? = http.fetch(Request.Builder().url(PAGE).head().build()) { it.request.url.pathSegments.last() }

    /** True once for each version, for whoever tells the reader. */
    fun tell(version: String): Boolean = (file.getString("told", null) != version).also { if (it) file.edit().putString("told", version).apply() }

    companion object {
        private const val SITE = "https://shayorforyou.github.io/anews"
        const val PAGE = "https://github.com/ShayorForYou/anews/releases/latest"
        private val shape = Regex("""(\d+(?:\.\d+)*)(-.+)?""")

        /** By the numbers between the dots. What comes after a dash is a trial version, older than the one without. */
        fun isNewer(one: String, than: String): Boolean {
            val (a, trialA) = shape.matchEntire(one)?.destructured ?: return false
            val (b, trialB) = shape.matchEntire(than)?.destructured ?: return false
            fun numbers(text: String) = text.split('.').map { it.toIntOrNull() ?: 0 }
            val left = numbers(a)
            val right = numbers(b)
            for (i in 0 until maxOf(left.size, right.size)) (left.getOrElse(i) { 0 }).compareTo(right.getOrElse(i) { 0 }).let { if (it != 0) return it > 0 }
            return trialA.isEmpty() && trialB.isNotEmpty()
        }
    }
}
