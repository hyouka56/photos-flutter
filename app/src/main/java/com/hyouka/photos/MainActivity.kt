package com.hyouka.photos

import android.Manifest
import android.content.ContentUris
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PhotosTheme { PhotosRoot() } }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PhotosRoot() {
    val context = LocalContext.current
    var permitted by remember { mutableStateOf(hasPhotoPermission(context)) }
    var photos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var album by remember { mutableStateOf<String?>(null) }
    var openedIndex by remember { mutableIntStateOf(-1) }
    val selectedIds = remember { mutableStateSetOf<Long>() }
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitted = hasPhotoPermission(context)
    }
    val deleteRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) refreshKey++
        selectedIds.clear()
    }

    LaunchedEffect(permitted, refreshKey) {
        if (permitted) {
            loading = true
            photos = withContext(Dispatchers.IO) { PhotoRepository.load(context.contentResolver) }
            selectedIds.retainAll(photos.map { it.id }.toSet())
            loading = false
        }
    }

    val albums = remember(photos) { photos.map { it.album }.distinct().sortedBy { it.lowercase() } }
    val visible = remember(photos, album) { if (album == null) photos else photos.filter { it.album == album } }
    if (openedIndex >= 0 && openedIndex < visible.size) {
        PhotoViewer(
            photos = visible,
            initialIndex = openedIndex,
            onClose = { openedIndex = -1 }
        )
        return
    }

    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var pullDistance by remember { mutableFloatStateOf(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val refreshThreshold = with(density) { 76.dp.toPx() }
    val refreshConnection = remember(gridState, refreshThreshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val atTop = gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
                if (available.y > 0f && atTop) {
                    pullDistance = (pullDistance + available.y).coerceAtMost(refreshThreshold * 1.5f)
                    return Offset(0f, available.y)
                }
                if (available.y < 0f) pullDistance = 0f
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (pullDistance >= refreshThreshold && !loading) refreshKey++
                pullDistance = 0f
                return Velocity.Zero
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            var menu by remember { mutableStateOf(false) }
            TopAppBar(
                title = {
                    Column {
                        Text(if (selectedIds.isEmpty()) "Photos" else "${selectedIds.size} selected")
                        Text(
                            if (selectedIds.isNotEmpty()) "Choose photos to delete"
                            else album ?: "All photos · newest first",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    if (selectedIds.isNotEmpty()) {
                        IconButton(onClick = { selectedIds.clear() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear selection")
                        }
                    }
                },
                actions = {
                    if (selectedIds.isNotEmpty()) {
                        IconButton(onClick = {
                            val chosen = visible.filter { it.id in selectedIds }
                            if (chosen.isNotEmpty()) {
                                try {
                                    if (Build.VERSION.SDK_INT >= 30) {
                                        val sender = MediaStore.createDeleteRequest(
                                            context.contentResolver,
                                            chosen.map { it.uri }
                                        ).intentSender
                                        deleteRequest.launch(IntentSenderRequest.Builder(sender).build())
                                    } else {
                                        chosen.forEach { context.contentResolver.delete(it.uri, null, null) }
                                        selectedIds.clear()
                                        refreshKey++
                                    }
                                } catch (_: SecurityException) {
                                    // Android may require a system confirmation for protected media.
                                }
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete selected photos")
                        }
                    } else {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Default.Collections, contentDescription = "Albums")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("All photos") }, onClick = { album = null; menu = false })
                            albums.forEach { name ->
                                DropdownMenuItem(text = { Text(name) }, onClick = { album = name; menu = false })
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        when {
            !permitted -> Column(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Allow photo access to show your gallery", textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    val requested = when {
                        Build.VERSION.SDK_INT >= 34 -> arrayOf(
                            Manifest.permission.READ_MEDIA_IMAGES,
                            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                        )
                        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                    permissionRequest.launch(requested)
                }) { Text("Allow access") }
            }
            loading && photos.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            visible.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(if (photos.isEmpty()) "No photos found on this device" else "This album is empty")
            }
            else -> Box(Modifier.fillMaxSize().padding(padding)) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    modifier = Modifier.fillMaxSize().nestedScroll(refreshConnection),
                    contentPadding = PaddingValues(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(visible, key = { it.id }) { photo ->
                        val isSelected = photo.id in selectedIds
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(1f).combinedClickable(
                                onClick = {
                                    if (selectedIds.isNotEmpty()) {
                                        if (isSelected) selectedIds.remove(photo.id) else selectedIds.add(photo.id)
                                    } else {
                                        openedIndex = visible.indexOfFirst { it.id == photo.id }
                                    }
                                },
                                onLongClick = { selectedIds.add(photo.id) }
                            )
                        ) {
                            AsyncImage(
                                model = photo.uri,
                                contentDescription = photo.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (isSelected) {
                                Box(Modifier.fillMaxSize().background(Color(0x66000000)))
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(7.dp)
                                )
                            }
                        }
                    }
                }
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).size(26.dp),
                        strokeWidth = 2.dp
                    )
                }
                if (pullDistance > 0f && !loading) {
                    Text(
                        "Pull down to refresh",
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoViewer(photos: List<PhotoItem>, initialIndex: Int, onClose: () -> Unit) {
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { photos.size })
    var zoomed by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }

    LaunchedEffect(showControls, pagerState.currentPage) {
        if (showControls) {
            delay(2_000)
            showControls = false
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        zoomed = false
        showControls = true
    }

    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !zoomed
        ) { page ->
            ZoomablePhoto(
                photo = photos[page],
                onZoomChanged = { zoomed = it },
                onTap = { showControls = !showControls }
            )
        }
        if (showControls) {
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    photos.getOrNull(pagerState.currentPage)?.name.orEmpty(),
                    color = Color.White,
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${pagerState.currentPage + 1} / ${photos.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun ZoomablePhoto(
    photo: PhotoItem,
    onZoomChanged: (Boolean) -> Unit,
    onTap: () -> Unit
) {
    val context = LocalContext.current
    var bitmap by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
    var scale by remember(photo.id) { mutableFloatStateOf(1f) }
    var x by remember(photo.id) { mutableFloatStateOf(0f) }
    var y by remember(photo.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(photo.id) {
        val bytes = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(photo.uri)?.use { it.readBytes() } }.getOrNull()
        }
        bitmap = if (bytes == null) null else {
            val output = withContext(Dispatchers.Default) { NativeImageProcessor.createThumbnail(bytes, 2400) }
            output?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val image = bitmap
        val imageModifier = Modifier
            .fillMaxSize()
            .pointerInput(photo.id) {
                awaitEachGesture {
                    var previousDistance = 0f
                    var previousCentroid: Offset? = null
                    var previousSinglePosition: Offset? = null
                    do {
                        val event = awaitPointerEvent()
                        val pointers = event.changes.filter { it.pressed }
                        if (pointers.size >= 2) {
                            val first = pointers[0].position
                            val second = pointers[1].position
                            val distance = (first - second).getDistance()
                            val centroid = (first + second) / 2f
                            if (previousDistance > 0f && distance > 0f) {
                                scale = (scale * (distance / previousDistance)).coerceIn(1f, 6f)
                                previousCentroid?.let { previous ->
                                    if (scale > 1.02f) {
                                        x += centroid.x - previous.x
                                        y += centroid.y - previous.y
                                    }
                                }
                                if (scale <= 1.02f) {
                                    x = 0f
                                    y = 0f
                                }
                                onZoomChanged(scale > 1.02f)
                            }
                            previousDistance = distance
                            previousCentroid = centroid
                            previousSinglePosition = null
                            pointers.forEach { it.consume() }
                        } else {
                            previousDistance = 0f
                            previousCentroid = null
                            if (pointers.size == 1 && scale > 1.02f) {
                                val pointer = pointers.first()
                                previousSinglePosition?.let { previous ->
                                    val delta = pointer.position - previous
                                    x += delta.x
                                    y += delta.y
                                    pointer.consume()
                                }
                                previousSinglePosition = pointer.position
                            } else {
                                previousSinglePosition = null
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .combinedClickable(
                onClick = onTap,
                onDoubleClick = {
                    scale = if (scale > 1.02f) 1f else 2.5f
                    if (scale <= 1.02f) {
                        x = 0f
                        y = 0f
                    }
                    onZoomChanged(scale > 1.02f)
                }
            )
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = x,
                translationY = y
            )
        if (image != null) {
            Image(
                image.asImageBitmap(),
                contentDescription = photo.name,
                contentScale = ContentScale.Fit,
                modifier = imageModifier
            )
        } else {
            AsyncImage(
                photo.uri,
                contentDescription = photo.name,
                contentScale = ContentScale.Fit,
                modifier = imageModifier
            )
        }
    }
}

private fun hasPhotoPermission(context: Context): Boolean {
    fun has(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 34 -> has(Manifest.permission.READ_MEDIA_IMAGES) ||
            has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> has(Manifest.permission.READ_MEDIA_IMAGES)
        else -> has(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

private data class PhotoItem(val id: Long, val uri: Uri, val name: String, val album: String)

private object PhotoRepository {
    fun load(resolver: ContentResolver): List<PhotoItem> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED
        )
        val sort = "COALESCE(NULLIF(${MediaStore.Images.Media.DATE_TAKEN}, 0), " +
            "${MediaStore.Images.Media.DATE_ADDED} * 1000) DESC, ${MediaStore.Images.Media._ID} DESC"
        return runCatching {
            resolver.query(collection, columns, null, null, sort)?.use { cursor ->
                buildList {
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        add(PhotoItem(
                            id, ContentUris.withAppendedId(collection, id),
                            cursor.getString(nameCol) ?: "Image",
                            cursor.getString(albumCol) ?: "Other"
                        ))
                    }
                }
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }
}
