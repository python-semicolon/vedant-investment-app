package com.vedantinvest.app.data

import com.vedantinvest.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A newer version of the app published on GitHub */
data class AppUpdate(val version: String, val downloadUrl: String)

/**
 * Checks the app's GitHub releases for a newer version than the one installed, so Home can
 * offer it. The download link is the same one sent to staff (the latest release's APK).
 */
object UpdateCheck {
    const val DOWNLOAD_URL = "https://github.com/python-semicolon/vedant-investment-app/releases/latest/download/vedant-invest-insure.apk"
    private const val LATEST_RELEASE = "https://api.github.com/repos/python-semicolon/vedant-investment-app/releases/latest"

    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()

    /** "1.10.0" > "1.9.2"; a "v" in front is ignored */
    fun isNewer(candidate: String, installed: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(installed)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** The newer version, or null when up to date or GitHub can't be reached */
    suspend fun check(installed: String = BuildConfig.VERSION_NAME): AppUpdate? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(LATEST_RELEASE).header("Accept", "application/vnd.github+json").build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val tag = JSONObject(response.body?.string().orEmpty()).optString("tag_name")
                if (tag.isNotBlank() && isNewer(tag, installed)) AppUpdate(tag.removePrefix("v"), DOWNLOAD_URL) else null
            }
        }.getOrNull()
    }
}
