package org.breeze.launcher.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private val imageCache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}

@Composable
fun RemoteImage(
    url: String?,
    headers: Map<String, String>,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholderBrush: Brush = Brush.linearGradient(listOf(Color(0xFF243B57), Color(0xFF111C2B))),
) {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = url?.let { imageCache.get(it)?.asImageBitmap() },
        key1 = url,
        key2 = headers,
    ) {
        if (url.isNullOrBlank()) {
            value = null
            return@produceState
        }
        val cached = imageCache.get(url)
        if (cached != null) {
            value = cached.asImageBitmap()
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            fetchBitmap(url, headers)?.let { bmp ->
                imageCache.put(url, bmp)
                bmp.asImageBitmap()
            }
        }
    }

    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = null,
            modifier = modifier,
            contentScale = contentScale,
        )
    } else {
        Box(modifier = modifier.background(placeholderBrush))
    }
}

private fun fetchBitmap(url: String, headers: Map<String, String>): Bitmap? {
    var conn: HttpURLConnection? = null
    return try {
        conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            for ((key, value) in headers) {
                setRequestProperty(key, value)
            }
        }
        if (conn.responseCode !in 200..299) {
            null
        } else {
            conn.inputStream.use { BitmapFactory.decodeStream(it) }
        }
    } catch (_: Exception) {
        null
    } finally {
        conn?.disconnect()
    }
}
