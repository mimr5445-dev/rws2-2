package com.aistudio.rakanstudio.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aistudio.rakanstudio.R
import com.aistudio.rakanstudio.audio.AmbientAudioPlayer
import com.aistudio.rakanstudio.audio.MultiClipAudioPlayer
import com.aistudio.rakanstudio.studio3d.NativeStageController
import com.aistudio.rakanstudio.studio3d.NativeStageView
import com.aistudio.rakanstudio.studio3d.NativeVideoExportDialog
import com.aistudio.rakanstudio.studio3d.RakanNativeEngine
import com.aistudio.rakanstudio.studio3d.ScenarioPresenter
import com.aistudio.rakanstudio.ui.components.*
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioDrawerTab
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel
import com.aistudio.rakanstudio.ui.viewmodel.TouchTool

@Composable
fun MotionStudioScreen(
    viewModel: StudioViewModel,
    onBack: () -> Unit,
    onOpenReleases: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val frame by viewModel.evaluatedFrame.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val audioPlayer = remember { AmbientAudioPlayer(context) }
    val multiClipPlayer = remember { MultiClipAudioPlayer() }
    DisposableEffect(Unit) {
        onDispose {
            audioPlayer.release()
            multiClipPlayer.releaseAll()
        }
    }
    LaunchedEffect(frame.activeMusicTrack, frame.activeMusicVolume, state.playing, state.muted) {
        audioPlayer.update(frame.activeMusicTrack, frame.activeMusicVolume, state.playing, state.muted)
    }
    LaunchedEffect(frame.activeAudioClips, state.currentTime, state.playing, state.muted, frame.effectiveSpeed, state.speedRate) {
        multiClipPlayer.update(
            clips = frame.activeAudioClips,
            currentTime = state.currentTime,
            playing = state.playing,
            muted = state.muted,
            speedRate = (frame.effectiveSpeed * state.speedRate).coerceIn(0.25f, 2f),
        )
    }

    val shots = state.scenario.shots.orEmpty()
    val selectedMember = state.scenario.cast.find { it.id == state.selectedCastId }
    val drawerHeight by animateDpAsState(
        targetValue = when {
            state.activeDrawer == StudioDrawerTab.NONE -> 0.dp
            state.drawerExpanded -> 410.dp
            else -> 285.dp
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "drawer_height",
    )
    var showVideoExport by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianNight),
    ) {
        // 1. Full-Bleed native C++ engine viewport (rakan3d) — المحرك الأصلي الوحيد
        val stageController = remember {
            NativeStageController(if (RakanNativeEngine.available) RakanNativeEngine.nativeCreate() else 0L)
        }
        val presenter = remember(stageController) {
            ScenarioPresenter(stageController) { path ->
                runCatching { context.assets.open(path).use { it.readBytes() } }.getOrNull()
            }
        }
        DisposableEffect(stageController) {
            onDispose {
                runCatching { RakanNativeEngine.nativeDestroy(stageController.handle) }
            }
        }
        LaunchedEffect(state.orbitYaw, state.orbitPitch, state.orbitDist, state.panX, state.panY) {
            presenter.setCamera(
                state.orbitYaw, state.orbitPitch, state.orbitDist,
                state.panX / 25f, state.panY / 25f,
            )
        }
        LaunchedEffect(state.selectedCastId) {
            presenter.select(state.selectedCastId)
        }
        NativeStageView(
            controller = stageController,
            modifier = Modifier.fillMaxSize(),
            onFrame = {
                presenter.sync(state.scenario, frame)
                presenter.syncBlocks(state.scenario.customBlocks)
            },
        )

        // 2. Floating Top Bar Capsule + Camera Pills Row (Screenshots 4, 6, 10)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = SurfaceHudSolid,
                border = BorderStroke(1.dp, BorderWarmStrong),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HudSquareIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = PaperText,
                        containerColor = SurfaceElevated,
                        onClick = onBack,
                        modifier = Modifier.testTag("studio_back_button"),
                    )

                    Text(
                        text = state.scenario.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    HudSquareIconButton(
                        icon = Icons.Outlined.Public,
                        contentDescription = "العالم",
                        tint = CyanBright,
                        containerColor = CyanSurface,
                        borderColor = BorderCyan,
                        onClick = { viewModel.toggleDrawer(StudioDrawerTab.WORLD) },
                    )
                    HudSquareIconButton(
                        icon = Icons.Outlined.Check,
                        contentDescription = "فحص السيناريو",
                        tint = AccentEmerald,
                        containerColor = AccentEmeraldBg,
                        borderColor = AccentEmerald.copy(alpha = 0.4f),
                        onClick = { viewModel.validateCurrentScenario() },
                    )
                    HudSquareIconButton(
                        icon = Icons.Outlined.MovieCreation,
                        contentDescription = "تصدير الفيديو MP4",
                        tint = AmberPrimary,
                        containerColor = AmberDim,
                        borderColor = AmberBorder,
                        onClick = {
                            viewModel.pause()
                            showVideoExport = true
                        },
                        modifier = Modifier.testTag("studio_export_video_button"),
                    )
                    HudSquareIconButton(
                        icon = Icons.Filled.FiberManualRecord,
                        contentDescription = stringResource(R.string.studio_save),
                        tint = AccentCoral,
                        containerColor = AccentCoralBg,
                        borderColor = AccentCoral.copy(alpha = 0.4f),
                        onClick = { viewModel.saveToLocal() },
                        modifier = Modifier.testTag("studio_save_button"),
                    )
                    if (frame.effectiveSpeed < 0.95f) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CyanSurface,
                            border = BorderStroke(1.dp, CyanBright),
                        ) {
                            Text(
                                text = "SLO-MO ${"%.2f".format(frame.effectiveSpeed)}x",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = OutfitLatin,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                ),
                                color = CyanBright,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianNight,
                        border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = "${state.fps} FPS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = OutfitLatin,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                            ),
                            color = AccentEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Camera Shot Pills Row
            if (shots.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shots.forEachIndexed { idx, shot ->
                        val active = (frame.activeShot?.id ?: state.focusedShotId) == shot.id
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) AmberPrimary else SurfaceHud,
                            border = BorderStroke(1.dp, if (active) AmberPrimary else BorderWarmStrong),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    viewModel.focusShot(shot.id)
                                    viewModel.seek(shot.start)
                                }
                                .testTag("studio_cam_pill_${idx + 1}"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                val speedLabel = if (kotlin.math.abs(shot.speed - 1f) > 0.05f) " · ${shot.speed}x" else ""
                                Text(
                                    text = "C${idx + 1}: ${shot.title}$speedLabel",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (active) AmberOnPrimary else PaperText,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Floating Left Vertical Tool Rail (2 stacked pill capsules — Screenshots 4, 6, 10)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp, bottom = 70.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Transform Capsule
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceHud,
                border = BorderStroke(1.dp, BorderWarmStrong),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ToolRailIcon(
                        icon = Icons.Outlined.NearMe,
                        contentDescription = "تحديد / تحريك الكاميرا",
                        selected = state.touchTool == TouchTool.ORBIT,
                        activeBg = AmberPrimary,
                        activeTint = AmberOnPrimary,
                        onClick = { viewModel.setTool(TouchTool.ORBIT) },
                    )
                    ToolRailIcon(
                        icon = Icons.Outlined.OpenWith,
                        contentDescription = "تحريك العنصر",
                        selected = state.touchTool == TouchTool.MOVE,
                        activeBg = AmberPrimary,
                        activeTint = AmberOnPrimary,
                        onClick = { viewModel.setTool(TouchTool.MOVE) },
                    )
                    ToolRailIcon(
                        icon = Icons.Outlined.Place,
                        contentDescription = "توضع",
                        selected = state.touchTool == TouchTool.PLACE,
                        activeBg = AmberPrimary,
                        activeTint = AmberOnPrimary,
                        onClick = { viewModel.setTool(TouchTool.PLACE) },
                    )
                    ToolRailIcon(
                        icon = Icons.Outlined.OpenInFull,
                        contentDescription = "إطلاق",
                        selected = state.touchTool == TouchTool.FIRE,
                        activeBg = AmberPrimary,
                        activeTint = AmberOnPrimary,
                        onClick = { viewModel.setTool(TouchTool.FIRE) },
                    )
                }
            }

            // Quick Mode Toggle Capsule
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceHud,
                border = BorderStroke(1.dp, BorderWarmStrong),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ToolRailIcon(
                        icon = Icons.Outlined.AutoAwesome,
                        contentDescription = "المؤثرات البصرية",
                        selected = state.showVfxOverlay,
                        inactiveTint = AccentPurple,
                        activeTint = AccentPurple,
                        activeBg = AccentPurpleBg,
                        onClick = { viewModel.toggleVfxOverlay() },
                    )
                    ToolRailIcon(
                        icon = Icons.Outlined.LocalFireDepartment,
                        contentDescription = "الإطلاق والانفجارات",
                        selected = state.showFireOverlay,
                        inactiveTint = AccentCoral,
                        activeTint = AccentCoral,
                        activeBg = AccentCoralBg,
                        onClick = { viewModel.toggleFireOverlay() },
                    )
                    ToolRailIcon(
                        icon = Icons.Outlined.GridOn,
                        contentDescription = stringResource(R.string.cd_grid),
                        selected = state.showGrid,
                        inactiveTint = CyanBright,
                        activeTint = CyanBright,
                        activeBg = CyanSurface,
                        onClick = { viewModel.toggleGrid() },
                    )
                    ToolRailIcon(
                        icon = Icons.Outlined.AccessibilityNew,
                        contentDescription = stringResource(R.string.cd_rig_overlay),
                        selected = state.showRigOverlay,
                        inactiveTint = AccentPurple,
                        activeTint = ObsidianNight,
                        activeBg = CyanBright,
                        onClick = { viewModel.toggleRigOverlay() },
                    )
                    ToolRailIcon(
                        icon = Icons.Outlined.Palette,
                        contentDescription = stringResource(R.string.cd_appearance),
                        selected = state.activeDrawer == StudioDrawerTab.INSPECTOR &&
                            state.inspectorSubTab == com.aistudio.rakanstudio.ui.viewmodel.InspectorSubTab.MATERIAL,
                        inactiveTint = AmberPrimary,
                        activeTint = AmberOnPrimary,
                        activeBg = AmberPrimary,
                        onClick = { viewModel.openCharacterAppearance() },
                    )
                    ToolRailIcon(
                        icon = Icons.Outlined.WbSunny,
                        contentDescription = stringResource(R.string.cd_lighting),
                        selected = state.activeDrawer == StudioDrawerTab.WORLD &&
                            state.worldSubTab == com.aistudio.rakanstudio.ui.viewmodel.WorldSubTab.LIGHTING,
                        inactiveTint = CyanBright,
                        activeTint = ObsidianNight,
                        activeBg = CyanBright,
                        onClick = { viewModel.openStageLighting() },
                    )
                    ToolRailIcon(
                        icon = if (state.muted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                        contentDescription = stringResource(R.string.cd_mute),
                        selected = !state.muted,
                        inactiveTint = MistMuted,
                        activeTint = AccentEmerald,
                        activeBg = AccentEmeraldBg,
                        onClick = { viewModel.toggleMute() },
                    )
                }
            }
        }

        // 4. Toast Notification Pill
        AnimatedVisibility(
            visible = state.toast.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 122.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = SurfaceHudSolid,
                border = BorderStroke(1.dp, AmberBorder),
            ) {
                Text(
                    text = state.toast,
                    style = MaterialTheme.typography.labelMedium,
                    color = PaperText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        // 5. Bottom Anchored Dock (Quick-select Actor Pill + In-Place Drawer + Transport Bar + 6-Tab Nav)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            // Floating Quick-Select Actor & Appearance Pills (only when drawer is closed)
            if (state.activeDrawer == StudioDrawerTab.NONE && selectedMember != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Start)
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SurfaceHudSolid,
                        border = BorderStroke(1.dp, BorderWarmStrong),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { viewModel.toggleDrawer(StudioDrawerTab.INSPECTOR) }
                            .testTag("studio_quick_actor_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = null, tint = AmberPrimary, modifier = Modifier.size(16.dp))
                            Text(
                                text = viewModel.catalogRepo.castName(selectedMember),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = AmberPrimary,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = CyanSurface,
                        border = BorderStroke(1.dp, BorderCyan),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { viewModel.openCharacterAppearance(selectedMember.id) }
                            .testTag("studio_quick_appearance_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Outlined.Palette, contentDescription = stringResource(R.string.cd_appearance), tint = CyanBright, modifier = Modifier.size(16.dp))
                            Text(
                                text = stringResource(R.string.studio_appearance_pill),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = CyanBright,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = AccentPurpleBg,
                        border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { viewModel.openSmartMotion(selectedMember.id) }
                            .testTag("studio_quick_smart_motion_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Outlined.Hub, contentDescription = "محرك الدومينو الذكي", tint = AccentPurple, modifier = Modifier.size(16.dp))
                            Text(
                                text = "الحركة الذكية",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = AccentPurple,
                            )
                        }
                    }
                }
            }

            // In-Place Sliding Drawer (Screenshots 11–16)
            if (drawerHeight > 0.dp) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(drawerHeight),
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    color = SurfaceDrawer,
                    border = BorderStroke(1.dp, BorderWarm),
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Drawer Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = when (state.activeDrawer) {
                                    StudioDrawerTab.WORLD -> if (state.worldSubTab == com.aistudio.rakanstudio.ui.viewmodel.WorldSubTab.LIGHTING) {
                                        "إضاءة مسرح التصوير المتقدمة"
                                    } else {
                                        "العالم والمؤثرات والصوت والأرض"
                                    }
                                    StudioDrawerTab.TIMELINE -> "الخط الزمني السينمائي"
                                    StudioDrawerTab.SCENE -> "هيكل المشهد والكاميرات"
                                    StudioDrawerTab.ASSETS -> "خزينة الأصول والاستيراد"
                                    StudioDrawerTab.CHARACTERS -> "الشخصيات والسيناريوهات"
                                    StudioDrawerTab.INSPECTOR -> when (state.inspectorSubTab) {
                                        com.aistudio.rakanstudio.ui.viewmodel.InspectorSubTab.MATERIAL -> "ألوان ومظهر الشخصية 3D"
                                        com.aistudio.rakanstudio.ui.viewmodel.InspectorSubTab.MOTION -> "محرك الدومينو والهيكل العظمي"
                                        else -> "المفتش والتحويل والأنيميشن"
                                    }
                                    StudioDrawerTab.NONE -> ""
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = PaperText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                HudSquareIconButton(
                                    icon = if (state.drawerExpanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.cd_expand),
                                    onClick = { viewModel.toggleDrawerExpanded() },
                                )
                                HudSquareIconButton(
                                    icon = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_close),
                                    onClick = { viewModel.closeDrawer() },
                                )
                            }
                        }
                        HorizontalDivider(color = BorderWarm)

                        Box(modifier = Modifier.weight(1f)) {
                            when (state.activeDrawer) {
                                StudioDrawerTab.WORLD -> WorldDrawerContent(viewModel, state)
                                StudioDrawerTab.TIMELINE -> TimelineDrawerContent(viewModel, state)
                                StudioDrawerTab.SCENE -> SceneDrawerContent(viewModel, state)
                                StudioDrawerTab.ASSETS -> AssetsDrawerContent(viewModel, state)
                                StudioDrawerTab.CHARACTERS -> CharactersDrawerContent(viewModel, state)
                                StudioDrawerTab.INSPECTOR -> InspectorDrawerContent(viewModel, state)
                                StudioDrawerTab.NONE -> Unit
                            }
                        }
                    }
                }
            }

            // Bottom Transport Bar (always visible above tabs — Screenshots 4, 6, 10–16)
            Surface(
                modifier = Modifier.fillMaxWidth(),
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
                    Slider(
                        value = state.currentTime.coerceIn(0f, state.scenario.duration.coerceAtLeast(1f)),
                        onValueChange = { viewModel.seek(it) },
                        valueRange = 0f..state.scenario.duration.coerceAtLeast(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = AmberPrimary,
                            activeTrackColor = AmberPrimary,
                            inactiveTrackColor = SurfaceElevated,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatStudioTimecode(state.currentTime),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = OutfitLatin,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = AmberPrimary,
                    )
                    FilledIconButton(
                        onClick = { viewModel.togglePlay() },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = AmberPrimary,
                            contentColor = AmberOnPrimary,
                        ),
                        modifier = Modifier.testTag("studio_play_pause_button"),
                    ) {
                        Icon(
                            imageVector = if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                        )
                    }
                    HudSquareIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "إعادة",
                        onClick = { viewModel.resetPlayback() },
                    )
                }
            }

            // Bottom 6-Tab Navigation Bar with Releases pill (Screenshots 4, 6, 10–16)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianNight,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val tabs = listOf(
                        StudioDrawerTab.SCENE to Icons.Outlined.Layers,
                        StudioDrawerTab.ASSETS to Icons.Outlined.ViewInAr,
                        StudioDrawerTab.CHARACTERS to Icons.Outlined.PersonOutline,
                        StudioDrawerTab.INSPECTOR to Icons.Outlined.Tune,
                        StudioDrawerTab.TIMELINE to Icons.Outlined.Movie,
                        StudioDrawerTab.WORLD to Icons.Outlined.WbSunny,
                    )
                    tabs.forEach { (tab, icon) ->
                        val active = state.activeDrawer == tab
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.toggleDrawer(tab) }
                                .padding(vertical = 4.dp)
                                .testTag("studio_tab_${tab.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = tab.label,
                                tint = if (active) AmberPrimary else MistMuted,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = IbmPlexArabic,
                                    fontSize = 10.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (active) AmberPrimary else MistMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Compact Releases shortcut pill matching bottom-left of screenshots
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, BorderWarmStrong),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenReleases),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp),
                        ) {
                            Text(
                                text = "الإصدارات",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = IbmPlexArabic,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = PaperText,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (showVideoExport) {
            NativeVideoExportDialog(
                controller = stageController,
                durationSec = state.scenario.duration,
                fps = state.fps,
                onSeek = { t -> viewModel.seek(t) },
                onDismiss = { showVideoExport = false },
            )
        }
    }
}

@Composable
private fun ToolRailIcon(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    activeBg: Color,
    activeTint: Color,
    inactiveTint: Color = PaperSoft,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) activeBg else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) activeTint else inactiveTint,
            modifier = Modifier.size(20.dp),
        )
    }
}
