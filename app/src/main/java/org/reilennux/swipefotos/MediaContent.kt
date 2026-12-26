package org.reilennux.swipefotos

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.widget.ImageView
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GifContent(
    photo: PhotoStore.Photo,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val maxPx = remember(configuration.screenWidthDp, configuration.screenHeightDp, density) {
        with(density) {
            maxOf(configuration.screenWidthDp, configuration.screenHeightDp).dp.roundToPx()
        }.coerceIn(720, 2048)
    }
    val result by produceState<Pair<Boolean, Drawable?>>(initialValue = false to null, photo.uri) {
        val drawable = withContext(Dispatchers.IO) { decodeAnimated(context, photo.uri, maxPx) }
        value = true to drawable
    }
    val loaded = result.first
    val drawable = result.second

    DisposableEffect(drawable) {
        onDispose {
            try {
                (drawable as? AnimatedImageDrawable)?.stop()
            } catch (_: Exception) {
            }
        }
    }

    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when {
            !loaded -> LoadingIndicator(modifier = Modifier.size(56.dp))
            drawable != null -> AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { view ->
                    if (view.drawable !== drawable) {
                        view.setImageDrawable(drawable)
                        try {
                            (drawable as? AnimatedImageDrawable)?.start()
                        } catch (_: Exception) {
                        }
                    }
                },
            )

            else -> MediaError(message = "No se pudo mostrar este GIF")
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VideoContent(
    photo: PhotoStore.Photo,
    modifier: Modifier = Modifier,
) {
    var prepared by remember(photo.uri) { mutableStateOf(false) }
    var failed by remember(photo.uri) { mutableStateOf(false) }

    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (!failed) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setOnTouchListener { _, _ -> false }
                        setOnPreparedListener { player ->
                            player.isLooping = true
                            player.setVolume(0f, 0f)
                            prepared = true
                            start()
                        }
                        setOnErrorListener { _, _, _ ->
                            failed = true
                            true
                        }
                        setVideoURI(photo.uri)
                    }
                },
                update = { view ->
                    if (prepared && !view.isPlaying) {
                        try {
                            view.start()
                        } catch (_: Exception) {
                        }
                    }
                },
                onRelease = { view ->
                    try {
                        view.stopPlayback()
                    } catch (_: Exception) {
                    }
                },
            )
        }
        if (!prepared && !failed) {
            LoadingIndicator(modifier = Modifier.size(56.dp))
        }
        if (failed) {
            MediaError(message = "No se pudo reproducir este video")
        }
    }
}

@Composable
private fun MediaError(message: String) {
    Column(
        modifier = Modifier.padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_error_outline),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "$message\nDesliza a la derecha para conservarlo",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun decodeAnimated(context: android.content.Context, uri: Uri, maxSize: Int): Drawable? {
    return try {
        val source = if (uri.scheme == "file" && uri.path != null) {
            ImageDecoder.createSource(File(uri.path!!))
        } else {
            ImageDecoder.createSource(context.contentResolver, uri)
        }
        val drawable = ImageDecoder.decodeDrawable(source) { decoder, _, _ ->
            decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM)
        }
        if (drawable is AnimatedImageDrawable) {
            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        }
        drawable
    } catch (t: Throwable) {
        null
    }
}
