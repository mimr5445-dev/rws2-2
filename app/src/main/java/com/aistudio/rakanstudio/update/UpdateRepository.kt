package com.aistudio.rakanstudio.update

import com.aistudio.rakanstudio.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Talks to the published update manifest.
 *
 * Robustness matters here: phones sit behind carrier NATs/proxies, GitHub serves
 * release assets through a redirect to a different host, and the
 * `releases/latest/download/...` URL can be cached by the CDN for a few minutes.
 * So we:
 *   1. add a cache-busting nonce + `no-store`,
 *   2. follow redirects manually (cross host),
 *   3. fall back to the releases API and then to the releases Atom feed to learn
 *      the newest tag, and fetch that tag's `update.json` directly.
 */
class UpdateRepository(
    private val manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL,
    private val repoSlug: String = BuildConfig.RAKAN_REPO,
) {
    data class FetchOutcome(
        val manifest: UpdateManifest,
        val source: String,
        val log: List<String>,
    )

    suspend fun fetchManifest(): FetchOutcome = withContext(Dispatchers.IO) {
        val log = mutableListOf<String>()
        val tried = mutableSetOf<String>()
        var lastError: String? = null

        // 1) static "latest" manifest
        for (url in staticCandidates()) {
            if (!tried.add(url)) continue
            runCatching { httpGet(url) }
                .onSuccess { body ->
                    runCatching { UpdateJson.decodeFromString<UpdateManifest>(body) }
                        .onSuccess {
                            log += "OK  $url"
                            return@withContext FetchOutcome(it, url, log)
                        }
                        .onFailure {
                            log += "BAD $url (JSON)"
                            lastError = "JSON: ${it.message}"
                        }
                }
                .onFailure {
                    log += "ERR $url (${it.message})"
                    lastError = it.message
                }
        }

        // 2) releases API -> newest tag -> that tag's manifest
        for (url in apiTagCandidates(log)) {
            if (!tried.add(url)) continue
            runCatching { httpGet(url) }
                .onSuccess { body ->
                    runCatching { UpdateJson.decodeFromString<UpdateManifest>(body) }
                        .onSuccess {
                            log += "OK  $url"
                            return@withContext FetchOutcome(it, url, log)
                        }
                        .onFailure {
                            log += "BAD $url (JSON)"
                            lastError = "JSON: ${it.message}"
                        }
                }
                .onFailure {
                    log += "ERR $url (${it.message})"
                    lastError = it.message
                }
        }

        // 3) Atom feed -> newest tag -> that tag's manifest
        for (url in atomTagCandidates(log)) {
            if (!tried.add(url)) continue
            runCatching { httpGet(url) }
                .onSuccess { body ->
                    runCatching { UpdateJson.decodeFromString<UpdateManifest>(body) }
                        .onSuccess {
                            log += "OK  $url"
                            return@withContext FetchOutcome(it, url, log)
                        }
                        .onFailure {
                            log += "BAD $url (JSON)"
                            lastError = "JSON: ${it.message}"
                        }
                }
                .onFailure {
                    log += "ERR $url (${it.message})"
                    lastError = it.message
                }
        }

        throw IOException(lastError ?: "لم أستطع الوصول إلى خادم التحديثات")
    }

    /** Newer = strictly greater versionCode (Android's own upgrade rule). */
    fun selectAvailable(manifest: UpdateManifest, currentVersionCode: Int): UpdateRelease? {
        val candidates = buildList {
            manifest.latest?.let { add(it) }
            addAll(manifest.history)
        }.filter { it.versionCode > currentVersionCode && it.apkUrl.isNotBlank() }
        return candidates.maxByOrNull { it.versionCode }
    }

    // ---------------------------------------------------------------- sources
    private fun staticCandidates(): List<String> = listOf(manifestUrl.withNonce())

    private fun apiTagCandidates(log: MutableList<String>): List<String> = runCatching {
        val body = httpGet("https://api.github.com/repos/$repoSlug/releases?per_page=5".withNonce())
        val array = Json.parseToJsonElement(body) as JsonArray
        val urls = mutableListOf<String>()
        for (element in array) {
            val release = element as? JsonObject ?: continue
            val tag = release["tag_name"]?.jsonPrimitive?.contentOrNullSafe() ?: continue
            val assets = release["assets"] as? JsonArray
            val manifestAsset = assets?.firstOrNull {
                (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNullSafe() == "update.json"
            } as? JsonObject
            val direct = manifestAsset?.get("browser_download_url")
                ?.jsonPrimitive?.contentOrNullSafe()
            if (!direct.isNullOrBlank()) {
                urls += direct.withNonce()
            }
            urls += "https://github.com/$repoSlug/releases/download/$tag/update.json".withNonce()
        }
        log += "API releases: ${urls.size} candidate(s)"
        urls
    }.getOrElse {
        log += "ERR api.github.com (${it.message})"
        emptyList()
    }

    private fun atomTagCandidates(log: MutableList<String>): List<String> = runCatching {
        val body = httpGet("https://github.com/$repoSlug/releases.atom".withNonce())
        val tags = Regex("releases/tag/(v[0-9][^\"<\\s]*)").findAll(body)
            .map { it.groupValues[1] }
            .distinct()
            .take(3)
            .toList()
        log += "Atom feed: ${tags.size} tag(s)"
        tags.map { "https://github.com/$repoSlug/releases/download/$it/update.json".withNonce() }
    }.getOrElse {
        log += "ERR releases.atom (${it.message})"
        emptyList()
    }

    // ------------------------------------------------------------------ http
    private fun httpGet(url: String): String {
        var current = URL(url)
        var redirects = 0
        while (true) {
            val connection = (current.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = false // we follow manually, cross-host
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Cache-Control", "no-store, no-cache, max-age=0")
                setRequestProperty("Pragma", "no-cache")
                setRequestProperty(
                    "User-Agent",
                    "RakanStudio/${BuildConfig.VERSION_NAME} (Android ${android.os.Build.VERSION.SDK_INT})",
                )
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("HTTP $code بدون Location")
                    if (++redirects > 6) throw IOException("تحويلات كثيرة")
                    current = URL(current, location)
                    continue
                }
                if (code !in 200..299) throw IOException("HTTP $code")
                return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun String.withNonce(): String {
        val separator = if (contains('?')) '&' else '?'
        return "$this${separator}cb=${System.currentTimeMillis()}"
    }

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
        runCatching { content }.getOrNull()?.takeIf { it.isNotBlank() && it != "null" }
}

/** Kept for symmetry with older code paths that referenced Json directly. */
internal val UpdateJsonParser: Json get() = UpdateJson
