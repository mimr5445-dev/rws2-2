package com.aistudio.rakanstudio.studio3d

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.engine.SceneEvaluator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * مشغّل الأفلام الموحد — كل أفلام التطبيق تُشغَّل من هنا على المحرك الأصلي:
 * سيناريو (طاقم + أحداث + لقطات) → SceneEvaluator → ScenarioPresenter → rakan3d.
 *
 * لغة الكاميرا السينمائية: كل لقطة لها وضع (تأسيس/متوسط/قريب/زاوية منخفضة…)
 * وحركة (دخول/مدار/رافعة/تتبّع…) تُترجم مباشرة إلى كاميرا المحرك.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmPlayerScreen(
    title: String,
    scenario: MotionScenario,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var time by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(true) }
    var exportOpen by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    val controller = remember {
        NativeStageController(if (RakanNativeEngine.available) RakanNativeEngine.nativeCreate() else 0L)
    }
    val presenter = remember(controller) {
        ScenarioPresenter(controller) { path ->
            runCatching { context.assets.open(path).use { it.readBytes() } }.getOrNull()
        }
    }
    DisposableEffect(controller) {
        onDispose { runCatching { RakanNativeEngine.nativeDestroy(controller.handle) } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "فيلم على المحرك الأصلي — ${scenario.duration.toInt()} ث",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("film_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "رجوع")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0D1116),
                    titleContentColor = Color(0xFFF0B429),
                    navigationIconContentColor = Color(0xFFF0B429),
                ),
            )
        },
        containerColor = Color(0xFF0A0D11),
    ) { padding ->
        Column(Modifier.padding(padding)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF0A0D11)),
            ) {
                NativeStageView(
                    controller = controller,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("film_stage"),
                    onFrame = { dt ->
                        if (playing) {
                            time += dt
                            if (time >= scenario.duration) {
                                time = 0f
                            }
                        }
                        val frame = SceneEvaluator.evaluate(scenario, time)
                        presenter.sync(scenario, frame)
                        applyShotCamera(presenter, frame.activeShot, frame, time)
                    },
                )
                if (!RakanNativeEngine.available) {
                    Text(
                        "المحرك الأصلي غير متاح على هذا الجهاز",
                        color = Color(0xFFF0B429),
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                if (status.isNotEmpty()) {
                    Text(
                        status,
                        color = Color(0xFFB8C7D9),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(12.dp),
                    )
                }
            }

            // ---- أدوات التحكم ----
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Slider(
                    value = time,
                    onValueChange = {
                        time = it.coerceIn(0f, scenario.duration)
                    },
                    valueRange = 0f..scenario.duration,
                    modifier = Modifier.testTag("film_scrub"),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { playing = !playing }, modifier = Modifier.testTag("film_play")) {
                        Icon(if (playing) Icons.Default.Check else Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (playing) "إيقاف مؤقت" else "تشغيل")
                    }
                    OutlinedButton(onClick = { time = 0f; playing = true }) {
                        Icon(Icons.Default.Refresh, null)
                        Spacer(Modifier.width(4.dp))
                        Text("من البداية")
                    }
                    OutlinedButton(onClick = {
                        scope.launch {
                            val bmp = withContext(Dispatchers.IO) { controller.captureFrameBlocking() }
                            if (bmp != null) {
                                val saved = withContext(Dispatchers.IO) {
                                    runCatching {
                                        saveBitmapToMovies(context, bmp, "rakan-film-shot")
                                    }.getOrNull()
                                }
                                status = if (saved != null) "📷 حُفظت اللقطة" else "تعذّر حفظ اللقطة"
                            }
                        }
                    }) { Text("لقطة") }
                    OutlinedButton(onClick = { exportOpen = true }) { Text("تصدير MP4") }
                    Text(
                        "%.1f / %.0f ث".format(time, scenario.duration),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFB8C7D9),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    if (exportOpen) {
        NativeVideoExportDialog(
            controller = controller,
            durationSec = scenario.duration,
            fps = 24,
            onSeek = { t -> time = t },
            onDismiss = {
                exportOpen = false
                playing = true
            },
        )
    }
}

/** ترجمة لقطة سينمائية إلى كاميرا المحرك. */
internal fun applyShotCamera(
    presenter: ScenarioPresenter,
    shot: com.aistudio.rakanstudio.data.model.ShotDefinition?,
    frame: com.aistudio.rakanstudio.engine.EvaluatedFrame,
    time: Float,
) {
    val target = shot?.camera?.target?.let { frame.actors[it] }
    val tx = target?.x ?: 0f
    val tz = target?.z ?: 0f

    var yaw = 0.55f
    var pitch = 0.32f
    var dist = 11f

    when (shot?.camera?.mode) {
        "establishing" -> { dist = 17f; pitch = 0.42f }
        "wide" -> { dist = 11f; pitch = 0.3f }
        "medium" -> { dist = 5.6f; pitch = 0.22f }
        "close_up" -> { dist = 2.4f; pitch = 0.1f }
        "low_angle" -> { dist = 4.6f; pitch = -0.14f }
        "high_angle" -> { dist = 10f; pitch = 0.85f }
    }

    if (shot != null) {
        val p = ((time - shot.start) / shot.duration.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
        when (shot.cameraMove) {
            "orbit_360" -> yaw = 0.4f + p * 6.2832f
            "dolly_in" -> dist *= (1f - 0.4f * p)
            "dolly_out" -> dist *= (1f + 0.55f * p)
            "crane_rise" -> pitch += p * 0.55f
            "drone_top" -> { pitch = 1.12f; dist = 21f }
            "handheld" -> {
                yaw += kotlin.math.sin(time * 2.1f) * 0.025f
                pitch += kotlin.math.sin(time * 1.7f) * 0.012f
            }
            "tracking" -> yaw = 2.3f
            "whip_pan" -> yaw += p * 2.2f
            "dutch_tilt" -> pitch += 0.12f
        }
    }

    presenter.setCamera(yaw, pitch, dist, tx, tz)
}
