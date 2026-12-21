package com.aistudio.rakanstudio.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Shows the SHA-256 fingerprint of the certificate that signed the installed
 * build. Because the release pipeline always signs with the same permanent key,
 * this value stays identical across updates — it is the proof that an update can
 * be installed over the current app (same signature) instead of being rejected.
 */
object AppSigningInfo {

    fun sha256(context: Context): String? = runCatching {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, flags)
        }
        val signingInfo = info.signingInfo ?: return@runCatching null
        val certificate = signingInfo.apkContentsSigners.firstOrNull() ?: return@runCatching null
        val digest = MessageDigest.getInstance("SHA-256").digest(certificate.toByteArray())
        digest.joinToString(":") { "%02X".format(it) }
    }.getOrNull()
}
