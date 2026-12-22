package com.hyouka.photos

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var viewUri by mutableStateOf<Uri?>(null)
    private var viewMime: String? = null

    private fun readIntent(intent: Intent?) {
        viewMime = intent?.type
        viewUri = if (intent?.action == Intent.ACTION_VIEW) intent.data else null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readIntent(intent)
        setContent {
            PhotosTheme {
                val uri = viewUri
                if (uri != null) ExternalViewer(uri, viewMime, onClose = { finish() }) else PhotosRoot()
            }
        }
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
            photos = withContext(Dispatchers.IO) { MediaRepository.load(context.contentResolver) }
            selectedIds.retainAll(photos.map { it.id }.toSet())
            loading = false
        }
    }

    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val albums = remember(photos) { photos.map { it.album }.distinct().sortedBy { it.lowercase() } }
    val visible = remember(photos, album) { if (album == null) photos else photos.filter { it.album == album } }
    if (openedIndex >= 0 && openedIndex < visible.size) {
        MediaViewer(visible, openedIndex, onClose = { openedIndex = -1 })
        return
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
                Text("Allow photo and video access to show your gallery", textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    permissionRequest.launch(mediaPermissions())
                }) { Text("Allow access") }
            }
            loading && photos.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            visible.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(if (photos.isEmpty()) "No photos or videos found on this device" else "This album is empty")
            }
            else -> PullToRefreshBox(
                isRefreshing = loading,
                onRefresh = { refreshKey++ },
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(visible, key = { it.id }, contentType = { it.isVideo }) { photo ->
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
                            if (photo.isVideo) {
                                Icon(
                                    Icons.Default.PlayCircle, contentDescription = "Video", tint = Color.White,
                                    modifier = Modifier.align(Alignment.Center).size(36.dp)
                                )
                            }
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
            }
        }
    }
}

private fun hasPhotoPermission(context: Context): Boolean {
    fun has(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 34 -> has(Manifest.permission.READ_MEDIA_IMAGES) ||
            has(Manifest.permission.READ_MEDIA_VIDEO) ||
            has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> has(Manifest.permission.READ_MEDIA_IMAGES) || has(Manifest.permission.READ_MEDIA_VIDEO)
        else -> has(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

private fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

@Composable
private fun ExternalViewer(uri: Uri, mime: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    var permitted by remember { mutableStateOf(hasPhotoPermission(context)) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitted = hasPhotoPermission(context)
    }
    val resolved by produceState<Pair<List<PhotoItem>, Int>?>(null, uri, permitted) {
        value = withContext(Dispatchers.IO) {
            MediaRepository.resolveExternal(context.contentResolver, uri, mime, permitted)
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        resolved?.let { (items, index) ->
            key(uri, items.size) { MediaViewer(items, index, onClose) }
        }
        if (!permitted) {
            Button(
                onClick = { request.launch(mediaPermissions()) },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp)
            ) { Text("Allow access to swipe between files") }
        }
    }
}
