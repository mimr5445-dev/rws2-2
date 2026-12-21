package com.aistudio.rakanstudio.ui.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aistudio.rakanstudio.engine.OpenAssetImporter
import com.aistudio.rakanstudio.engine.SceneGraphManager
import com.aistudio.rakanstudio.engine.SmartPrefabLibrary
import com.aistudio.rakanstudio.engine.UniversalBundleExporter
import com.aistudio.rakanstudio.lastsoldier.*
import com.aistudio.rakanstudio.ui.theme.*
import kotlinx.coroutines.launch

/** Floating compact director inspector pill showing live lens, lighting mood & character status. */
@Composable
fun LastSoldierInspectorCard(
    frameState: LastSoldierFrameState,
    modifier: Modifier = Modifier,
) {
    val shot = frameState.shot
    val red = frameState.soldiers.getOrNull(0)
    val blue = frameState.soldiers.getOrNull(1)
    val warmPct = (frameState.lighting.warmth01 * 100f).toInt()

    Surface(
        modifier = modifier.widthIn(max = 310.dp),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceHudSolid,
        border = BorderStroke(1.dp, BorderWarmStrong),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPillBadge(
                    text = "${shot.code} · ${shot.focalMm}mm",
                    tint = AmberPrimary,
                    containerColor = AmberDim,
                )
                StatusPillBadge(
                    text = "دفء ${warmPct}%",
                    tint = if (warmPct >= 50) AmberPrimary else CyanBright,
                    containerColor = if (warmPct >= 50) AmberDim else CyanSurface,
                )
            }
            Text(
                text = "${shot.titleAr} — ${shot.titleEn}",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = PaperText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = shot.emotionalBeat,
                style = MaterialTheme.typography.bodySmall,
                color = PaperSoft,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            HorizontalDivider(color = BorderWarm, thickness = 0.8.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "الأحمر: ${red?.statusLabelAr ?: "—"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                    color = AccentCoral,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "الأزرق: ${blue?.statusLabelAr ?: "—"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                    color = CyanBright,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "الكاميرا: ${shot.moveLabel} · الإضاءة: ${shot.moodLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MistMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Progressive 10-batch MP4 export & resume console with live progress and honest verification status. */
@Composable
fun LastSoldierBatchDialog(
    pipeline: LastSoldierRenderPipeline,
    onDismiss: () -> Unit,
    onOpenReport: () -> Unit,
) {
    val state by pipeline.state.collectAsState()
    val scope = rememberCoroutineScope()
    var animaticMode by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = { if (!state.isRunning) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceDark,
            border = BorderStroke(1.dp, BorderWarmStrong),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "خط التصيير بالدفعات — آخر جندي",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                        )
                        Text(
                            text = "2,160 إطار · 24 FPS · 90.0 ث · AAC ستيريو 48 kHz",
                            style = MaterialTheme.typography.bodySmall,
                            color = MistMuted,
                        )
                    }
                    IconButton(
                        onClick = { if (!state.isRunning) onDismiss() },
                        enabled = !state.isRunning,
                        modifier = Modifier.testTag("last_soldier_batch_close_button"),
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "إغلاق", tint = MistMuted)
                    }
                }

                // Mode selector (Animatic 640x360 vs Final 1920x1080)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !animaticMode,
                        onClick = { if (!state.isRunning) animaticMode = false },
                        label = { Text("جودة نهائية 1920×1080", maxLines = 1) },
                        enabled = !state.isRunning,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberDim,
                            selectedLabelColor = AmberPrimary,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("last_soldier_mode_final_chip"),
                    )
                    FilterChip(
                        selected = animaticMode,
                        onClick = { if (!state.isRunning) animaticMode = true },
                        label = { Text("معاينة سريعة 640×360", maxLines = 1) },
                        enabled = !state.isRunning,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanSurface,
                            selectedLabelColor = CyanBright,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("last_soldier_mode_animatic_chip"),
                    )
                }

                // Overall progress card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianNight,
                    border = BorderStroke(1.dp, BorderWarm),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.statusText,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = PaperText,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${state.manifest.completedBatches}/10",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = OutfitLatin),
                                color = AmberPrimary,
                            )
                        }
                        val overallProgress = ((state.manifest.completedFrames + state.activeBatchFrame).toFloat() /
                            LastSoldierSpecs.TOTAL_FRAMES.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { overallProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(99.dp)),
                            color = if (state.errorBanner != null) AccentCoral else AmberPrimary,
                            trackColor = SurfaceElevated,
                        )
                        if (state.isRunning) {
                            Text(
                                text = "الدفعة ${state.activeShotNumber}: ${state.activeBatchFrame}/${state.activeBatchTotal} إطار · المتبقي ≈ ${state.etaSeconds} ث",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                                color = CyanBright,
                            )
                        }
                        state.errorBanner?.let { err ->
                            Text(text = err, style = MaterialTheme.typography.bodySmall, color = AccentCoral)
                        }
                    }
                }

                // 10 Shot-aligned batch status list
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(state.manifest.batches, key = { it.shot.code }) { batch ->
                        val badgeColor = when (batch.status) {
                            BatchStatus.DONE -> AccentEmerald
                            BatchStatus.RUNNING -> AmberPrimary
                            BatchStatus.FAILED -> AccentCoral
                            BatchStatus.PENDING -> MistMuted
                        }
                        val badgeBg = when (batch.status) {
                            BatchStatus.DONE -> AccentEmeraldBg
                            BatchStatus.RUNNING -> AmberDim
                            BatchStatus.FAILED -> AccentCoralBg
                            BatchStatus.PENDING -> SurfaceElevated
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, if (batch.status == BatchStatus.RUNNING) AmberBorder else BorderWarm),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "${batch.shot.code} · ${batch.shot.titleAr} (${batch.shot.titleEn})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = PaperText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "إطارات ${batch.shot.startFrame}–${batch.shot.endFrame} (${batch.shot.frameCount} إطاراً · ${batch.shot.durationSec.toInt()} ث)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MistMuted,
                                    )
                                }
                                StatusPillBadge(
                                    text = batch.status.labelAr,
                                    tint = badgeColor,
                                    containerColor = badgeBg,
                                )
                            }
                        }
                    }
                }

                // Action controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.isRunning) {
                        Button(
                            onClick = { pipeline.requestCancel() },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCoral, contentColor = PaperText),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("last_soldier_batch_cancel_button"),
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("إيقاف مؤقت")
                        }
                    } else {
                        Button(
                            onClick = {
                                scope.launch { pipeline.runOrResumeFullRender(animaticLowRes = animaticMode) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("last_soldier_batch_start_button"),
                        ) {
                            Icon(Icons.Filled.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            val label = if (state.manifest.completedBatches in 1..9) "استئناف الدفعات" else "بدء التصدير MP4"
                            Text(label, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                pipeline.resetAllBatches(
                                    if (animaticMode) 640 else LastSoldierSpecs.EXPORT_WIDTH,
                                    if (animaticMode) 360 else LastSoldierSpecs.EXPORT_HEIGHT,
                                )
                            },
                            border = BorderStroke(1.dp, BorderWarmStrong),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("last_soldier_batch_reset_button"),
                        ) {
                            Text("إعادة", color = PaperSoft)
                        }
                    }
                }
                if (state.report != null) {
                    TextButton(
                        onClick = onOpenReport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("last_soldier_open_verified_report_button"),
                    ) {
                        Icon(Icons.Filled.Verified, contentDescription = null, tint = AccentEmerald, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("عرض تقرير التحقق النهائي", color = AccentEmerald)
                    }
                }
            }
        }
    }
}

/** Delivery report displaying all 10 real rendered GL shot stills, acceptance checklist & JSON share. */
@Composable
fun LastSoldierReportDialog(
    pipeline: LastSoldierRenderPipeline,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by pipeline.state.collectAsState()
    var stills by remember { mutableStateOf<List<ShotStillPreview>>(emptyList()) }
    var loadingStills by remember { mutableStateOf(true) }
    var exportingZip by remember { mutableStateOf(false) }
    var zipMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        stills = pipeline.captureAllShotStills(420, 236)
        loadingStills = false
    }

    fun shareText(title: String, content: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, content)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 600.dp)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceDark,
            border = BorderStroke(1.dp, BorderWarmStrong),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "تقرير التسليم واللقطات المرجعية",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                        )
                        Text(
                            text = "THE LAST SOLDIER · 10 لقطات · 2,160 إطار",
                            style = MaterialTheme.typography.bodySmall,
                            color = MistMuted,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("last_soldier_report_close_button"),
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "إغلاق", tint = MistMuted)
                    }
                }

                // Scrollable body
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 10 real rendered GL stills gallery
                    item {
                        Text(
                            text = "اللقطات العشر الملتقطة فعلياً من المحرك ثلاثي الأبعاد",
                            style = MaterialTheme.typography.labelLarge,
                            color = AmberPrimary,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (loadingStills) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = AmberPrimary)
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                stills.forEach { st ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = ObsidianNight,
                                        border = BorderStroke(1.dp, BorderWarm),
                                        modifier = Modifier.width(210.dp),
                                    ) {
                                        Column {
                                            Image(
                                                bitmap = st.bitmap.asImageBitmap(),
                                                contentDescription = "${st.shot.code} ${st.shot.titleAr}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(118.dp),
                                            )
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = "${st.shot.code} · ${st.shot.titleAr}",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = PaperText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "إطار ${st.shot.representativeFrame} · ${st.shot.focalMm}mm",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MistMuted,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Honest verification report
                    item {
                        Text(
                            text = "حالة فحص القبول النهائي",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanBright,
                        )
                        Spacer(Modifier.height(6.dp))
                        val r = state.report
                        if (r == null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ObsidianNight,
                                border = BorderStroke(1.dp, AmberBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "لم يتم تصدير ملف MP4 النهائي بعد",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = AmberPrimary,
                                    )
                                    Text(
                                        text = "اللقطات المرجعية العشر جاهزة للمعاينة. ابدأ تصيير الدفعات لإنشاء THE_LAST_SOLDIER_FINAL.mp4 والتحقق الآلي من المدة والدقة والصوت الستيريو 48 kHz.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PaperSoft,
                                    )
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                r.checks.forEach { chk ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = SurfaceElevated,
                                        border = BorderStroke(1.dp, BorderWarm),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (chk.passed) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                                contentDescription = null,
                                                tint = if (chk.passed) AccentEmerald else AmberPrimary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(chk.labelAr, style = MaterialTheme.typography.labelMedium, color = PaperText)
                                                Text(chk.detailAr, style = MaterialTheme.typography.bodySmall, color = MistMuted)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // JSON manifest export buttons
                    item {
                        Text(
                            text = "ملفات الإنتاج والمخططات (JSON)",
                            style = MaterialTheme.typography.labelLarge,
                            color = PaperSoft,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { shareText("shot_manifest.json", pipeline.getShotManifestJson()) },
                                border = BorderStroke(1.dp, BorderWarmStrong),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("مخطط اللقطات", color = PaperText)
                            }
                            OutlinedButton(
                                onClick = { shareText("audio_sync_manifest.json", pipeline.getAudioSyncManifestJson()) },
                                border = BorderStroke(1.dp, BorderWarmStrong),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("مزامنة الصوت", color = PaperText)
                            }
                            OutlinedButton(
                                onClick = { shareText("render_manifest.json", pipeline.getRenderManifestJson()) },
                                border = BorderStroke(1.dp, BorderWarmStrong),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("حالة الدفعات", color = PaperText)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (exportingZip) return@Button
                                exportingZip = true
                                zipMessage = null
                                scope.launch {
                                    runCatching {
                                        val appCtx = context.applicationContext
                                        val prefabs = SmartPrefabLibrary(appCtx)
                                        val graph = SceneGraphManager(appCtx)
                                        val importer = OpenAssetImporter(appCtx)
                                        val exporter = UniversalBundleExporter(appCtx)
                                        val sceneDoc = graph.loadOrSeedScene(prefabs)
                                        val res = exporter.exportProductionBundle(
                                            sceneJson = graph.exportSceneJson(sceneDoc),
                                            prefabsJson = prefabs.exportLibraryJson(),
                                            assetProfilesJson = importer.exportProfilesJson(),
                                        )
                                        zipMessage = "تم حفظ ${res.fileName} (${res.entryCount} ملف)"
                                        exporter.shareZip(res)
                                    }.onFailure { err ->
                                        zipMessage = "تعذّر إنشاء حزمة ZIP: ${err.message}"
                                    }
                                    exportingZip = false
                                }
                            },
                            enabled = !exportingZip,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentEmerald,
                                contentColor = ObsidianNight,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("last_soldier_export_zip_bundle_button"),
                        ) {
                            if (exportingZip) {
                                CircularProgressIndicator(
                                    color = ObsidianNight,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                )
                            } else {
                                Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (exportingZip) "جارٍ تجهيز حزمة ZIP..." else "تصدير حزمة ZIP كاملة",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        zipMessage?.let { msg ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (msg.startsWith("تعذّر")) AccentCoral else AccentEmerald,
                            )
                        }
                    }
                }
            }
        }
    }
}
