package app.axon.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.axon.launcher.R
import app.axon.launcher.UiSounds

/** Where the source code lives; the QR code below encodes exactly this address. */
internal const val SOURCE_URL = "https://github.com/axon05/axon-launcher"

/**
 * QR code for [SOURCE_URL] (29 x 29 modules, error correction M), generated once with qrencode and checked with
 * zbarimg. The address never changes, so the pattern is fixed: 1 = dark module.
 */
private val SOURCE_QR = arrayOf(
        "11111110100010100010001111111",
        "10000010101001101101001000001",
        "10111010100111001010101011101",
        "10111010011101001111101011101",
        "10111010110010101101001011101",
        "10000010010110101110001000001",
        "11111110101010101010101111111",
        "00000000000011011011100000000",
        "10011111101010101110110010111",
        "00010001100110010001010110110",
        "00110010111011111100000110100",
        "10110100101010000100011101001",
        "10100010001101110011101100001",
        "00010101101010111110001111111",
        "11001110011000110101111010101",
        "10001000001111101001000110101",
        "00001111100010010001110001000",
        "11011001010010010111000010110",
        "11001111011111111111000011001",
        "11010000100001001001001001100",
        "11101111011101001100111111110",
        "00000000110111010100100011000",
        "11111110100011011111101011000",
        "10000010110011000111100010010",
        "10111010111011001001111111001",
        "10111010110110110110010000001",
        "10111010011101011100110110111",
        "10000010010011110000001101101",
        "11111110101010000001101010000",
)

/** Shows the QR code for the source code; Back or OK closes it. */
@Composable
fun SourceCodeQrDialog(sounds: UiSounds, onClose: () -> Unit) {
    Dialog(onDismissRequest = { sounds.playBack(); onClose() }) {
        val scheme = MaterialTheme.colorScheme
        val focus = remember { FocusRequester() }
        val interaction = remember { MutableInteractionSource() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(32.dp))
                .background(scheme.surfaceContainerHigh)
                .tapOrHold({ sounds.playBack(); onClose() })
                .focusRequester(focus)
                .onPreviewKeyEvent { e ->
                    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (ok && e.type == KeyEventType.KeyUp) { sounds.playBack(); onClose() }
                    ok
                }
                .focusable(interactionSource = interaction)
                .padding(32.dp)
                .width(320.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.about_source), style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface)
            // Always dark on white with a quiet zone, so every phone camera reads it in both themes.
            Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(16.dp)) {
                QrCode(SOURCE_QR, Modifier.size(232.dp))
            }
            Text(
                stringResource(R.string.about_source_scan),
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text("github.com/axon05/axon-launcher", style = MaterialTheme.typography.titleSmall, color = scheme.primary)
        }
    }
}

@Composable
private fun QrCode(rows: Array<String>, modifier: Modifier) {
    Canvas(modifier) {
        val cell = size.width / rows.size
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, c ->
                if (c == '1') drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}

/** The six-stripe rainbow flag, drawn (no image). */
@Composable
fun PrideFlag(modifier: Modifier = Modifier) {
    val stripes = listOf(
        Color(0xFFE40303), Color(0xFFFF8C00), Color(0xFFFFED00),
        Color(0xFF008026), Color(0xFF004CFF), Color(0xFF732982),
    )
    Canvas(modifier.width(26.dp).height(18.dp).clip(RoundedCornerShape(3.dp))) {
        val h = size.height / stripes.size
        stripes.forEachIndexed { i, color -> drawRect(color, Offset(0f, i * h), Size(size.width, h + 0.5f)) }
    }
}
