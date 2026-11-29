package app.axon.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.axon.launcher.DevOverrides

/** Developer overlays drawn above everything: alignment grid, frames per second and the last remote buttons. */
@Composable
fun DevOverlays(dev: DevOverrides, keyLog: List<String>) {
    if (dev.grid) AlignmentGrid()
    Box(Modifier.fillMaxSize().padding(16.dp)) {
        Column(Modifier.align(Alignment.TopStart), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (dev.fps) FpsCounter()
            if (dev.keyOverlay && keyLog.isNotEmpty()) DevLabel(keyLog.joinToString("  "))
        }
    }
}

/** 8 dp grid with a stronger line every 48 dp (the screen margin used throughout the launcher). */
@Composable
private fun AlignmentGrid() {
    Canvas(Modifier.fillMaxSize()) {
        val step = 8.dp.toPx()
        val major = 48.dp.toPx()
        var x = 0f
        while (x <= size.width) {
            val strong = (x % major) < 0.5f
            drawLine(if (strong) Color(0x66FF4081) else Color(0x22FFFFFF), Offset(x, 0f), Offset(x, size.height), 1f)
            x += step
        }
        var y = 0f
        while (y <= size.height) {
            val strong = (y % major) < 0.5f
            drawLine(if (strong) Color(0x66FF4081) else Color(0x22FFFFFF), Offset(0f, y), Offset(size.width, y), 1f)
            y += step
        }
    }
}

/** Counts frames over each second. It requests every frame itself, so only turn it on while measuring. */
@Composable
private fun FpsCounter() {
    var fps by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        var frames = 0
        var start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            frames++
            if (now - start >= 1_000_000_000L) {
                fps = frames
                frames = 0
                start = now
            }
        }
    }
    DevLabel("$fps fps")
}

@Composable
private fun DevLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xCC000000)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
