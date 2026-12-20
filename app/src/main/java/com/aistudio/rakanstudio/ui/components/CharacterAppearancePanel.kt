package com.aistudio.rakanstudio.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.rakanstudio.data.model.*
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.StudioUiState
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel

@Composable
fun CharacterAppearancePanel(
    viewModel: StudioViewModel,
    state: StudioUiState,
    selected: CastMember,
) {
    val bundle = viewModel.catalogRepo.bundle
    val app = selected.appearance ?: CharacterAppearance()
    val isCharacter = selected.kind == "character"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appearance_panel"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Live Stage Cast Switcher Strip
        if (state.scenario.cast.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.scenario.cast.forEach { member ->
                    val isActive = member.id == selected.id
                    val mSpec = bundle.characters[member.asset]
                    val mApp = member.appearance
                    val dotPrimary = when (member.kind) {
                        "character" -> mApp?.jacketColor?.let { parseHexColor(it) }
                            ?: intColorToCompose(mSpec?.jacket ?: 0x2A3140)
                        "vehicle" -> mApp?.vehicleColor?.let { parseHexColor(it) } ?: CyanBright
                        else -> mApp?.propColor?.let { parseHexColor(it) } ?: AmberPrimary
                    }
                    val dotAccent = if (member.kind == "character") {
                        mApp?.accentColor?.let { parseHexColor(it) }
                            ?: intColorToCompose(mSpec?.accent ?: 0xFFB000)
                    } else AmberPrimary

                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { viewModel.selectCast(member.id) }
                            .testTag("appearance_actor_${member.id}"),
                        shape = RoundedCornerShape(999.dp),
                        color = if (isActive) AmberDim.copy(alpha = 0.72f) else SurfaceElevated,
                        border = BorderStroke(1.dp, if (isActive) AmberPrimary else BorderWarm),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(dotPrimary)
                                    .border(1.5.dp, dotAccent, CircleShape),
                            )
                            Text(
                                text = viewModel.catalogRepo.castName(member),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (isActive) PaperText else PaperSoft,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // 2. Hero Palette Preview Card + Quick Actions (Close-Up / Shuffle / Reset)
        val charSpec = bundle.characters[selected.asset]
        val jacketHex = app.jacketColor ?: AppearanceCatalog.intToHex(charSpec?.jacket ?: 0x2A3140)
        val pantsHex = app.pantsColor ?: AppearanceCatalog.intToHex(charSpec?.pants ?: 0x1D2129)
        val skinHex = app.skinColor ?: AppearanceCatalog.intToHex(charSpec?.skin ?: 0xC8966E)
        val hairHex = app.hairColor ?: AppearanceCatalog.intToHex(charSpec?.hair ?: 0x1A1512)
        val accentHex = app.accentColor ?: AppearanceCatalog.intToHex(charSpec?.accent ?: 0xFFB000)
        val cloakHex = app.cloakColor ?: accentHex
        val cloakEnabledHero = app.cloak ?: (charSpec?.cloak == true)
        val objectHex = if (selected.kind == "vehicle") {
            app.vehicleColor ?: "#385F94"
        } else {
            app.propColor ?: "#8F6B3D"
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, BorderWarmStrong),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = viewModel.catalogRepo.castName(selected),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (isCharacter) {
                            MiniSwatchPill(parseHexColor(jacketHex))
                            if (cloakEnabledHero) {
                                MiniSwatchPill(parseHexColor(cloakHex), highlight = true)
                            }
                            MiniSwatchPill(parseHexColor(pantsHex))
                            MiniSwatchPill(parseHexColor(skinHex))
                            MiniSwatchPill(parseHexColor(hairHex))
                            MiniSwatchPill(parseHexColor(accentHex), highlight = !cloakEnabledHero)
                        } else {
                            MiniSwatchPill(parseHexColor(objectHex), highlight = true)
                            StatusPillBadge(
                                text = objectHex,
                                tint = CyanBright,
                                containerColor = CyanSurface,
                                useLatinFont = true,
                            )
                        }
                    }
                }
                HudSquareIconButton(
                    icon = Icons.Outlined.CenterFocusStrong,
                    contentDescription = "تقريب الكاميرا على الشخصية",
                    tint = CyanBright,
                    containerColor = CyanSurface,
                    borderColor = BorderCyan,
                    onClick = { viewModel.focusCharacterCloseUp(selected.id) },
                    modifier = Modifier.testTag("appearance_closeup_button"),
                )
                HudSquareIconButton(
                    icon = Icons.Outlined.Shuffle,
                    contentDescription = "توليد ألوان عشوائية",
                    tint = AmberPrimary,
                    containerColor = AmberDim.copy(alpha = 0.65f),
                    borderColor = AmberBorder,
                    onClick = { viewModel.randomizeCastAppearance(selected.id) },
                    modifier = Modifier.testTag("appearance_random_button"),
                )
                HudSquareIconButton(
                    icon = Icons.Outlined.RestartAlt,
                    contentDescription = "استعادة المظهر الأصلي",
                    tint = AccentCoral,
                    containerColor = AccentCoralBg,
                    borderColor = AccentCoral.copy(alpha = 0.45f),
                    onClick = { viewModel.resetCastAppearance(selected.id) },
                    modifier = Modifier.testTag("appearance_reset_button"),
                )
            }
        }

        if (isCharacter) {
            // 3. One-Tap Outfit Presets Row
            SectionLabel(text = "أزياء ومظاهر سريعة", icon = Icons.Outlined.AutoAwesome, tint = AmberPrimary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppearanceCatalog.outfitPresets.forEach { preset ->
                    val active = app.outfitPreset == preset.id
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { viewModel.applyOutfitPreset(selected.id, preset) }
                            .testTag("appearance_preset_${preset.id}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) AmberDim.copy(alpha = 0.72f) else SurfaceElevated,
                        border = BorderStroke(1.dp, if (active) AmberPrimary else BorderWarm),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(modifier = Modifier.size(width = 26.dp, height = 18.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .align(Alignment.CenterStart)
                                        .clip(CircleShape)
                                        .background(parseHexColor(preset.jacketHex))
                                        .border(1.dp, BorderWarmStrong, CircleShape),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .align(Alignment.CenterEnd)
                                        .clip(CircleShape)
                                        .background(parseHexColor(preset.accentHex))
                                        .border(1.dp, ObsidianNight, CircleShape),
                                )
                            }
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                ),
                                color = if (active) AmberPrimary else PaperText,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // 4. Part Color Selector + Swatches + Fine RGB Sliders
            var activePart by remember(selected.id) { mutableStateOf(CharacterPart.JACKET) }
            var showRgbSliders by remember { mutableStateOf(false) }

            val activeHex = when (activePart) {
                CharacterPart.JACKET -> jacketHex
                CharacterPart.CLOAK -> cloakHex
                CharacterPart.PANTS -> pantsHex
                CharacterPart.SKIN -> skinHex
                CharacterPart.HAIR -> hairHex
                CharacterPart.ACCENT -> accentHex
            }

            fun applyPartColor(hex: String) {
                viewModel.updateCastAppearance(selected.id) { cur ->
                    when (activePart) {
                        CharacterPart.JACKET -> cur.copy(jacketColor = hex, outfitPreset = null)
                        CharacterPart.CLOAK -> cur.copy(cloakColor = hex, cloak = true, outfitPreset = null)
                        CharacterPart.PANTS -> cur.copy(pantsColor = hex, outfitPreset = null)
                        CharacterPart.SKIN -> cur.copy(skinColor = hex)
                        CharacterPart.HAIR -> cur.copy(hairColor = hex)
                        CharacterPart.ACCENT -> cur.copy(accentColor = hex, outfitPreset = null)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionLabel(text = "تخصيص الألوان", icon = Icons.Outlined.Palette, tint = CyanBright)
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { showRgbSliders = !showRgbSliders }
                        .testTag("appearance_rgb_toggle"),
                    shape = RoundedCornerShape(999.dp),
                    color = if (showRgbSliders) CyanSurface else SurfaceElevated,
                    border = BorderStroke(1.dp, if (showRgbSliders) CyanBright else BorderWarm),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = null,
                            tint = if (showRgbSliders) CyanBright else MistMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (showRgbSliders) "إخفاء RGB" else "ضبط دقيق",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (showRgbSliders) CyanBright else PaperSoft,
                        )
                    }
                }
            }

            // Part Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CharacterPart.entries.forEach { part ->
                    val partHex = when (part) {
                        CharacterPart.JACKET -> jacketHex
                        CharacterPart.CLOAK -> cloakHex
                        CharacterPart.PANTS -> pantsHex
                        CharacterPart.SKIN -> skinHex
                        CharacterPart.HAIR -> hairHex
                        CharacterPart.ACCENT -> accentHex
                    }
                    val chosen = part == activePart
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { activePart = part }
                            .testTag("appearance_part_${part.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (chosen) AmberPrimary else SurfaceElevated,
                        border = BorderStroke(1.dp, if (chosen) AmberPrimary else BorderWarm),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(partHex))
                                    .border(1.dp, if (chosen) AmberOnPrimary else BorderWarmStrong, CircleShape),
                            )
                            Text(
                                text = part.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (chosen) AmberOnPrimary else PaperText,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Color Swatch Strip
            SwatchRow(
                swatches = AppearanceCatalog.swatchesFor(activePart),
                selectedHex = activeHex,
                onPick = { applyPartColor(it) },
            )

            // Expandable Fine RGB Sliders
            AnimatedVisibility(visible = showRgbSliders) {
                RgbFineTunerCard(
                    hex = activeHex,
                    label = activePart.label,
                    onChangeHex = { applyPartColor(it) },
                )
            }

            HorizontalDivider(color = BorderWarm)

            // 4b. Independent Interactive Garment & Cloak Material Finish Editor
            val jFinish = GarmentFinishCatalog.byId(app.jacketFinish)
            val cFinish = GarmentFinishCatalog.byId(app.cloakFinish)
            val garmentGloss = (1f - (app.garmentRoughness ?: jFinish.roughness)).coerceIn(0f, 0.92f)
            val cloakGloss = (1f - (app.cloakRoughness ?: cFinish.roughness)).coerceIn(0f, 0.92f)
            val cloakGlow = (app.cloakEmissive ?: cFinish.emissiveBoost).coerceIn(0f, 1f)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("garment_material_card"),
                shape = RoundedCornerShape(16.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderWarmStrong),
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
                        SectionLabel(
                            text = "خامات الملابس والعباءة التفاعلية",
                            icon = Icons.Outlined.Checkroom,
                            tint = AccentPurple,
                        )
                        StatusPillBadge(
                            text = "معاينة فورية",
                            tint = AccentEmerald,
                            containerColor = AccentEmeraldBg,
                        )
                    }

                    // Jacket / Clothing Finish
                    Text(
                        text = "خامة المعطف والملابس",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = PaperText,
                    )
                    GarmentFinishStrip(
                        selectedId = jFinish.id,
                        swatchColor = parseHexColor(jacketHex),
                        accentColor = AmberPrimary,
                        activeContainer = AmberDim.copy(alpha = 0.72f),
                        tagPrefix = "jacket_finish",
                        onSelect = { spec ->
                            viewModel.updateCastAppearance(selected.id) { cur ->
                                cur.copy(
                                    jacketFinish = spec.id,
                                    garmentRoughness = spec.roughness,
                                )
                            }
                        },
                    )
                    AppearanceSliderRow(
                        label = "لمعان ونعومة الملابس",
                        valueText = "${((garmentGloss / 0.92f) * 100).toInt()}%",
                        value = garmentGloss,
                        range = 0f..0.92f,
                        accent = AmberPrimary,
                        onValueChange = { gloss ->
                            viewModel.updateCastAppearance(selected.id) { cur ->
                                cur.copy(garmentRoughness = (1f - gloss).coerceIn(0.08f, 1f))
                            }
                        },
                    )

                    HorizontalDivider(color = BorderWarm)

                    // Cloak Finish
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "خامة العباءة ولونها",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = PaperText,
                        )
                        if (!cloakEnabledHero) {
                            Text(
                                text = "تُفعَّل تلقائيًا عند الاختيار",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanBright,
                            )
                        }
                    }
                    GarmentFinishStrip(
                        selectedId = cFinish.id,
                        swatchColor = parseHexColor(cloakHex),
                        accentColor = CyanBright,
                        activeContainer = CyanSurface,
                        tagPrefix = "cloak_finish",
                        onSelect = { spec ->
                            viewModel.updateCastAppearance(selected.id) { cur ->
                                cur.copy(
                                    cloak = true,
                                    cloakFinish = spec.id,
                                    cloakRoughness = spec.roughness,
                                    cloakEmissive = spec.emissiveBoost,
                                )
                            }
                        },
                    )
                    AppearanceSliderRow(
                        label = "لمعان ونعومة العباءة",
                        valueText = "${((cloakGloss / 0.92f) * 100).toInt()}%",
                        value = cloakGloss,
                        range = 0f..0.92f,
                        accent = CyanBright,
                        onValueChange = { gloss ->
                            viewModel.updateCastAppearance(selected.id) { cur ->
                                cur.copy(
                                    cloak = true,
                                    cloakRoughness = (1f - gloss).coerceIn(0.08f, 1f),
                                )
                            }
                        },
                    )
                    AppearanceSliderRow(
                        label = "توهج العباءة",
                        valueText = "${(cloakGlow * 100).toInt()}%",
                        value = cloakGlow,
                        range = 0f..1f,
                        accent = AccentPurple,
                        onValueChange = { glow ->
                            viewModel.updateCastAppearance(selected.id) { cur ->
                                cur.copy(
                                    cloak = true,
                                    cloakEmissive = glow,
                                )
                            }
                        },
                    )
                }
            }

            HorizontalDivider(color = BorderWarm)

            // 5. Headgear Selector (12 real 3D geometries)
            val currentHeadgear = app.headgear ?: (charSpec?.headgear ?: "none")
            SectionLabel(text = "غطاء الرأس والخوذة", icon = Icons.Outlined.FaceRetouchingNatural, tint = AmberPrimary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppearanceCatalog.headgearOptions.forEach { opt ->
                    PillSelectButton(
                        label = opt.label,
                        selected = currentHeadgear == opt.id,
                        activeBg = AmberPrimary,
                        activeFg = AmberOnPrimary,
                        onClick = {
                            viewModel.updateCastAppearance(selected.id) { cur ->
                                cur.copy(headgear = opt.id, outfitPreset = null)
                            }
                        },
                    )
                }
            }

            // 6. Accessory Toggles (Cloak, Scarf Tail, Beard, Glasses)
            val cloakOn = app.cloak ?: (charSpec?.cloak == true)
            val scarfOn = app.scarfTail ?: (charSpec?.scarfTail == true)
            val beardOn = app.beard ?: (charSpec?.beard == true)
            val glassesOn = app.glasses ?: (charSpec?.glasses == true)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AccessoryTogglePill("عباءة", cloakOn, Modifier.weight(1f)) {
                    viewModel.updateCastAppearance(selected.id) { cur -> cur.copy(cloak = !cloakOn) }
                }
                AccessoryTogglePill("وشاح", scarfOn, Modifier.weight(1f)) {
                    viewModel.updateCastAppearance(selected.id) { cur -> cur.copy(scarfTail = !scarfOn) }
                }
                AccessoryTogglePill("لحية", beardOn, Modifier.weight(1f)) {
                    viewModel.updateCastAppearance(selected.id) { cur -> cur.copy(beard = !beardOn) }
                }
                AccessoryTogglePill("نظارات", glassesOn, Modifier.weight(1f)) {
                    viewModel.updateCastAppearance(selected.id) { cur -> cur.copy(glasses = !glassesOn) }
                }
            }

            HorizontalDivider(color = BorderWarm)

            // 7. Body Proportions & Emissive Accent Glow
            SectionLabel(text = "النسب والتوهج", icon = Icons.Outlined.Straighten, tint = CyanBright)
            AppearanceSliderRow(
                label = "الطول",
                valueText = "${"%.2f".format(app.heightScale ?: 1f)}x",
                value = app.heightScale ?: 1f,
                range = 0.72f..1.32f,
                accent = AmberPrimary,
                onValueChange = { v ->
                    viewModel.updateCastAppearance(selected.id) { it.copy(heightScale = v) }
                },
            )
            AppearanceSliderRow(
                label = "البنية",
                valueText = "${"%.2f".format(app.buildScale ?: 1f)}x",
                value = app.buildScale ?: 1f,
                range = 0.78f..1.38f,
                accent = AmberPrimary,
                onValueChange = { v ->
                    viewModel.updateCastAppearance(selected.id) { it.copy(buildScale = v) }
                },
            )
        } else {
            // Tailored Object Color Customizer for Vehicles & Props
            SectionLabel(
                text = if (selected.kind == "vehicle") "لون المركبة" else "لون المجسم",
                icon = Icons.Outlined.Palette,
                tint = CyanBright,
            )
            SwatchRow(
                swatches = AppearanceCatalog.objectSwatches,
                selectedHex = objectHex,
                onPick = { hex ->
                    viewModel.updateCastAppearance(selected.id) { cur ->
                        if (selected.kind == "vehicle") cur.copy(vehicleColor = hex)
                        else cur.copy(propColor = hex)
                    }
                },
            )
            RgbFineTunerCard(
                hex = objectHex,
                label = if (selected.kind == "vehicle") "المركبة" else "المجسم",
                onChangeHex = { hex ->
                    viewModel.updateCastAppearance(selected.id) { cur ->
                        if (selected.kind == "vehicle") cur.copy(vehicleColor = hex)
                        else cur.copy(propColor = hex)
                    }
                },
            )
        }

        // 8. Shared Accent Glow + Surface Material Presets
        AppearanceSliderRow(
            label = "توهج التفاصيل",
            valueText = "${((app.emissiveAccent ?: 0.18f) * 100).toInt()}%",
            value = app.emissiveAccent ?: 0.18f,
            range = 0f..1f,
            accent = CyanBright,
            onValueChange = { v ->
                viewModel.updateCastAppearance(selected.id) { it.copy(emissiveAccent = v) }
            },
        )

        val currentMaterial = selected.material ?: "default"
        val tintStrength = app.materialTintStrength ?: if (currentMaterial == "default") 0f else 0.45f
        SectionLabel(text = "خامة السطح والانعكاس", icon = Icons.Outlined.Texture, tint = AccentPurple)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            bundle.materials.values.forEach { mat ->
                val active = currentMaterial == mat.id
                Surface(
                    modifier = Modifier
                        .heightIn(min = 54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            viewModel.updateCastMember(selected.id) { m ->
                                val cur = m.appearance ?: CharacterAppearance()
                                m.copy(
                                    material = mat.id,
                                    appearance = cur.copy(
                                        materialTintStrength = if (mat.id == "default") 0f else (cur.materialTintStrength ?: 0.4f).coerceAtLeast(0.25f),
                                    ),
                                )
                            }
                        }
                        .testTag("appearance_material_${mat.id}"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (active) CyanSurface else SurfaceElevated,
                    border = BorderStroke(1.dp, if (active) CyanBright else BorderWarm),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(mat.color))
                                .border(1.dp, if (active) CyanBright else BorderWarmStrong, CircleShape),
                        )
                        Column {
                            Text(
                                text = mat.name,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (active) CyanBright else PaperText,
                                maxLines = 1,
                            )
                            Text(
                                text = "معدن ${(mat.metalness * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MistMuted,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (currentMaterial != "default") {
            AppearanceSliderRow(
                label = "قوة دمج الخامة",
                valueText = "${(tintStrength * 100).toInt()}%",
                value = tintStrength,
                range = 0f..1f,
                accent = AccentPurple,
                onValueChange = { v ->
                    viewModel.updateCastAppearance(selected.id) { it.copy(materialTintStrength = v) }
                },
            )
        }

        HorizontalDivider(color = BorderWarm)
        LookAndLightingJsonCard(viewModel = viewModel, state = state)
    }
}

@Composable
private fun SectionLabel(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = PaperSoft,
        )
    }
}

@Composable
private fun MiniSwatchPill(
    color: Color,
    highlight: Boolean = false,
) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (highlight) 2.dp else 1.dp,
                color = if (highlight) AmberPrimary else BorderWarmStrong,
                shape = CircleShape,
            ),
    )
}

@Composable
private fun SwatchRow(
    swatches: List<String>,
    selectedHex: String,
    onPick: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        swatches.forEach { hex ->
            val selected = hex.equals(selectedHex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable { onPick(hex) }
                    .background(if (selected) AmberPrimary.copy(alpha = 0.25f) else Color.Transparent)
                    .padding(3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(parseHexColor(hex))
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) PaperText else BorderWarmStrong,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = "اللون المختار",
                            tint = if (isLightColor(parseHexColor(hex))) ObsidianNight else PaperText,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RgbFineTunerCard(
    hex: String,
    label: String,
    onChangeHex: (String) -> Unit,
) {
    val parsed = parseHexColor(hex)
    val rVal = (parsed.red * 255f).toInt().coerceIn(0, 255)
    val gVal = (parsed.green * 255f).toInt().coerceIn(0, 255)
    val bVal = (parsed.blue * 255f).toInt().coerceIn(0, 255)

    fun emit(r: Int, g: Int, b: Int) {
        val code = "#%02X%02X%02X".format(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
        onChangeHex(code)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ObsidianNight,
        border = BorderStroke(1.dp, BorderWarm),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("مزج لون $label", style = MaterialTheme.typography.labelMedium, color = PaperSoft)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(parsed)
                            .border(1.dp, BorderWarmStrong, CircleShape),
                    )
                    Text(
                        text = hex.uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = OutfitLatin,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = CyanBright,
                    )
                }
            }
            RgbChannelSlider("R", rVal, AxisX) { emit(it, gVal, bVal) }
            RgbChannelSlider("G", gVal, AxisY) { emit(rVal, it, bVal) }
            RgbChannelSlider("B", bVal, AxisZ) { emit(rVal, gVal, it) }
        }
    }
}

@Composable
private fun RgbChannelSlider(
    channel: String,
    value: Int,
    color: Color,
    onValueChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = channel,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
            color = color,
            modifier = Modifier.width(14.dp),
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt()) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = SurfaceElevated,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
            color = PaperSoft,
            modifier = Modifier.width(28.dp),
        )
    }
}

@Composable
private fun AccessoryTogglePill(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(12.dp),
        color = if (checked) CyanSurface else SurfaceElevated,
        border = BorderStroke(1.dp, if (checked) CyanBright else BorderWarm),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (checked) CyanBright else MistMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AppearanceSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = PaperSoft)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = OutfitLatin, fontWeight = FontWeight.Bold),
                color = accent,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = SurfaceElevated,
            ),
        )
    }
}

@Composable
private fun GarmentFinishStrip(
    selectedId: String,
    swatchColor: Color,
    accentColor: Color,
    activeContainer: Color,
    tagPrefix: String,
    onSelect: (GarmentFinishSpec) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GarmentFinishCatalog.finishes.forEach { spec ->
            val active = spec.id == selectedId
            Surface(
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelect(spec) }
                    .testTag("${tagPrefix}_${spec.id}"),
                shape = RoundedCornerShape(14.dp),
                color = if (active) activeContainer else ObsidianNight,
                border = BorderStroke(1.dp, if (active) accentColor else BorderWarm),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (active) 2.dp else 1.dp,
                                color = if (active) accentColor else BorderWarmStrong,
                                shape = CircleShape,
                            ),
                    )
                    Column {
                        Text(
                            text = spec.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = if (active) accentColor else PaperText,
                            maxLines = 1,
                        )
                        Text(
                            text = spec.subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MistMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun isLightColor(color: Color): Boolean {
    val lum = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    return lum > 0.62f
}
