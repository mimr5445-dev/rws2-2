package com.aistudio.rakanstudio.studio3d

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * حوار تصدير الفيديو من المحرك الأصلي — نفس الإطارات التي يراها المستخدم،
 * H.264 مباشرة من rakan3d.
 */
@Composable
fun NativeVideoExportDialog(
    controller: NativeStageController,
    durationSec: Float,
    fps: Int = 24,
    onSeek: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<NativeVideoExporter.Progress?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text("تصدير فيديو MP4") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "يُصدَّر الفيلم من المحرك الأصلي: ${durationSec.toInt()} ثانية @ $fps إطار/ث",
                    style = MaterialTheme.typography.bodyMedium,
                )
                val p = progress
                if (running && p != null) {
                    LinearProgressIndicator(
                        progress = { p.frame.toFloat() / p.total.coerceAtLeast(1) },
                        modifier = Modifier.height(6.dp),
                    )
                    Text("الإطار ${p.frame} من ${p.total} — متبقٍ ~${p.etaSec} ثانية")
                }
                if (result != null) {
                    Text("✅ حُفظ الفيديو في «الفيديو/RakanStudio»", color = MaterialTheme.colorScheme.primary)
                }
                if (failed) {
                    Text("تعذّر التصدير — حاول مرة أخرى", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            if (result != null) {
                Button(onClick = onDismiss) { Text("تم") }
            } else {
                Button(
                    enabled = !running && controller.handle != 0L,
                    onClick = {
                        running = true
                        failed = false
                        scope.launch {
                            val view = controller.glView
                            if (view == null) {
                                failed = true
                                running = false
                                return@launch
                            }
                            val out = NativeVideoExporter.export(
                                context = view.context,
                                controller = controller,
                                width = view.width,
                                height = view.height,
                                fps = fps,
                                durationSec = durationSec,
                                seekTo = onSeek,
                                onProgress = { progress = it },
                            )
                            result = out
                            failed = out == null
                            running = false
                        }
                    },
                ) { Text(if (running) "جارٍ التصدير…" else "ابدأ التصدير") }
            }
        },
        dismissButton = {
            if (result == null && !running) {
                OutlinedButton(onClick = onDismiss) { Text("إلغاء") }
            }
        },
    )
}
