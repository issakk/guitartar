package com.guitartar.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.guitartar.app.model.TabDocument
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TabScreen(
    document: TabDocument,
    isPlaying: Boolean,
    positionSec: Double,
    playbackDurationSec: Double,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
) {
    val beatPeriod = 60.0 / document.bpm
    val currentBeat = if (isPlaying) (positionSec - document.beatOriginSec) / beatPeriod else null

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = onBack) {
                    Text("← 返回")
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "指弹六线谱",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${String.format(Locale.US, "%.1f", document.bpm)} BPM · " +
                        "${document.notes.size} 音符" +
                        if (document.quantized) "" else " · 未量化",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (document.notes.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "没有识别到音符，请换一段更清晰的吉他独奏录音重试。",
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                TabSheet(
                    document = document,
                    currentBeat = currentBeat,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = onTogglePlay,
                        modifier = Modifier.width(150.dp),
                    ) {
                        Text(if (isPlaying) "■ 停止" else "▶ 播放唱谱")
                    }
                    Spacer(Modifier.width(16.dp))
                    val total = if (playbackDurationSec > 0.0) playbackDurationSec else document.durationSec
                    val pos = if (isPlaying) positionSec else 0.0
                    Text(
                        text = "${formatTime(pos)} / ${formatTime(total)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "播放时按六线谱逐音合成吉他音色并高亮当前音符。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatTime(sec: Double): String {
    val s = sec.coerceAtLeast(0.0).roundToInt()
    val minutes = s / 60
    val seconds = s % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}
