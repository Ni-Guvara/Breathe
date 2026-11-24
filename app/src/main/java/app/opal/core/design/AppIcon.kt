package app.opal.core.design

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decoded launcher icons, keyed by package. 64 entries is plenty for the managed list. */
private val iconCache = LruCache<String, ImageBitmap>(64)

/**
 * Real launcher icon, falling back to the tinted glyph badge when:
 *  - the package is gone (uninstalled while the row is still on screen), or
 *  - PackageManager refuses to hand out the drawable (rare, but possible on some ROMs).
 */
@Composable
fun AppIcon(
    packageName: String?,
    label: String,
    size: Dp,
    tintIndex: Int = 0
) {
    val context = LocalContext.current
    // remember(packageName) resets the slot, so switching apps can never show the old icon
    var image by remember(packageName) {
        mutableStateOf(packageName?.let { iconCache.get(it) })
    }
    LaunchedEffect(packageName) {
        if (!packageName.isNullOrBlank() && image == null) {
            image = withContext(Dispatchers.IO) { loadIcon(context, packageName) }
        }
    }

    val bitmap: ImageBitmap? = image
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(size / 3))
        )
    } else {
        OpalAppBadge(label = label, size = size, tintIndex = tintIndex)
    }
}

private fun loadIcon(context: Context, packageName: String): ImageBitmap? = runCatching {
    val drawable = context.packageManager.getApplicationIcon(packageName)
    val px = 96
    drawable.toBitmap(px, px).asImageBitmap()
}.onSuccess { iconCache.put(packageName, it) }
    .getOrNull()
