package org.reilennux.swipefotos

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREFS_NAME = "swipe_fotos"
private const val KEY_TREE_URI = "tree_uri"
private const val KEY_DOWNLOADS = "downloads"
private const val KEY_INTERNAL = "internal"
private const val KEY_DECISIONS = "decisions"
private const val KEY_FINISHED = "finished"

private enum class Screen { SETUP, LOADING, SWIPE, PREVIEW, DELETING, DONE, EMPTY }

private data class Decision(
    val photo: PhotoStore.Photo,
    val delete: Boolean,
)

private data class SessionResult(
    val deleted: Int,
    val kept: Int,
    val failed: List<String>,
    val unreviewed: Int,
)

private data class MediaDeleteRequest(
    val photos: List<PhotoStore.Photo>,
    val kept: Int,
    val unreviewed: Int,
)

private data class AppState(
    val screen: Screen = Screen.LOADING,
    val folderUri: Uri? = null,
    val isDownloads: Boolean = false,
    val isInternal: Boolean = false,
    val photos: List<PhotoStore.Photo> = emptyList(),
    val decisions: List<Decision> = emptyList(),
    val finished: Boolean = false,
    val deletingDone: Int = 0,
    val deletingTotal: Int = 0,
    val result: SessionResult? = null,
    val message: String? = null,
)

@Composable
internal fun SwipeFotosApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val photoLoader = remember { PhotoLoader(context) }
    val thumbLoader = remember { PhotoLoader(context) }
    var ui by remember { mutableStateOf(AppState()) }
    var scanToken by remember { mutableIntStateOf(0) }
    var pendingDownloadsRestore by remember { mutableStateOf(false) }
    var mediaDeleteRequest by remember { mutableStateOf<MediaDeleteRequest?>(null) }
    val mediaPermissions = remember {
        if (Build.VERSION.SDK_INT >= 34) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
        } else if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    val internalPermissions = remember {
        if (Build.VERSION.SDK_INT < 30) {
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            )
        } else {
            emptyArray()
        }
    }

    fun startScan(uri: Uri?, downloads: Boolean, internal: Boolean, restoreProgress: Boolean) {
        val token = ++scanToken
        if (!restoreProgress) clearProgress(prefs)
        val savedRaw = if (restoreProgress) prefs.getString(KEY_DECISIONS, null) else null
        val savedFinished = if (restoreProgress) prefs.getBoolean(KEY_FINISHED, false) else false
        ui = ui.copy(
            screen = Screen.LOADING,
            folderUri = uri,
            isDownloads = downloads,
            isInternal = internal,
            photos = emptyList(),
            decisions = emptyList(),
            finished = false,
            deletingDone = 0,
            deletingTotal = 0,
            result = null,
            message = null,
        )
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                if (internal) {
                    PhotoStore.scanInternal()
                } else if (downloads) {
                    PhotoStore.scanDownloads(context.contentResolver)
                } else if (uri != null) {
                    PhotoStore.scan(context.contentResolver, uri)
                } else {
                    emptyList()
                }
            }
            if (token == scanToken) {
                val saved = decodeDecisions(savedRaw)
                val restored = ArrayList<Decision>()
                if (restoreProgress) {
                    for (i in found.indices) {
                        val entry = saved.getOrNull(i) ?: break
                        if (entry.first == found[i].uri.toString()) {
                            restored.add(Decision(found[i], entry.second))
                        } else {
                            break
                        }
                    }
                }
                val allReviewed = found.isNotEmpty() && restored.size >= found.size
                val finished = found.isNotEmpty() &&
                    (allReviewed || (savedFinished && restored.isNotEmpty()))
                val screen = when {
                    found.isEmpty() -> Screen.EMPTY
                    finished -> Screen.PREVIEW
                    else -> Screen.SWIPE
                }
                if (restoreProgress) {
                    if (found.isEmpty()) clearProgress(prefs) else saveProgress(prefs, restored, finished)
                }
                ui = ui.copy(
                    photos = found,
                    decisions = restored,
                    finished = finished,
                    screen = screen,
                )
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!persistAccess(context, uri)) {
            prefs.edit().remove(KEY_TREE_URI).remove(KEY_DOWNLOADS).remove(KEY_INTERNAL).apply()
            clearProgress(prefs)
            ui = ui.copy(
                screen = Screen.SETUP,
                isDownloads = false,
                isInternal = false,
                photos = emptyList(),
                decisions = emptyList(),
                finished = false,
                result = null,
                message = "Esa carpeta no permite eliminar archivos. Elige otra carpeta.",
            )
            return@rememberLauncherForActivityResult
        }
        prefs.edit()
            .putString(KEY_TREE_URI, uri.toString())
            .putBoolean(KEY_DOWNLOADS, false)
            .putBoolean(KEY_INTERNAL, false)
            .apply()
        startScan(uri, downloads = false, internal = false, restoreProgress = false)
    }

    fun showSetupMessage(message: String) {
        ui = ui.copy(
            screen = Screen.SETUP,
            isDownloads = false,
            isInternal = false,
            message = message,
        )
    }

    fun openDownloads() {
        prefs.edit()
            .putBoolean(KEY_DOWNLOADS, true)
            .putBoolean(KEY_INTERNAL, false)
            .apply()
        startScan(null, downloads = true, internal = false, restoreProgress = false)
    }

    fun openInternal() {
        prefs.edit()
            .putBoolean(KEY_INTERNAL, true)
            .putBoolean(KEY_DOWNLOADS, false)
            .apply()
        startScan(null, downloads = false, internal = true, restoreProgress = false)
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasMediaAccess(context, mediaPermissions)) {
            openDownloads()
        } else {
            prefs.edit().remove(KEY_DOWNLOADS).apply()
            showSetupMessage("Permite el acceso a fotos y videos para revisar Descargas.")
        }
    }

    val pickDownloads: () -> Unit = {
        if (hasMediaAccess(context, mediaPermissions)) {
            openDownloads()
        } else {
            mediaPermissionLauncher.launch(mediaPermissions)
        }
    }

    val internalPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasInternalAccess(context)) {
            openInternal()
        } else {
            prefs.edit().remove(KEY_INTERNAL).apply()
            showSetupMessage("Concede acceso al almacenamiento para revisar el dispositivo.")
        }
    }

    val internalSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (hasInternalAccess(context)) {
            openInternal()
        } else {
            prefs.edit().remove(KEY_INTERNAL).apply()
            showSetupMessage("Concede acceso a todos los archivos para revisar el almacenamiento interno.")
        }
    }

    val pickInternal: () -> Unit = {
        if (hasInternalAccess(context)) {
            openInternal()
        } else if (Build.VERSION.SDK_INT >= 30) {
            val appIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            val launched = try {
                internalSettingsLauncher.launch(appIntent)
                true
            } catch (e: Exception) {
                false
            }
            if (!launched) {
                try {
                    internalSettingsLauncher.launch(
                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    )
                } catch (e: Exception) {
                    showSetupMessage("No se pudo abrir el ajuste de acceso a archivos.")
                }
            }
        } else {
            internalPermissionLauncher.launch(internalPermissions)
        }
    }

    val mediaDeleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val request = mediaDeleteRequest ?: return@rememberLauncherForActivityResult
        mediaDeleteRequest = null
        if (result.resultCode == Activity.RESULT_OK) {
            clearProgress(prefs)
            ui = ui.copy(
                decisions = emptyList(),
                result = SessionResult(
                    deleted = request.photos.size,
                    kept = request.kept,
                    failed = emptyList(),
                    unreviewed = request.unreviewed,
                ),
                screen = Screen.DONE,
            )
        } else {
            ui = ui.copy(screen = Screen.PREVIEW)
        }
    }

    LaunchedEffect(Unit) {
        if (prefs.getBoolean(KEY_INTERNAL, false)) {
            if (hasInternalAccess(context)) {
                startScan(null, downloads = false, internal = true, restoreProgress = true)
            } else {
                prefs.edit().remove(KEY_INTERNAL).apply()
                clearProgress(prefs)
                showSetupMessage("Concede acceso a todos los archivos para volver al almacenamiento interno.")
            }
        } else if (prefs.getBoolean(KEY_DOWNLOADS, false)) {
            if (hasMediaAccess(context, mediaPermissions)) {
                startScan(null, downloads = true, internal = false, restoreProgress = true)
            } else {
                prefs.edit().remove(KEY_DOWNLOADS).apply()
                clearProgress(prefs)
                showSetupMessage("Permite el acceso a fotos y videos para volver a Descargas.")
            }
        } else {
            val saved = prefs.getString(KEY_TREE_URI, null)
            val uri = saved?.let { runCatching { Uri.parse(it) }.getOrNull() }
            if (uri == null) {
                clearProgress(prefs)
                ui = ui.copy(screen = Screen.SETUP, message = null)
            } else if (!hasPersistedAccess(context, uri)) {
                prefs.edit().remove(KEY_TREE_URI).apply()
                clearProgress(prefs)
                showSetupMessage("Vuelve a elegir la carpeta para renovar el acceso.")
            } else {
                startScan(uri, downloads = false, internal = false, restoreProgress = true)
            }
        }
    }

    val pickFolder: () -> Unit = { folderPicker.launch(null) }

    val rescan: () -> Unit = {
        if (ui.isInternal) {
            if (hasInternalAccess(context)) {
                startScan(null, downloads = false, internal = true, restoreProgress = false)
            } else {
                prefs.edit().remove(KEY_INTERNAL).apply()
                clearProgress(prefs)
                showSetupMessage("Concede acceso a todos los archivos para volver a revisar.")
            }
        } else if (ui.isDownloads) {
            if (hasMediaAccess(context, mediaPermissions)) {
                startScan(null, downloads = true, internal = false, restoreProgress = false)
            } else {
                prefs.edit().remove(KEY_DOWNLOADS).apply()
                clearProgress(prefs)
                showSetupMessage("Permite el acceso a fotos y videos para volver a Descargas.")
            }
        } else {
            val uri = ui.folderUri
            if (uri == null) {
                ui = ui.copy(screen = Screen.SETUP)
            } else if (!hasPersistedAccess(context, uri)) {
                prefs.edit().remove(KEY_TREE_URI).apply()
                clearProgress(prefs)
                showSetupMessage("Vuelve a elegir la carpeta para renovar el acceso.")
            } else {
                startScan(uri, downloads = false, internal = false, restoreProgress = false)
            }
        }
    }

    val onSwipe: (PhotoStore.Photo, Boolean) -> Unit = { photo, delete ->
        val current = ui
        val expected = current.photos.getOrNull(current.decisions.size)
        if (current.screen == Screen.SWIPE && expected?.uri == photo.uri) {
            val newDecisions = current.decisions + Decision(photo, delete)
            val allReviewed = newDecisions.size >= current.photos.size
            saveProgress(prefs, newDecisions, allReviewed)
            ui = current.copy(
                decisions = newDecisions,
                finished = allReviewed,
                screen = if (allReviewed) Screen.PREVIEW else Screen.SWIPE,
            )
        }
    }

    val undo: () -> Unit = {
        if (ui.decisions.isNotEmpty()) {
            val newDecisions = ui.decisions.dropLast(1)
            saveProgress(prefs, newDecisions, false)
            ui = ui.copy(
                decisions = newDecisions,
                finished = false,
                screen = Screen.SWIPE,
            )
        }
    }

    val finishReview: () -> Unit = {
        val current = ui
        if (current.screen == Screen.SWIPE && current.decisions.isNotEmpty()) {
            saveProgress(prefs, current.decisions, true)
            ui = current.copy(
                finished = true,
                screen = Screen.PREVIEW,
            )
        }
    }

    val backFromPreview: () -> Unit = {
        val current = ui
        if (current.decisions.size < current.photos.size) {
            saveProgress(prefs, current.decisions, false)
            ui = current.copy(
                finished = false,
                screen = Screen.SWIPE,
            )
        } else {
            undo()
        }
    }

    val restorePhoto: (PhotoStore.Photo) -> Unit = { photo ->
        val current = ui
        if (current.screen == Screen.PREVIEW) {
            val updated = current.decisions.map { decision ->
                if (decision.photo.uri == photo.uri && decision.delete) {
                    decision.copy(delete = false)
                } else {
                    decision
                }
            }
            if (updated != current.decisions) {
                saveProgress(prefs, updated, current.finished)
                ui = current.copy(decisions = updated)
            }
        }
    }

    fun deleteDirectly(toDelete: List<PhotoStore.Photo>, kept: Int, unreviewed: Int) {
        clearProgress(prefs)
        ui = ui.copy(
            screen = Screen.DELETING,
            deletingDone = 0,
            deletingTotal = toDelete.size,
        )
        scope.launch {
            val failed = ArrayList<String>()
            var done = 0
            for (photo in toDelete) {
                val ok = withContext(Dispatchers.IO) {
                    PhotoStore.deletePhoto(context.contentResolver, photo)
                }
                if (!ok) failed.add(photo.name)
                done++
                ui = ui.copy(deletingDone = done)
            }
            ui = ui.copy(
                result = SessionResult(
                    deleted = toDelete.size - failed.size,
                    kept = kept,
                    failed = failed,
                    unreviewed = unreviewed,
                ),
                screen = Screen.DONE,
            )
        }
    }

    val confirmDelete: () -> Unit = {
        val current = ui
        val toDelete = current.decisions.filter { it.delete }.map { it.photo }
        if (toDelete.isNotEmpty() && current.screen == Screen.PREVIEW) {
            val kept = current.decisions.count { !it.delete }
            val unreviewed = (current.photos.size - current.decisions.size).coerceAtLeast(0)
            if (toDelete.all { it.mediaStore } && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val uriList = toDelete.map { it.uri }
                try {
                    val pending = MediaStore.createDeleteRequest(context.contentResolver, uriList)
                    mediaDeleteRequest = MediaDeleteRequest(toDelete, kept, unreviewed)
                    mediaDeleteLauncher.launch(
                        IntentSenderRequest.Builder(pending.intentSender).build()
                    )
                } catch (e: Exception) {
                    mediaDeleteRequest = null
                    deleteDirectly(toDelete, kept, unreviewed)
                }
            } else {
                deleteDirectly(toDelete, kept, unreviewed)
            }
        }
    }

    val folderLabel = when {
        ui.isInternal -> "Almacenamiento interno"
        ui.isDownloads -> "Descargas"
        else -> ui.folderUri?.let { PhotoStore.folderLabel(it) }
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
                        onPickInternal = pickInternal,
                        onPickFolder = pickFolder,
                        onPickDownloads = pickDownloads,
                    )

                    Screen.LOADING -> LoadingScreen(
                        folderLabel = folderLabel,
                    )

                    Screen.SWIPE -> SwipeScreen(
                        photos = ui.photos,
                        index = ui.decisions.size,
                        deleteCount = ui.decisions.count { it.delete },
                        keepCount = ui.decisions.count { !it.delete },
                        folderLabel = folderLabel ?: "Carpeta",
                        imageLoader = photoLoader,
                        onSwipe = onSwipe,
                        onUndo = undo,
                        onFinish = finishReview,
                        onChangeFolder = pickFolder,
                        onChangeDownloads = pickDownloads,
                        onChangeInternal = pickInternal,
                    )

                    Screen.PREVIEW -> PreviewScreen(
                        decisions = ui.decisions,
                        totalPhotos = ui.photos.size,
                        thumbLoader = thumbLoader,
                        onConfirm = confirmDelete,
                        onBack = backFromPreview,
                        onRestore = restorePhoto,
                        onPickFolder = pickFolder,
                        onPickDownloads = pickDownloads,
                        onPickInternal = pickInternal,
                    )

                    Screen.DELETING -> DeletingScreen(
                        done = ui.deletingDone,
                        total = ui.deletingTotal,
                    )

                    Screen.DONE -> ui.result?.let { result ->
                        DoneScreen(
                            result = result,
                            onRescan = rescan,
                            onPickFolder = pickFolder,
                        )
                    }

                    Screen.EMPTY -> EmptyScreen(
                        folderLabel = folderLabel ?: "la carpeta",
                        onPickFolder = pickFolder,
                        onRescan = rescan,
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupScreen(
    message: String?,
    onPickInternal: () -> Unit,
    onPickFolder: () -> Unit,
    onPickDownloads: () -> Unit,
) {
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
            AppIconBadge(icon = painterResource(R.drawable.ic_photo_library))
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
                icon = painterResource(R.drawable.ic_delete_outline),
                title = "Desliza a la izquierda",
                subtitle = "Marca la foto para eliminar",
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(10.dp))
            SwipeInstruction(
                icon = painterResource(R.drawable.ic_check_circle_outline),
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
                text = "Almacenamiento interno",
                onClick = onPickInternal,
                icon = painterResource(R.drawable.ic_storage),
                modifier = Modifier.fillMaxWidth(),
                height = 68.dp,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TonalActionButton(
                    text = "Carpeta",
                    onClick = onPickFolder,
                    icon = painterResource(R.drawable.ic_folder_open),
                    modifier = Modifier.weight(1f),
                    height = 56.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                TonalActionButton(
                    text = "Descargas",
                    onClick = onPickDownloads,
                    icon = painterResource(R.drawable.ic_download),
                    modifier = Modifier.weight(1f),
                    height = 56.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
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
            text = "Buscando fotos y videos…",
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
    deleteCount: Int,
    keepCount: Int,
    folderLabel: String,
    imageLoader: PhotoLoader,
    onSwipe: (PhotoStore.Photo, Boolean) -> Unit,
    onUndo: () -> Unit,
    onFinish: () -> Unit,
    onChangeFolder: () -> Unit,
    onChangeDownloads: () -> Unit,
    onChangeInternal: () -> Unit,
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
    val image = rememberPhotoImage(currentPhoto, maxPx, imageLoader)
    val nextImage = rememberPhotoImage(nextPhoto ?: currentPhoto, maxPx, imageLoader)

    val total = photos.size.coerceAtLeast(1).toFloat()
    val deleteTarget = (deleteCount.toFloat() / total).coerceIn(0f, 1f)
    val keepTarget = (keepCount.toFloat() / total).coerceIn(0f, 1f)
    val deleteProgress by animateFloatAsState(
        targetValue = deleteTarget,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 320f),
        label = "deleteProgress",
    )
    val keepProgress by animateFloatAsState(
        targetValue = keepTarget,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 320f),
        label = "keepProgress",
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
            FolderChangeButton(
                onPickInternal = onChangeInternal,
                onPickFolder = onChangeFolder,
                onPickDownloads = onChangeDownloads,
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    text = "${index + 1} / ${photos.size}",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(deleteProgress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.error),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(keepProgress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary),
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 10.dp),
        ) {
            if (nextPhoto != null) {
                SwipeBackgroundCard(
                    photo = nextPhoto,
                    image = nextImage,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                )
            }
            SwipeCard(
                photo = currentPhoto,
                image = image,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 20.dp),
                onSwipe = { delete -> onSwipe(currentPhoto, delete) },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TonalActionButton(
                text = "Eliminar",
                onClick = { onSwipe(currentPhoto, true) },
                height = 56.dp,
                icon = painterResource(R.drawable.ic_delete_outline),
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
            TonalActionButton(
                text = "Conservar",
                onClick = { onSwipe(currentPhoto, false) },
                height = 56.dp,
                icon = painterResource(R.drawable.ic_check_circle_outline),
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TonalActionButton(
                text = "Deshacer",
                onClick = onUndo,
                enabled = index > 0,
                height = 56.dp,
                icon = painterResource(R.drawable.ic_undo),
                modifier = Modifier.weight(1f),
            )
            TonalActionButton(
                text = "Terminar",
                onClick = onFinish,
                enabled = index > 0,
                height = 56.dp,
                icon = painterResource(R.drawable.ic_check_circle_outline),
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun PreviewScreen(
    decisions: List<Decision>,
    totalPhotos: Int,
    thumbLoader: PhotoLoader,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    onRestore: (PhotoStore.Photo) -> Unit,
    onPickFolder: () -> Unit,
    onPickDownloads: () -> Unit,
    onPickInternal: () -> Unit,
) {
    val toDelete = remember(decisions) { decisions.filter { it.delete }.map { it.photo } }
    val allReviewed = decisions.size >= totalPhotos
    val pending = (totalPhotos - decisions.size).coerceAtLeast(0)
    val backLabel = if (allReviewed) "Volver a revisar" else "Seguir revisando"
    if (toDelete.isEmpty()) {
        PreviewEmptyScreen(
            onBack = onBack,
            onPickFolder = onPickFolder,
            onPickDownloads = onPickDownloads,
            onPickInternal = onPickInternal,
            backLabel = backLabel,
            pending = pending,
        )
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
                    text = if (pending > 0) {
                        "Revisaste ${decisions.size} de $totalPhotos archivos. Los $pending restantes no se tocarán. Toca uno para recuperarlo."
                    } else {
                        "Al confirmar, se borrarán de la carpeta. Toca uno para recuperarlo."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            FolderChangeButton(
                onPickInternal = onPickInternal,
                onPickFolder = onPickFolder,
                onPickDownloads = onPickDownloads,
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Text(
                    text = toDelete.size.toString(),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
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
                PreviewItem(
                    photo = photo,
                    thumbLoader = thumbLoader,
                    onRestore = { onRestore(photo) },
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryActionButton(
                text = if (toDelete.size == 1) "Eliminar 1 archivo" else "Eliminar ${toDelete.size} archivos",
                onClick = onConfirm,
                icon = painterResource(R.drawable.ic_delete_outline),
                modifier = Modifier.fillMaxWidth(),
                height = 76.dp,
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            )
            TonalActionButton(
                text = backLabel,
                onClick = onBack,
                icon = painterResource(
                    if (allReviewed) R.drawable.ic_undo else R.drawable.ic_arrow_forward
                ),
                modifier = Modifier.fillMaxWidth(),
                height = 56.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun PreviewItem(
    photo: PhotoStore.Photo,
    thumbLoader: PhotoLoader,
    onRestore: () -> Unit,
) {
    val image = rememberPhotoImage(photo, 360, thumbLoader)
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClickLabel = "Recuperar foto", onClick = onRestore),
        ) {
            when (image) {
                is PhotoImage.Ready -> Image(
                    bitmap = image.bitmap.asImageBitmap(),
                    contentDescription = photo.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                PhotoImage.Loading -> Icon(
                    painter = painterResource(R.drawable.ic_photo_library),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(36.dp),
                )

                PhotoImage.Error -> Icon(
                    painter = painterResource(R.drawable.ic_error_outline),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(32.dp),
                )
            }
            if (photo.video) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_play_arrow),
                        contentDescription = "Video",
                        modifier = Modifier
                            .padding(6.dp)
                            .size(16.dp),
                    )
                }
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
                    painter = painterResource(R.drawable.ic_delete_outline),
                    contentDescription = "Marcado para eliminar",
                    modifier = Modifier
                        .padding(6.dp)
                        .size(16.dp),
                )
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(6.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_undo),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Recuperar",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }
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
private fun PreviewEmptyScreen(
    onBack: () -> Unit,
    onPickFolder: () -> Unit,
    onPickDownloads: () -> Unit,
    onPickInternal: () -> Unit,
    backLabel: String,
    pending: Int,
) {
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
            AppIconBadge(icon = painterResource(R.drawable.ic_photo_library))
            Spacer(Modifier.height(18.dp))
            Text(
                text = "No hay archivos marcados",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (pending > 0) {
                    "Ninguno de los archivos revisados está marcado para eliminar. Quedan $pending sin revisar."
                } else {
                    "Ningún archivo está marcado para eliminar. Se conservarán todos."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            PrimaryActionButton(
                text = backLabel,
                onClick = onBack,
                icon = painterResource(
                    if (pending > 0) R.drawable.ic_arrow_forward else R.drawable.ic_undo
                ),
                modifier = Modifier.fillMaxWidth(),
                height = 64.dp,
            )
            Spacer(Modifier.height(10.dp))
            TonalActionButton(
                text = "Almacenamiento interno",
                onClick = onPickInternal,
                icon = painterResource(R.drawable.ic_storage),
                modifier = Modifier.fillMaxWidth(),
                height = 56.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            TonalActionButton(
                text = "Elegir otra carpeta",
                onClick = onPickFolder,
                icon = painterResource(R.drawable.ic_folder_open),
                modifier = Modifier.fillMaxWidth(),
                height = 56.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            TonalActionButton(
                text = "Descargas",
                onClick = onPickDownloads,
                icon = painterResource(R.drawable.ic_download),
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
private fun DeletingScreen(done: Int, total: Int) {
    val fraction = if (total > 0) done.toFloat() / total.toFloat() else 0f
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 320f),
        label = "deleteProgressBar",
    )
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
            text = if (total == 1) "Eliminando 1 archivo…" else "Eliminando $total archivos…",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        LinearWavyProgressIndicator(
            progress = { animated },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.error,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "$done de $total",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        result.deleted > 0 && !hasFailures -> "Archivos eliminados"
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
                icon = if (hasFailures) painterResource(R.drawable.ic_error_outline) else painterResource(R.drawable.ic_check_circle_outline),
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
                    label = "Eliminados",
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    count = result.kept,
                    label = "Conservados",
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
            if (result.unreviewed > 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (result.unreviewed == 1) {
                        "No revisaste 1 foto; sigue intacta en la carpeta."
                    } else {
                        "No revisaste ${result.unreviewed} fotos; siguen intactas en la carpeta."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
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
                icon = painterResource(R.drawable.ic_refresh),
                modifier = Modifier.fillMaxWidth(),
                height = 68.dp,
            )
            Spacer(Modifier.height(10.dp))
            TonalActionButton(
                text = "Elegir otra carpeta",
                onClick = onPickFolder,
                icon = painterResource(R.drawable.ic_folder_open),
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
                icon = painterResource(R.drawable.ic_photo_library),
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
                text = "No se encontraron fotos ni videos compatibles en $folderLabel.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            PrimaryActionButton(
                text = "Elegir otra carpeta",
                onClick = onPickFolder,
                icon = painterResource(R.drawable.ic_folder_open),
                modifier = Modifier.fillMaxWidth(),
                height = 64.dp,
            )
            Spacer(Modifier.height(10.dp))
            TonalActionButton(
                text = "Volver a revisar",
                onClick = onRescan,
                icon = painterResource(R.drawable.ic_refresh),
                modifier = Modifier.fillMaxWidth(),
                height = 56.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun encodeDecisions(decisions: List<Decision>): String {
    return decisions.joinToString("\n") { decision ->
        (if (decision.delete) "1" else "0") + "\t" + decision.photo.uri
    }
}

private fun decodeDecisions(raw: String?): List<Pair<String, Boolean>> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
        val tab = line.indexOf('\t')
        if (tab <= 0 || tab >= line.length - 1) {
            null
        } else {
            val delete = line.substring(0, tab) == "1"
            val uri = line.substring(tab + 1)
            if (uri.isEmpty()) null else uri to delete
        }
    }.toList()
}

private fun saveProgress(prefs: SharedPreferences, decisions: List<Decision>, finished: Boolean) {
    val editor = prefs.edit()
    if (decisions.isEmpty()) {
        editor.remove(KEY_DECISIONS)
    } else {
        editor.putString(KEY_DECISIONS, encodeDecisions(decisions))
    }
    editor.putBoolean(KEY_FINISHED, finished)
    editor.apply()
}

private fun clearProgress(prefs: SharedPreferences) {
    prefs.edit().remove(KEY_DECISIONS).remove(KEY_FINISHED).apply()
}

private fun hasInternalAccess(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }
}

private fun hasMediaAccess(context: Context, permissions: Array<String>): Boolean {
    return permissions.any { permission ->
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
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
