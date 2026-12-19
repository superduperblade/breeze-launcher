@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.breeze.launcher.ui

import android.view.KeyEvent as AndroidKeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.os.SystemClock
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.breeze.launcher.AppEntry
import org.breeze.launcher.LauncherUiState
import org.breeze.launcher.LauncherViewModel
import org.breeze.launcher.data.MediaItem
import org.breeze.launcher.ui.setup.SetupWizardScreen
import org.breeze.launcher.ui.theme.BreezePalette
import org.breeze.launcher.ui.theme.BreezeTheme
import org.breeze.launcher.ui.theme.paletteFor
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private const val AmbientIdleScreenTimeoutMs = 5L * 60L * 1000L

@Composable
fun BreezeHomeScreen(viewModel: LauncherViewModel = viewModel()) {
    val ui by viewModel.uiState.collectAsState()
    val palette = paletteFor(ui.themeMode)

    // Back closes Settings; when Settings is closed, MainActivity's callback swallows Back.
    BackHandler(enabled = ui.settingsOpen) { viewModel.closeSettings() }

    val lastInteraction by IdleTracker.last.collectAsState()
    val nowTick by produceState(initialValue = SystemClock.elapsedRealtime()) {
        while (true) {
            delay(1_000)
            value = SystemClock.elapsedRealtime()
        }
    }
    val idle = ui.ambientIdleEnabled && !ui.settingsOpen && !ui.wizardOpen &&
        (nowTick - lastInteraction >= AmbientIdleScreenTimeoutMs)
    androidx.compose.runtime.LaunchedEffect(idle) {
        IdleTracker.ambientActive = idle
    }

    BreezeTheme(mode = ui.themeMode) {
        when {
            ui.wizardOpen -> SetupWizardScreen(ui = ui, palette = palette, viewModel = viewModel)
            ui.settingsOpen -> SettingsOverlay(ui = ui, palette = palette, viewModel = viewModel)
            idle -> AmbientIdleScreen(palette = palette)
            else -> HomeContent(ui = ui, palette = palette, viewModel = viewModel)
        }
    }
}

@Composable
private fun HomeContent(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
) {
    val context = LocalContext.current
    var focusedItem by remember { mutableStateOf<MediaItem?>(null) }
    val featured = focusedItem ?: ui.home.resume.firstOrNull() ?: ui.home.latest.firstOrNull()
    val headers = remember(ui.imageToken) {
        ui.imageToken?.let { token -> mapOf("X-Emby-Token" to token) } ?: emptyMap()
    }

    val firstFocus = remember { FocusRequester() }
    var focusRequested by remember { mutableStateOf(false) }

    val hasResume = ui.home.resume.isNotEmpty()
    val hasLatest = ui.home.latest.isNotEmpty()
    val hasApps = ui.apps.isNotEmpty()
    val firstRow = when {
        hasResume -> "resume"
        hasLatest -> "latest"
        hasApps -> "apps"
        else -> null
    }

    LaunchedEffect(ui.home.loading, hasResume, hasLatest, hasApps) {
        if (!ui.home.loading && !focusRequested && firstRow != null) {
            delay(120)
            runCatching { firstFocus.requestFocus() }
            focusRequested = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.backgroundTop, palette.backgroundBottom)))
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                    viewModel.openSettings()
                    true
                } else {
                    false
                }
            },
    ) {
        if (featured != null) {
            RemoteImage(
                url = featured.backdropImageUrl,
                headers = headers,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.55f),
                contentScale = ContentScale.Crop,
                placeholderBrush = Brush.linearGradient(
                    listOf(palette.cardPlaceholderStart, palette.cardPlaceholderEnd),
                ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                palette.scrim.copy(alpha = 0.15f),
                                palette.scrim.copy(alpha = 0.78f),
                                palette.backgroundBottom,
                            ),
                        ),
                    ),
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 84.dp),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "hero") {
                HeroInfo(
                    featured = featured,
                    ui = ui,
                    palette = palette,
                    viewModel = viewModel,
                )
            }

            if (ui.home.loading) {
                item(key = "loading") {
                    Text(
                        text = "Loading your Jellyfin library...",
                        color = palette.textSecondary,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(horizontal = 56.dp),
                    )
                }
            }

            if (hasResume) {
                item(key = "resume") {
                    MediaRow(
                        title = "Continue Watching",
                        items = ui.home.resume,
                        palette = palette,
                        imageToken = ui.imageToken,
                        firstFocus = firstFocus.takeIf { firstRow == "resume" },
                        onFocus = { focusedItem = it },
                        onClick = { item ->
                            if (!viewModel.launchWholphin(item)) {
                                Toast.makeText(context, "Wholphin is not installed", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
            }

            if (hasLatest) {
                item(key = "latest") {
                    MediaRow(
                        title = "Latest Additions",
                        items = ui.home.latest,
                        palette = palette,
                        imageToken = ui.imageToken,
                        firstFocus = firstFocus.takeIf { firstRow == "latest" },
                        onFocus = { focusedItem = it },
                        onClick = { item ->
                            if (!viewModel.launchWholphin(item)) {
                                Toast.makeText(context, "Wholphin is not installed", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
            }

            item(key = "apps") {
                AppsRow(
                    apps = ui.apps,
                    palette = palette,
                    firstFocus = firstFocus.takeIf { firstRow == "apps" },
                    onClick = { app ->
                        if (!viewModel.launchApp(app)) {
                            Toast.makeText(context, "${app.label} could not be opened", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }

        TopBar(
            ui = ui,
            palette = palette,
            viewModel = viewModel,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        )
    }
}

@Composable
private fun TopBar(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 56.dp, vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "BREEZE OS",
            color = palette.accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
        )
        Spacer(modifier = Modifier.weight(1f))
        ClockText(palette)
        Spacer(modifier = Modifier.width(20.dp))
        Button(onClick = { viewModel.openSettings() }) {
            Text(ui.activeProfile?.name ?: "Profile")
        }
        Spacer(modifier = Modifier.width(8.dp))
        Button(onClick = { viewModel.openSettings() }) {
            Text("Settings")
        }
    }
}

@Composable
private fun ClockText(palette: BreezePalette) {
    val now by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            delay(15_000)
            value = LocalDateTime.now()
        }
    }
    val formatter = remember { DateTimeFormatter.ofPattern("EEE d MMM  HH:mm") }
    Text(text = now.format(formatter), color = palette.textSecondary, fontSize = 15.sp)
}

@Composable
private fun HeroInfo(
    featured: MediaItem?,
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
) {
    Column(modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 56.dp)) {
        Text(
            text = featured?.title ?: "Welcome to Breeze OS",
            color = palette.textPrimary,
            fontSize = 40.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val subtitle = featured?.subtitle?.takeIf { it.isNotBlank() }
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = palette.accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        val overview = featured?.overview?.takeIf { it.isNotBlank() }
        if (overview != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = overview,
                color = palette.textSecondary,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (ui.home.error != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = ui.home.error,
                color = Color(0xFFFF9B9B),
                fontSize = 15.sp,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { viewModel.refresh() }) { Text("Retry") }
                Button(onClick = { viewModel.openSettings() }) { Text("Settings") }
            }
        }

        if (!ui.home.configured && !ui.home.loading) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Connect your Jellyfin server to see Continue Watching and Latest Additions. Wholphin and Jellyfin are ready in the Apps row.",
                color = palette.textSecondary,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = { viewModel.openSettings() }) {
                Text("Connect Jellyfin")
            }
        }
    }
}

@Composable
private fun MediaRow(
    title: String,
    items: List<MediaItem>,
    palette: BreezePalette,
    imageToken: String?,
    firstFocus: FocusRequester?,
    onFocus: (MediaItem) -> Unit,
    onClick: (MediaItem) -> Unit,
) {
    Column {
        Text(
            text = title,
            color = palette.textSecondary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 56.dp),
        )
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(
            state = rememberLazyListState(),
            contentPadding = PaddingValues(horizontal = 56.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                MediaCard(
                    item = item,
                    palette = palette,
                    imageToken = imageToken,
                    focusRequester = if (index == 0) firstFocus else null,
                    onFocus = { onFocus(item) },
                    onClick = { onClick(item) },
                )
            }
        }
    }
}

@Composable
private fun MediaCard(
    item: MediaItem,
    palette: BreezePalette,
    imageToken: String?,
    focusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    val headers = remember(imageToken) {
        imageToken?.let { token -> mapOf("X-Emby-Token" to token) } ?: emptyMap()
    }
    val modifier = Modifier
        .size(width = 248.dp, height = 140.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { if (it.isFocused) onFocus() }

    Card(
        onClick = onClick,
        modifier = modifier,
        shape = CardDefaults.shape(shape = RoundedCornerShape(14.dp)),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            RemoteImage(
                url = item.primaryImageUrl,
                headers = headers,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                placeholderBrush = Brush.linearGradient(
                    listOf(palette.cardPlaceholderStart, palette.cardPlaceholderEnd),
                ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xCC000000)),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp),
            ) {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        color = Color(0xFFDDE6F2),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val progress = item.progress
            if (progress != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x55FFFFFF)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(palette.accent),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppsRow(
    apps: List<AppEntry>,
    palette: BreezePalette,
    firstFocus: FocusRequester?,
    onClick: (AppEntry) -> Unit,
) {
    Column {
        Text(
            text = "Apps",
            color = palette.textSecondary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 56.dp),
        )
        Spacer(modifier = Modifier.height(10.dp))
        if (apps.isEmpty()) {
            Text(
                text = "No TV apps found yet. Wholphin and Jellyfin will appear here.",
                color = palette.textSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 56.dp),
            )
        } else {
            LazyRow(
                state = rememberLazyListState(),
                contentPadding = PaddingValues(horizontal = 56.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                    AppCard(
                        app = app,
                        palette = palette,
                        focusRequester = if (index == 0) firstFocus else null,
                        onClick = { onClick(app) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppCard(
    app: AppEntry,
    palette: BreezePalette,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    val modifier = Modifier
        .size(width = 156.dp, height = 112.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = CardDefaults.shape(shape = RoundedCornerShape(16.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val bitmap = app.bitmap
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(palette.surface, RoundedCornerShape(10.dp)),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = app.label,
                color = palette.textPrimary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
