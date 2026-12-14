package com.tempusrevolve.app

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable
internal fun ArchivePhoto(
    photo: BundledImage,
    description: String?,
    modifier: Modifier,
    contentScale: ContentScale,
    thumbnail: Boolean = false
) {
    val assets = LocalContext.current.assets
    val bitmap by produceState<ImageBitmap?>(null, assets, photo.fileName, thumbnail) {
        value = null
        value = withContext(Dispatchers.IO) {
            try {
                val path = "archive/${photo.fileName}"
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }
                val target = if (thumbnail) 220 else 1600
                val longest = maxOf(options.outWidth, options.outHeight)
                options.inSampleSize = Integer.highestOneBit((longest / target).coerceAtLeast(1))
                options.inJustDecodeBounds = false
                assets.open(path).use { stream ->
                    BitmapFactory.decodeStream(stream, null, options)?.asImageBitmap()
                }
            } catch (_: IOException) {
                null
            }
        }
    }
    bitmap?.let { Image(it, description, modifier, contentScale = contentScale) }
}
