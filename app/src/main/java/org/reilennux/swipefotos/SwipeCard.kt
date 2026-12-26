package org.reilennux.swipefotos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SwipeCard(
    photo: PhotoStore.Photo,
    image: PhotoImage,
    modifier: Modifier = Modifier,
    onSwipe: (delete: Boolean) -> Unit,
) {
    val cardShape = RoundedCornerShape(34.dp)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val baseThresholdPx = with(density) { 78.dp.toPx() }

    var cardWidth by remember(photo.uri) { mutableFloatStateOf(0f) }
    var offsetX by remember(photo.uri) { mutableFloatStateOf(0f) }
    var offsetY by remember(photo.uri) { mutableFloatStateOf(0f) }
    var flying by remember(photo.uri) { mutableStateOf(false) }

    val canSwipe = photo.video || photo.gif || image is PhotoImage.Ready || image is PhotoImage.Error
    val swipeThreshold = max(baseThresholdPx, cardWidth * 0.24f)
    val rotation = if (cardWidth > 0f) (offsetX / cardWidth) * 13f else 0f
    val keepProgress = if (swipeThreshold > 0f) (offsetX / swipeThreshold).coerceIn(0f, 1f) else 0f
    val deleteProgress = if (swipeThreshold > 0f) (-offsetX / swipeThreshold).coerceIn(0f, 1f) else 0f

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { cardWidth = it.width.toFloat() }
            .graphicsLayer {
                translationX = offsetX
                translationY = offsetY
                rotationZ = rotation
                shadowElevation = 22.dp.toPx()
                shape = cardShape
                clip = true
            }
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), cardShape)
            .pointerInput(photo.uri, canSwipe, cardWidth, flying) {
                if (!canSwipe || cardWidth <= 0f || flying) return@pointerInput
                val threshold = max(baseThresholdPx, cardWidth * 0.24f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    var dragging = false
                    var totalDx = 0f
                    var totalDy = 0f

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) break
                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y
                        if (!dragging && abs(totalDx) > viewConfiguration.touchSlop && abs(totalDx) > abs(totalDy)) {
                            dragging = true
                        }
                        if (dragging) {
                            change.consume()
                            offsetX = totalDx
                            offsetY = totalDy * 0.15f
                        }
                    }

                    if (dragging) {
                        if (offsetX > threshold) {
                            flying = true
                            val startX = offsetX
                            val startY = offsetY
                            val width = cardWidth
                            scope.launch {
                                flyOut(
                                    direction = 1f,
                                    cardWidth = width,
                                    startX = startX,
                                    startY = startY,
                                    onOffset = { x, y ->
                                        offsetX = x
                                        offsetY = y
                                    },
                                )
                                onSwipe(false)
                            }
                        } else if (offsetX < -threshold) {
                            flying = true
                            val startX = offsetX
                            val startY = offsetY
                            val width = cardWidth
                            scope.launch {
                                flyOut(
                                    direction = -1f,
                                    cardWidth = width,
                                    startX = startX,
                                    startY = startY,
                                    onOffset = { x, y ->
                                        offsetX = x
                                        offsetY = y
                                    },
                                )
                                onSwipe(true)
                            }
                        } else {
                            flying = true
                            val startX = offsetX
                            val startY = offsetY
                            scope.launch {
                                Animatable(0f).animateTo(
                                    targetValue = 1f,
                                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
                                ) {
                                    val remaining = 1f - value
                                    offsetX = startX * remaining
                                    offsetY = startY * remaining
                                }
                                flying = false
                            }
                        }
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            },
    ) {
        if (photo.video) {
            VideoContent(photo = photo, modifier = Modifier.fillMaxSize())
        } else if (photo.gif) {
            GifContent(photo = photo, modifier = Modifier.fillMaxSize())
        } else {
            when (image) {
                is PhotoImage.Ready -> Image(
                    bitmap = image.bitmap.asImageBitmap(),
                    contentDescription = photo.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                PhotoImage.Loading -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    LoadingIndicator(modifier = Modifier.size(56.dp))
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Cargando foto…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                PhotoImage.Error -> Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(28.dp),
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
                        text = "No se pudo mostrar esta imagen\nDesliza a la derecha para conservarla",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SwipeStamp(
            icon = painterResource(R.drawable.ic_check_circle_outline),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            progress = keepProgress,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(18.dp),
        )

        SwipeStamp(
            icon = painterResource(R.drawable.ic_delete_outline),
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
            progress = deleteProgress,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(18.dp),
        )
    }
}

@Composable
internal fun SwipeBackgroundCard(
    photo: PhotoStore.Photo,
    image: PhotoImage,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(34.dp)
    Box(
        modifier = modifier
            .graphicsLayer {
                shadowElevation = 12.dp.toPx()
                shape = cardShape
                clip = true
            }
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), cardShape),
    ) {
        if (image is PhotoImage.Ready) {
            Image(
                bitmap = image.bitmap.asImageBitmap(),
                contentDescription = photo.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.28f)),
        )
    }
}

private suspend fun flyOut(
    direction: Float,
    cardWidth: Float,
    startX: Float,
    startY: Float,
    onOffset: (Float, Float) -> Unit,
) {
    val targetX = direction * cardWidth * 1.6f
    val targetY = startY - 48f
    Animatable(0f).animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
    ) {
        onOffset(startX + (targetX - startX) * value, startY + (targetY - startY) * value)
    }
}

@Composable
private fun SwipeStamp(
    icon: Painter,
    containerColor: Color,
    contentColor: Color,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.graphicsLayer {
            alpha = progress
            val scale = 0.72f + 0.28f * progress
            scaleX = scale
            scaleY = scale
        },
        shape = SwipeShapes.large,
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = if (progress > 0f) 12.dp else 0.dp,
    ) {
        Box(
            modifier = Modifier.size(88.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
            )
        }
    }
}
