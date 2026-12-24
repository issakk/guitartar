package com.guitartar.app.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.guitartar.app.model.TabDocument
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

private val PaperColor = Color(0xFFFBF3E6)
private val InkColor = Color(0xFF2B2118)
private val AccentColor = Color(0xFFD97706)

@Composable
fun TabSheet(
    document: TabDocument,
    currentBeat: Double?,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val beatsPerBar = document.beatsPerBar.coerceAtLeast(1)
    val totalBeats = max(
        4.0,
        ceil((document.durationBeats + 1.0) / beatsPerBar) * beatsPerBar,
    )
    val leftPad = 44.dp
    val topPad = 26.dp
    val rowSpacing = 26.dp
    val beatWidth = 42.dp
    val sheetHeight = 210.dp
    val contentWidth = leftPad + (totalBeats * beatWidth.value).toFloat().dp + 24.dp

    val density = LocalDensity.current
    val scrollKey = currentBeat?.let { floor(it * 2.0).toInt() }
    LaunchedEffect(scrollKey) {
        val beat = currentBeat ?: return@LaunchedEffect
        val pxPerBeat = with(density) { beatWidth.toPx() }
        val lead = with(density) { 140.dp.toPx() }
        val target = (beat.toFloat() * pxPerBeat - lead).toInt()
        scrollState.scrollTo(target.coerceIn(0, scrollState.maxValue))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(sheetHeight)
            .background(PaperColor)
            .horizontalScroll(scrollState),
    ) {
        Canvas(
            modifier = Modifier
                .width(contentWidth)
                .fillMaxHeight(),
        ) {
            val left = leftPad.toPx()
            val top = topPad.toPx()
            val spacing = rowSpacing.toPx()
            val beatPx = beatWidth.toPx()
            val sheetRight = left + totalBeats.toFloat() * beatPx
            val bottom = top + 5 * spacing

            val lineColor = Color(0xFFB9A48C)
            val strings = listOf("e", "B", "G", "D", "A", "E")
            val canvas = drawContext.canvas.nativeCanvas
            val labelPaint = Paint().apply {
                isAntiAlias = true
                color = InkColor.toArgb()
                textSize = 13.dp.toPx()
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT
            }
            val notePaint = Paint().apply {
                isAntiAlias = true
                color = InkColor.toArgb()
                textSize = 17.dp.toPx()
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            val barPaint = Paint().apply {
                isAntiAlias = true
                color = InkColor.toArgb()
                textSize = 11.dp.toPx()
                textAlign = Paint.Align.CENTER
            }

            // Six strings, top = high E (string 1).
            for (i in 0 until 6) {
                val y = top + i * spacing
                drawLine(
                    color = lineColor,
                    start = Offset(left, y),
                    end = Offset(sheetRight, y),
                    strokeWidth = 1.dp.toPx(),
                )
                canvas.drawText(strings[i], left * 0.45f, y + labelPaint.textSize * 0.35f, labelPaint)
            }

            // Bar lines and bar numbers.
            var barIndex = 0
            var beat = 0.0
            while (beat <= totalBeats + 0.001) {
                val x = left + beat.toFloat() * beatPx
                drawLine(
                    color = InkColor.copy(alpha = 0.45f),
                    start = Offset(x, top),
                    end = Offset(x, bottom),
                    strokeWidth = 1.dp.toPx(),
                )
                if (barIndex > 0) {
                    canvas.drawText(barIndex.toString(), x, top - 8.dp.toPx(), barPaint)
                }
                beat += beatsPerBar
                barIndex++
            }

            // Fret numbers.
            for (note in document.notes) {
                val x = left + note.startBeat.toFloat() * beatPx
                val y = top + (note.string.coerceIn(1, 6) - 1) * spacing
                val active = currentBeat != null &&
                    currentBeat >= note.startBeat - 0.03 &&
                    currentBeat < note.startBeat + max(note.durationBeats, 0.25)
                if (note.durationBeats >= 0.75) {
                    val endX = left + (note.startBeat + note.durationBeats).toFloat() * beatPx
                    drawLine(
                        color = AccentColor.copy(alpha = 0.45f),
                        start = Offset(x + 11.dp.toPx(), y),
                        end = Offset(endX, y),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
                drawRect(
                    color = PaperColor,
                    topLeft = Offset(x - 9.dp.toPx(), y - 9.dp.toPx()),
                    size = Size(18.dp.toPx(), 18.dp.toPx()),
                )
                if (active) {
                    drawRoundRect(
                        color = AccentColor,
                        topLeft = Offset(x - 11.dp.toPx(), y - 10.dp.toPx()),
                        size = Size(22.dp.toPx(), 20.dp.toPx()),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                }
                notePaint.color = if (active) Color.White.toArgb() else InkColor.toArgb()
                canvas.drawText(
                    note.fret.toString(),
                    x,
                    y - (notePaint.descent() + notePaint.ascent()) / 2f,
                    notePaint,
                )
            }

            // Playhead.
            if (currentBeat != null) {
                val x = left + currentBeat.toFloat() * beatPx
                if (x in left..sheetRight) {
                    drawLine(
                        color = AccentColor,
                        start = Offset(x, top - 16.dp.toPx()),
                        end = Offset(x, bottom + 12.dp.toPx()),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
        }
    }
}
