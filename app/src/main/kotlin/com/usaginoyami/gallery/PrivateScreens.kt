package com.usaginoyami.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.usaginoyami.theme.LocalUsagiPalette
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors
import com.usaginoyami.theme.UsagiKey
import java.time.ZoneId
import kotlinx.coroutines.delay

/** Criar o PIN (digita e confirma) ou destravar a pasta privada. */
@Composable
fun PinScreen(vm: GalleryViewModel, onBack: () -> Unit) {
    val palette = LocalUsagiPalette.current
    val setup = remember { !vm.hasPin() }
    var pin by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    var gate by remember { mutableStateOf(vm.gate()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val wait = PinGate.remainingMs(gate, now)
    val locked = !setup && wait > 0

    BackHandler(onBack = onBack)

    fun submit() {
        if (!Pin.isValid(pin)) { error = "Use de ${Pin.MIN} a ${Pin.MAX} números."; return }
        if (setup) {
            val f = first
            when {
                f == null -> { first = pin; pin = ""; error = "" }
                f == pin -> vm.setPinAndUnlock(pin)
                else -> { first = null; pin = ""; error = "Os PINs não batem. Comece de novo." }
            }
        } else {
            val (ok, g) = vm.tryUnlock(pin)
            gate = g
            pin = ""
            error = when {
                ok -> ""
                PinGate.remainingMs(g, System.currentTimeMillis()) > 0 -> ""
                else -> "PIN errado. Mais ${PinGate.triesLeft(g)} tentativa(s) antes de travar."
            }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth()) { BarButton("←", onBack) }
        Spacer(Modifier.height(12.dp))
        Text("🔒", fontSize = 44.sp)
        Text(
            when {
                !setup -> "Pasta privada"
                first == null -> "Crie um PIN"
                else -> "Confirme o PIN"
            },
            color = UsagiColors.Silver, fontSize = 22.sp, fontWeight = FontWeight.Bold,
        )
        if (setup && first == null) {
            Text(
                "De ${Pin.MIN} a ${Pin.MAX} números. Se esquecer, não há como recuperar: só apagando os dados do app (e os arquivos junto).",
                color = UsagiColors.Silver.copy(alpha = 0.65f), fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(22.dp))
        Text(
            if (pin.isEmpty()) "· · · ·" else "●".repeat(pin.length).toCharArray().joinToString(" "),
            color = palette.glow, fontSize = 26.sp, letterSpacing = 2.sp,
        )
        Text(
            if (locked) "Muitas tentativas. Aguarde ${wait / 1000 + 1} s." else error,
            color = UsagiColors.Silver.copy(alpha = 0.8f), fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp).height(36.dp),
        )
        Spacer(Modifier.height(8.dp))
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK"))
        for (row in rows) {
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (k in row) {
                    UsagiKey(
                        label = k,
                        filled = k == "OK",
                        modifier = Modifier.weight(1f).height(62.dp),
                        onClick = {
                            if (!locked) when (k) {
                                "⌫" -> pin = pin.dropLast(1)
                                "OK" -> submit()
                                else -> if (pin.length < Pin.MAX) pin += k
                            }
                        },
                    )
                }
            }
        }
    }
}

/** A pasta privada aberta: grade, visualizador, devolver à galeria e apagar. */
@Composable
fun PrivateScreen(vm: GalleryViewModel, imageLoader: ImageLoader, actions: GalleryActions, onBack: () -> Unit) {
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var viewer by remember { mutableStateOf<ViewerRequest?>(null) }
    var confirmDelete by remember { mutableStateOf<Set<Long>?>(null) }
    val items = vm.privateItems
    val byId = remember(items) { items.associateBy { it.id } }
    val live = remember(selected, byId) { selected.filter { it in byId }.toSet() }
    val rows = remember(items) { GalleryLogic.sections(items, System.currentTimeMillis(), ZoneId.systemDefault()) }

    BackHandler(enabled = viewer != null) { viewer = null }
    BackHandler(enabled = viewer == null) { if (live.isNotEmpty()) selected = emptySet() else onBack() }

    fun restoreIds(ids: Set<Long>) = vm.restoreFromPrivate(ids) { r ->
        selected = emptySet()
        actions.toast(
            if (r.failed == 0) "${r.ok} devolvida(s) para a galeria (Restaurados)." else "${r.ok} devolvida(s), ${r.failed} falharam.",
        )
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            BackBar(
                title = if (live.isEmpty()) "🔒 Pasta privada" else "${live.size} selecionado(s)",
                onBack = { if (live.isNotEmpty()) selected = emptySet() else onBack() },
                trailing = {
                    if (live.isEmpty()) BarButton("🔓", { vm.lock(); onBack() }) else BarButton("☑", { selected = items.map { it.id }.toSet() })
                },
            )
            Text(
                "Só este app enxerga estes arquivos. Desinstalar o app apaga tudo: devolva à galeria antes.",
                color = UsagiColors.Silver.copy(alpha = 0.6f), fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            if (items.isEmpty()) {
                Hint("Vazia. Na galeria, selecione fotos e use ⋮ → Mover para pasta privada.")
            } else {
                Column(Modifier.weight(1f)) {
                    MediaGrid(
                        rows = rows, selected = live, favIds = emptySet(), imageLoader = imageLoader,
                        onTap = { m -> if (live.isNotEmpty()) selected = GalleryLogic.toggle(live, m.id) else viewer = ViewerRequest(items.map { it.id }, m.id) },
                        onLong = { m -> selected = GalleryLogic.toggle(live, m.id) },
                        onHeader = { index ->
                            val day = GalleryLogic.idsOfDay(rows, index)
                            selected = if (live.containsAll(day)) live - day else live + day
                        },
                    )
                }
                if (live.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        UsagiChip("↩ DEVOLVER À GALERIA", { restoreIds(live) })
                        UsagiChip("APAGAR", { confirmDelete = live })
                    }
                }
            }
        }

        viewer?.let { request ->
            ViewerScreen(
                request = request, byId = byId, favs = vm.favs, imageLoader = imageLoader, actions = actions,
                onClose = { viewer = null },
                privateMode = object : PrivateViewerActions {
                    override fun restore(media: Media) = restoreIds(setOf(media.id))
                    override fun delete(media: Media) { confirmDelete = setOf(media.id) }
                },
            )
        }
    }

    confirmDelete?.let { ids ->
        ConfirmDialog(
            title = "Apagar de vez?",
            text = "${ids.size} arquivo(s) da pasta privada serão apagados e não dá para recuperar.",
            confirm = "APAGAR",
            onConfirm = { vm.deleteFromPrivate(ids) { selected = emptySet() }; confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
}
