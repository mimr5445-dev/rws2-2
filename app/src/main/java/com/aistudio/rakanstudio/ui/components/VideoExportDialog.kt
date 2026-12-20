package com.aistudio.rakanstudio.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aistudio.rakanstudio.export.*
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel
import kotlinx.coroutines.launch

@Composable
fun VideoExportDialog(
    viewModel: StudioViewModel,
    state: StudioUiState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportEngine = remember { VideoExportEngine(context.applicationContext, viewModel.catalogRepo) }

    var config by remember {
        mutableStateOf(
            VideoExportConfig(
                scope = VideoExportScope.FULL_SCENE,
                resolution = VideoResolutionPreset.FHD_1080,
                aspect = VideoAspectPreset.WIDE_16_9,
                fps = 30,
                quality = VideoQualityTier.HIGH,
                includeVfx = state.showVfxOverlay,
                includeFire = state.showFireOverlay,
                includeGrid = false,
            ),
        )
    }
    var status by remember { mutableStateOf<VideoExportStatus>(VideoExportStatus.Idle) }
    val activeShot = state.scenario.shots?.find { it.id == state.focusedShotId } ?: state.scenario.shots?.firstOrNull()
    val isBusy = status is VideoExportStatus.Preparing || status is VideoExportStatus.Exporting

    val (outW, outH) = config.targetSize()
    val exportDuration = if (config.scope == VideoExportScope.ACTIVE_SHOT && activeShot != null) {
        activeShot.duration
    } else {
        state.scenario.duration
    }
    val estFrames = (exportDuration * config.fps).toInt().coerceAtLeast(1)
    val estMb = ((config.targetBitrate(outW, outH).toLong() * exportDuration.toLong()) / 8_000_000f).coerceAtLeast(0.4f)

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 520.dp)
                .heightIn(max = 760.dp)
                .testTag("video_export_dialog"),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceDark,
            border = BorderStroke(1.dp, BorderWarmStrong),
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TintedIconSquare(
                            icon = Icons.Outlined.MovieCreation,
                            tint = AmberPrimary,
                            containerColor = AmberDim,
                            size = 42.dp,
                            iconSize = 22.dp,
                        )
                        Column {
                            Text(
                                text = "تصدير الفيديو السينمائي (MP4)",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = PaperText,
                            )
                            Text(
                                text = "${outW}×${outH} · ${config.fps} FPS · ~${"%.1f".format(estMb)} MB",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                                color = CyanBright,
                            )
                        }
                    }
                    if (!isBusy) {
                        HudSquareIconButton(
                            icon = Icons.Outlined.Close,
                            contentDescription = "إغلاق نافذة التصدير",
                            tint = PaperSoft,
                            containerColor = SurfaceElevated,
                            onClick = onDismiss,
                            modifier = Modifier.testTag("video_export_close_button"),
                        )
                    }
                }

                // Live Progress / Completed / Error Banner
                when (val st = status) {
                    is VideoExportStatus.Preparing -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CyanSurface,
                            border = BorderStroke(1.dp, BorderCyan),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = CyanBright,
                                    strokeWidth = 2.5.dp,
                                )
                                Text(st.message, style = MaterialTheme.typography.bodyMedium, color = PaperText)
                            }
                        }
                    }

                    is VideoExportStatus.Exporting -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianNight,
                            border = BorderStroke(1.dp, AmberBorder),
                            modifier = Modifier.fillMaxWidth().testTag("video_export_progress_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "جارٍ الريندر والتشفير...",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = AmberPrimary,
                                    )
                                    Text(
                                        text = "${(st.progress * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = OutfitLatin,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = CyanBright,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { st.progress },
                                    color = AmberPrimary,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "إطار ${st.currentFrame} / ${st.totalFrames}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MistMuted,
                                    )
                                    Text(
                                        text = "المتبقي ~${st.etaSeconds} ثانية",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MistMuted,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { exportEngine.requestCancel() },
                                    border = BorderStroke(1.dp, AccentCoral.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("video_export_cancel_button"),
                                ) {
                                    Icon(Icons.Outlined.Cancel, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("إلغاء التصدير", color = AccentCoral, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    is VideoExportStatus.Completed -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = AccentEmeraldBg,
                            border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth().testTag("video_export_done_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = AccentEmerald)
                                    Text(
                                        text = "تم حفظ الفيديو في معرض الجهاز",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = AccentEmerald,
                                    )
                                }
                                Text(
                                    text = "${st.width}×${st.height} · ${st.fps} FPS · ${"%.1f".format(st.durationSec)}s · ${"%.2f".format(st.sizeBytes / 1_048_576f)} MB",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = OutfitLatin),
                                    color = PaperText,
                                )
                                Text(
                                    text = st.fileName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                                    color = MistMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (st.clampedWarning != null) {
                                    Text(st.clampedWarning, style = MaterialTheme.typography.bodySmall, color = AmberPrimary)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = {
                                            val playIntent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(st.uri, "video/mp4")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            runCatching { context.startActivity(playIntent) }
                                                .onFailure { viewModel.showToast("لا يوجد مشغل فيديو متاح حاليًا") }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald, contentColor = ObsidianNight),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("video_export_play_button"),
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("تشغيل", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "video/mp4"
                                                putExtra(Intent.EXTRA_STREAM, st.uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            runCatching {
                                                context.startActivity(Intent.createChooser(shareIntent, "مشاركة الفيديو"))
                                            }
                                        },
                                        border = BorderStroke(1.dp, CyanBright),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("video_export_share_button"),
                                    ) {
                                        Icon(Icons.Outlined.Share, contentDescription = null, tint = CyanBright, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("مشاركة", color = CyanBright, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    is VideoExportStatus.Failed -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = AccentCoralBg,
                            border = BorderStroke(1.dp, AccentCoral),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = AccentCoral)
                                Text(st.message, style = MaterialTheme.typography.bodySmall, color = PaperText)
                            }
                        }
                    }

                    is VideoExportStatus.Cancelled -> {
                        Text("تم إلغاء التصدير.", style = MaterialTheme.typography.bodySmall, color = MistMuted)
                    }

                    is VideoExportStatus.Idle -> Unit
                }

                // Controls (disabled while encoding)
                AnimatedVisibility(visible = !isBusy) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 1. Scope selector (Full Scene vs Active Shot)
                        Text("نطاق التصدير", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = PaperSoft)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VideoExportScope.entries.forEach { sc ->
                                val selected = config.scope == sc
                                val subtitle = if (sc == VideoExportScope.ACTIVE_SHOT && activeShot != null) {
                                    "${activeShot.title} (${"%.1f".format(activeShot.duration)}s)"
                                } else if (sc == VideoExportScope.FULL_SCENE) {
                                    "${"%.1f".format(state.scenario.duration)}s · ${state.scenario.shots?.size ?: 1} لقطة"
                                } else sc.description
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) AmberDim else SurfaceElevated,
                                    border = BorderStroke(1.dp, if (selected) AmberPrimary else BorderWarm),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { config = config.copy(scope = sc) }
                                        .testTag("export_scope_${sc.name.lowercase()}"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = sc.label,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = if (selected) AmberPrimary else PaperText,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MistMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        // 2. Output Resolution (720p, 1080p, 2K, 4K)
                        Text("دقة الإخراج", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = PaperSoft)
                        VideoResolutionPreset.entries.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEach { res ->
                                    val selected = config.resolution == res
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) CyanSurface else SurfaceElevated,
                                        border = BorderStroke(1.dp, if (selected) CyanBright else BorderWarm),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 54.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { config = config.copy(resolution = res) }
                                            .testTag("export_res_${res.name.lowercase()}"),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = res.label,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFamily = OutfitLatin,
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                                color = if (selected) CyanBright else PaperText,
                                            )
                                            Text(
                                                text = res.badge,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = MistMuted,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Aspect Ratio & Frame Rate (FPS)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("الأبعاد", style = MaterialTheme.typography.labelMedium, color = PaperSoft)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    VideoAspectPreset.entries.forEach { ar ->
                                        val sel = config.aspect == ar
                                        PillSelectButton(
                                            label = ar.label,
                                            selected = sel,
                                            activeBg = AccentPurple,
                                            activeFg = PaperText,
                                            modifier = Modifier.weight(1f).testTag("export_aspect_${ar.name.lowercase()}"),
                                            onClick = { config = config.copy(aspect = ar) },
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("معدل الإطارات (FPS)", style = MaterialTheme.typography.labelMedium, color = PaperSoft)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(24, 30, 60).forEach { f ->
                                        val sel = config.fps == f
                                        PillSelectButton(
                                            label = "$f",
                                            selected = sel,
                                            activeBg = AmberPrimary,
                                            activeFg = AmberOnPrimary,
                                            modifier = Modifier.weight(1f).testTag("export_fps_$f"),
                                            onClick = { config = config.copy(fps = f) },
                                        )
                                    }
                                }
                            }
                        }

                        // 4. Bitrate / Encoding Quality
                        Text("جودة الضغط والوضوح", style = MaterialTheme.typography.labelMedium, color = PaperSoft)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VideoQualityTier.entries.forEach { qt ->
                                PillSelectButton(
                                    label = qt.label,
                                    selected = config.quality == qt,
                                    activeBg = AccentEmerald,
                                    activeFg = ObsidianNight,
                                    modifier = Modifier.weight(1f).testTag("export_quality_${qt.name.lowercase()}"),
                                    onClick = { config = config.copy(quality = qt) },
                                )
                            }
                        }

                        // Summary line
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianNight,
                            border = BorderStroke(1.dp, BorderWarm),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "سيتم تصدير $estFrames إطارًا بتقنية H.264 MP4 مع حفظ الإضاءة الحجمية والطقس وفيزياء الملابس.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MistMuted,
                                modifier = Modifier.padding(10.dp),
                            )
                        }

                        // Primary Export CTA Button
                        Button(
                            onClick = {
                                val shotRig = (activeShot)?.lighting?.stageRig
                                status = VideoExportStatus.Preparing("جارٍ تجهيز المسرح ثلاثي الأبعاد...")
                                scope.launch {
                                    val result = exportEngine.export(
                                        scenario = state.scenario,
                                        config = config,
                                        activeShotId = activeShot?.id,
                                        showRigOverlay = state.showRigOverlay,
                                        sunElevation = state.sunElevation,
                                        sunAzimuth = state.sunAzimuth,
                                        stageRig = shotRig,
                                        orbitYaw = state.orbitYaw,
                                        orbitPitch = state.orbitPitch,
                                        orbitDist = state.orbitDist,
                                        panX = state.panX / 25f,
                                        panZ = state.panY / 25f,
                                        onStatus = { status = it },
                                    )
                                    status = result
                                    if (result is VideoExportStatus.Completed) {
                                        viewModel.showToast("تم تصدير الفيديو بنجاح إلى المعرض")
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberPrimary,
                                contentColor = AmberOnPrimary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("video_export_start_button"),
                        ) {
                            Icon(Icons.Outlined.VideoFile, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "بدء التصدير بجودة ${config.resolution.label}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
            }
        }
    }
}
