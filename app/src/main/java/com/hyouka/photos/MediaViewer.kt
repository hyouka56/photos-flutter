package com.hyouka.photos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaViewer(items: List<PhotoItem>, initialIndex: Int, onClose: () -> Unit) {
    val pager = rememberPagerState(initialPage = initialIndex, pageCount = { items.size })
    var zoomed by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    LaunchedEffect(pager.currentPage) { zoomed = false }
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            userScrollEnabled = !zoomed,
            key = { items[it].uri.toString() }
        ) { page ->
            val item = items[page]
            val active = pager.settledPage == page
            if (item.isVideo) {
                if (active) VideoPage(item) else Picture(item, Modifier.fillMaxSize())
            } else {
                ZoomablePhoto(item, pager.currentPage == page, { zoomed = it }, { controls = !controls })
            }
        }
        val current = items.getOrNull(pager.currentPage)
        if (controls || current?.isVideo == true) {
            Row(
                Modifier.fillMaxWidth().background(Color(0x66000000)).statusBarsPadding().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(current?.name.orEmpty(), color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
                Text("${pager.currentPage + 1} / ${items.size}", color = Color.White)
            }
        }
    }
}

@Composable
private fun Picture(item: PhotoItem, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(item.uri) { ImageRequest.Builder(context).data(item.uri).size(2400).build() }
    AsyncImage(request, item.name, modifier, contentScale = ContentScale.Fit)
}

@Composable
private fun ZoomablePhoto(item: PhotoItem, current: Boolean, onZoom: (Boolean) -> Unit, onTap: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    fun reset() { scale = 1f; x = 0f; y = 0f }
    LaunchedEffect(current) { if (!current) reset() }

    Picture(
        item,
        Modifier.fillMaxSize()
            .pointerInput(item.uri) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1f) reset() else scale = 2.5f
                        onZoom(scale > 1f)
                    }
                )
            }
            .pointerInput(item.uri) {
                awaitEachGesture {
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                            val pan = event.calculatePan()
                            val maxX = size.width * (scale - 1f) / 2f
                            val maxY = size.height * (scale - 1f) / 2f
                            x = (x + pan.x * scale).coerceIn(-maxX, maxX)
                            y = (y + pan.y * scale).coerceIn(-maxY, maxY)
                            onZoom(scale > 1f)
                            if (fingers >= 2 || pan.getDistance() > 0f) event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer { scaleX = scale; scaleY = scale; translationX = x; translationY = y }
    )
}

@Composable
private fun VideoPage(item: PhotoItem) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val player = remember(item.uri) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setMediaItem(MediaItem.fromUri(item.uri))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player, owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            player.release()
        }
    }
    AndroidView(
        factory = { PlayerView(it).apply { this.player = player; keepScreenOn = true } },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize().navigationBarsPadding()
    )
}
