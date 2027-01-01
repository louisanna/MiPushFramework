package com.xiaomi.xmsf.manager

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ICON_PX = 144
private const val ICON_CACHE_COUNT = 64

/** Small in-memory cache for app icons; cleared together with the rest of the cached UI data. */
internal object AppIconCache {
    private val cache = LruCache<String, Bitmap>(ICON_CACHE_COUNT)

    fun get(packageName: String): Bitmap? = cache.get(packageName)

    fun put(packageName: String, bitmap: Bitmap) {
        cache.put(packageName, bitmap)
    }

    fun clear() {
        cache.evictAll()
    }
}

private fun loadAppIcon(context: Context, packageName: String): Bitmap? {
    if (packageName.isBlank()) return null
    AppIconCache.get(packageName)?.let { return it }
    return try {
        val drawable: Drawable = context.packageManager.getApplicationIcon(packageName)
        val bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        AppIconCache.put(packageName, bitmap)
        bitmap
    } catch (t: Throwable) {
        // Not installed (e.g. left-over registration record) or no icon available.
        null
    }
}

/**
 * App icon box: loads the real launcher icon of [packageName] on a background thread and
 * falls back to the colored first-character avatar while loading / when unavailable.
 */
@Composable
fun AppIcon(
    packageName: String,
    name: String,
    fallbackColor: Color,
    size: Dp,
    corner: Dp,
    textStyle: TextStyle = MaterialTheme.typography.titleMedium
) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(
        initialValue = AppIconCache.get(packageName),
        packageName
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                loadAppIcon(context.applicationContext, packageName)
            }
        }
    }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(fallbackColor.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.take(1),
                style = textStyle,
                fontWeight = FontWeight.Bold,
                color = fallbackColor
            )
        }
    }
}
