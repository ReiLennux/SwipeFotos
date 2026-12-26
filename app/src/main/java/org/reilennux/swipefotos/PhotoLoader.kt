package org.reilennux.swipefotos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal sealed interface PhotoImage {
    data object Loading : PhotoImage
    data class Ready(val bitmap: Bitmap) : PhotoImage
    data object Error : PhotoImage
}

internal class PhotoLoader(private val context: Context) {

    private val resolver = context.contentResolver

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cached(photo: PhotoStore.Photo, maxSize: Int): Bitmap? =
        cache.get(cacheKey(photo.uri, maxSize))

    fun load(photo: PhotoStore.Photo, maxSize: Int): Bitmap? {
        val key = cacheKey(photo.uri, maxSize)
        cache.get(key)?.let { return it }
        val bitmap = if (photo.video) {
            loadVideoFrame(photo, maxSize)
        } else {
            decode(context, photo.uri, maxSize)
        } ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    private fun cacheKey(uri: Uri, maxSize: Int): String = "$uri@$maxSize"

    private fun loadVideoFrame(photo: PhotoStore.Photo, maxSize: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            val file = photo.file
            if (file != null) {
                retriever.setDataSource(file.absolutePath)
            } else {
                retriever.setDataSource(context, photo.uri)
            }
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            if (width > 0 && height > 0 && maxSize > 0) {
                val scale = min(1f, maxSize.toFloat() / max(width, height).toFloat())
                retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    max(1, (width * scale).roundToInt()),
                    max(1, (height * scale).roundToInt()),
                )
            } else {
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (t: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val CACHE_BYTES = 32 * 1024 * 1024

        fun decode(context: Context, uri: Uri, maxSize: Int): Bitmap? {
            return try {
                val source = if (uri.scheme == "file" && uri.path != null) {
                    ImageDecoder.createSource(File(uri.path!!))
                } else {
                    ImageDecoder.createSource(context.contentResolver, uri)
                }
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val width = info.size.width
                    val height = info.size.height
                    if (width > 0 && height > 0 && maxSize > 0) {
                        val scale = min(1f, maxSize.toFloat() / max(width, height).toFloat())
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
internal fun rememberPhotoImage(
    photo: PhotoStore.Photo,
    maxSize: Int,
    loader: PhotoLoader,
): PhotoImage {
    val state = remember(photo.uri, maxSize) {
        mutableStateOf<PhotoImage>(
            loader.cached(photo, maxSize)?.let { PhotoImage.Ready(it) } ?: PhotoImage.Loading
        )
    }
    LaunchedEffect(photo.uri, maxSize) {
        if (state.value !is PhotoImage.Ready) {
            val bitmap = withContext(Dispatchers.IO) { loader.load(photo, maxSize) }
            state.value = if (bitmap != null) PhotoImage.Ready(bitmap) else PhotoImage.Error
        }
    }
    return state.value
}
