package org.reilennux.swipefotos

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.LayoutInflater
import android.widget.ImageView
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
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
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
        val drawable = withContext(Dispatchers.IO) { decodeAnimated(context, photo.uri) }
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
                        isClickable = false
                        isFocusable = false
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

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VideoContent(
    photo: PhotoStore.Photo,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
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
                    val view = LayoutInflater.from(ctx)
                        .inflate(R.layout.video_player_view, null) as PlayerView
                    val player = ExoPlayer.Builder(ctx).build().apply {
                        setMediaItem(MediaItem.fromUri(photo.uri))
                        repeatMode = Player.REPEAT_MODE_ONE
                        volume = 0f
                        addListener(object : Player.Listener {
                            override fun onPlaybackStateChanged(playbackState: Int) {
                                if (playbackState == Player.STATE_READY) {
                                    prepared = true
                                }
                            }

                            override fun onPlayerError(error: PlaybackException) {
                                failed = true
                            }
                        })
                        playWhenReady = true
                        prepare()
                    }
                    view.player = player
                    view.tag = player
                    view
                },
                update = { view ->
                    @Suppress("UNCHECKED_CAST")
                    val player = view.tag as? ExoPlayer ?: return@AndroidView
                    if (player.playbackState == Player.STATE_READY && !player.playWhenReady) {
                        player.playWhenReady = true
                    }
                },
                onRelease = { view ->
                    val player = view.tag as? ExoPlayer
                    view.player = null
                    view.tag = null
                    player?.release()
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

private fun decodeAnimated(context: android.content.Context, uri: Uri): Drawable? {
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
