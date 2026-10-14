package com.usaginoyami.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors
import java.time.ZoneId

/** Lixeira do sistema: restaurar ou apagar de vez. O Android apaga sozinho depois de 30 dias. */
@Composable
fun TrashScreen(vm: GalleryViewModel, imageLoader: ImageLoader, actions: GalleryActions, onBack: () -> Unit) {
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val trashed = vm.trashed
    val byId = remember(trashed) { trashed.associateBy { it.id } }
    val live = remember(selected, byId) { selected.filter { it in byId }.toSet() }
    val rows = remember(trashed) { GalleryLogic.sections(trashed, System.currentTimeMillis(), ZoneId.systemDefault()) }

    BackHandler {
        if (live.isNotEmpty()) selected = emptySet() else onBack()
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackBar(
            title = if (live.isEmpty()) "Lixeira" else if (live.size == 1) "1 selecionado" else "${live.size} selecionados",
            onBack = { if (live.isNotEmpty()) selected = emptySet() else onBack() },
            trailing = { BarButton("☑", { selected = trashed.map { it.id }.toSet() }) },
        )
        Text(
            "Itens apagados ficam aqui por 30 dias e depois o Android remove de vez.",
            color = UsagiColors.Silver.copy(alpha = 0.6f),
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (trashed.isEmpty()) {
            Hint("A lixeira está vazia.")
        } else {
            Column(Modifier.weight(1f)) {
                MediaGrid(
                    rows = rows,
                    selected = live,
                    favIds = emptySet(),
                    imageLoader = imageLoader,
                    onTap = { m -> selected = GalleryLogic.toggle(live, m.id) },
                    onLong = { m -> selected = GalleryLogic.toggle(live, m.id) },
                    onHeader = { index ->
                        val day = GalleryLogic.idsOfDay(rows, index)
                        selected = if (live.containsAll(day)) live - day else live + day
                    },
                )
            }
            if (live.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    UsagiChip("RESTAURAR", { actions.restore(live.mapNotNull { byId[it] }) { selected = emptySet() } })
                    UsagiChip("APAGAR DE VEZ", { actions.deleteForever(live.mapNotNull { byId[it] }) { selected = emptySet() } })
                }
            }
        }
    }
}
