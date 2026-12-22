package com.aistudio.rakanstudio.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/**
 * Update manifest published as the `update.json` asset of every GitHub release.
 * Stable URL: BuildConfig.UPDATE_MANIFEST_URL
 * (".../releases/latest/download/update.json").
 */
@Serializable
data class UpdateManifest(
    val schema: Int = 1,
    val generatedAt: String = "",
    val latest: UpdateRelease? = null,
    val history: List<UpdateRelease> = emptyList(),
)

@Serializable
data class UpdateRelease(
    val versionCode: Int = 0,
    val versionName: String = "",
    val tag: String = "",
    @SerialName("publishedAt") val publishedAt: String = "",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val apkUrl: String = "",
    val minSdk: Int = 26,
    val title: String = "",
    val notes: List<String> = emptyList(),
    // Delta update ("download only the difference"): the patch rebuilds this
    // exact APK from the APK already installed on the phone.
    val patchUrl: String = "",
    val patchSize: Long = 0L,
    val patchSha256: String = "",
    val patchFromVersionCode: Int = 0,
    val patchFromSha256: String = "",
) {
    val sizeLabel: String get() = formatBytes(sizeBytes)

    val patchSizeLabel: String get() = formatBytes(patchSize)

    /** True when this release ships a delta that applies to [installedVersionCode]. */
    fun hasPatchFor(installedVersionCode: Int): Boolean =
        patchUrl.isNotBlank() && patchSize > 0L && patchFromVersionCode == installedVersionCode

    val releasePageUrl: String
        get() = when {
            tag.isNotBlank() -> apkUrl.substringBefore("/releases/download/") + "/releases/tag/" + tag
            else -> apkUrl
        }
}

internal val UpdateJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

/** 22.25 م.ب style human readable size, Arabic-friendly. */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.2f م.ب", mb)
    } else {
        val kb = bytes / 1024.0
        String.format(Locale.US, "%.0f ك.ب", kb)
    }
}

/** Speed label from bytes/second. */
fun formatSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return ""
    val mbps = bytesPerSecond / (1024.0 * 1024.0)
    return if (mbps >= 1.0) {
        String.format(Locale.US, "%.1f م.ب/ث", mbps)
    } else {
        String.format(Locale.US, "%.0f ك.ب/ث", bytesPerSecond / 1024.0)
    }
}
