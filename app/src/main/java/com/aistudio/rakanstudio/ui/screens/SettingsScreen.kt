package com.aistudio.rakanstudio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.rakanstudio.BuildConfig
import com.aistudio.rakanstudio.ui.components.GridBackdrop
import com.aistudio.rakanstudio.ui.components.StatusPillBadge
import com.aistudio.rakanstudio.ui.components.TintedIconSquare
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.UpdateStatus
import com.aistudio.rakanstudio.ui.viewmodel.UpdateUiState
import com.aistudio.rakanstudio.ui.viewmodel.UpdateViewModel
import com.aistudio.rakanstudio.update.UpdateRelease
import com.aistudio.rakanstudio.update.formatBytes
import com.aistudio.rakanstudio.update.formatSpeed
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val UpdateGreen = Color(0xFF22C55E)
private val UpdateGreenDim = Color(0xFF0C2A18)
private val UpdateGreenBorder = Color(0x6622C55E)

@Composable
fun SettingsScreen(
    viewModel: UpdateViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showConfirmDialog by remember { mutableStateOf(false) }
    var showPermissionDialog by remember { mutableStateOf(false) }

    // Refresh the update feed every time the user opens Settings — unless a
    // download / pending install is already in flight.
    LaunchedEffect(Unit) {
        val current = viewModel.state.value
        val busy = current.status == UpdateStatus.Downloading ||
            current.status == UpdateStatus.ReadyToInstall ||
            current.status == UpdateStatus.InstallLaunched
        if (!busy) viewModel.checkForUpdates(silent = false)
    }
    LaunchedEffect(state.status) {
        if (state.status == UpdateStatus.NeedsPermission) showPermissionDialog = true
    }

    GridBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "الإعدادات",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                        )
                        Text(
                            text = "التحديثات · التثبيت · عن التطبيق",
                            style = MaterialTheme.typography.bodySmall,
                            color = MistMuted,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceDark,
                        border = BorderStroke(1.dp, BorderWarmStrong),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onBack)
                            .testTag("settings_back_button"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ArrowForward,
                                    contentDescription = null,
                                    tint = PaperText,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "رجوع",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PaperText,
                                )
                            }
                        }
                    }
                }
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    UpdatesCard(
                        state = state,
                        onCheck = { viewModel.checkForUpdates(silent = false) },
                        onDownload = { showConfirmDialog = true },
                        onCancelDownload = viewModel::cancelDownload,
                        onInstallPending = viewModel::installPending,
                    )
                }

                item {
                    DiagnosticsCard(state = state, onRecheck = { viewModel.checkForUpdates(silent = false) })
                }

                item {
                    SectionHeading(icon = Icons.Outlined.History, title = "سجل التحديثات", subtitle = "كل إصدار وما أُضيف فيه")
                }

                val history = state.manifest?.history.orEmpty()
                    .ifEmpty { state.manifest?.latest?.let { listOf(it) } ?: emptyList() }
                    .sortedByDescending { it.versionCode }
                    .distinctBy { it.versionCode }

                if (history.isEmpty()) {
                    item {
                        EmptyHistoryCard(state)
                    }
                } else {
                    items(history, key = { it.versionCode }) { release ->
                        ReleaseHistoryCard(
                            release = release,
                            isInstalled = release.versionCode == state.currentVersionCode,
                            isLatest = release.versionCode == (state.manifest?.latest?.versionCode ?: -1),
                            isUpdateTarget = release.versionCode == state.available?.versionCode,
                            onOpenPage = { viewModel.openReleasePage(release.releasePageUrl) },
                        )
                    }
                }

                item {
                    SectionHeading(icon = Icons.Outlined.Tune, title = "عام", subtitle = "سلوك التحديث والتنزيل")
                }

                item {
                    val cachedBytes = remember(state.status, state.pendingApkPath) {
                        viewModel.cachedDownloadBytes()
                    }
                    GeneralSettingsCard(
                        autoCheck = state.autoCheckOnStart,
                        onAutoCheckChange = viewModel::setAutoCheckOnStart,
                        cachedBytes = cachedBytes,
                        onClearDownloads = viewModel::clearDownloads,
                    )
                }

                item {
                    SectionHeading(icon = Icons.Outlined.Info, title = "عن التطبيق", subtitle = "الإصدار والتوقيع")
                }

                item {
                    AboutCard(state = state)
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    if (showConfirmDialog) {
        val release = state.available
        if (release != null) {
            AlertDialog(
                onDismissRequest = { showConfirmDialog = false },
                containerColor = SurfaceElevated,
                titleContentColor = PaperText,
                textContentColor = PaperSoft,
                title = {
                    Text("هل تريد التحديث؟", fontWeight = FontWeight.Bold)
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (release.hasPatchFor(state.currentVersionCode)) {
                                "سيتم تنزيل التحديث الجزئي ${release.patchSizeLabel} فقط (بدل ${release.sizeLabel}) " +
                                    "ثم يُعاد بناء الحزمة الكاملة على جهازك وتُفتح نافذة مثبّت النظام."
                            } else {
                                "سيتم تنزيل الإصدار ${release.versionName} (${release.sizeLabel}) ثم فتح مثبّت النظام لإكمال التثبيت."
                            }
                        )
                        Text(
                            "لن يتوقف التنزيل عند خروجك من الشاشة، والتثبيت يتم بواسطة مثبّت النظام المستقل — لا داخل التطبيق.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MistMuted,
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showConfirmDialog = false
                            viewModel.downloadAndInstall()
                        },
                        modifier = Modifier.testTag("update_confirm_button"),
                    ) {
                        Text("تحديث الآن", color = UpdateGreen, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showConfirmDialog = false }) {
                        Text("إلغاء", color = PaperSoft)
                    }
                },
            )
        } else {
            showConfirmDialog = false
        }
    }

    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            containerColor = SurfaceElevated,
            titleContentColor = PaperText,
            textContentColor = PaperSoft,
            title = { Text("السماح بتثبيت التحديث", fontWeight = FontWeight.Bold) },
            text = {
                Text("يحتاج التطبيق إلى إذن «تثبيت تطبيقات غير معروفة» ليتمكن من فتح مثبّت النظام. فعّل الإذن ثم عد للتطبيق.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionDialog = false
                    viewModel.openUnknownSourcesSettings()
                }) { Text("فتح الإعدادات", color = AmberPrimary, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionDialog = false }) { Text("لاحقًا", color = PaperSoft) }
            },
        )
    }
}

@Composable
private fun DiagnosticsCard(state: UpdateUiState, onRecheck: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val serverLatest = state.manifest?.latest
    val timeLabel = state.lastCheckedAt?.let { millis ->
        java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(millis))
    } ?: "—"

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderWarm),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BugReport,
                        contentDescription = null,
                        tint = CyanBright,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "تشخيص التحديثات",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PaperText,
                    )
                }
                Text(
                    text = if (expanded) "إخفاء" else "تفاصيل",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanBright,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("update_diagnostics_toggle"),
                )
            }

            InfoRow("آخر فحص", timeLabel)
            InfoRow(
                "أحدث إصدار على الخادم",
                if (serverLatest != null) "${serverLatest.versionName} (${serverLatest.versionCode})" else "غير متاح",
                valueColor = if (serverLatest != null && serverLatest.versionCode > state.currentVersionCode) UpdateGreen else PaperText,
            )
            InfoRow("الإصدار المثبّت", "${state.currentVersionName} (${state.currentVersionCode})")
            if (state.lastDownloadedBytes > 0L) {
                InfoRow(
                    "آخر تنزيل",
                    (if (state.usedPatch) "جزئي · " else "كامل · ") + formatBytes(state.lastDownloadedBytes),
                    valueColor = if (state.usedPatch) UpdateGreen else PaperText,
                )
            }

            if (expanded) {
                state.lastSource?.let { source ->
                    Text(
                        text = "المصدر: $source",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = OutfitLatin,
                            fontSize = 9.sp,
                        ),
                        color = MistMuted,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceNight3,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        val lines = state.diagnostics.takeLast(12).ifEmpty { listOf("لا يوجد سجل بعد — اضغط «فحص الآن».") }
                        lines.forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = OutfitLatin,
                                    fontSize = 9.sp,
                                ),
                                color = PaperSoft,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onRecheck)
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "فحص الآن",
                        style = MaterialTheme.typography.labelLarge,
                        color = CyanBright,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TintedIconSquare(
            icon = icon,
            tint = CyanBright,
            containerColor = CyanSurface,
            size = 36.dp,
            iconSize = 18.dp,
            cornerRadius = 10.dp,
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = PaperText,
            )
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MistMuted)
        }
    }
}

@Composable
private fun UpdatesCard(
    state: UpdateUiState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallPending: () -> Unit,
) {
    val release = state.available
    val available = state.status == UpdateStatus.Available ||
        state.status == UpdateStatus.Downloading ||
        state.status == UpdateStatus.ReadyToInstall ||
        state.status == UpdateStatus.NeedsPermission ||
        state.status == UpdateStatus.InstallLaunched ||
        state.status == UpdateStatus.Failed

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, if (available) UpdateGreenBorder else BorderWarm),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TintedIconSquare(
                    icon = Icons.Outlined.SystemUpdate,
                    tint = if (available) UpdateGreen else AmberPrimary,
                    containerColor = if (available) UpdateGreenDim else AmberDim,
                    size = 46.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "تحديثات التطبيق",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                    )
                    Text(
                        text = "الإصدار المثبّت ${state.currentVersionName} · ${state.currentVersionCode}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = OutfitLatin),
                        color = MistMuted,
                    )
                }
                StatusBadgeForStatus(state.status, available)
            }

            HorizontalDivider(color = BorderWarm)

            when (state.status) {
                UpdateStatus.Checking -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = CyanBright,
                    )
                    Text("جارٍ التحقق من التحديثات...", style = MaterialTheme.typography.bodyMedium, color = PaperSoft)
                }

                UpdateStatus.UpToDate -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "أنت على أحدث إصدار ✓",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = UpdateGreen,
                    )
                    Text(
                        "لا توجد إضافات جديدة الآن. سيظهر أي تحديث تنشره هنا مباشرة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                    )
                }

                UpdateStatus.Idle -> Text(
                    "اضغط «التحقق من التحديثات» لجلب آخر إصدار منشور.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PaperSoft,
                )

                else -> {
                    if (release != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "الإصدار ${release.versionName}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = OutfitLatin,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = PaperText,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (state.deltaAvailable) {
                                        StatusPillBadge(
                                            text = "جزئي",
                                            tint = UpdateGreen,
                                            containerColor = UpdateGreenDim,
                                            borderColor = UpdateGreenBorder,
                                        )
                                    }
                                    StatusPillBadge(
                                        text = if (state.deltaAvailable) release.patchSizeLabel else release.sizeLabel,
                                        tint = CyanBright,
                                        containerColor = CyanSurface,
                                        borderColor = BorderCyan,
                                    )
                                }
                            }
                            if (release.hasPatchFor(state.currentVersionCode)) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = UpdateGreenDim.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "تحديث جزئي: يُنزَّل ${release.patchSizeLabel} فقط " +
                                            "بدل ${release.sizeLabel} — يُعاد بناء الحزمة الكاملة على جهازك من النسخة المثبّتة.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PaperSoft,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }
                            if (release.notes.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "الإضافات والميزات في هذا الإصدار:",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MistMuted,
                                    )
                                    release.notes.take(6).forEach { note ->
                                        NoteRow(note)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Download progress — green bar that fills until complete.
            if (state.status == UpdateStatus.Downloading || state.status == UpdateStatus.ReadyToInstall) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { state.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("update_progress_bar"),
                        color = UpdateGreen,
                        trackColor = SurfaceNight3,
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${state.phase.ifBlank { "جارٍ التحميل" }} ${(state.progressFraction * 100).toInt()}% · " +
                                "${formatBytes(state.downloadedBytes)} / ${formatBytes(state.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = OutfitLatin),
                            color = UpdateGreen,
                        )
                        if (state.speedBytesPerSecond > 0) {
                            Text(
                                text = formatSpeed(state.speedBytesPerSecond),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = OutfitLatin),
                                color = MistMuted,
                            )
                        }
                    }
                }
            }

            state.error?.let { message ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x33EF4444),
                    border = BorderStroke(1.dp, Color(0x66EF4444)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFCA5A5),
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (state.status) {
                    UpdateStatus.Downloading -> {
                        Button(
                            onClick = onCancelDownload,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SurfaceNight3,
                                contentColor = PaperText,
                            ),
                        ) { Text("إلغاء التنزيل") }
                    }

                    UpdateStatus.ReadyToInstall -> {
                        Button(
                            onClick = onInstallPending,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("update_install_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = UpdateGreen,
                                contentColor = Color(0xFF052E14),
                            ),
                        ) {
                            Icon(Icons.Outlined.InstallMobile, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("تثبيت الآن", fontWeight = FontWeight.Bold)
                        }
                    }

                    UpdateStatus.InstallLaunched -> {
                        Button(
                            onClick = onInstallPending,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SurfaceNight3,
                                contentColor = PaperText,
                            ),
                        ) { Text("فتح المثبّت مرة أخرى") }
                    }

                    else -> {
                        Button(
                            onClick = onDownload,
                            enabled = release != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("update_download_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = UpdateGreen,
                                contentColor = Color(0xFF052E14),
                                disabledContainerColor = SurfaceNight3,
                                disabledContentColor = MistMuted,
                            ),
                        ) {
                            Icon(Icons.Outlined.Download, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when {
                                    release == null -> "تحميل"
                                    release.hasPatchFor(state.currentVersionCode) -> "تحميل ${release.patchSizeLabel}"
                                    else -> "تحميل ${release.sizeLabel}"
                                },
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        OutlinedButton(
                            onClick = onCheck,
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, BorderWarmStrong),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PaperText),
                        ) { Text("تحقّق من التحديثات") }
                    }
                }
            }

            if (state.status == UpdateStatus.InstallLaunched) {
                Text(
                    text = "فُتح مثبّت النظام في نافذة مستقلة. أكمل التثبيت من هناك — حتى لو أُغلق هذا التطبيق فالتثبيت يستمر.",
                    style = MaterialTheme.typography.bodySmall,
                    color = UpdateGreen,
                )
            }
        }
    }
}

@Composable
private fun StatusBadgeForStatus(status: UpdateStatus, hasUpdate: Boolean) {
    val (text, tint, bg) = when (status) {
        UpdateStatus.Available -> Triple("تحديث متاح", UpdateGreen, UpdateGreenDim)
        UpdateStatus.Downloading -> Triple("جارٍ التنزيل", UpdateGreen, UpdateGreenDim)
        UpdateStatus.ReadyToInstall -> Triple("جاهز للتثبيت", UpdateGreen, UpdateGreenDim)
        UpdateStatus.InstallLaunched -> Triple("مثبّت النظام", CyanBright, CyanSurface)
        UpdateStatus.Checking -> Triple("فحص", CyanBright, CyanSurface)
        UpdateStatus.UpToDate -> Triple("محدّث", MistMuted, SurfaceNight3)
        UpdateStatus.Failed -> Triple("تعذّر الفحص", Color(0xFFFCA5A5), Color(0x33EF4444))
        UpdateStatus.NeedsPermission -> Triple("إذن مطلوب", AmberPrimary, AmberDim)
        UpdateStatus.Idle -> Triple("الفحص", MistMuted, SurfaceNight3)
    }
    StatusPillBadge(text = text, tint = tint, containerColor = bg)
}

@Composable
private fun NoteRow(note: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(UpdateGreen),
        )
        Text(
            text = note,
            style = MaterialTheme.typography.bodyMedium,
            color = PaperSoft,
        )
    }
}

@Composable
private fun ReleaseHistoryCard(
    release: UpdateRelease,
    isInstalled: Boolean,
    isLatest: Boolean,
    isUpdateTarget: Boolean,
    onOpenPage: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenPage),
        shape = RoundedCornerShape(16.dp),
        color = if (isInstalled) UpdateGreenDim.copy(alpha = 0.5f) else SurfaceElevated,
        border = BorderStroke(
            1.dp,
            when {
                isInstalled -> UpdateGreenBorder
                isLatest -> BorderCyan
                else -> BorderWarm
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "v${release.versionName}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = OutfitLatin,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = PaperText,
                )
                if (isInstalled) {
                    StatusPillBadge(text = "المثبّت", tint = UpdateGreen, containerColor = UpdateGreenDim)
                } else if (isLatest) {
                    StatusPillBadge(text = "أحدث", tint = CyanBright, containerColor = CyanSurface)
                } else if (isUpdateTarget) {
                    StatusPillBadge(text = "متاح", tint = AmberPrimary, containerColor = AmberDim)
                }
                Spacer(Modifier.weight(1f))
                if (release.sizeBytes > 0) {
                    Text(
                        text = release.sizeLabel,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = OutfitLatin),
                        color = MistMuted,
                    )
                }
            }

            if (release.title.isNotBlank()) {
                Text(
                    text = release.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PaperText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            release.notes.take(5).forEach { NoteRow(it) }
            if (release.notes.isEmpty()) {
                Text(
                    text = "تحديثات صيانة وتحسينات داخلية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MistMuted,
                )
            }
            if (release.publishedAt.isNotBlank()) {
                Text(
                    text = release.publishedAt.take(10),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                    color = MistWarm,
                )
            }
        }
    }
}

@Composable
private fun EmptyHistoryCard(state: UpdateUiState) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderWarm),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "لا يوجد سجل تحديثات محمّل بعد",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = PaperText,
            )
            Text(
                text = state.error
                    ?: "تحقّق من التحديثات وأنت متصل بالإنترنت لعرض كل الإصدارات وإضافاتها.",
                style = MaterialTheme.typography.bodySmall,
                color = MistMuted,
            )
        }
    }
}

@Composable
private fun GeneralSettingsCard(
    autoCheck: Boolean,
    onAutoCheckChange: (Boolean) -> Unit,
    cachedBytes: Long,
    onClearDownloads: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderWarm),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "التحقق التلقائي عند الفتح",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PaperText,
                    )
                    Text(
                        text = "يبحث عن إصدار جديد في الخلفية ويعرض شارة عند توفره.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                    )
                }
                Switch(
                    checked = autoCheck,
                    onCheckedChange = onAutoCheckChange,
                    modifier = Modifier.testTag("auto_check_switch"),
                )
            }

            HorizontalDivider(color = BorderWarm)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onClearDownloads),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TintedIconSquare(
                    icon = Icons.Outlined.DeleteSweep,
                    tint = AmberPrimary,
                    containerColor = AmberDim,
                    size = 38.dp,
                    iconSize = 18.dp,
                    cornerRadius = 10.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "حذف حزم التحديث المؤقتة",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PaperText,
                    )
                    Text(
                        text = if (cachedBytes > 0) "يشغل الآن ${formatBytes(cachedBytes)}" else "لا توجد ملفات مؤقتة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronLeft,
                    contentDescription = null,
                    tint = MistMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun AboutCard(state: UpdateUiState) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderWarm),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            InfoRow("التطبيق", "Rakan Studio")
            InfoRow("الإصدار", "${state.currentVersionName} (${state.currentVersionCode})")
            InfoRow("الحزمة", BuildConfig.APPLICATION_ID)
            InfoRow("القناة", BuildConfig.APP_CHANNEL)
            InfoRow(
                "توقيع التثبيت",
                if (BuildConfig.SIGNED_WITH_RELEASE_KEY) "مفتاح الإصدار الدائم" else "مفتاح تطوير",
                valueColor = if (BuildConfig.SIGNED_WITH_RELEASE_KEY) UpdateGreen else AmberPrimary,
            )
            state.installedSigningSha256?.let { fingerprint ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "بصمة شهادة التوقيع (SHA-256)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                    )
                    Text(
                        text = fingerprint,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = OutfitLatin,
                            fontSize = 10.sp,
                        ),
                        color = PaperSoft,
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color = PaperText) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MistMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = OutfitLatin),
            color = valueColor,
        )
    }
}

/** Compact update banner reused by the hub screen. */
@Composable
fun UpdateAvailableBanner(state: UpdateUiState, onOpenSettings: () -> Unit) {
    val release = state.available ?: return
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenSettings)
            .testTag("hub_update_banner"),
        shape = RoundedCornerShape(16.dp),
        color = UpdateGreenDim,
        border = BorderStroke(1.dp, UpdateGreenBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(UpdateGreen, Color(0xFF0EA5E9)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.SystemUpdate,
                    contentDescription = null,
                    tint = Color(0xFF052E14),
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "تحديث جديد متاح · v${release.versionName}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = PaperText,
                )
                Text(
                    text = "${release.sizeLabel} · اضغط للانتقال إلى قسم التحديثات",
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperSoft,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronLeft,
                contentDescription = null,
                tint = UpdateGreen,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
