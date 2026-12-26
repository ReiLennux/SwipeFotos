package org.reilennux.swipefotos

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREFS_NAME = "swipe_fotos"
private const val KEY_TREE_URI = "tree_uri"

private enum class Screen { SETUP, LOADING, SWIPE, PREVIEW, DELETING, DONE, EMPTY }

private data class Decision(
    val photo: PhotoStore.Photo,
    val delete: Boolean,
)

private data class SessionResult(
    val deleted: Int,
    val kept: Int,
    val failed: List<String>,
)

private data class AppState(
    val screen: Screen = Screen.LOADING,
    val folderUri: Uri? = null,
    val photos: List<PhotoStore.Photo> = emptyList(),
    val decisions: List<Decision> = emptyList(),
    val result: SessionResult? = null,
    val message: String? = null,
)

@Composable
internal fun SwipeFotosApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val photoLoader = remember { PhotoLoader(context.contentResolver) }
    val thumbLoader = remember { PhotoLoader(context.contentResolver) }
    var ui by remember { mutableStateOf(AppState()) }
    var scanToken by remember { mutableIntStateOf(0) }

    fun startScan(uri: Uri) {
        val token = ++scanToken
        ui = ui.copy(
            screen = Screen.LOADING,
            folderUri = uri,
            photos = emptyList(),
            decisions = emptyList(),
            result = null,
            message = null,
        )
        scope.launch {
            val found = withContext(Dispatchers.IO) { PhotoStore.scan(context.contentResolver, uri) }
            if (token == scanToken) {
                ui = ui.copy(
                    photos = found,
                    decisions = emptyList(),
                    screen = if (found.isEmpty()) Screen.EMPTY else Screen.SWIPE,
                )
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!persistAccess(context, uri)) {
            prefs.edit().remove(KEY_TREE_URI).apply()
            ui = ui.copy(
                screen = Screen.SETUP,
                photos = emptyList(),
                decisions = emptyList(),
                result = null,
                message = "Esa carpeta no permite eliminar archivos. Elige otra carpeta.",
            )
            return@rememberLauncherForActivityResult
        }
        prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
        startScan(uri)
    }

    LaunchedEffect(Unit) {
        val saved = prefs.getString(KEY_TREE_URI, null)
        val uri = saved?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (uri == null) {
            ui = ui.copy(screen = Screen.SETUP, message = null)
        } else if (!hasPersistedAccess(context, uri)) {
            prefs.edit().remove(KEY_TREE_URI).apply()
            ui = ui.copy(
                screen = Screen.SETUP,
                message = "Vuelve a elegir la carpeta para renovar el acceso.",
            )
        } else {
            startScan(uri)
        }
    }

    val pickFolder: () -> Unit = { folderPicker.launch(null) }

    val rescan: () -> Unit = {
        val uri = ui.folderUri
        if (uri == null) {
            ui = ui.copy(screen = Screen.SETUP)
        } else if (!hasPersistedAccess(context, uri)) {
            prefs.edit().remove(KEY_TREE_URI).apply()
            ui = ui.copy(
                screen = Screen.SETUP,
                message = "Vuelve a elegir la carpeta para renovar el acceso.",
            )
        } else {
            startScan(uri)
        }
    }

    val onSwipe: (PhotoStore.Photo, Boolean) -> Unit = { photo, delete ->
        val current = ui
        val expected = current.photos.getOrNull(current.decisions.size)
        if (current.screen == Screen.SWIPE && expected?.uri == photo.uri) {
            val newDecisions = current.decisions + Decision(photo, delete)
            ui = current.copy(
                decisions = newDecisions,
                screen = if (newDecisions.size >= current.photos.size) Screen.PREVIEW else Screen.SWIPE,
            )
        }
    }

    val undo: () -> Unit = {
        if (ui.decisions.isNotEmpty()) {
            ui = ui.copy(
                decisions = ui.decisions.dropLast(1),
                screen = Screen.SWIPE,
            )
        }
    }

    val confirmDelete: () -> Unit = {
        val current = ui
        val toDelete = current.decisions.filter { it.delete }.map { it.photo }
        if (toDelete.isNotEmpty() && current.screen == Screen.PREVIEW) {
            val kept = current.decisions.count { !it.delete }
            ui = current.copy(screen = Screen.DELETING)
            scope.launch {
                val failed = withContext(Dispatchers.IO) {
                    toDelete.mapNotNull { photo ->
                        if (PhotoStore.delete(context.contentResolver, photo.uri)) null else photo.name
                    }
                }
                ui = ui.copy(
                    result = SessionResult(
                        deleted = toDelete.size - failed.size,
                        kept = kept,
                        failed = failed,
                    ),
                    screen = Screen.DONE,
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackgroundBrush),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (ui.screen) {
                    Screen.SETUP -> SetupScreen(
                        message = ui.message,
                        onPickFolder = pickFolder,
                    )

                    Screen.LOADING -> LoadingScreen(
                        folderLabel = ui.folderUri?.let { PhotoStore.folderLabel(it) },
                    )

                    Screen.SWIPE -> SwipeScreen(
                        photos = ui.photos,
                        index = ui.decisions.size,
                        folderLabel = ui.folderUri?.let { PhotoStore.folderLabel(it) } ?: "Carpeta",
                        imageLoader = photoLoader,
                        onSwipe = onSwipe,
                        onUndo = undo,
                    )

                    Screen.PREVIEW -> PreviewScreen(
                        decisions = ui.decisions,
                        thumbLoader = thumbLoader,
                        onConfirm = confirmDelete,
                        onBack = undo,
                        onPickFolder = pickFolder,
                    )

                    Screen.DELETING -> DeletingScreen(
                        count = ui.decisions.count { it.delete },
                    )

                    Screen.DONE -> ui.result?.let { result ->
                        DoneScreen(
                            result = result,
                            onRescan = rescan,
                            onPickFolder = pickFolder,
                        )
                    }

                    Screen.EMPTY -> EmptyScreen(
                        folderLabel = ui.folderUri?.let { PhotoStore.folderLabel(it) } ?: "la carpeta",
                        onPickFolder = pickFolder,
                        onRescan = rescan,
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupScreen(message: String?, onPickFolder: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIconBadge(icon = Icons.Rounded.PhotoLibrary)
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Swipe Fotos",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Limpia tu galería local sin nube. Desliza, revisa y elimina solo al final.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            SwipeInstruction(
                arrow = "←",
                title = "Desliza a la izquierda",
                subtitle = "Marca la foto para eliminar",
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(10.dp))
            SwipeInstruction(
                arrow = "→",
                title = "Desliza a la derecha",
                subtitle = "Conserva la foto",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (message != null) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = SwipeShapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        text = message,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            PrimaryActionButton(
                text = "Elegir carpeta",
                onClick = onPickFolder,
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.fillMaxWidth(),
                height = 68.dp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Las fotos solo se borran cuando confirmas al final. No hay papelera.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingScreen(folderLabel: String?) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LoadingIndicator(modifier = Modifier.size(68.dp))
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Buscando imágenes…",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        if (folderLabel != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = folderLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SwipeScreen(
    photos: List<PhotoStore.Photo>,
    index: Int,
    folderLabel: String,
    imageLoader: PhotoLoader,
    onSwipe: (PhotoStore.Photo, Boolean) -> Unit,
    onUndo: () -> Unit,
) {
    val currentPhoto = photos.getOrNull(index) ?: return
    val nextPhoto = photos.getOrNull(index + 1)
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val maxPx = remember(configuration.screenWidthDp, configuration.screenHeightDp, density) {
        with(density) {
            maxOf(configuration.screenWidthDp, configuration.screenHeightDp).dp.roundToPx()
        }.coerceIn(720, 2048)
    }
    val image = rememberPhotoImage(currentPhoto.uri, maxPx, imageLoader)

    LaunchedEffect(nextPhoto?.uri, maxPx) {
        if (nextPhoto != null) {
            withContext(Dispatchers.IO) { imageLoader.load(nextPhoto.uri, maxPx) }
        }
    }

    val progressTarget = index.toFloat() / photos.size.toFloat()
    val progress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 320f),
        label = "progress",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Swipe Fotos",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = folderLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    text = "${index + 1} / ${photos.size}",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 10.dp),
        ) {
            SwipeCard(
                photo = currentPhoto,
                image = image,
                modifier = Modifier.fillMaxSize(),
                onSwipe = { delete -> onSwipe(currentPhoto, delete) },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SwipeHint(
                text = "← Eliminar",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            TonalActionButton(
                text = "Deshacer",
                onClick = onUndo,
                enabled = index > 0,
                height = 56.dp,
                icon = Icons.AutoMirrored.Rounded.Undo,
            )
            SwipeHint(
                text = "Conservar →",
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SwipeHint(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Black,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}

@Composable
private fun PreviewScreen(
    decisions: List<Decision>,
    thumbLoader: PhotoLoader,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    onPickFolder: () -> Unit,
) {
    val toDelete = remember(decisions) { decisions.filter { it.delete }.map { it.photo } }
    if (toDelete.isEmpty()) {
        PreviewEmptyScreen(onBack = onBack, onPickFolder = onPickFolder)
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Antes de eliminar",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Revisa la vista previa. Al confirmar, se borrarán directamente de la carpeta.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Text(
                    text = toDelete.size.toString(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 104.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items = toDelete, key = { it.uri.toString() }) { photo ->
                PreviewItem(photo = photo, thumbLoader = thumbLoader)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryActionButton(
                text = if (toDelete.size == 1) "Eliminar 1 foto" else "Eliminar ${toDelete.size} fotos",
                onClick = onConfirm,
                icon = Icons.Rounded.DeleteOutline,
                modifier = Modifier.fillMaxWidth(),
                height = 76.dp,
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            )
            TonalActionButton(
                text = "Volver a revisar",
                onClick = onBack,
                icon = Icons.AutoMirrored.Rounded.Undo,
                modifier = Modifier.fillMaxWidth(),
                height = 56.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun PreviewItem(photo: PhotoStore.Photo, thumbLoader: PhotoLoader) {
    val image = rememberPhotoImage(photo.uri, 360, thumbLoader)
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            when (image) {
                is PhotoImage.Ready -> Image(
                    bitmap = image.bitmap.asImageBitmap(),
                    contentDescription = photo.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                PhotoImage.Loading -> Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(36.dp),
                )

                PhotoImage.Error -> Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(32.dp),
                )
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Marcada para eliminar",
                    modifier = Modifier
                        .padding(6.dp)
                        .size(16.dp),
                )
            }
        }
        Text(
            text = photo.name,
            modifier = Modifier.padding(top = 5.dp, start = 2.dp, end = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PreviewEmptyScreen(onBack: () -> Unit, onPickFolder: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIconBadge(icon = Icons.Rounded.PhotoLibrary)
            Spacer(Modifier.height(18.dp))
            Text(
                text = "No hay fotos marcadas",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Ninguna foto está marcada para eliminar. Se conservarán todas.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            PrimaryActionButton(
                text = "Volver a revisar",
                onClick = onBack,
                icon = Icons.AutoMirrored.Rounded.Undo,
                modifier = Modifier.fillMaxWidth(),
                height = 64.dp,
            )
            Spacer(Modifier.height(10.dp))
            TonalActionButton(
                text = "Elegir otra carpeta",
                onClick = onPickFolder,
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.fillMaxWidth(),
                height = 56.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeletingScreen(count: Int) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LoadingIndicator(modifier = Modifier.size(72.dp))
        Spacer(Modifier.height(20.dp))
        Text(
            text = if (count == 1) "Eliminando 1 foto…" else "Eliminando $count fotos…",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "No cierres la app.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DoneScreen(result: SessionResult, onRescan: () -> Unit, onPickFolder: () -> Unit) {
    val hasFailures = result.failed.isNotEmpty()
    val title = when {
        result.deleted > 0 && !hasFailures -> "Fotos eliminadas"
        result.deleted > 0 -> "Eliminación completada"
        hasFailures -> "No se pudo eliminar"
        else -> "Nada que eliminar"
    }
    val subtitle = when {
        result.deleted > 0 && !hasFailures -> "La carpeta se actualizó correctamente."
        result.deleted > 0 -> "Algunas fotos no se pudieron borrar y siguen en la carpeta."
        hasFailures -> "El proveedor de la carpeta no permitió borrar las fotos seleccionadas."
        else -> "No se marcó ninguna foto para eliminar."
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIconBadge(
                icon = if (hasFailures) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircleOutline,
                containerColor = if (hasFailures) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                contentColor = if (hasFailures) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                rotation = if (hasFailures) 0f else 6f,
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatCard(
                    count = result.deleted,
                    label = "Eliminadas",
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    count = result.kept,
                    label = "Conservadas",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                if (hasFailures) {
                    StatCard(
                        count = result.failed.size,
                        label = "Fallidas",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (hasFailures) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = SwipeShapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = "Siguen en la carpeta:",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = result.failed.take(5).joinToString("\n") +
                                if (result.failed.size > 5) "\n… y ${result.failed.size - 5} más" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            PrimaryActionButton(
                text = "Revisar de nuevo",
                onClick = onRescan,
                icon = Icons.Rounded.RestartAlt,
                modifier = Modifier.fillMaxWidth(),
                height = 68.dp,
            )
            Spacer(Modifier.height(10.dp))
            TonalActionButton(
                text = "Elegir otra carpeta",
                onClick = onPickFolder,
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.fillMaxWidth(),
                height = 56.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun EmptyScreen(folderLabel: String, onPickFolder: () -> Unit, onRescan: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIconBadge(
                icon = Icons.Rounded.PhotoLibrary,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                rotation = 0f,
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Sin imágenes",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "No se encontraron imágenes compatibles en $folderLabel.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            PrimaryActionButton(
                text = "Elegir otra carpeta",
                onClick = onPickFolder,
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.fillMaxWidth(),
                height = 64.dp,
            )
            Spacer(Modifier.height(10.dp))
            TonalActionButton(
                text = "Volver a revisar",
                onClick = onRescan,
                icon = Icons.Rounded.RestartAlt,
                modifier = Modifier.fillMaxWidth(),
                height = 56.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun hasPersistedAccess(context: Context, uri: Uri): Boolean {
    return context.contentResolver.persistedUriPermissions.any { permission ->
        permission.uri == uri && permission.isReadPermission && permission.isWritePermission
    }
}

private fun persistAccess(context: Context, uri: Uri): Boolean {
    val resolver = context.contentResolver
    val readWrite = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    try {
        resolver.takePersistableUriPermission(uri, readWrite)
    } catch (e: SecurityException) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (ignored: SecurityException) {
            return false
        }
    }
    return hasPersistedAccess(context, uri)
}
