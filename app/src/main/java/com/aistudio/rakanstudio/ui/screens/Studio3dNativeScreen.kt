package com.aistudio.rakanstudio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aistudio.rakanstudio.studio3d.NativeStageController
import com.aistudio.rakanstudio.studio3d.NativeStageView
import com.aistudio.rakanstudio.studio3d.RakanNativeEngine
import com.aistudio.rakanstudio.studio3d.saveBitmapToMovies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * استوديو ركان ثلاثي الأبعاد — المحرك الأصلي C++ (OpenGL ES 3 + JNI):
 * عرض الشخصيات العظمية المتحركة، مُلتقط الحركة، العظام الذكية (IK)،
 * الفيزياء والدمى الرخوة، الإضاءة السينمائية، وإدارة الأفلام.
 *
 * يعمل كلياً على المعالج الرسومي الأصلي — بدون WebView.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Studio3dNativeScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val engineAvailable = remember { RakanNativeEngine.available }
    val handle = remember {
        if (RakanNativeEngine.available) RakanNativeEngine.nativeCreate() else 0L
    }
    val stageController = remember { NativeStageController(handle) }

    // ---- حالة الاستوديو ----
    val showLibrary = remember { mutableStateOf(false) }
    val showSettings = remember { mutableStateOf(false) }
    val currentActorId = remember { mutableIntStateOf(-1) }
    val currentItemName = remember { mutableStateOf("—") }
    val currentClips = remember { mutableStateOf(listOf<String>()) }
    val currentClip = remember { mutableStateOf("") }
    val playing = remember { mutableStateOf(false) }
    val speed = remember { mutableFloatStateOf(1f) }
    val ragdollOn = remember { mutableStateOf(false) }
    val springsOn = remember { mutableStateOf(false) }
    val ikActive = remember { mutableStateOf(setOf<String>()) }
    val lightingPreset = remember { mutableIntStateOf(0) }
    val gridOn = remember { mutableStateOf(true) }
    val skeletonOn = remember { mutableStateOf(false) }
    val jointsOn = remember { mutableStateOf(false) }
    val loadedItems = remember { mutableStateMapOf<String, Int>() }
    val statusMsg = remember { mutableStateOf("جاهز — اختر نموذجاً من المكتبة") }

    // ---- استيراد GLB من الجهاز ----
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && handle != 0L) {
            statusMsg.value = "جارٍ الاستيراد…"
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)!!
                            .use { it.readBytes() }
                        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "imported"
                        RakanNativeEngine.nativeLoadAsset(handle, name, name, bytes)
                    }.getOrDefault(-1)
                }
                statusMsg.value = if (ok >= 0) "تم استيراد النموذج ✓" else "تعذّر الاستيراد (يدعم GLB)"
            }
        }
    }

    // ---- المكتبة من manifest.json ----
    val libraryItems = remember {
        runCatching {
            val text = context.assets.open("studio3d/manifest.json").bufferedReader().use { it.readText() }
            val packs = JSONObject(text).getJSONArray("packs")
            buildList {
                for (p in 0 until packs.length()) {
                    val pack = packs.getJSONObject(p)
                    val kind = pack.optString("kind", "")
                    if (kind == "hdri") continue // HDRI للويب فقط — الإضاءة الأصلية جاهزة
                    val items = pack.getJSONArray("items")
                    for (i in 0 until items.length()) {
                        add(StudioAssetItem.fromJson(items.getJSONObject(i), kind))
                    }
                }
            }
        }.getOrElse { emptyList() }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (handle != 0L) {
                runCatching { RakanNativeEngine.nativeDestroy(handle) }
            }
        }
    }

    fun call(json: String): String =
        if (handle != 0L) runCatching { RakanNativeEngine.nativeCall(handle, json) }
            .getOrDefault("{}") else "{}"

    fun loadItem(item: StudioAssetItem) {
        if (handle == 0L) return
        val existing = loadedItems[item.id]
        if (existing != null && existing >= 0) {
            currentActorId.intValue = existing
            currentItemName.value = item.name
            currentClips.value = item.clips
            call("""{"cmd":"select","actor":$existing}""")
            statusMsg.value = "المحدد: ${item.name}"
            return
        }
        statusMsg.value = "جارٍ تحميل ${item.name}…"
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.assets.open("studio3d/${item.file}").use { it.readBytes() }
                    RakanNativeEngine.nativeLoadAsset(handle, item.file, item.name, bytes)
                }.getOrDefault(-1)
            }
            if (ok >= 0) {
                loadedItems[item.id] = ok
                currentActorId.intValue = ok
                currentItemName.value = item.name
                currentClips.value = item.clips
                call("""{"cmd":"select","actor":$ok}""")
                call("""{"cmd":"camera","action":"frame","actor":$ok}""")
                val clip = item.defaultClip.ifEmpty { item.clips.firstOrNull().orEmpty() }
                if (clip.isNotEmpty()) {
                    call("""{"cmd":"playClip","actor":$ok,"clip":"$clip","fade":0.3,"speed":${speed.floatValue},"loop":true}""")
                    currentClip.value = clip
                    playing.value = true
                }
                statusMsg.value = "تم تحميل ${item.name} ✓"
            } else {
                statusMsg.value = "تعذّر تحميل ${item.name}"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("الاستوديو ثلاثي الأبعاد", style = MaterialTheme.typography.titleMedium)
                        Text(
                            currentItemName.value,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("studio3d_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "رجوع")
                    }
                },
                actions = {
                    IconButton(onClick = { showSettings.value = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "إعدادات")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0D1116),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
            )
        },
        containerColor = Color(0xFF0A0D11),
    ) { padding ->
        if (!engineAvailable) {
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text("المحرك الأصلي غير متاح على هذا الجهاز", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Text("يحتاج المحرك إلى OpenGL ES 3 — جرّب جهازاً أحدث.", color = Color(0xFFB8C7D9))
            }
            return@Scaffold
        }

        Column(Modifier.padding(padding)) {
            // ---- منطقة العرض ثلاثية الأبعاد ----
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF0A0D11)),
            ) {
                NativeStageView(
                    controller = stageController,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("studio3d_gl"),
                )
                Text(
                    text = statusMsg.value,
                    color = Color(0xFFB8C7D9),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp),
                )
            }

            // ---- شريط التحكم السريع ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(onClick = { showLibrary.value = true }) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("المكتبة")
                }
                OutlinedButton(onClick = {
                    importLauncher.launch(arrayOf("model/gltf-binary", "model/gltf+json", "application/octet-stream"))
                }) {
                    Text("استيراد GLB")
                }
                OutlinedButton(onClick = {
                    scope.launch {
                        val bmp = withContext(Dispatchers.IO) { stageController.captureFrameBlocking() }
                        val saved = if (bmp != null) {
                            withContext(Dispatchers.IO) {
                                runCatching { saveBitmapToMovies(context, bmp, "rakan-studio") }.getOrNull()
                            }
                        } else null
                        statusMsg.value = if (saved != null) "📷 حُفظت اللقطة" else "تعذّر حفظ اللقطة"
                    }
                }) {
                    Text("لقطة")
                }
                OutlinedButton(onClick = {
                    val clip = currentClip.value.ifEmpty { currentClips.value.firstOrNull().orEmpty() }
                    if (currentActorId.intValue >= 0 && clip.isNotEmpty()) {
                        if (playing.value) {
                            call("""{"cmd":"stopClip","actor":${currentActorId.intValue},"fade":0.3}""")
                            playing.value = false
                        } else {
                            call("""{"cmd":"playClip","actor":${currentActorId.intValue},"clip":"$clip","fade":0.3,"speed":${speed.floatValue},"loop":true}""")
                            playing.value = true
                        }
                    }
                }) {
                    Icon(if (playing.value) Icons.Default.Check else Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (playing.value) "إيقاف" else "تشغيل")
                }
                OutlinedButton(onClick = {
                    val id = currentActorId.intValue
                    if (id >= 0) {
                        ragdollOn.value = !ragdollOn.value
                        call("""{"cmd":"toggleRagdoll","actor":$id}""")
                    }
                }, colors = if (ragdollOn.value) ButtonDefaults.outlinedButtonColors(
                    containerColor = Color(0x33FF7043),
                ) else ButtonDefaults.outlinedButtonColors()) {
                    Text(if (ragdollOn.value) "دمية رخوة ✓" else "دمية رخوة")
                }
                OutlinedButton(onClick = {
                    val id = currentActorId.intValue
                    if (id >= 0) {
                        springsOn.value = !springsOn.value
                        if (springsOn.value) {
                            call("""{"cmd":"addSpringChain","actor":$id,"bone":-1,"depth":5}""")
                        } else {
                            call("""{"cmd":"setSpring","stiffness":0.35,"damping":0.85}""")
                        }
                    }
                }) {
                    Text(if (springsOn.value) "نوابض ✓" else "نوابض")
                }
                OutlinedButton(onClick = {
                    val id = currentActorId.intValue
                    if (id >= 0) {
                        val next = (lightingPreset.intValue + 1) % 5
                        lightingPreset.intValue = next
                        call("""{"cmd":"lighting","preset":$next}""")
                    }
                }) {
                    Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(4.dp))
                    Text("إضاءة ${lightingPreset.intValue + 1}")
                }
            }
        }
    }

    // ---- ورقة المكتبة ----
    if (showLibrary.value) {
        ModalBottomSheet(
            onDismissRequest = { showLibrary.value = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF12171D),
        ) {
            Text(
                "مكتبة الاستوديو",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.padding(bottom = 24.dp)) {
                // ---- البيئات: إضاءة + خلفية تُغيّران مشهد المحرك فوراً ----
                item {
                    Text(
                        "البيئات",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color(0xFF8FA3B8),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        data class EnvPreset(val label: String, val lighting: Int, val bg: String)
                        listOf(
                            EnvPreset("استوديو", 0, "[0.05,0.065,0.09]"),
                            EnvPreset("نهار", 1, "[0.42,0.58,0.74]"),
                            EnvPreset("غروب", 2, "[0.55,0.32,0.18]"),
                            EnvPreset("ليل", 3, "[0.015,0.02,0.045]"),
                            EnvPreset("نوار", 4, "[0.01,0.01,0.012]"),
                            EnvPreset("شاطئ", 1, "[0.32,0.62,0.72]"),
                            EnvPreset("غابة", 1, "[0.16,0.32,0.2]"),
                            EnvPreset("صحراء", 2, "[0.72,0.6,0.38]"),
                            EnvPreset("مدينة", 3, "[0.12,0.15,0.22]"),
                            EnvPreset("ملعب", 1, "[0.2,0.42,0.36]"),
                        ).forEach { env ->
                            AssistChip(
                                onClick = {
                                    lightingPreset.intValue = env.lighting
                                    call("""{"cmd":"lighting","preset":${env.lighting}}""")
                                    call("""{"cmd":"background","color":${env.bg}}""")
                                    statusMsg.value = "البيئة: ${env.label} ✓"
                                },
                                label = { Text(env.label) },
                            )
                        }
                    }
                }

                // ---- مباني وديكور: مكعبات المحرك (حجم/لون/إضاءة ذاتية) ----
                item {
                    Text(
                        "مباني وديكور",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color(0xFF8FA3B8),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val boxCount = remember { mutableIntStateOf(0) }
                        data class BldPreset(
                            val label: String,
                            val size: String,
                            val posY: Float,
                            val color: String,
                            val emissive: Boolean = false,
                        )
                        listOf(
                            BldPreset("مبنى", "[3.2,4.2,2.2]", 2.1f, "[0.42,0.48,0.58]"),
                            BldPreset("برج", "[1.2,6,1.2]", 3f, "[0.5,0.55,0.62]"),
                            BldPreset("جدار", "[5,1.8,0.3]", 0.9f, "[0.62,0.6,0.55]"),
                            BldPreset("منصة", "[3,0.4,2]", 0.2f, "[0.35,0.32,0.3]"),
                            BldPreset("عمود", "[0.4,3,0.4]", 1.5f, "[0.72,0.7,0.66]"),
                            BldPreset("نافورة", "[1.6,0.5,1.6]", 0.25f, "[0.3,0.5,0.7]"),
                            BldPreset("مَصباح", "[0.18,2.4,0.18]", 1.2f, "[1.1,1.0,0.65]", emissive = true),
                            BldPreset("حاجز", "[1.6,1,0.25]", 0.5f, "[0.7,0.3,0.25]"),
                        ).forEach { bp ->
                            AssistChip(
                                onClick = {
                                    val n = boxCount.intValue++
                                    val key = "bld_$n"
                                    val resp = call(
                                        """{"cmd":"box","key":"$key","name":"${bp.label}","pos":[0,${bp.posY},0],"""" +
                                            """"rotY":0,"size":${bp.size},"color":${bp.color},"emissive":${bp.emissive}}""",
                                    )
                                    val id = runCatching {
                                        org.json.JSONObject(resp).optInt("actor", -1)
                                    }.getOrDefault(-1)
                                    if (id >= 0) {
                                        call("""{"cmd":"select","actor":$id}""")
                                        call("""{"cmd":"camera","action":"frame","actor":$id}""")
                                    }
                                    statusMsg.value = "أُضيف ${bp.label} ✓"
                                },
                                label = { Text(bp.label) },
                            )
                        }
                    }
                }

                item {
                    Text(
                        "النماذج",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color(0xFF8FA3B8),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
                items(libraryItems) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A2129)),
                        onClick = {
                            loadItem(item)
                            showLibrary.value = false
                        },
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.name, color = Color.White)
                                Text(
                                    buildString {
                                        append(item.kindLabel)
                                        if (item.clips.isNotEmpty()) {
                                            append(" • ${item.clips.size} حركات")
                                        }
                                        if (loadedItems.containsKey(item.id)) append(" • مُحمَّل ✓")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF8FA3B8),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- ورقة الإعدادات ----
    if (showSettings.value) {
        ModalBottomSheet(
            onDismissRequest = { showSettings.value = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF12171D),
        ) {
            Column(
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("الإعدادات", style = MaterialTheme.typography.titleMedium, color = Color.White)

                Text("السرعة: ${"%.2f".format(speed.floatValue)}", color = Color(0xFFB8C7D9))
                Slider(
                    value = speed.floatValue,
                    onValueChange = {
                        speed.floatValue = it
                        val id = currentActorId.intValue
                        if (id >= 0) call("""{"cmd":"setTimeScale","actor":$id,"t":$it}""")
                    },
                    valueRange = 0.1f..2f,
                )

                Text("إضاءة الاستوديو", color = Color(0xFFB8C7D9))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("استوديو", "نهار", "غروب", "ليل", "نوار").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = lightingPreset.intValue == idx,
                            onClick = {
                                lightingPreset.intValue = idx
                                call("""{"cmd":"lighting","preset":$idx}""")
                            },
                            label = { Text(label) },
                        )
                    }
                }

                Text("الخلفية", color = Color(0xFFB8C7D9))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    data class Bg(val label: String, val rgb: String)
                    listOf(
                        Bg("داكن", "[0.05,0.065,0.09]"),
                        Bg("أبيض", "[0.93,0.94,0.96]"),
                        Bg("مكتب", "[0.13,0.16,0.2]"),
                        Bg("ليل", "[0.015,0.02,0.045]"),
                    ).forEach { bg ->
                        AssistChip(
                            onClick = { call("""{"cmd":"background","color":${bg.rgb}}""") },
                            label = { Text(bg.label) },
                        )
                    }
                }

                Text("طبقات العرض", color = Color(0xFFB8C7D9))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(gridOn.value, {
                        gridOn.value = !gridOn.value
                        call("""{"cmd":"setGrid","on":${gridOn.value}}""")
                    }, label = { Text("الشبكة") })
                    FilterChip(skeletonOn.value, {
                        skeletonOn.value = !skeletonOn.value
                        call("""{"cmd":"setSkeletonAll","on":${skeletonOn.value}}""")
                    }, label = { Text("العظام") })
                    FilterChip(jointsOn.value, {
                        jointsOn.value = !jointsOn.value
                        call("""{"cmd":"setJointsAll","on":${jointsOn.value}}""")
                    }, label = { Text("المفاصل") })
                }

                Text("العظام الذكية (IK)", color = Color(0xFFB8C7D9))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("arm-l" to "ذراع يسرى", "arm-r" to "ذراع يمنى", "leg-l" to "ساق يسرى", "leg-r" to "ساق يمنى")
                        .forEach { (chain, label) ->
                            FilterChip(
                                selected = ikActive.value.contains(chain),
                                onClick = {
                                    val id = currentActorId.intValue
                                    if (id >= 0) {
                                        val active = ikActive.value.contains(chain)
                                        if (active) {
                                            call("""{"cmd":"disableIk","actor":$id,"chain":"$chain"}""")
                                            ikActive.value = ikActive.value - chain
                                        } else {
                                            call("""{"cmd":"ikGrab","actor":$id,"chain":"$chain"}""")
                                            ikActive.value = ikActive.value + chain
                                        }
                                    }
                                },
                                label = { Text(label) },
                            )
                        }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        call("""{"cmd":"camera","action":"reset"}""")
                    }) { Text("إعادة الكاميرا") }
                    OutlinedButton(onClick = {
                        val id = currentActorId.intValue
                        if (id >= 0) call("""{"cmd":"camera","action":"frame","actor":$id}""")
                    }) { Text("تأطير الشخصية") }
                    OutlinedButton(onClick = {
                        val id = currentActorId.intValue
                        if (id >= 0) {
                            call("""{"cmd":"removeActor","actor":$id}""")
                            loadedItems.entries.removeAll { it.value == id }
                            currentActorId.intValue = -1
                            currentItemName.value = "—"
                        }
                    }) { Icon(Icons.Default.Delete, null); Spacer(Modifier.width(4.dp)); Text("حذف") }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** عنصر من مكتبة manifest.json */
data class StudioAssetItem(
    val id: String,
    val name: String,
    val file: String,
    val kindLabel: String,
    val clips: List<String>,
    val defaultClip: String,
) {
    companion object {
        fun fromJson(json: JSONObject, packKind: String): StudioAssetItem {
            val clips = buildList {
                val arr = json.optJSONArray("clips")
                if (arr != null) for (i in 0 until arr.length()) add(arr.getString(i))
            }
            val kindLabel = when (json.optString("kind", packKind)) {
                "character" -> "شخصية عظمية"
                "place" -> "مكان/مدينة"
                "vehicle" -> "مركبة"
                else -> packKind
            }
            return StudioAssetItem(
                id = json.optString("id"),
                name = json.optString("name"),
                file = json.optString("file"),
                kindLabel = kindLabel,
                clips = clips,
                defaultClip = json.optString("defaultClip", ""),
            )
        }
    }
}

