package com.usaginoyami.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.usaginoyami.theme.LocalUsagiPalette
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors

private const val CLEAN_DUPS = 0
private const val CLEAN_LARGEST = 1

/** Limpeza: acha fotos/vídeos duplicados (mesmo conteúdo) e lista os maiores arquivos. Tudo vai para a lixeira (dá para restaurar). */
@Composable
fun CleanupScreen(vm: GalleryViewModel, imageLoader: ImageLoader, actions: GalleryActions, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(CLEAN_DUPS) }
    var kind by rememberSaveable { mutableStateOf(CleanupLogic.Kind.ALL) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var preselected by remember { mutableStateOf(false) }

    val items = vm.items
    val byId = remember(items) { items.associateBy { it.id } }

    // Grupos de duplicadas só com o que ainda existe (depois de ir para a lixeira o grupo some sozinho).
    val groups = remember(items, vm.dupGroups) {
        vm.dupGroups.mapNotNull { g ->
            val alive = g.items.mapNotNull { byId[it.id] }
            if (alive.size < 2) null else DupGroup(alive, byId[g.keep.id] ?: CleanupLogic.pickKeep(alive))
        }
    }
    val largest = remember(items, kind) { CleanupLogic.largest(items, kind).take(200) }

    // Ao terminar a busca, já marca tudo menos o que fica.
    LaunchedEffect(vm.dupGroups) {
        if (vm.dupGroups.isNotEmpty() && !preselected) {
            selected = CleanupLogic.defaultSelection(groups)
            preselected = true
        }
    }
    val live = remember(selected, byId) { selected.filter { it in byId }.toSet() }
    val liveItems = remember(live, byId) { live.mapNotNull { byId[it] } }

    BackHandler {
        if (vm.scanning) vm.cancelScan() else onBack()
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackBar(title = "Limpeza", onBack = { if (vm.scanning) vm.cancelScan(); onBack() })
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("DUPLICADAS", "MAIORES").forEachIndexed { i, name ->
                UsagiChip(if (i == tab) "● $name" else name, { tab = i; selected = emptySet(); preselected = false })
            }
            if (tab == CLEAN_LARGEST) {
                listOf(CleanupLogic.Kind.ALL to "TODOS", CleanupLogic.Kind.VIDEOS to "VÍDEOS", CleanupLogic.Kind.PHOTOS to "FOTOS").forEach { (k, name) ->
                    UsagiChip(if (k == kind) "● $name" else name, { kind = k })
                }
            }
        }

        Column(Modifier.weight(1f)) {
            if (tab == CLEAN_DUPS) {
                DuplicatesTab(vm, groups, live, imageLoader, onToggle = { m ->
                    if (m.id in live) {
                        selected = live - m.id
                    } else if (CleanupLogic.canSelect(groups, live, m.id)) {
                        selected = live + m.id
                    } else {
                        actions.toast("Sempre fica pelo menos uma cópia de cada grupo.")
                    }
                })
            } else {
                LargestTab(largest, live, imageLoader, onToggle = { m -> selected = GalleryLogic.toggle(live, m.id) })
            }
        }

        if (live.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UsagiChip("🗑 LIXEIRA · ${live.size} · ${GalleryLogic.formatSize(CleanupLogic.totalSize(liveItems))}", {
                    actions.trash(liveItems) { selected = emptySet() }
                })
                UsagiChip("LIMPAR", { selected = emptySet() })
            }
        } else {
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun DuplicatesTab(
    vm: GalleryViewModel,
    groups: List<DupGroup>,
    selected: Set<Long>,
    imageLoader: ImageLoader,
    onToggle: (Media) -> Unit,
) {
    when {
        vm.scanning -> Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Comparando arquivos… ${vm.scanDone} de ${vm.scanTotal}", color = UsagiColors.Silver, fontSize = 15.sp)
            Text(
                "Só arquivos com o mesmo tamanho e dimensões são comparados.",
                color = UsagiColors.Silver.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
            )
            Row(Modifier.padding(top = 16.dp)) { UsagiChip("CANCELAR", { vm.cancelScan() }) }
        }
        !vm.scanned -> Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Procura fotos e vídeos com exatamente o mesmo conteúdo, mesmo com nomes e pastas diferentes. Nada é apagado sem você escolher, e tudo vai para a lixeira.",
                color = UsagiColors.Silver.copy(alpha = 0.8f), fontSize = 14.sp,
            )
            Row(Modifier.padding(top = 16.dp)) { UsagiChip("PROCURAR DUPLICADAS", { vm.scanDuplicates() }) }
        }
        groups.isEmpty() -> Column(Modifier.fillMaxSize()) {
            Hint("Nenhuma duplicada encontrada.")
        }
        else -> {
            val total = groups.sumOf { it.reclaimable }
            LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
                item {
                    Text(
                        "${groups.size} grupo(s) · dá para liberar ${GalleryLogic.formatSize(total)}. O mais antigo de cada grupo fica marcado como MANTER.",
                        color = UsagiColors.Silver.copy(alpha = 0.7f), fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                groups.forEach { g ->
                    item(key = "h${g.keep.id}") {
                        Text(
                            "${g.items.size} cópias · ${GalleryLogic.formatSize(g.keep.size)} cada",
                            color = UsagiColors.Silver, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 2.dp),
                        )
                    }
                    items(g.items, key = { it.id }) { m ->
                        FileRow(m, checked = m.id in selected, badge = if (m.id == g.keep.id) "MANTER" else null, imageLoader = imageLoader, onClick = { onToggle(m) })
                    }
                }
            }
        }
    }
}

@Composable
private fun LargestTab(list: List<Media>, selected: Set<Long>, imageLoader: ImageLoader, onToggle: (Media) -> Unit) {
    if (list.isEmpty()) {
        Hint("Nada por aqui.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            Text(
                "Os ${list.size} maiores · ${GalleryLogic.formatSize(CleanupLogic.totalSize(list))} no total. Toque para marcar.",
                color = UsagiColors.Silver.copy(alpha = 0.7f), fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        items(list, key = { it.id }) { m ->
            FileRow(m, checked = m.id in selected, badge = null, imageLoader = imageLoader, onClick = { onToggle(m) })
        }
    }
}

@Composable
private fun FileRow(m: Media, checked: Boolean, badge: String?, imageLoader: ImageLoader, onClick: () -> Unit) {
    val palette = LocalUsagiPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumb(m, imageLoader, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(UsagiColors.Silver.copy(alpha = 0.1f)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(m.name, color = UsagiColors.Silver, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${m.bucket} · ${GalleryLogic.formatSize(m.size)}" + if (m.isVideo) " · vídeo" else "",
                color = UsagiColors.Silver.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (badge != null) Text(badge, color = palette.glow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Text(if (checked) "☑" else "☐", fontSize = 22.sp, color = if (checked) palette.glow else UsagiColors.Silver.copy(alpha = 0.6f))
    }
}
