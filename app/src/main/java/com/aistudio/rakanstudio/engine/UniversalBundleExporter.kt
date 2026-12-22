package com.aistudio.rakanstudio.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.aistudio.rakanstudio.lastsoldier.LastSoldierTimeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ZipExportResult(
    val fileName: String,
    val localFile: File,
    val shareUri: Uri,
    val downloadsUri: Uri?,
    val entryCount: Int,
    val sizeBytes: Long,
)

/**
 * Packages the complete runnable Three.js Universal Engine & THE LAST SOLDIER source project,
 * active Hierarchical Scene Graph JSON, Smart Prefabs library, Imported Asset Rig Profiles,
 * film manifests (shot / audio sync / render / verification report), and captured GL stills
 * into a single portable ZIP archive using zero broad permissions.
 */
class UniversalBundleExporter(private val context: Context) {

    private val exportsDir = File(context.filesDir, "universal_engine/exports").apply { mkdirs() }

    suspend fun exportProductionBundle(
        sceneJson: String,
        prefabsJson: String,
        assetProfilesJson: String,
        timeline: LastSoldierTimeline = LastSoldierTimeline(),
        rigPresetsJson: String? = null,
        motionGraphJson: String? = null,
        cinemaStudioJson: String? = null,
    ): ZipExportResult = withContext(Dispatchers.IO) {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "THE_LAST_SOLDIER_PRODUCTION_BUNDLE_$ts.zip"
        val outFile = File(exportsDir, fileName)
        var entries = 0

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            fun addText(path: String, text: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                entries++
            }

            fun addAssetFolder(assetPath: String, zipPrefix: String) {
                val list = runCatching { context.assets.list(assetPath) }.getOrNull().orEmpty()
                for (name in list) {
                    val childAsset = "$assetPath/$name"
                    val childZip = "$zipPrefix/$name"
                    val sub = runCatching { context.assets.list(childAsset) }.getOrNull().orEmpty()
                    if (sub.isNotEmpty()) {
                        addAssetFolder(childAsset, childZip)
                    } else {
                        zip.putNextEntry(ZipEntry(childZip))
                        context.assets.open(childAsset).use { it.copyTo(zip) }
                        zip.closeEntry()
                        entries++
                    }
                }
            }

            // 1) Complete Three.js + Universal Engine source project
            addAssetFolder("the_last_soldier_threejs", "threejs_project")

            // 2) Active Universal Engine data (Scene Graph, Smart Prefabs, Asset Rig Profiles, Rig Presets, Motion Graph & Cinema Studio State)
            addText("universal_engine/scene_graph.json", sceneJson)
            addText("universal_engine/smart_prefabs.json", prefabsJson)
            addText("universal_engine/asset_rig_profiles.json", assetProfilesJson)
            val resolvedRigJson = rigPresetsJson ?: AdvancedRigPresets(context).exportAllPresetsJson()
            val resolvedMotionJson = motionGraphJson ?: MotionGraphAndMatching.exportMotionGraphJson()
            val resolvedCinemaJson = cinemaStudioJson ?: CinemaStudioPersistence(context).exportExistingOrDefaultJson()
            addText("universal_engine/rig_presets.json", resolvedRigJson)
            addText("universal_engine/motion_graph.json", resolvedMotionJson)
            addText("universal_engine/cinema_studio_state.json", resolvedCinemaJson)

            // 3) THE LAST SOLDIER film manifests & audio sync data
            addText("production/shot_manifest.json", timeline.buildShotManifestJson())
            addText("production/audio_sync_manifest.json", timeline.buildAudioSyncManifestJson())

            val filmDir = File(context.filesDir, "last_soldier_production")
            val renderManifest = File(filmDir, "render_manifest.json")
            if (renderManifest.exists()) addText("production/render_manifest.json", renderManifest.readText())
            val reportFile = File(filmDir, "verification_report.json")
            if (reportFile.exists()) addText("production/verification_report.json", reportFile.readText())

            // 4) Real rendered GL production stills (if captured)
            val stillsDir = File(filmDir, "stills")
            stillsDir.listFiles()?.filter { it.extension.equals("png", ignoreCase = true) }?.forEach { png ->
                zip.putNextEntry(ZipEntry("production/stills/${png.name}"))
                png.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                entries++
            }
        }

        val downloadsUri = runCatching { saveToDownloads(outFile, fileName) }.getOrNull()
        val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        ZipExportResult(
            fileName = fileName,
            localFile = outFile,
            shareUri = shareUri,
            downloadsUri = downloadsUri,
            entryCount = entries,
            sizeBytes = outFile.length(),
        )
    }

    fun shareZip(result: ZipExportResult) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_SUBJECT, result.fileName)
            putExtra(Intent.EXTRA_STREAM, result.shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة حزمة إنتاج راكان ستوديو (ZIP)"))
    }

    private fun saveToDownloads(source: File, displayName: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/RakanStudio")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            context.contentResolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            uri
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "RakanStudio").apply { mkdirs() }
            val dst = File(dir, displayName)
            source.copyTo(dst, overwrite = true)
            Uri.fromFile(dst)
        }
    }
}
