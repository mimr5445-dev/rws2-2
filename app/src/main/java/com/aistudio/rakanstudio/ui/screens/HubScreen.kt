package com.aistudio.rakanstudio.ui.screens

import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.rakanstudio.R
import com.aistudio.rakanstudio.data.MotionCatalogRepository
import com.aistudio.rakanstudio.data.local.LocalRepository
import com.aistudio.rakanstudio.data.local.MotionProjectEntity
import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.data.model.StudioPreset
import com.aistudio.rakanstudio.ui.components.*
import com.aistudio.rakanstudio.ui.theme.*
import com.aistudio.rakanstudio.ui.viewmodel.ConstitutionTab
import kotlinx.coroutines.launch

private enum class HubFilter(val label: String) {
    ALL("الكل"),
    SAVED("محفوظة"),
    DESERT("صحراوي"),
    COASTAL("ساحلي"),
    MOUNTAIN("جبلي"),
    URBAN("حضري"),
}

private data class HubCardItem(
    val key: String,
    val title: String,
    val blurb: String,
    val envId: String,
    val envName: String,
    val categoryLabel: String,
    val filterTag: HubFilter,
    val durationSec: Int,
    val castCount: Int,
    val cameraCount: Int,
    val studioId: String,
    val projectId: String? = null,
    val presetId: String? = null,
    val scenarioJson: String? = null,
    val isSaved: Boolean = false,
)

private fun classifyEnv(envId: String): HubFilter = when {
    envId.contains("desert") || envId.contains("dune") || envId.contains("canyon") ||
        envId.contains("oasis") || envId.contains("trench") -> HubFilter.DESERT
    envId.contains("sea") || envId.contains("coast") || envId.contains("port") ||
        envId.contains("harbor") || envId.contains("airport") -> HubFilter.COASTAL
    envId.contains("snow") || envId.contains("mountain") || envId.contains("forest") ||
        envId.contains("fort") -> HubFilter.MOUNTAIN
    else -> HubFilter.URBAN
}

private fun filterArabicLabel(filter: HubFilter): String = when (filter) {
    HubFilter.DESERT -> "صحراوي"
    HubFilter.COASTAL -> "ساحلي"
    HubFilter.MOUNTAIN -> "جبلي"
    HubFilter.URBAN -> "حضري"
    HubFilter.SAVED -> "محفوظ"
    HubFilter.ALL -> "سينمائي"
}

@DrawableRes
private fun hubCoverFor(envId: String, studioId: String): Int = when {
    envId == "theater_stage" -> R.drawable.hub_story
    envId == "city_block" -> R.drawable.hub_action
    studioId == "battle" || envId.contains("desert") || envId.contains("trench") -> R.drawable.hub_battle
    studioId == "action" || envId.contains("airport") || envId.contains("harbor") -> R.drawable.hub_action
    studioId == "story" || envId.contains("aleppo") || envId.contains("souq") -> R.drawable.hub_story
    studioId == "strategy" || envId.contains("sea") || envId.contains("coast") -> R.drawable.hub_strategy
    studioId == "explainer" || envId.contains("studio") || envId.contains("brief") -> R.drawable.hub_explainer
    studioId == "history" || envId.contains("fort") || envId.contains("oasis") -> R.drawable.hub_history
    else -> R.drawable.hub_free
}

@Composable
private fun FilmStudioCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag("hub_open_film_studio_card"),
        shape = RoundedCornerShape(18.dp),
        color = SurfaceElevated,
    ) {
        Column {
            Image(
                painter = painterResource(R.drawable.hub_film_studio),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(190.dp),
            )
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "استوديو الأفلام",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = PaperText,
                )
                Text(
                    text = "اختر مكانا وممثلين، حرّكهم وصوّر فيلمك. وفيه مختبر لحركات الشخصيات وعظامها وفيزيائها.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PaperSoft,
                )
            }
        }
    }
}

@Composable
fun HubScreen(
    catalogRepo: MotionCatalogRepository,
    localRepo: LocalRepository,
    savedProjects: List<MotionProjectEntity>,
    onOpenStudio: (studioId: String, projectId: String?, presetId: String?) -> Unit,
    onOpenConstitution: (ConstitutionTab) -> Unit,
    onOpenReleases: () -> Unit,
    onOpenBedroomFilm: () -> Unit = {},
    onOpenLastSoldier: () -> Unit = {},
    onOpenFilmStudio: () -> Unit = {},
    onOpenStudio3d: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    updateAvailable: Boolean = false,
    updateVersionLabel: String? = null,
) {
    val bundle = catalogRepo.bundle
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(HubFilter.ALL) }
    var showNewProjectDialog by remember { mutableStateOf(false) }

    val totalAssets = bundle.counts.characters + bundle.counts.vehicles + bundle.counts.props

    val allCards = remember(savedProjects, bundle) {
        val savedItems = savedProjects.map { entity ->
            val envId = entity.environment
            val envName = bundle.environments[envId]?.name ?: envId
            val parsed = runCatching { catalogRepo.json.decodeFromString(MotionScenario.serializer(), entity.scenarioJson) }.getOrNull()
            val cat = classifyEnv(envId)
            HubCardItem(
                key = "saved_${entity.id}",
                title = entity.title,
                blurb = "مشروع محفوظ محليًا على الجهاز (${bundle.studios[entity.studioId]?.name ?: "استوديو راكان"}).",
                envId = envId,
                envName = envName,
                categoryLabel = "محفوظ",
                filterTag = cat,
                durationSec = (parsed?.duration ?: 16f).toInt(),
                castCount = parsed?.cast?.size ?: 0,
                cameraCount = parsed?.shots?.size?.coerceAtLeast(1) ?: 1,
                studioId = entity.studioId,
                projectId = entity.id,
                scenarioJson = entity.scenarioJson,
                isSaved = true,
            )
        }
        val presetItems = bundle.presets.map { preset: StudioPreset ->
            val sc = preset.scenario
            val envName = bundle.environments[sc.environment]?.name ?: sc.environment
            val cat = classifyEnv(sc.environment)
            val camCount = sc.shots?.size ?: sc.events.count { it.type == "camera" }.coerceAtLeast(1)
            HubCardItem(
                key = "preset_${preset.id}",
                title = sc.title,
                blurb = preset.blurb,
                envId = sc.environment,
                envName = envName,
                categoryLabel = filterArabicLabel(cat),
                filterTag = cat,
                durationSec = sc.duration.toInt(),
                castCount = sc.cast.size,
                cameraCount = camCount,
                studioId = preset.studio,
                presetId = preset.id,
                scenarioJson = catalogRepo.encodeScenario(sc),
                isSaved = false,
            )
        }
        savedItems + presetItems
    }

    val filteredCards = remember(allCards, searchQuery, activeFilter) {
        val q = searchQuery.trim()
        allCards.filter { item ->
            val matchesFilter = when (activeFilter) {
                HubFilter.ALL -> true
                HubFilter.SAVED -> item.isSaved
                else -> item.filterTag == activeFilter
            }
            val matchesQuery = q.isEmpty() ||
                item.title.contains(q, ignoreCase = true) ||
                item.envName.contains(q, ignoreCase = true) ||
                item.blurb.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    val vaultItems = remember(bundle) {
        val chars = bundle.characters.values.take(6).map {
            Triple(it.name, "شخصيات", "${it.role} · ${it.prop}")
        }
        val vehs = bundle.vehicles.values.take(4).map {
            Triple(it.name, "مركبات", "${it.role} · ${it.speed}x")
        }
        val envs = bundle.environments.values.take(4).map {
            Triple(it.name, "بيئات", it.mood)
        }
        chars + vehs + envs
    }

    fun duplicateToLocal(item: HubCardItem) {
        val json = item.scenarioJson ?: return
        scope.launch {
            localRepo.saveProject(
                id = null,
                title = "${item.title} (نسخة)",
                environment = item.envId,
                studioId = item.studioId,
                scenarioJson = json,
            )
            snackbarHostState.showSnackbar("تم حفظ نسخة محلية في مشاريعك")
        }
    }

    fun shareScenario(item: HubCardItem) {
        val json = item.scenarioJson ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            putExtra(Intent.EXTRA_TEXT, json)
        }
        context.startActivity(Intent.createChooser(send, "مشاركة السيناريو"))
    }

    GridBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        containerColor = SurfaceNight3,
                        contentColor = PaperText,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.padding(bottom = 52.dp),
                    ) { Text(data.visuals.message) }
                }
            },
            topBar = {
                Surface(
                    color = ObsidianNight.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, BorderWarm),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AmberDim),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_emblem),
                                    contentDescription = stringResource(R.string.app_name),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape),
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.brand_ar),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = PaperText,
                                )
                                Text(
                                    text = stringResource(R.string.brand_latin),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = OutfitLatin,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 1.2.sp,
                                    ),
                                    color = AmberPrimary,
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, BorderWarmStrong),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showNewProjectDialog = true }
                                    .testTag("hub_new_project_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        tint = AmberPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.hub_new_project),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = PaperText,
                                        maxLines = 1,
                                    )
                                }
                            }

                            Button(
                                onClick = { onOpenStudio("cinematic", null, null) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberPrimary,
                                    contentColor = AmberOnPrimary,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("hub_open_cinematic_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.hub_open_studio),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 3D film studio: characters, places, motion and cameras
                    item { FilmStudioCard(onClick = onOpenFilmStudio) }

                    // Hero Banner Card
                    item {
                        HeroBannerCard(
                            onOpenStudio = { onOpenStudio("cinematic", null, bundle.presets.firstOrNull()?.id) },
                            onOpenConstitution = { onOpenConstitution(ConstitutionTab.CHAPTERS) },
                        )
                    }

                    // Featured 5-Minute Giant Bedroom Miniature War Film Card
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(onClick = onOpenBedroomFilm)
                                .testTag("hub_open_bedroom_film_card"),
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.2.dp, AmberBorder),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color(0xFF281216),
                                                Color(0xFF151924),
                                                Color(0xFF0E223A),
                                            ),
                                        ),
                                    )
                                    .padding(16.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(AmberDim),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.LocalMovies,
                                            contentDescription = "فيلم حرب غرفة النوم العملاقة",
                                            tint = AmberPrimary,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            StatusPillBadge(
                                                text = "إنتاج جديد · 05:00",
                                                tint = AmberPrimary,
                                                containerColor = AmberDim,
                                            )
                                            StatusPillBadge(
                                                text = "7,200 إطار",
                                                tint = CyanBright,
                                                containerColor = CyanSurface,
                                            )
                                        }
                                        Text(
                                            text = "فيلم حرب غرفة النوم العملاقة",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = PaperText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "الفريق الأحمر × الأزرق (10 سم) · 24 لقطة · صوت وتصدير MP4",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PaperSoft,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "تشغيل الفيلم",
                                        tint = AmberPrimary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Featured Independent 90-Second Film: THE LAST SOLDIER (آخر جندي)
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(onClick = onOpenLastSoldier)
                                .testTag("hub_open_last_soldier_card"),
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.2.dp, BorderCyan),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color(0xFF141822),
                                                Color(0xFF1B191C),
                                                Color(0xFF2D2216),
                                            ),
                                        ),
                                    )
                                    .padding(16.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(CyanSurface),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.MovieFilter,
                                            contentDescription = "فيلم آخر جندي",
                                            tint = CyanBright,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            StatusPillBadge(
                                                text = "فيلم مستقل · 01:30",
                                                tint = CyanBright,
                                                containerColor = CyanSurface,
                                                borderColor = BorderCyan,
                                            )
                                            StatusPillBadge(
                                                text = "2,160 إطار · 48kHz",
                                                tint = AmberPrimary,
                                                containerColor = AmberDim,
                                            )
                                        }
                                        Text(
                                            text = "آخر جندي · THE LAST SOLDIER",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = PaperText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "10 لقطات درامية · يد بشرية وصندوق ألعاب · تصيير بالدفعات",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                                            color = PaperSoft,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "فتح فيلم آخر جندي",
                                        tint = CyanBright,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Real 3D Studio (Three.js / WebGL): rigged characters, smart bones, physics, films
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(onClick = onOpenStudio3d)
                                .testTag("hub_open_studio3d_card"),
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.2.dp, AmberBorder),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color(0xFF141822),
                                                Color(0xFF2D2216),
                                                Color(0xFF1B191C),
                                            ),
                                        ),
                                    )
                                    .padding(16.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(AmberDim),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ViewInAr,
                                            contentDescription = "استوديو ثلاثي الأبعاد",
                                            tint = AmberPrimary,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            StatusPillBadge(
                                                text = "3D حقيقي · WebGL",
                                                tint = AmberPrimary,
                                                containerColor = AmberDim,
                                            )
                                            StatusPillBadge(
                                                text = "عظام ذكية · فيزياء",
                                                tint = CyanBright,
                                                containerColor = CyanSurface,
                                            )
                                        }
                                        Text(
                                            text = "استوديو ركان ثلاثي الأبعاد",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = PaperText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "شخصيات عظمية مجانية · IK وعظام مرنة · أماكن ومدن · إخراج أفلام وتسجيل",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = IbmPlexArabic, letterSpacing = 0.sp),
                                            color = PaperSoft,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "فتح الاستوديو ثلاثي الأبعاد",
                                        tint = AmberPrimary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                        }
                    }

                    // 2x2 KPI Stats Grid
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiTile(
                                    value = totalAssets.toString(),
                                    label = "أصل مدمج",
                                    icon = Icons.Outlined.ViewInAr,
                                    accent = CyanBright,
                                    accentBg = CyanSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                KpiTile(
                                    value = (savedProjects.size + bundle.presets.size).toString(),
                                    label = "مشاريع ومشاهد",
                                    icon = Icons.Outlined.Movie,
                                    accent = AmberPrimary,
                                    accentBg = AmberDim,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiTile(
                                    value = bundle.counts.environments.toString(),
                                    label = "بيئة جاهزة",
                                    icon = Icons.Outlined.Public,
                                    accent = AccentEmerald,
                                    accentBg = AccentEmeraldBg,
                                    modifier = Modifier.weight(1f),
                                )
                                KpiTile(
                                    value = "v5",
                                    label = "حفظ محلي Android",
                                    icon = Icons.Outlined.PhoneAndroid,
                                    accent = AccentPurple,
                                    accentBg = AccentPurpleBg,
                                    subBadge = "Room v${bundle.version}",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // Projects Section Heading + Search + Filter Chips
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeadingRow(
                                title = stringResource(R.string.hub_projects_section),
                                icon = Icons.Outlined.Layers,
                                iconTint = AmberPrimary,
                            )

                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.hub_search_hint),
                                        color = MistWarm,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = MistMuted,
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Outlined.Close, contentDescription = "مسح", tint = MistMuted)
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = SurfaceDark,
                                    unfocusedContainerColor = SurfaceDark,
                                    focusedBorderColor = AmberPrimary,
                                    unfocusedBorderColor = BorderWarm,
                                    focusedTextColor = PaperText,
                                    unfocusedTextColor = PaperText,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("hub_search_input"),
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                HubFilter.entries.forEach { filter ->
                                    val selected = activeFilter == filter
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (selected) AmberPrimary else SurfaceDark,
                                        border = BorderStroke(1.dp, if (selected) AmberPrimary else BorderWarm),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { activeFilter = filter }
                                            .testTag("hub_filter_${filter.name.lowercase()}"),
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                        ) {
                                            Text(
                                                text = filter.label,
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                ),
                                                color = if (selected) AmberOnPrimary else PaperSoft,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Filtered Project & Preset Cards
                    if (filteredCards.isEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = SurfaceDark,
                                border = BorderStroke(1.dp, BorderWarm),
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.SearchOff, contentDescription = null, tint = MistMuted, modifier = Modifier.size(36.dp))
                                    Text("لا توجد مشاريع مطابقة", style = MaterialTheme.typography.titleMedium, color = PaperText)
                                    Text("جرّب تغيير البحث أو أنشئ مشروعًا جديدًا.", style = MaterialTheme.typography.bodySmall, color = MistMuted)
                                }
                            }
                        }
                    } else {
                        items(filteredCards.take(12), key = { it.key }) { item ->
                            ProjectShowcaseCard(
                                item = item,
                                onOpen = { onOpenStudio(item.studioId, item.projectId, item.presetId) },
                                onDuplicate = { duplicateToLocal(item) },
                                onShare = { shareScenario(item) },
                                onDelete = if (item.isSaved && item.projectId != null) {
                                    {
                                        scope.launch {
                                            localRepo.deleteProject(item.projectId)
                                            snackbarHostState.showSnackbar("تم حذف المشروع")
                                        }
                                    }
                                } else null,
                            )
                        }
                    }

                    // Horizontal Built-In Asset Vault Strip
                    item {
                        Spacer(Modifier.height(4.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionHeadingRow(
                                title = stringResource(R.string.hub_vault_title),
                                icon = Icons.Outlined.AutoAwesome,
                                iconTint = CyanBright,
                                trailing = {
                                    Text(
                                        text = stringResource(R.string.hub_vault_sub),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MistMuted,
                                    )
                                },
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(vaultItems) { (name, kindLabel, detail) ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = SurfaceDark,
                                        border = BorderStroke(1.dp, BorderWarm),
                                        modifier = Modifier
                                            .width(210.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { onOpenStudio("free", null, null) },
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                StatusPillBadge(
                                                    text = kindLabel,
                                                    tint = CyanBright,
                                                    containerColor = CyanSurface,
                                                    borderColor = BorderCyan,
                                                )
                                                Text(
                                                    text = "v5",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = OutfitLatin),
                                                    color = MistMuted,
                                                )
                                            }
                                            Text(
                                                text = name,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = PaperText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = detail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MistMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Local Architecture Readiness Card (Screenshot 2/3 bottom card)
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceDark,
                            border = BorderStroke(1.dp, BorderWarm),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    TintedIconSquare(
                                        icon = Icons.Outlined.Memory,
                                        tint = CyanBright,
                                        containerColor = CyanSurface,
                                        size = 46.dp,
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.hub_engine_title),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = PaperText,
                                        )
                                        Text(
                                            text = stringResource(R.string.hub_engine_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MistMuted,
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = ObsidianNight,
                                    border = BorderStroke(1.dp, BorderWarm),
                                ) {
                                    Text(
                                        text = "rakan.motion v5 · Room Local Storage",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = OutfitLatin,
                                            letterSpacing = 0.6.sp,
                                        ),
                                        color = CyanBright,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating Settings + Releases pills anchored at bottom-end
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Settings entry — hosts the app's update center.
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (updateAvailable) Color(0xFF0C2A18) else SurfaceHudSolid,
                        border = BorderStroke(
                            1.dp,
                            if (updateAvailable) Color(0x6622C55E) else BorderWarmStrong,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenSettings)
                            .testTag("hub_settings_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                tint = if (updateAvailable) Color(0xFF22C55E) else PaperText,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "الإعدادات",
                                style = MaterialTheme.typography.labelLarge,
                                color = PaperText,
                            )
                            if (updateAvailable && !updateVersionLabel.isNullOrBlank()) {
                                StatusPillBadge(
                                    text = "v$updateVersionLabel",
                                    tint = Color(0xFF22C55E),
                                    containerColor = Color(0xFF0C2A18),
                                    borderColor = Color(0x6622C55E),
                                    useLatinFont = true,
                                )
                            }
                        }
                    }

                    // Floating Releases Pill anchored at bottom-end (Screenshot 2/5/8/9)
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SurfaceHudSolid,
                        border = BorderStroke(1.dp, BorderWarmStrong),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenReleases)
                            .testTag("hub_releases_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.hub_releases_pill),
                                style = MaterialTheme.typography.labelLarge,
                                color = PaperText,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewProjectDialog) {
        NewProjectDialog(
            onDismiss = { showNewProjectDialog = false },
            onCreate = { title, envId ->
                showNewProjectDialog = false
                scope.launch {
                    val starter = catalogRepo.normalizeToStudioProject(
                        MotionScenario(
                            title = title,
                            environment = envId,
                            duration = 20f,
                            cast = catalogRepo.bundle.presets.first().scenario.cast.take(3),
                        ),
                    )
                    val id = localRepo.saveProject(
                        id = null,
                        title = title,
                        environment = envId,
                        studioId = "cinematic",
                        scenarioJson = catalogRepo.encodeScenario(starter),
                    )
                    onOpenStudio("cinematic", id, null)
                }
            },
        )
    }
}

@Composable
private fun HeroBannerCard(
    onOpenStudio: () -> Unit,
    onOpenConstitution: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(265.dp),
        shape = RoundedCornerShape(22.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, BorderWarm),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(id = R.drawable.hub_battle),
                contentDescription = stringResource(R.string.hub_hero_title),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x330A0C10),
                                Color(0x880A0C10),
                                Color(0xF00A0C10),
                            ),
                        ),
                    ),
            )

            // Featured badge top-start
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = ObsidianNight.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, AmberBorder),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(AmberPrimary),
                    )
                    Text(
                        text = stringResource(R.string.hub_featured_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberPrimary,
                    )
                }
            }

            // Bottom Content + CTAs
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.hub_hero_title),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = PaperText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.hub_hero_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onOpenStudio,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberPrimary,
                            contentColor = AmberOnPrimary,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("hero_open_studio_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.hub_open_cinematic),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianNight.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, BorderWarmStrong),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenConstitution)
                            .testTag("hub_open_constitution_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MenuBook,
                                contentDescription = null,
                                tint = CyanBright,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.hub_constitution_room),
                                style = MaterialTheme.typography.labelLarge,
                                color = PaperText,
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
private fun ProjectShowcaseCard(
    item: HubCardItem,
    onOpen: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val coverRes = remember(item.envId, item.studioId) { hubCoverFor(item.envId, item.studioId) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen)
            .testTag("project_card_${item.key}"),
        shape = RoundedCornerShape(20.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, BorderWarm),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp),
            ) {
                Image(
                    painter = painterResource(id = coverRes),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0x880A0C10)),
                            ),
                        ),
                )

                // Category badge top-start
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (item.isSaved) AmberDim else ObsidianNight.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, if (item.isSaved) AmberBorder else BorderWarmStrong),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                ) {
                    Text(
                        text = item.categoryLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (item.isSaved) AmberPrimary else PaperText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }

                // Duration & FPS pill bottom-end
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ObsidianNight.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, BorderWarm),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "${item.durationSec}s · 30fps",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = OutfitLatin,
                            fontSize = 11.sp,
                        ),
                        color = BrassGold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = PaperText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = CyanBright,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "${item.envName} · ${item.castCount} عناصر · ${item.cameraCount} كاميرات",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = item.blurb,
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AmberDim.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, AmberBorder),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpen),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.hub_open_card),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = AmberPrimary,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = AmberPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    HudSquareIconButton(
                        icon = Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(R.string.cd_duplicate),
                        onClick = onDuplicate,
                    )
                    HudSquareIconButton(
                        icon = Icons.Outlined.Download,
                        contentDescription = stringResource(R.string.studio_share),
                        tint = CyanBright,
                        onClick = onShare,
                    )
                    if (onDelete != null) {
                        HudSquareIconButton(
                            icon = Icons.Outlined.Delete,
                            contentDescription = stringResource(R.string.cd_delete),
                            tint = AccentCoral,
                            onClick = onDelete,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NewProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, envId: String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var envId by remember { mutableStateOf("desert_highway") }
    val options = listOf(
        "desert_highway" to "صحراوي",
        "airport_terminal" to "ساحلي",
        "mountain_fort" to "جبلي",
        "aleppo_street" to "حضري",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        titleContentColor = PaperText,
        textContentColor = PaperSoft,
        title = { Text("مشروع سينمائي جديد", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("اسم المشروع") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("البيئة المبدئية", style = MaterialTheme.typography.labelLarge, color = AmberPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.forEach { (id, label) ->
                        val active = envId == id
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) CyanSurface else SurfaceDark,
                            border = BorderStroke(1.dp, if (active) CyanBright else BorderWarm),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { envId = id },
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) CyanBright else PaperSoft,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title.trim().ifBlank { "مشروع راكان جديد" }, envId) },
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmberOnPrimary),
            ) { Text("إنشاء وفتح") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء", color = MistMuted) }
        },
    )
}
