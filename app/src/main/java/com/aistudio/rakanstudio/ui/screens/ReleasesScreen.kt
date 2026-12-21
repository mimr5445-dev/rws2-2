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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.rakanstudio.R
import com.aistudio.rakanstudio.ui.components.GridBackdrop
import com.aistudio.rakanstudio.ui.components.StatusPillBadge
import com.aistudio.rakanstudio.ui.components.TintedIconSquare
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.UpdateStatus
import com.aistudio.rakanstudio.ui.viewmodel.UpdateUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class ReleaseNoteItem(
    val version: String,
    val title: String,
    val details: String,
)

@Composable
fun ReleasesScreen(
    versionName: String,
    versionCode: Int,
    onBack: () -> Unit,
    updateState: UpdateUiState = UpdateUiState(),
    onCheckUpdates: () -> Unit = {},
    onOpenUpdateCenter: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var lastCheckMessage by remember { mutableStateOf("الإصدار المحلي محمّل بالكامل ويعمل دون اتصال.") }

    val history = remember {
        listOf(
            ReleaseNoteItem(
                version = "5.0.0",
                title = "واجهة الاستوديو العائمة الجديدة",
                details = "تصميم داكن شبكي باللون الكهرماني والسماوي، شريط كاميرات سريع، أشرطة أدوات عائمة، ولوحات تحكم مدمجة للمشهد والأصول والشخصيات والمفتش والخط الزمني والعالم.",
            ),
            ReleaseNoteItem(
                version = "4.2.0",
                title = "الحفظ المحلي وغرفة الدستور",
                details = "تخزين المشاريع والملاحظات وعلامات الفهم محليًا عبر Room مع بحث كامل في 17 فصلًا وتصدير التكليف.",
            ),
            ReleaseNoteItem(
                version = "4.0.0",
                title = "مكتبة الأصول والسيناريوهات المدمجة",
                details = "28 شخصية، 15 آلية، 16 بيئة، 14 جسمًا، 32 حركة، 22 كاميرا، 12 مؤثرًا بصريًا، و32 سيناريو جاهزًا.",
            ),
        )
    }

    fun runLocalCheck() {
        if (checking) return
        // Real network check against the release manifest (was a fake local delay).
        checking = true
        onCheckUpdates()
    }

    LaunchedEffect(updateState.status, updateState.lastCheckedAt) {
        checking = updateState.status == UpdateStatus.Checking
        lastCheckMessage = when (updateState.status) {
            UpdateStatus.Checking -> "جارٍ التحقق من آخر إصدار منشور..."
            UpdateStatus.Available -> "يوجد إصدار جديد: ${updateState.available?.versionName ?: ""}"
            UpdateStatus.UpToDate -> "أنت على أحدث إصدار منشور ($versionName · $versionCode)."
            UpdateStatus.Failed -> updateState.error ?: "تعذّر الوصول إلى خادم التحديثات."
            else -> lastCheckMessage
        }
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
                    Text(
                        text = stringResource(R.string.releases_title),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceDark,
                        border = BorderStroke(1.dp, BorderWarmStrong),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onBack)
                            .testTag("releases_back_button"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.releases_back),
                                style = MaterialTheme.typography.labelLarge,
                                color = PaperText,
                            )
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
                // Real update status — the old screen used a fake local check and
                // always claimed "you are up to date", which is misleading.
                item {
                    val release = updateState.available
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = if (release != null) Color(0xFF0C2A18) else SurfaceDark,
                        border = BorderStroke(
                            1.dp,
                            if (release != null) Color(0x6622C55E) else BorderWarm,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TintedIconSquare(
                                    icon = Icons.Outlined.SystemUpdate,
                                    tint = if (release != null) Color(0xFF22C55E) else AmberPrimary,
                                    containerColor = if (release != null) Color(0xFF0C2A18) else AmberDim,
                                    size = 40.dp,
                                    iconSize = 20.dp,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (release != null) {
                                            "تحديث متاح: v${release.versionName}"
                                        } else {
                                            "تحديثات التطبيق"
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (release != null) Color(0xFF22C55E) else PaperText,
                                    )
                                    Text(
                                        text = if (release != null) {
                                            "${release.sizeLabel} · جاهز للتنزيل والتثبيت"
                                        } else {
                                            "الفحص الحقيقي يتم الآن من خادم الإصدارات"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PaperSoft,
                                    )
                                }
                            }
                            Button(
                                onClick = onOpenUpdateCenter,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("releases_open_update_center"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF22C55E),
                                    contentColor = Color(0xFF052E14),
                                ),
                            ) {
                                Icon(Icons.Outlined.Download, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("فتح مركز التحديثات", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Cyan "What's New" Banner Card
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = CyanSurface.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, BorderCyan),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.releases_whats_new),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = CyanBright,
                            )
                            Text(
                                text = stringResource(R.string.releases_whats_new_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = PaperSoft,
                            )
                        }
                    }
                }

                // Main Installed Version Card (Screenshot 1 parity)
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = SurfaceDark,
                        border = BorderStroke(1.dp, BorderWarm),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    TintedIconSquare(
                                        icon = Icons.Outlined.PhoneAndroid,
                                        tint = AmberPrimary,
                                        containerColor = AmberDim,
                                        size = 46.dp,
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = stringResource(R.string.releases_installed),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MistMuted,
                                        )
                                        Text(
                                            text = "$versionName ($versionCode)",
                                            style = MaterialTheme.typography.headlineMedium.copy(
                                                fontFamily = OutfitLatin,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = PaperText,
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = BorderWarm)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.releases_latest),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MistMuted,
                                    )
                                    Text(
                                        text = "$versionName ($versionCode)",
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = OutfitLatin,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = PaperText,
                                    )
                                }
                                StatusPillBadge(
                                    text = "إصدار محلي",
                                    tint = AccentEmerald,
                                    containerColor = AccentEmeraldBg,
                                )
                            }

                            Button(
                                onClick = { runLocalCheck() },
                                enabled = !checking,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberPrimary,
                                    contentColor = AmberOnPrimary,
                                    disabledContainerColor = AmberPrimary.copy(alpha = 0.6f),
                                    disabledContentColor = AmberOnPrimary,
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("releases_check_button"),
                            ) {
                                Icon(
                                    imageVector = if (checking) Icons.Outlined.Sync else Icons.Outlined.Verified,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        if (checking) R.string.releases_checking else R.string.releases_check_local,
                                    ),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            }

                            if (checking) {
                                LinearProgressIndicator(
                                    color = AmberPrimary,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp)),
                                )
                            }

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianNight,
                                border = BorderStroke(1.dp, BorderWarm),
                            ) {
                                Text(
                                    text = lastCheckMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PaperSoft,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Storage,
                                        contentDescription = null,
                                        tint = CyanBright,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "وضع محلي دون اتصال",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanBright,
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SurfaceElevated,
                                    border = BorderStroke(1.dp, BorderWarmStrong),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { runLocalCheck() },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Refresh,
                                            contentDescription = null,
                                            tint = PaperText,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "فحص مرة أخرى",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = PaperText,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Release History Section
                item {
                    Text(
                        text = "سجل التحديثات",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(history) { note ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceDark,
                        border = BorderStroke(1.dp, BorderWarm),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = note.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = PaperText,
                                )
                                StatusPillBadge(
                                    text = "v${note.version}",
                                    tint = AmberPrimary,
                                    containerColor = AmberDim,
                                    borderColor = AmberBorder,
                                    useLatinFont = true,
                                )
                            }
                            Text(
                                text = note.details,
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
