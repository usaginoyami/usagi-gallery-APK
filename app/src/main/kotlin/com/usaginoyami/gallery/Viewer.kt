package com.usaginoyami.gallery

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.usaginoyami.theme.LocalUsagiPalette
import com.usaginoyami.theme.UsagiColors
import java.time.ZoneId

/** O que o visualizador faz na pasta privada. */
interface PrivateViewerActions {
    fun restore(media: Media)
    fun delete(media: Media)
}

/** Tela cheia: passa com o dedo, zoom (pinça ou toque duplo), vídeo, favoritar, compartilhar, info e lixeira. */
@Composable
fun ViewerScreen(
    request: ViewerRequest,
    byId: Map<Long, Media>,
    favs: FavStore,
    imageLoader: ImageLoader,
    actions: GalleryActions,
    onClose: () -> Unit,
    /** Se não for nulo, é a pasta privada: sem favoritar/compartilhar, com devolver à galeria e apagar. */
    privateMode: PrivateViewerActions? = null,
) {
    val list = remember(request, byId) { request.ids.mapNotNull { byId[it] } }
    if (list.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val palette = LocalUsagiPalette.current
    val pager = rememberPagerState(initialPage = list.indexOfFirst { it.id == request.startId }.coerceAtLeast(0)) { list.size }
    var zoomed by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    val current = list[pager.currentPage.coerceIn(0, list.lastIndex)]
    val isFav = current.id in favs.ids

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            key = { index -> list[index.coerceIn(0, list.lastIndex)].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val media = list[page.coerceIn(0, list.lastIndex)]
            ViewerPage(
                media = media,
                isCurrent = pager.currentPage == page,
                imageLoader = imageLoader,
                onZoomed = { zoomed = it },
                onToggleChrome = { chrome = !chrome },
                onPlaying = { playing = it },
            )
        }

        // Durante o vídeo, os controles do player ocupam o lugar da barra.
        if (chrome && !playing) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BarButton("←", onClose)
                Column(Modifier.weight(1f)) {
                    Text(current.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        GalleryLogic.dateTimeLabel(current.takenMs, ZoneId.systemDefault()),
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 12.sp,
                    )
                }
                Text(
                    "${pager.currentPage.coerceIn(0, list.lastIndex) + 1}/${list.size}",
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                    .navigationBarsPadding()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (privateMode != null) {
                    BarButton("↩", { privateMode.restore(current) })
                    BarButton("ⓘ", { info = !info })
                    BarButton("🗑", { privateMode.delete(current) }, tint = palette.glow)
                } else {
                    BarButton(if (isFav) "♥" else "♡", { favs.toggle(current.id) }, tint = palette.glow)
                    BarButton("↗", { actions.share(listOf(current)) })
                    BarButton("ⓘ", { info = !info })
                    BarButton("🗑", { actions.trash(listOf(current)) {} }, tint = palette.glow)
                }
            }
        }

        if (info) {
            InfoCard(current, Modifier.align(Alignment.Center), onDismiss = { info = false })
        }
    }
}

@Composable
private fun InfoCard(media: Media, modifier: Modifier, onDismiss: () -> Unit) {
    val palette = LocalUsagiPalette.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .padding(24.dp)
            .clip(shape)
            .background(UsagiColors.Surface)
            .clickable(onClick = onDismiss)
            .padding(18.dp),
    ) {
        Text("Informações", color = palette.glow, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        InfoLine("Nome", media.name)
        InfoLine("Data", GalleryLogic.dateTimeLabel(media.takenMs, ZoneId.systemDefault()))
        InfoLine("Tamanho", GalleryLogic.formatSize(media.size))
        if (media.width > 0 && media.height > 0) InfoLine("Resolução", "${media.width} × ${media.height}")
        if (media.isVideo) InfoLine("Duração", GalleryLogic.formatDuration(media.durationMs))
        InfoLine("Álbum", media.bucket.ifBlank { "Sem nome" })
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column(Modifier.padding(top = 8.dp)) {
        Text(label, color = UsagiColors.Silver.copy(alpha = 0.55f), fontSize = 11.sp)
        Text(value, color = UsagiColors.Silver, fontSize = 14.sp)
    }
}

@Composable
private fun ViewerPage(
    media: Media,
    isCurrent: Boolean,
    imageLoader: ImageLoader,
    onZoomed: (Boolean) -> Unit,
    onToggleChrome: () -> Unit,
    onPlaying: (Boolean) -> Unit,
) {
    var playing by remember { mutableStateOf(false) }
    // Saiu desta página: para o vídeo (o player é liberado).
    LaunchedEffect(isCurrent) { if (!isCurrent) playing = false }
    LaunchedEffect(playing, isCurrent) { if (isCurrent) onPlaying(playing) }

    if (media.isVideo && playing) {
        // Vídeo do cofre: descriptografa para a cache antes de tocar.
        val ctx = LocalContext.current
        val playUri by produceState<String?>(if (Vault.isVaultUri(media.uri)) null else media.uri, media.uri) {
            if (value == null) {
                value = withContext(Dispatchers.IO) { runCatching { Vault.get(ctx).plainUri(Vault.nameOf(media.uri)) }.getOrNull() }
            }
        }
        playUri?.let { VideoPlayer(it) }
    } else {
        Box(Modifier.fillMaxSize()) {
            ZoomableImage(media, isCurrent, imageLoader, onZoomed, onToggleChrome)
            if (media.isVideo) {
                val palette = LocalUsagiPalette.current
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(palette.accent.copy(alpha = 0.9f))
                        .clickable { playing = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("▶", color = Color.White, fontSize = 30.sp)
                }
            }
        }
    }
}

@Composable
private fun VideoPlayer(uri: String) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(uri)))
            prepare()
            playWhenReady = true
        }
    }
    // Pausa quando o app vai pro fundo; libera o player ao sair.
    DisposableEffect(player) {
        val lifecycle = (context as? ComponentActivity)?.lifecycle
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) player.pause() }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            player.release()
        }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun ZoomableImage(
    media: Media,
    isCurrent: Boolean,
    imageLoader: ImageLoader,
    onZoomed: (Boolean) -> Unit,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val tap by rememberUpdatedState(onTap)

    fun clamp(o: Offset, s: Float): Offset {
        val mx = (box.width * (s - 1f) / 2f).coerceAtLeast(0f)
        val my = (box.height * (s - 1f) / 2f).coerceAtLeast(0f)
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    // Zoom ao redor do ponto entre os dedos, mais o arrastar.
    fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        val newScale = (scale * zoom).coerceIn(1f, 6f)
        val z = newScale / scale
        val c = centroid - Offset(box.width / 2f, box.height / 2f)
        val next = c - (c - offset) * z + pan
        scale = newScale
        offset = if (newScale <= 1.001f) Offset.Zero else clamp(next, newScale)
    }

    LaunchedEffect(isCurrent) {
        if (!isCurrent) {
            scale = 1f
            offset = Offset.Zero
        }
    }
    val zoomedNow = scale > 1.01f
    LaunchedEffect(zoomedNow, isCurrent) { if (isCurrent) onZoomed(zoomedNow) }

    val request = remember(media.uri) {
        ImageRequest.Builder(context).data(media.coilData(thumb = media.isVideo)).size(2560, 2560).build()
    }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tap() },
                    onDoubleTap = { p ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            transform(p, Offset.Zero, 2.5f)
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectZoomPan(isZoomed = { scale > 1.01f }) { centroid, pan, zoom -> transform(centroid, pan, zoom) }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    ) {
        AsyncImage(
            model = request,
            imageLoader = imageLoader,
            contentDescription = media.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Detector de pinça/arrasto que só "pega" o gesto quando há dois dedos ou a imagem já está ampliada.
 * Com um dedo e sem zoom, o gesto passa para o pager (trocar de foto).
 */
private suspend fun PointerInputScope.detectZoomPan(
    isZoomed: () -> Boolean,
    onChange: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            val canceled = event.changes.any { it.isConsumed }
            if (!canceled) {
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                val centroid = event.calculateCentroid(useCurrent = false)
                val multi = event.changes.count { it.pressed } > 1
                if (multi || isZoomed()) {
                    if (zoom != 1f || pan != Offset.Zero) onChange(centroid, pan, zoom)
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            }
        } while (!canceled && event.changes.any { it.pressed })
    }
}
