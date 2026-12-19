package com.aistudio.rakanstudio.ui.components

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel

/**
 * Reusable local JSON save & restore card for the current stage lighting rig
 * and all characters' appearance settings (rakan.lookpreset v1).
 */
@Composable
fun LookAndLightingJsonCard(
    viewModel: StudioViewModel,
    state: StudioUiState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val snapshots by viewModel.lookSnapshots.collectAsStateWithLifecycle()
    var presetName by remember { mutableStateOf("مظهر_${state.scenario.title.take(12)}") }

    LaunchedEffect(Unit) {
        viewModel.refreshLocalLookSnapshots(context)
    }

    val createJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            viewModel.writeLookPresetToUri(context, uri, presetName)
        }
    }

    val openJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
            if (raw != null) {
                viewModel.importLookAndLightingJson(raw)
            } else {
                viewModel.showToast("تعذّر قراءة ملف JSON المحدد")
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("look_json_card"),
        shape = RoundedCornerShape(16.dp),
        color = CyanSurface.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, BorderCyan),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
                        imageVector = Icons.Outlined.DataObject,
                        contentDescription = null,
                        tint = CyanBright,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "حفظ واسترجاع الإضاءة والمظهر (JSON)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                    )
                }
                StatusPillBadge(
                    text = "${state.scenario.cast.size} عناصر",
                    tint = CyanBright,
                    containerColor = ObsidianNight,
                )
            }

            OutlinedTextField(
                value = presetName,
                onValueChange = { presetName = it },
                singleLine = true,
                label = { Text("اسم ملف الإعدادات", fontSize = 11.sp) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("look_json_name_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanBright,
                    unfocusedBorderColor = BorderWarmStrong,
                    focusedTextColor = PaperText,
                    unfocusedTextColor = PaperText,
                    focusedLabelColor = CyanBright,
                    unfocusedLabelColor = MistMuted,
                    cursorColor = CyanBright,
                ),
            )

            // Primary Action Buttons: Save File / Restore File / Quick Local Save / Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        val safeName = presetName.trim()
                            .replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")
                            .trim('_')
                            .ifBlank { "rakan_look_lighting" }
                        createJsonLauncher.launch("$safeName.rakan.lookpreset.json")
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberPrimary,
                        contentColor = AmberOnPrimary,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("look_json_save_button"),
                ) {
                    Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("حفظ ملف", fontWeight = FontWeight.Bold, maxLines = 1, fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = { openJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    border = BorderStroke(1.dp, BorderCyan),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanBright),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("look_json_restore_button"),
                ) {
                    Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("استرجاع ملف", fontWeight = FontWeight.Bold, maxLines = 1, fontSize = 12.sp)
                }

                HudSquareIconButton(
                    icon = Icons.Outlined.BookmarkAdd,
                    contentDescription = "حفظ نسخة محلية سريعة",
                    tint = AccentEmerald,
                    containerColor = AccentEmeraldBg,
                    borderColor = AccentEmerald.copy(alpha = 0.45f),
                    onClick = { viewModel.saveLookSnapshotLocally(context, presetName) },
                    modifier = Modifier.testTag("look_json_quick_save"),
                )

                HudSquareIconButton(
                    icon = Icons.Outlined.Share,
                    contentDescription = "مشاركة ملف JSON",
                    tint = CyanBright,
                    containerColor = ObsidianNight,
                    borderColor = BorderCyan,
                    onClick = {
                        val json = viewModel.exportLookAndLightingJson(presetName)
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_SUBJECT, "${presetName.ifBlank { "look_preset" }}.json")
                            putExtra(Intent.EXTRA_TEXT, json)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(sendIntent, "مشاركة إعدادات الإضاءة والمظهر"))
                        }
                    },
                    modifier = Modifier.testTag("look_json_share_button"),
                )
            }

            // Saved Local JSON Snapshots List
            if (snapshots.isNotEmpty()) {
                HorizontalDivider(color = BorderWarm)
                Text(
                    text = "الملفات المحفوظة محليًا (${snapshots.size})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = PaperSoft,
                )
                snapshots.take(6).forEach { snap ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianNight,
                        border = BorderStroke(1.dp, BorderWarm),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(modifier = Modifier.size(width = 24.dp, height = 18.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .align(Alignment.CenterStart)
                                        .clip(CircleShape)
                                        .background(parseHexColor(snap.keyColorHex))
                                        .border(1.dp, BorderWarmStrong, CircleShape),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(13.dp)
                                        .align(Alignment.CenterEnd)
                                        .clip(CircleShape)
                                        .background(parseHexColor(snap.backColorHex))
                                        .border(1.dp, ObsidianNight, CircleShape),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = snap.name,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = PaperText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${snap.actorCount} عناصر · ${snap.fileName}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MistMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                onClick = { viewModel.restoreLookSnapshotFile(snap.filePath) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("استرجاع", color = AmberPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            HudSquareIconButton(
                                icon = Icons.Outlined.Delete,
                                contentDescription = "حذف الملف",
                                tint = AccentCoral,
                                onClick = { viewModel.deleteLocalLookSnapshot(context, snap.filePath) },
                            )
                        }
                    }
                }
            }
        }
    }
}
