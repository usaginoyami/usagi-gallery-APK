package com.usaginoyami.gallery

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.usaginoyami.theme.LocalUsagiPalette
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors
import java.time.ZoneId

/** O que o app pede para o Android fazer (a MainActivity implementa). [done] roda quando o usuário confirma. */
interface GalleryActions {
    fun share(items: List<Media>)
    fun trash(items: List<Media>, done: () -> Unit)
    fun restore(items: List<Media>, done: () -> Unit)
    fun deleteForever(items: List<Media>, done: () -> Unit)
    fun toast(text: String)
    /** Mover (pede confirmação ao Android) ou copiar para o álbum [albumName] ([albumBucketId] = null: álbum novo). */
    fun moveOrCopy(items: List<Media>, albumName: String, albumBucketId: Long?, copy: Boolean, done: () -> Unit)
    /** Cria cópias sem metadados em Pictures/Limpas. */
    fun cleanMetadata(items: List<Media>, done: () -> Unit)
    /** Copia para a pasta privada e apaga os originais (o Android pede confirmação). */
    fun hide(items: List<Media>, done: () -> Unit)
    /** Bloqueia captura de tela e miniatura nos recentes enquanto a pasta privada está aberta. */
    fun setSecure(on: Boolean)
}

/** Lista de ids que o visualizador percorre, e por qual começar. */
data class ViewerRequest(val ids: List<Long>, val startId: Long)

private const val TAB_PHOTOS = 0
private const val TAB_ALBUMS = 1
private const val TAB_FAVS = 2

@Composable
fun GalleryApp(
    vm: GalleryViewModel,
    imageLoader: ImageLoader,
    actions: GalleryActions,
    onCyclePalette: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(TAB_PHOTOS) }
    var albumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showTrash by rememberSaveable { mutableStateOf(false) }
    var showPrivate by rememberSaveable { mutableStateOf(false) }
    var showCleanup by rememberSaveable { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var confirmHide by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<ViewerRequest?>(null) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }

    val items = vm.items
    val favIds = vm.favs.ids
    val byId = remember(items) { items.associateBy { it.id } }
    val albums = remember(items) { GalleryLogic.albums(items) }

    val shown = remember(items, tab, albumId, favIds) {
        when {
            albumId != null -> items.filter { it.bucketId == albumId }
            tab == TAB_FAVS -> items.filter { it.id in favIds }
            else -> items
        }
    }
    val folderMode = vm.byFolder && tab == TAB_PHOTOS && albumId == null
    val rows = remember(shown, folderMode) {
        if (folderMode) FolderLogic.sectionsByFolder(shown) else GalleryLogic.sections(shown, System.currentTimeMillis(), ZoneId.systemDefault())
    }

    // Pasta privada aberta: tela protegida; ao sair, trava.
    DisposableEffect(showPrivate) {
        actions.setSecure(showPrivate)
        onDispose { actions.setSecure(false) }
    }
    // Itens que sumiram (lixeira) saem da seleção.
    val liveSelected = remember(selected, byId) { selected.filter { it in byId }.toSet() }

    BackHandler(enabled = viewer != null) { viewer = null }
    BackHandler(enabled = viewer == null && !showTrash && !showPrivate && !showCleanup && liveSelected.isNotEmpty()) { selected = emptySet() }
    BackHandler(enabled = viewer == null && !showTrash && !showPrivate && !showCleanup && liveSelected.isEmpty() && albumId != null) { albumId = null }

    Box(Modifier.fillMaxSize().background(UsagiColors.Background)) {
        if (showPrivate) {
            if (vm.unlocked) {
                PrivateScreen(vm = vm, imageLoader = imageLoader, actions = actions, onBack = { vm.lock(); showPrivate = false })
            } else {
                PinScreen(vm = vm, onBack = { showPrivate = false })
            }
        } else if (showCleanup) {
            CleanupScreen(vm = vm, imageLoader = imageLoader, actions = actions, onBack = { showCleanup = false })
        } else if (showTrash) {
            TrashScreen(vm = vm, imageLoader = imageLoader, actions = actions, onBack = { showTrash = false })
        } else {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                when {
                    liveSelected.isNotEmpty() -> SelectionBar(
                        count = liveSelected.size,
                        allFav = liveSelected.all { it in favIds },
                        onClose = { selected = emptySet() },
                        onSelectAll = { selected = shown.map { it.id }.toSet() },
                        onFav = {
                            if (liveSelected.all { it in favIds }) vm.favs.removeAll(liveSelected) else vm.favs.addAll(liveSelected)
                            selected = emptySet()
                        },
                        onShare = { actions.share(liveSelected.mapNotNull { byId[it] }) },
                        onTrash = { actions.trash(liveSelected.mapNotNull { byId[it] }) { selected = emptySet() } },
                        onMove = { showMove = true },
                        onHide = {
                            if (vm.hasPin()) confirmHide = true else actions.toast("Primeiro crie o PIN: toque no 🔒 no topo da galeria.")
                        },
                        onClean = {
                            val picked = liveSelected.mapNotNull { byId[it] }
                            actions.cleanMetadata(picked) { selected = emptySet() }
                        },
                    )
                    albumId != null -> BackBar(
                        title = albums.firstOrNull { it.bucketId == albumId }?.name ?: "Álbum",
                        onBack = { albumId = null },
                    )
                    else -> TopBar(trashCount = vm.trashed.size, onTrash = { showTrash = true }, onPalette = onCyclePalette, onPrivate = { showPrivate = true }, onCleanup = { showCleanup = true })
                }
                if (albumId == null && liveSelected.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("FOTOS", "ÁLBUNS", "FAVORITOS").forEachIndexed { i, name ->
                            UsagiChip(if (i == tab) "● $name" else name, { tab = i })
                        }
                        if (tab == TAB_PHOTOS) UsagiChip(if (vm.byFolder) "📁 PASTAS" else "📅 DIAS", { vm.chooseByFolder(!vm.byFolder) })
                    }
                }

                when {
                    !vm.loaded -> Hint("Carregando…")
                    items.isEmpty() -> Hint("Nenhuma foto ou vídeo encontrado neste aparelho.")
                    albumId == null && tab == TAB_ALBUMS -> AlbumsGrid(albums, imageLoader) { albumId = it.bucketId }
                    shown.isEmpty() -> Hint(if (tab == TAB_FAVS) "Toque em ♥ numa foto para ela aparecer aqui." else "Álbum vazio.")
                    else -> MediaGrid(
                        rows = rows,
                        selected = liveSelected,
                        favIds = favIds,
                        imageLoader = imageLoader,
                        onTap = { m ->
                            if (liveSelected.isNotEmpty()) {
                                selected = GalleryLogic.toggle(liveSelected, m.id)
                            } else {
                                viewer = ViewerRequest(shown.map { it.id }, m.id)
                            }
                        },
                        onLong = { m -> selected = GalleryLogic.toggle(liveSelected, m.id) },
                        onHeader = { index ->
                            if (liveSelected.isNotEmpty()) {
                                val day = GalleryLogic.idsOfDay(rows, index)
                                selected = if (liveSelected.containsAll(day)) liveSelected - day else liveSelected + day
                            }
                        },
                    )
                }
            }
        }

        viewer?.let { request ->
            if (!showPrivate) ViewerScreen(
                request = request,
                byId = byId,
                favs = vm.favs,
                imageLoader = imageLoader,
                actions = actions,
                onClose = { viewer = null },
            )
        }
    }

    if (showMove) {
        MoveDialog(
            count = liveSelected.size,
            albums = albums,
            onPick = { name, bucketId, copy ->
                showMove = false
                actions.moveOrCopy(liveSelected.mapNotNull { byId[it] }, name, bucketId, copy) { selected = emptySet() }
            },
            onDismiss = { showMove = false },
        )
    }
    if (confirmHide) {
        ConfirmDialog(
            title = "Mover para a pasta privada?",
            text = "${liveSelected.size} item(ns) serão copiados para dentro do app e os originais apagados da galeria (o Android vai pedir confirmação). " +
                "Desinstalar o app apaga a pasta privada.",
            confirm = "MOVER",
            onConfirm = {
                confirmHide = false
                actions.hide(liveSelected.mapNotNull { byId[it] }) { selected = emptySet() }
            },
            onDismiss = { confirmHide = false },
        )
    }
}

@Composable
private fun TopBar(trashCount: Int, onTrash: () -> Unit, onPalette: () -> Unit, onPrivate: () -> Unit, onCleanup: () -> Unit) {
    val palette = LocalUsagiPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.mascote_usaginoyami),
            contentDescription = null,
            modifier = Modifier.size(34.dp).clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
        Text(
            "Usagi Gallery",
            color = UsagiColors.Silver,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f).padding(start = 10.dp),
        )
        BarButton("🧹", onCleanup)
        BarButton("🔒", onPrivate)
        BarButton("🎨", onPalette)
        BarButton(if (trashCount > 0) "🗑 $trashCount" else "🗑", onTrash, tint = palette.glow)
    }
}

@Composable
fun BackBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        BarButton("←", onBack)
        Text(title, color = UsagiColors.Silver, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    allFav: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onFav: () -> Unit,
    onShare: () -> Unit,
    onTrash: () -> Unit,
    onMove: () -> Unit,
    onHide: () -> Unit,
    onClean: () -> Unit,
) {
    val palette = LocalUsagiPalette.current
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        BarButton("✕", onClose)
        Text(
            if (count == 1) "1 selecionado" else "$count selecionados",
            color = UsagiColors.Silver,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        BarButton("☑", onSelectAll)
        BarButton(if (allFav) "💔" else "♥", onFav, tint = palette.glow)
        BarButton("↗", onShare)
        BarButton("🗑", onTrash, tint = palette.glow)
        Box {
            BarButton("⋮", { menu = true })
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = UsagiColors.Surface) {
                DropdownMenuItem(text = { Text("Mover/Copiar para álbum…", color = UsagiColors.Silver) }, onClick = { menu = false; onMove() })
                DropdownMenuItem(text = { Text("Mover para pasta privada", color = UsagiColors.Silver) }, onClick = { menu = false; onHide() })
                DropdownMenuItem(text = { Text("Remover metadados (cópia limpa)", color = UsagiColors.Silver) }, onClick = { menu = false; onClean() })
            }
        }
    }
}

@Composable
fun BarButton(label: String, onClick: () -> Unit, tint: Color = UsagiColors.Silver) {
    Text(
        label,
        color = tint,
        fontSize = 20.sp,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
fun Hint(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = UsagiColors.Silver.copy(alpha = 0.7f), fontSize = 15.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun AlbumsGrid(albums: List<Album>, imageLoader: ImageLoader, onOpen: (Album) -> Unit) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = navBottom + 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(albums, key = { it.bucketId }) { album ->
            val palette = LocalUsagiPalette.current
            Column(Modifier.clickable { onOpen(album) }) {
                Thumb(
                    media = album.cover,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                )
                Text(album.name, color = UsagiColors.Silver, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                val extra = if (album.videos > 0) " · ${album.videos} 🎞" else ""
                Text("${album.count} itens$extra", color = UsagiColors.Silver.copy(alpha = 0.6f), fontSize = 12.sp)
            }
        }
    }
}

/** Grade de fotos e vídeos com cabeçalho por dia. */
@Composable
fun MediaGrid(
    rows: List<GridRow>,
    selected: Set<Long>,
    favIds: Set<Long>,
    imageLoader: ImageLoader,
    onTap: (Media) -> Unit,
    onLong: (Media) -> Unit,
    onHeader: (Int) -> Unit,
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val selecting = selected.isNotEmpty()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = PaddingValues(bottom = navBottom + 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(
            count = rows.size,
            key = { i ->
                when (val r = rows[i]) {
                    is GridRow.Header -> "h${r.key}"
                    is GridRow.Cell -> "m${r.media.id}"
                }
            },
            span = { i -> if (rows[i] is GridRow.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
            contentType = { i -> if (rows[i] is GridRow.Header) 0 else 1 },
        ) { i ->
            when (val row = rows[i]) {
                is GridRow.Header -> Text(
                    row.label,
                    color = UsagiColors.Silver,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onHeader(i) }
                        .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp),
                )
                is GridRow.Cell -> Cell(
                    media = row.media,
                    selected = row.media.id in selected,
                    selecting = selecting,
                    fav = row.media.id in favIds,
                    imageLoader = imageLoader,
                    onTap = { onTap(row.media) },
                    onLong = { onLong(row.media) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Cell(
    media: Media,
    selected: Boolean,
    selecting: Boolean,
    fav: Boolean,
    imageLoader: ImageLoader,
    onTap: () -> Unit,
    onLong: () -> Unit,
) {
    val palette = LocalUsagiPalette.current
    Box(
        Modifier
            .aspectRatio(1f)
            .background(UsagiColors.Surface)
            .combinedClickable(onClick = onTap, onLongClick = onLong),
    ) {
        Thumb(media, imageLoader, Modifier.fillMaxSize())
        if (selected) {
            Box(Modifier.fillMaxSize().background(palette.accent.copy(alpha = 0.35f)).border(3.dp, palette.glow))
        }
        if (media.isVideo) {
            Text(
                "▶ " + GalleryLogic.formatDuration(media.durationMs),
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
        if (fav) {
            Text("♥", color = palette.glow, fontSize = 15.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp))
        }
        if (selecting) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) palette.accent else Color(0x66000000))
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun Thumb(media: Media, imageLoader: ImageLoader, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val request = remember(media.uri) {
        ImageRequest.Builder(context).data(media.coilData(thumb = true)).size(300).build()
    }
    AsyncImage(
        model = request,
        imageLoader = imageLoader,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

@Composable
fun PermissionGate(onGrant: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(UsagiColors.Background).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.mascote_usaginoyami),
            contentDescription = null,
            modifier = Modifier.height(180.dp).fillMaxWidth(),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.height(16.dp))
        Text("Usagi Gallery", color = UsagiColors.Silver, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Para mostrar suas fotos e vídeos, o app precisa de acesso a eles. Nada sai do aparelho: não existe permissão de internet.",
            color = UsagiColors.Silver.copy(alpha = 0.75f),
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        UsagiChip("PERMITIR ACESSO", onGrant)
        Spacer(Modifier.height(10.dp))
        UsagiChip("ABRIR AJUSTES DO APP", onSettings)
    }
}
