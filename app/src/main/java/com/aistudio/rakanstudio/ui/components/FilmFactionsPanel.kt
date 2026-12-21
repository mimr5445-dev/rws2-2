package com.aistudio.rakanstudio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.rakanstudio.film.*
import com.aistudio.rakanstudio.ui.theme.*

/**
 * Interactive control drawer for the Red & Blue 10 cm miniature military factions,
 * live X-Ray articulated skeleton overlay, environment cover/surface telemetry,
 * Macro focus-tracking, and live pose/animation testing.
 */
@Composable
fun FilmFactionsPanel(
    soldiers: List<SoldierState>,
    options: FilmRigVisualOptions,
    onUpdateOptions: (FilmRigVisualOptions) -> Unit,
    onFocusSoldier: (SoldierState) -> Unit,
    onClearFocus: () -> Unit,
    onClose: () -> Unit,
) {
    val visibleSoldiers = when (options.factionFilter) {
        FactionFilter.ALL -> soldiers
        FactionFilter.RED -> soldiers.filter { it.spec.faction == Faction.RED }
        FactionFilter.BLUE -> soldiers.filter { it.spec.faction == Faction.BLUE }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("film_factions_panel"),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        color = SurfaceDrawer,
        border = BorderStroke(1.dp, BorderWarmStrong),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                    Icon(Icons.Outlined.AccessibilityNew, contentDescription = null, tint = CyanBright)
                    Column {
                        Text(
                            text = "الفصائل والهيكل العظمي (10 سم)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                        )
                        Text(
                            text = "24+ مفصل · ساتر وفيزياء وتفاعل فوري مع البيئة",
                            style = MaterialTheme.typography.labelSmall,
                            color = MistMuted,
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "إغلاق اللوحة", tint = MistMuted)
                }
            }

            // Toggle chips: X-Ray Skeleton / Environment Cover & 10cm Ruler / Faction Rings
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RigToggleChip(
                    label = "هيكل عظمي X-Ray",
                    active = options.showSkeletonOverlay,
                    activeColor = AccentPurple,
                    activeBg = AccentPurpleBg,
                    tag = "film_toggle_skeleton",
                ) {
                    onUpdateOptions(options.copy(showSkeletonOverlay = !options.showSkeletonOverlay))
                }
                RigToggleChip(
                    label = "الساتر ومسطرة 10 سم",
                    active = options.showCoverAndPhysics,
                    activeColor = AmberPrimary,
                    activeBg = AmberDim,
                    tag = "film_toggle_cover",
                ) {
                    onUpdateOptions(options.copy(showCoverAndPhysics = !options.showCoverAndPhysics))
                }
                RigToggleChip(
                    label = "دوائر الفصيلين",
                    active = options.showFactionRings,
                    activeColor = CyanBright,
                    activeBg = CyanSurface,
                    tag = "film_toggle_rings",
                ) {
                    onUpdateOptions(options.copy(showFactionRings = !options.showFactionRings))
                }
                if (options.selectedSoldierId != null) {
                    RigToggleChip(
                        label = "إلغاء التركيز",
                        active = true,
                        activeColor = AccentCoral,
                        activeBg = AccentCoralBg,
                        tag = "film_clear_soldier_focus",
                    ) {
                        onClearFocus()
                    }
                }
            }

            // Faction Filter Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FactionFilter.entries.forEach { filter ->
                    val active = options.factionFilter == filter
                    val col = when (filter) {
                        FactionFilter.ALL -> AmberPrimary
                        FactionFilter.RED -> Color(0xFFFF5C67)
                        FactionFilter.BLUE -> CyanBright
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) col.copy(alpha = 0.22f) else SurfaceElevated,
                        border = BorderStroke(1.dp, if (active) col else BorderWarm),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onUpdateOptions(options.copy(factionFilter = filter)) }
                            .testTag("film_filter_${filter.name.lowercase()}"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (active) col else PaperSoft,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Live Soldier Cards Strip (tap to Macro-focus camera!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                visibleSoldiers.forEach { s ->
                    val isRed = s.spec.faction == Faction.RED
                    val fColor = if (isRed) Color(0xFFFF5C67) else CyanBright
                    val selected = options.selectedSoldierId == s.spec.id
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) fColor.copy(alpha = 0.18f) else SurfaceElevated,
                        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) fColor else BorderWarm),
                        modifier = Modifier
                            .width(176.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onFocusSoldier(s) }
                            .testTag("film_soldier_${s.spec.id}"),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(fColor)
                                        .border(1.dp, PaperText.copy(alpha = 0.5f), CircleShape),
                                )
                                Text(
                                    text = s.spec.name,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = PaperText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                text = "${s.spec.role.label} · ${"%.1f".format(s.spec.heightCm)} سم${if (s.spec.hasCloak) " · عباءة" else ""}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = fColor,
                                maxLines = 1,
                            )
                            Text(
                                text = "الحركة: ${s.action.arabicLabel()}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = PaperSoft,
                                maxLines = 1,
                            )
                            Text(
                                text = if (s.inCover) "${s.surfaceLabel} · ساتر: ${s.coverPropLabel}" else s.surfaceLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (s.inCover) AccentEmerald else MistMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Live Pose / Animation Test Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "تجربة حركة:",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MistMuted,
                    modifier = Modifier.padding(end = 2.dp),
                )
                SoldierActionOverride.entries.forEach { mode ->
                    val active = options.actionOverride == mode
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) AmberPrimary else ObsidianNight,
                        border = BorderStroke(1.dp, if (active) AmberPrimary else BorderWarm),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onUpdateOptions(options.copy(actionOverride = mode)) }
                            .testTag("film_pose_${mode.name.lowercase()}"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (active) AmberOnPrimary else PaperSoft,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigToggleChip(
    label: String,
    active: Boolean,
    activeColor: Color,
    activeBg: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) activeBg else SurfaceElevated,
        border = BorderStroke(1.dp, if (active) activeColor else BorderWarm),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (active) activeColor else MistMuted),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (active) activeColor else PaperSoft,
                maxLines = 1,
            )
        }
    }
}
