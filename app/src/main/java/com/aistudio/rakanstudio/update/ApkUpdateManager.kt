package com.aistudio.rakanstudio.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.aistudio.rakanstudio.BuildConfig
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
 * Prepares an update package and hands it to the **system package installer**.
 *
 * Two download strategies:
 *  - **Delta (preferred):** download only the patch published with the release and
 *    rebuild the exact new APK on-device from the APK that is already installed
 *    (see [PatchApplier]). Typically a fraction of the full size.
 *  - **Full APK:** fallback whenever a patch is unavailable, stale, or fails
 *    verification — the user never gets stuck.
 *
 * Installation always goes through ACTION_VIEW + FileProvider, i.e. the system
 * installer process, so it survives the app being paused or killed.
 */
class ApkUpdateManager(private val context: Context) {

    data class PreparedUpdate(
        val file: File,
        val usedPatch: Boolean,
        val downloadedBytes: Long,
    )

    fun updatesDir(): File = File(context.filesDir, "updates").apply { if (!exists()) mkdirs() }

    fun apkFileFor(release: UpdateRelease): File =
        File(updatesDir(), "RakanStudio-${release.versionName.ifBlank { release.versionCode.toString() }}.apk")

    fun downloadedApk(release: UpdateRelease): File? =
        apkFileFor(release).takeIf { it.exists() && it.length() > 0L }

    /** The APK this app was installed from — the base for delta reconstruction. */
    fun installedApk(): File? = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getApplicationInfo(
                context.packageName,
                PackageManager.ApplicationInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getApplicationInfo(context.packageName, 0)
        }
        info.sourceDir?.let { File(it) }?.takeIf { it.exists() && it.canRead() }
    }.getOrNull()

    /**
     * Downloads the smallest possible artifact and returns a ready-to-install APK.
     */
    suspend fun prepareUpdate(
        release: UpdateRelease,
        onPhase: (String) -> Unit = {},
        onProgress: (downloaded: Long, total: Long, bytesPerSecond: Long) -> Unit,
    ): PreparedUpdate {
        val installed = installedApk()
        val patchUsable = installed != null && release.hasPatchFor(BuildConfig.VERSION_CODE)

        if (patchUsable && installed != null) {
            onPhase("جارٍ تنزيل التحديث الجزئي")
            val patchFile = File(updatesDir(), "delta-${release.versionName}.rkdp")
            try {
                downloadFile(release.patchUrl, patchFile, release.patchSize, release.patchSha256, onProgress)
                if (release.patchSha256.isNotBlank()) {
                    val actual = PatchApplier.sha256(patchFile)
                    if (!actual.equals(release.patchSha256, ignoreCase = true)) {
                        throw IOException("ملف الفرق لا يطابق البصمة")
                    }
                }
                onPhase("جارٍ تطبيق التحديث على الحزمة المثبّتة")
                val target = apkFileFor(release)
                val rebuilt = PatchApplier.applyAsync(installed, patchFile, target, release.sha256)
                val downloaded = patchFile.length()
                patchFile.delete()
                return PreparedUpdate(rebuilt, usedPatch = true, downloadedBytes = downloaded)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                patchFile.delete()
                throw cancelled
            } catch (error: Exception) {
                // Patch unusable (different base build, corruption, storage):
                // silently fall back to the full package.
                patchFile.delete()
                onPhase("تعذّر التحديث الجزئي — التنزيل الكامل")
            }
        }

        onPhase("جارٍ تنزيل الحزمة الكاملة")
        val target = apkFileFor(release)
        downloadFile(release.apkUrl, target, release.sizeBytes, release.sha256, onProgress)
        return PreparedUpdate(target, usedPatch = false, downloadedBytes = target.length())
    }

    /** Full-APK download only (kept for direct calls). */
    suspend fun download(
        release: UpdateRelease,
        onProgress: (downloaded: Long, total: Long, bytesPerSecond: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val target = apkFileFor(release)
        downloadFile(release.apkUrl, target, release.sizeBytes, release.sha256, onProgress)
        target
    }

    // ------------------------------------------------------------------ core
    private suspend fun downloadFile(
        url: String,
        target: File,
        expectedSize: Long,
        expectedSha256: String,
        onProgress: (downloaded: Long, total: Long, bytesPerSecond: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val partial = File(target.parentFile, target.name + ".part")
        partial.delete()

        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("User-Agent", "RakanStudio/${BuildConfig.VERSION_NAME}")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val declared = connection.contentLengthLong
            val total = when {
                declared > 0 -> declared
                expectedSize > 0 -> expectedSize
                else -> 0L
            }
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
                            onProgress(downloaded, total, (downloaded / elapsed).toLong())
                        }
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            if (expectedSha256.isNotBlank() && !expectedSha256.equals(actualHash, ignoreCase = true)) {
                partial.delete()
                throw IOException("تحقق السلامة فشل (SHA-256 غير مطابق)")
            }
            target.delete()
            if (!partial.renameTo(target)) throw IOException("تعذّر إنهاء حفظ الملف")
            onProgress(downloaded, if (total > 0) total else downloaded, 0L)
        } finally {
            connection.disconnect()
            if (partial.exists()) partial.delete()
        }
    }

    // ------------------------------------------------------------- installing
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
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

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
