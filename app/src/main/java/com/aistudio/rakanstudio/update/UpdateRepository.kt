package com.aistudio.rakanstudio.update

import com.aistudio.rakanstudio.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Talks to the published update manifest. No token, no API key: the manifest is
 * a public asset of the newest GitHub release, so `releases/latest/download/update.json`
 * always resolves to the newest published build.
 */
class UpdateRepository(
    private val manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL,
) {
    suspend fun fetchManifest(): UpdateManifest = withContext(Dispatchers.IO) {
        val connection = (URL(manifestUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty(
                "User-Agent",
                "RakanStudio/${BuildConfig.VERSION_NAME} (Android ${android.os.Build.VERSION.SDK_INT})",
            )
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            UpdateJson.decodeFromString<UpdateManifest>(body)
        } finally {
            connection.disconnect()
        }
    }

    /** Newer = strictly greater versionCode (Android's own upgrade rule). */
    fun selectAvailable(manifest: UpdateManifest, currentVersionCode: Int): UpdateRelease? {
        val candidates = buildList {
            manifest.latest?.let { add(it) }
            addAll(manifest.history)
        }.filter { it.versionCode > currentVersionCode && it.apkUrl.isNotBlank() }
        return candidates.maxByOrNull { it.versionCode }
    }
}

/** Kept for symmetry with older code paths that referenced Json directly. */
internal val UpdateJsonParser: Json get() = UpdateJson
