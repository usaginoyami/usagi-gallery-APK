package com.usaginoyami.gallery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usaginoyami.theme.LocalUsagiPalette
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UsagiColors.Surface,
        title = { Text(title, color = UsagiColors.Silver, fontWeight = FontWeight.Bold) },
        text = { Text(text, color = UsagiColors.Silver.copy(alpha = 0.85f), fontSize = 14.sp) },
        confirmButton = { UsagiChip(confirm, onConfirm) },
        dismissButton = { UsagiChip("CANCELAR", onDismiss) },
    )
}

/** Escolher o álbum de destino (existente ou novo) e se é mover ou copiar. */
@Composable
fun MoveDialog(
    count: Int,
    albums: List<Album>,
    onPick: (name: String, bucketId: Long?, copy: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalUsagiPalette.current
    var copy by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val clean = FolderLogic.cleanAlbumName(newName)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UsagiColors.Surface,
        title = { Text(if (copy) "Copiar $count para…" else "Mover $count para…", color = UsagiColors.Silver, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UsagiChip(if (!copy) "● MOVER" else "MOVER", { copy = false })
                    UsagiChip(if (copy) "● COPIAR" else "COPIAR", { copy = true })
                }
                Row(
                    Modifier.fillMaxWidth().border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicTextField(
                        value = newName,
                        onValueChange = { newName = it.take(60) },
                        singleLine = true,
                        textStyle = TextStyle(color = UsagiColors.Silver, fontSize = 15.sp),
                        cursorBrush = SolidColor(palette.glow),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Box {
                                if (newName.isEmpty()) Text("＋ Novo álbum…", color = UsagiColors.Silver.copy(alpha = 0.5f), fontSize = 15.sp)
                                inner()
                            }
                        },
                    )
                    if (clean.isNotEmpty()) UsagiChip("CRIAR", { onPick(clean, null, copy) })
                }
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(albums, key = { it.bucketId }) { a ->
                        Text(
                            "${a.name} · ${a.count}",
                            color = UsagiColors.Silver, fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth().clickable { onPick(a.name, a.bucketId, copy) }.padding(vertical = 11.dp, horizontal = 4.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { UsagiChip("CANCELAR", onDismiss) },
    )
}
