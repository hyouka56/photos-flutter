package com.hyouka.photos

import android.Manifest
import android.content.ContentUris
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PhotosTheme { PhotosRoot() } }
    }
}

@Composable
private fun PhotosRoot() {
    val context = LocalContext.current
    var permitted by remember { mutableStateOf(hasPhotoPermission(context)) }
    var photos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var album by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<PhotoItem?>(null) }
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitted = hasPhotoPermission(context)
    }
    LaunchedEffect(permitted, refreshKey) {
        if (permitted) {
            loading = true
            photos = withContext(Dispatchers.IO) { PhotoRepository.load(context.contentResolver) }
            loading = false
        }
    }
    val albums = remember(photos) { photos.map { it.album }.distinct().sortedBy { it.lowercase() } }
    val visible = remember(photos, album) { if (album == null) photos else photos.filter { it.album == album } }
    if (opened != null) {
        PhotoViewer(opened!!, onClose = { opened = null })
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            var menu by remember { mutableStateOf(false) }
            TopAppBar(
                title = {
                    Column {
                        Text("Photos")
                        Text(album ?: "All photos · newest first", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.Collections, contentDescription = "Albums")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("All photos") }, onClick = { album = null; menu = false })
                        albums.forEach { name ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { album = name; menu = false })
                        }
                    }
                    IconButton(onClick = { refreshKey++ }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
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
            loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            visible.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(if (photos.isEmpty()) "No photos found on this device" else "This album is empty")
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(visible, key = { it.id }) { photo ->
                    AsyncImage(
                        model = photo.uri,
                        contentDescription = photo.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clickable { opened = photo }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoViewer(photo: PhotoItem, onClose: () -> Unit) {
    val context = LocalContext.current
    var bitmap by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
    var scale by remember(photo.id) { mutableFloatStateOf(1f) }
    var x by remember(photo.id) { mutableFloatStateOf(0f) }
    var y by remember(photo.id) { mutableFloatStateOf(0f) }
    val gesture = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 6f)
        x += pan.x
        y += pan.y
    }
    BackHandler(onBack = onClose)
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
        if (image != null) {
            Image(image.asImageBitmap(), contentDescription = photo.name, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().transformable(gesture).graphicsLayer(
                    scaleX = scale, scaleY = scale, translationX = x, translationY = y
                ))
        } else {
            AsyncImage(photo.uri, contentDescription = photo.name, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().transformable(gesture))
        }
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(photo.name, color = Color.White, maxLines = 1)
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

private data class PhotoItem(val id: Long, val uri: android.net.Uri, val name: String, val album: String)

private object PhotoRepository {
    fun load(resolver: ContentResolver): List<PhotoItem> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED
        )
        val sort = "COALESCE(NULLIF(" + MediaStore.Images.Media.DATE_TAKEN + ", 0), " +
            MediaStore.Images.Media.DATE_ADDED + " * 1000) DESC, " + MediaStore.Images.Media._ID + " DESC"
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
