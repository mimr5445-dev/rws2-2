package com.aistudio.rakanstudio.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads an update package into app-private storage and then hands it to the
 * **system package installer**.
 *
 * Why the system installer: the previous in-app flow (PackageInstaller session
 * driven while our activity was alive) died whenever Android backgrounded the
 * app to show the upgrade screen, which aborted the install. ACTION_VIEW with a
 * FileProvider URI launches com.android.packageinstaller in *its own* process,
 * so our app may be paused or killed and the installation still completes.
 */
class ApkUpdateManager(private val context: Context) {

    fun updatesDir(): File = File(context.filesDir, "updates").apply { if (!exists()) mkdirs() }

    fun apkFileFor(release: UpdateRelease): File =
        File(updatesDir(), "RakanStudio-${release.versionName.ifBlank { release.versionCode.toString() }}.apk")

    fun downloadedApk(release: UpdateRelease): File? =
        apkFileFor(release).takeIf { it.exists() && it.length() > 0L }

    /** Streams the APK with progress callbacks; verifies SHA-256 when published. */
    suspend fun download(
        release: UpdateRelease,
        onProgress: (downloaded: Long, total: Long, bytesPerSecond: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val target = apkFileFor(release)
        val partial = File(target.parentFile, target.name + ".part")
        partial.delete()

        val connection = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("User-Agent", "RakanStudio/${com.aistudio.rakanstudio.BuildConfig.VERSION_NAME}")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val declared = connection.contentLengthLong
            val total = if (declared > 0) declared else release.sizeBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            val started = System.currentTimeMillis()
            var lastEmit = 0L

            connection.inputStream.use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120 || (total > 0 && downloaded >= total)) {
                            lastEmit = now
                            val elapsed = ((now - started).coerceAtLeast(1L)) / 1000.0
                            val speed = (downloaded / elapsed).toLong()
                            onProgress(downloaded, total, speed)
                        }
                    }
                    output.flush()
                    output.fd.sync()
                }
            }

            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            if (release.sha256.isNotBlank() && !release.sha256.equals(actualHash, ignoreCase = true)) {
                partial.delete()
                throw IOException("تحقق السلامة فشل (SHA-256 غير مطابق)")
            }

            target.delete()
            if (!partial.renameTo(target)) throw IOException("تعذّر إنهاء حفظ الملف")
            onProgress(downloaded, if (total > 0) total else downloaded, 0L)
            target
        } finally {
            connection.disconnect()
            if (partial.exists()) partial.delete()
        }
    }

    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Launches the SYSTEM installer in its own process. Returns true if launched. */
    fun install(file: File): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        val authority = "${context.packageName}.updates"
        val uri = FileProvider.getUriForFile(context, authority, file)

        val primary = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return try {
            context.startActivity(primary)
            true
        } catch (e: ActivityNotFoundException) {
            val legacy = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                data = uri
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(legacy)
                true
            } catch (second: ActivityNotFoundException) {
                false
            }
        }
    }

    fun openReleasePage(url: String) {
        if (url.isBlank()) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Removes stale packages, keeping the one we may still need to install. */
    fun cleanup(keep: File? = null) {
        updatesDir().listFiles()?.forEach { file ->
            if (keep == null || file.absolutePath != keep.absolutePath) {
                runCatching { file.delete() }
            }
        }
    }

    fun cachedBytes(): Long = updatesDir().listFiles()?.sumOf { it.length() } ?: 0L

    companion object {
        const val APK_MIME = "application/vnd.android.package-archive"
    }
}
