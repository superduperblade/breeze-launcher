@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.breeze.launcher.ui

import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.breeze.launcher.ui.theme.BreezePalette
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Shared idle clock so the activity can swallow the wake key before it reaches the home UI. */
object IdleTracker {
    private val _last = MutableStateFlow(SystemClock.elapsedRealtime())
    val last: StateFlow<Long> = _last.asStateFlow()

    @Volatile
    var ambientActive: Boolean = false

    fun touch() {
        _last.value = SystemClock.elapsedRealtime()
    }

    fun reset() {
        _last.value = SystemClock.elapsedRealtime()
    }
}

/**
 * Titan/Apple TV style ambient standby screen: a slow moving glow, large clock and date.
 * Shown while the home screen is idle; any remote/controller key returns home immediately.
 */
@Composable
fun AmbientIdleScreen(palette: BreezePalette) {
    val time by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            delay(5_000)
            value = LocalDateTime.now()
        }
    }
    val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    val dateFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM")

    val transition = rememberInfiniteTransition(label = "ambient")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow drift",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(palette.backgroundTop, palette.backgroundBottom, Color(0xFF020305)),
                    radius = 1600f,
                ),
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centerLeft = Offset(w * (0.22f + 0.10f * drift), h * (0.28f + 0.08f * drift))
            val centerRight = Offset(w * (0.78f - 0.12f * drift), h * (0.72f - 0.08f * drift))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.accent.copy(alpha = 0.20f), Color.Transparent),
                    center = centerLeft,
                    radius = w * 0.34f,
                ),
                radius = w * 0.34f,
                center = centerLeft,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF6C5CE7).copy(alpha = 0.16f), Color.Transparent),
                    center = centerRight,
                    radius = w * 0.40f,
                ),
                radius = w * 0.40f,
                center = centerRight,
            )
            drawCircle(
                color = palette.accent.copy(alpha = 0.05f),
                radius = w * 0.16f,
                center = Offset(w / 2f, h * 0.46f),
                style = Stroke(width = 2f),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 64.dp, vertical = 56.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = time.format(timeFormatter),
                color = palette.textPrimary.copy(alpha = 0.92f),
                fontSize = 150.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-4).sp,
            )
            Text(
                text = time.format(dateFormatter),
                color = palette.accent.copy(alpha = 0.85f),
                fontSize = 28.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "Breeze OS",
                color = palette.textSecondary.copy(alpha = 0.55f),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 6.sp,
                modifier = Modifier.padding(top = 36.dp),
            )
            Text(
                text = "Press any button to continue",
                color = palette.textSecondary.copy(alpha = 0.42f),
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}
