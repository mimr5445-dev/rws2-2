package com.aistudio.rakanstudio.ui.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import com.aistudio.rakanstudio.film.*
import com.aistudio.rakanstudio.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun BedroomFilmExportDialog(
    exporter: FilmVideoExporter,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedScope by remember { mutableStateOf(FilmExportScope.FULL_FILM) }
    var includeAudio by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<FilmExportStatus>(FilmExportStatus.Idle) }

    val busy = status is FilmExportStatus.Preparing || status is FilmExportStatus.Exporting

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 520.dp)
                .wrapContentHeight(),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceDrawer,
            border = BorderStroke(1.dp, BorderWarmStrong),
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.MovieCreation, contentDescription = null, tint = AmberPrimary)
                        Column {
                            Text(
                                text = "تصدير فيلم المعركة MP4",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = PaperText,
                            )
                            Text(
                                text = "1920×1080 · 24 FPS · H.264 + صوت AAC",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                                color = CyanBright,
                            )
                        }
                    }
                    IconButton(
                        onClick = { if (!busy) onDismiss() },
                        enabled = !busy,
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "إغلاق", tint = MistMuted)
                    }
                }

                HorizontalDivider(color = BorderWarm)

                if (!busy && status !is FilmExportStatus.Completed) {
                    Text(
                        text = "نطاق التصدير",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = PaperSoft,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilmExportScope.entries.forEach { opt ->
                            val active = selectedScope == opt
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) AmberDim.copy(alpha = 0.72f) else SurfaceElevated,
                                border = BorderStroke(1.dp, if (active) AmberPrimary else BorderWarm),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { selectedScope = opt }
                                    .testTag("film_export_scope_${opt.name.lowercase()}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text(
                                            text = opt.label,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = if (active) AmberPrimary else PaperText,
                                        )
                                        Text(
                                            text = opt.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MistMuted,
                                        )
                                    }
                                    if (active) {
                                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = AmberPrimary)
                                    }
                                }
                            }
                        }
                    }

                    // Audio Toggle
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, BorderWarm),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("دمج الموسيقى ومؤثرات المعركة (AAC)", style = MaterialTheme.typography.labelLarge, color = PaperText)
                                Text("توليد صوت متزامن مع الانفجارات والطلقات", style = MaterialTheme.typography.labelSmall, color = MistMuted)
                            }
                            Switch(
                                checked = includeAudio,
                                onCheckedChange = { includeAudio = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianNight,
                                    checkedTrackColor = CyanBright,
                                ),
                            )
                        }
                    }

                    if (status is FilmExportStatus.Failed) {
                        val msg = (status as FilmExportStatus.Failed).message
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = AccentCoral)
                    } else if (status is FilmExportStatus.Cancelled) {
                        Text("تم إلغاء عملية التصدير.", style = MaterialTheme.typography.bodySmall, color = AmberPrimary)
                    }

                    Button(
                        onClick = {
                            status = FilmExportStatus.Preparing("جارٍ بدء التصيير...")
                            scope.launch {
                                status = exporter.export(
                                    scope = selectedScope,
                                    includeAudio = includeAudio,
                                    onStatus = { status = it },
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("film_start_export_button"),
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("ابدأ التصدير إلى معرض الجهاز", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                    }
                } else if (busy) {
                    val exp = status as? FilmExportStatus.Exporting
                    val prep = status as? FilmExportStatus.Preparing
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = prep?.message ?: "جارٍ تصيير: ${exp?.actTitle ?: ""}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                        )
                        LinearProgressIndicator(
                            progress = { exp?.progress ?: 0.05f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = AmberPrimary,
                            trackColor = SurfaceElevated,
                        )
                        if (exp != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${exp.currentFrame} / ${exp.totalFrames} إطار (${(exp.progress * 100).toInt()}%)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                                    color = CyanBright,
                                )
                                Text(
                                    text = "المتبقي ~ ${exp.etaSeconds} ث",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MistMuted,
                                )
                            }
                            Text(
                                text = "دقة الإخراج: ${exp.width}×${exp.height} · 24 FPS",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                                color = MistMuted,
                            )
                        }
                        OutlinedButton(
                            onClick = { exporter.requestCancel() },
                            border = BorderStroke(1.dp, AccentCoral),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text("إلغاء التصدير", color = AccentCoral, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                } else if (status is FilmExportStatus.Completed) {
                    val done = status as FilmExportStatus.Completed
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AccentEmeraldBg,
                        border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Outlined.Verified, contentDescription = null, tint = AccentEmerald)
                                Text(
                                    text = "تم التصيير والتحقق من الملف بنجاح",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AccentEmerald,
                                )
                            }
                            val sizeMb = done.sizeBytes / (1024f * 1024f)
                            Text(
                                text = "الدقة: ${done.width}×${done.height} · ${done.fps} FPS · ${done.frameCount} إطار",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = OutfitLatin),
                                color = PaperText,
                            )
                            Text(
                                text = "المدة المتحققة: ${"%.1f".format(done.durationSec)} ثانية · الحجم: ${"%.2f".format(sizeMb)} MB · المسارات: ${done.trackCount} ${if (done.hasAudio) "(فيديو + صوت AAC)" else "(فيديو فقط)"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = PaperSoft,
                            )
                            done.clampedWarning?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = AmberPrimary)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                val play = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(done.uri, "video/mp4")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(play) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("تشغيل")
                        }
                        OutlinedButton(
                            onClick = {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/mp4"
                                    putExtra(Intent.EXTRA_STREAM, done.uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(Intent.createChooser(share, "مشاركة فيلم المعركة")) }
                            },
                            border = BorderStroke(1.dp, CyanBright),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, tint = CyanBright)
                            Spacer(Modifier.width(4.dp))
                            Text("مشاركة", color = CyanBright)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BedroomFilmReportDialog(
    controller: FilmTimelineController,
    exporter: FilmVideoExporter,
    onJumpToFrame: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var previews by remember { mutableStateOf<List<FilmKeyframePreview>>(emptyList()) }
    var loadingPreviews by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        previews = exporter.captureKeyframePreviews(420, 236)
        loadingPreviews = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f)
                .widthIn(max = 600.dp),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceDrawer,
            border = BorderStroke(1.dp, BorderWarmStrong),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Description, contentDescription = null, tint = CyanBright)
                        Text(
                            text = "تقرير التسليم واللقطات المرجعية",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "إغلاق", tint = MistMuted)
                    }
                }
                HorizontalDivider(color = BorderWarm)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // 1. Live Captured Keyframe Snapshots (1 per act)
                    Text("صور معاينة حية من المراحل الخمس (اضغط للانتقال)", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = AmberPrimary)
                    if (loadingPreviews) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = SurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = AmberPrimary, modifier = Modifier.size(28.dp))
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            previews.forEach { prev ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = SurfaceElevated,
                                    border = BorderStroke(1.dp, BorderWarmStrong),
                                    modifier = Modifier
                                        .width(210.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            onJumpToFrame(prev.frameIndex)
                                            onDismiss()
                                        },
                                ) {
                                    Column {
                                        Image(
                                            bitmap = prev.bitmap.asImageBitmap(),
                                            contentDescription = prev.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(118.dp),
                                        )
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(prev.title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("إطار ${prev.frameIndex} · ${"%.1f".format(prev.frameIndex / 24f)} ث", style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin), color = CyanBright)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Camera Coordinates & Lens Specs
                    Text("إحداثيات الكاميرات الرئيسية وعدساتها (${controller.cameraDirector.shots.size} لقطة)", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = CyanBright)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        controller.cameraDirector.shots.forEach { sh ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, BorderWarm),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onJumpToFrame(sh.startFrame)
                                        onDismiss()
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sh.title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = PaperText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val p = sh.keyCamPos
                                        Text(
                                            text = "Pos(${p.first.toInt()}, ${p.second.toInt()}, ${p.third.toInt()}) سم · ${sh.moveType}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin, fontSize = 10.sp),
                                            color = MistMuted,
                                        )
                                    }
                                    StatusPillBadge(
                                        text = "${sh.focalMm}mm",
                                        tint = AmberPrimary,
                                        containerColor = AmberDim,
                                        useLatinFont = true,
                                    )
                                }
                            }
                        }
                    }

                    // 3. Systems Summary
                    ReportSpecCard(
                        title = "نظام الشخصيات والحركة والفيزياء",
                        body = "فصيلان متميزان (5 الفريق الأحمر مقابل 5 الفريق الأزرق) بطول 10 سم لكل مقاتل مع هيكل عظمي هجين وعباءات ديناميكية للقائدين. يتحرك كل مقاتل على مسار زمني متصل (0..7199) دون انتقالات مفاجئة، مع تصادمات AABB، جاذبية بالمقياس السنتيمتري، تموج الستائر وتذبذب الأغراض بفعل موجات الانفجار، وتطاير قصاصات الورق.",
                    )
                    ReportSpecCard(
                        title = "قائمة المؤثرات البصرية والإضاءة والصوت",
                        body = "ومضات إطلاق، خطوط مقذوفات مضيئة، شرارات ارتطام، 10 انفجارات متدرجة بحلقات صدمة ودخان، آثار احتراق دائمة، أشعة ضوء حجمية عبر النافذة وغبار متطاير، إضاءة سقفية ومصباح جانبي مع ومضات الانفجارات، عمق ميدان ماكرو وتوهج Bloom. الصوت الإجرائي يولّد موسيقى سينمائية متصاعدة وطلقات وانفجارات متزامنة (AAC داخل MP4).",
                    )
                    ReportSpecCard(
                        title = "بيئة التصيير والتحسينات المقترحة",
                        body = "تم التنفيذ محلياً داخل OpenGL ES 2.0 + مُشفّر عتادي H.264/AAC بدلاً من Three.js/FFmpeg لتشغيله وتصديره مباشرة من الجهاز مع ضمان حتمية كل إطار (0..7199). لإصدار مستقبلي يمكن إضافة خرائط إكساء (Normal/Roughness Maps) عالية الدقة للأثاث واللحاف وزيادة عدد المجسمات المتحركة للخلفية.",
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportSpecCard(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianNight,
        border = BorderStroke(1.dp, BorderWarm),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = PaperText)
            Text(body, style = MaterialTheme.typography.bodySmall, color = PaperSoft, lineHeight = 19.sp)
        }
    }
}
