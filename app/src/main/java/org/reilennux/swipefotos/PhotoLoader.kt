package org.reilennux.swipefotos

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

internal sealed interface PhotoImage {
    data object Loading : PhotoImage
    data class Ready(val bitmap: Bitmap) : PhotoImage
    data object Error : PhotoImage
}

internal class PhotoLoader(private val resolver: ContentResolver) {

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cached(uri: Uri, maxSize: Int): Bitmap? = cache.get(cacheKey(uri, maxSize))

    fun load(uri: Uri, maxSize: Int): Bitmap? {
        val key = cacheKey(uri, maxSize)
        cache.get(key)?.let { return it }
        val bitmap = decode(resolver, uri, maxSize) ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    private fun cacheKey(uri: Uri, maxSize: Int): String = "$uri@$maxSize"

    companion object {
        private const val CACHE_BYTES = 32 * 1024 * 1024

        fun decode(resolver: ContentResolver, uri: Uri, maxSize: Int): Bitmap? {
            return try {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val width = info.size.width
                    val height = info.size.height
                    if (width > 0 && height > 0 && maxSize > 0) {
                        val scale = minOf(1f, maxSize.toFloat() / max(width, height).toFloat())
                        decoder.setTargetSize(
                            max(1, (width * scale).roundToInt()),
                            max(1, (height * scale).roundToInt()),
                        )
                    }
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
                    decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM)
                }
            } catch (t: Throwable) {
                null
            }
        }
    }
}

@Composable
internal fun rememberPhotoImage(uri: Uri, maxSize: Int, loader: PhotoLoader): PhotoImage {
    val state = remember(uri, maxSize) {
        mutableStateOf<PhotoImage>(
            loader.cached(uri, maxSize)?.let { PhotoImage.Ready(it) } ?: PhotoImage.Loading
        )
    }
    LaunchedEffect(uri, maxSize) {
        if (state.value !is PhotoImage.Ready) {
            val bitmap = withContext(Dispatchers.IO) { loader.load(uri, maxSize) }
            state.value = if (bitmap != null) PhotoImage.Ready(bitmap) else PhotoImage.Error
        }
    }
    return state.value
}
