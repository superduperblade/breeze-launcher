@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.breeze.launcher.ui.setup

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.breeze.launcher.ui.theme.BreezePalette

/** A full-screen request for the D-pad on-screen keyboard. */
data class KeyboardRequest(
    val title: String,
    val hint: String? = null,
    val initial: String = "",
    val secret: Boolean = false,
    val onSubmit: (String) -> Unit,
    val onCancel: () -> Unit,
)

private val KEY_ROWS = listOf(
    listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J"),
    listOf("K", "L", "M", "N", "O", "P", "Q", "R", "S", "T"),
    listOf("U", "V", "W", "X", "Y", "Z", "0", "1", "2", "3"),
    listOf("4", "5", "6", "7", "8", "9", "-", ".", "_", "@"),
)

@Composable
fun TvOnScreenKeyboard(
    request: KeyboardRequest,
    palette: BreezePalette,
) {
    var value by remember(request) { mutableStateOf(request.initial) }
    var shifted by remember(request) { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(request) {
        delay(120)
        runCatching { firstFocus.requestFocus() }
    }

    fun appendKey(key: String) {
        val text = if (key.length == 1 && key[0] in 'A'..'Z' && !shifted) key.lowercase() else key
        value += text
        if (shifted) shifted = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.backgroundTop, palette.backgroundBottom)))
            .padding(horizontal = 72.dp, vertical = 44.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = request.title,
                color = palette.textPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.SemiBold,
            )
            request.hint?.let { hint ->
                Text(text = hint, color = palette.textSecondary, fontSize = 15.sp)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .background(palette.surface, RoundedCornerShape(14.dp))
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val shown = if (request.secret) {
                    "\u2022".repeat(value.length.coerceAtMost(48))
                } else {
                    value
                }
                val suffix = if (request.secret) "" else "_"
                val display = if (shown.length > 46) "\u2026" + shown.takeLast(45) + suffix else shown + suffix
                Text(
                    text = display.ifEmpty { "_" },
                    color = palette.textPrimary,
                    fontSize = 26.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            KEY_ROWS.forEachIndexed { rowIndex, row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.forEachIndexed { colIndex, key ->
                        Button(
                            onClick = { appendKey(key) },
                            modifier = Modifier
                                .size(width = 82.dp, height = 56.dp)
                                .then(
                                    if (rowIndex == 0 && colIndex == 0) {
                                        Modifier.focusRequester(firstFocus)
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            Text(
                                text = if (key.length == 1 && key[0] in 'A'..'Z' && shifted) key else key.lowercase(),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { shifted = !shifted },
                    modifier = Modifier.height(56.dp),
                ) {
                    Text(if (shifted) "SHIFT ON" else "Shift", fontSize = 16.sp)
                }
                Button(
                    onClick = { value += " " },
                    modifier = Modifier.weight(1.4f).height(56.dp),
                ) {
                    Text("Space", fontSize = 18.sp)
                }
                Button(
                    onClick = { value = value.dropLast(1) },
                    modifier = Modifier.weight(1.4f).height(56.dp),
                ) {
                    Text("Backspace", fontSize = 16.sp)
                }
                Button(
                    onClick = { value = "" },
                    modifier = Modifier.height(56.dp),
                ) {
                    Text("Clear", fontSize = 16.sp)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = request.onCancel,
                    modifier = Modifier.height(56.dp),
                ) {
                    Text("Cancel", fontSize = 16.sp)
                }
                Button(
                    onClick = { request.onSubmit(value) },
                    modifier = Modifier.weight(1.2f).height(56.dp),
                ) {
                    Text("Done", fontSize = 18.sp)
                }
            }

            Text(
                text = "D-pad: move focus \u00B7 OK: press key \u00B7 Back: cancel",
                color = palette.textSecondary,
                fontSize = 13.sp,
            )
        }
    }
}
