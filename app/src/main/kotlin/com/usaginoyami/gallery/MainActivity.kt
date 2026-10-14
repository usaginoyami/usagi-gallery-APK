package com.usaginoyami.gallery

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import com.usaginoyami.theme.UsagiPalettes
import com.usaginoyami.theme.UsagiTheme

class MainActivity : ComponentActivity(), GalleryActions {

    private val vm: GalleryViewModel by viewModels()
    private var granted by mutableStateOf(false)
    private var pendingDone: (() -> Unit)? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            updateGranted()
        }

    // Lixeira/apagar do sistema: o Android mostra a confirmação e devolve OK ou cancelado.
    private val confirmLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                vm.refresh()
                pendingDone?.invoke()
            }
            pendingDone = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val imageLoader = ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()
        updateGranted()

        setContent {
            var paletteIndex by rememberSaveable { mutableIntStateOf(0) }
            UsagiTheme(palette = UsagiPalettes.all[paletteIndex]) {
                if (granted) {
                    GalleryApp(
                        vm = vm,
                        imageLoader = imageLoader,
                        actions = this@MainActivity,
                        onCyclePalette = { paletteIndex = (paletteIndex + 1) % UsagiPalettes.all.size },
                    )
                } else {
                    PermissionGate(onGrant = ::requestAccess, onSettings = ::openAppSettings)
                }
            }
        }
    }

    // Ao voltar pro app (ou depois de dar a permissão), lê o MediaStore de novo: pode haver fotos novas.
    override fun onResume() {
        super.onResume()
        updateGranted()
        if (granted) vm.refresh()
    }

    private fun mediaPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private fun updateGranted() {
        // Basta uma das duas (no Android 13+ dá para liberar só fotos ou só vídeos).
        granted = mediaPermissions().any {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestAccess() {
        permissionLauncher.launch(mediaPermissions())
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    // ---------- ações pedidas pela interface ----------

    override fun share(items: List<Media>) {
        if (items.isEmpty()) return
        val uris = ArrayList(items.map { Uri.parse(it.uri) })
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = if (items[0].isVideo) "video/*" else "image/*"
                putExtra(Intent.EXTRA_STREAM, uris[0])
                clipData = ClipData.newRawUri(null, uris[0])
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = if (items.all { it.isVideo }) "video/*" else if (items.none { it.isVideo }) "image/*" else "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = ClipData.newRawUri(null, uris[0]).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(Intent.createChooser(intent, "Compartilhar"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Nenhum app para compartilhar", Toast.LENGTH_SHORT).show()
        }
    }

    override fun trash(items: List<Media>, done: () -> Unit) = confirm(done) { MediaRepo.trashRequest(this, items, trash = true) }

    override fun restore(items: List<Media>, done: () -> Unit) = confirm(done) { MediaRepo.trashRequest(this, items, trash = false) }

    override fun deleteForever(items: List<Media>, done: () -> Unit) = confirm(done) { MediaRepo.deleteRequest(this, items) }

    private fun confirm(done: () -> Unit, request: () -> IntentSender) {
        try {
            pendingDone = done
            confirmLauncher.launch(IntentSenderRequest.Builder(request()).build())
        } catch (e: Exception) {
            pendingDone = null
            Toast.makeText(this, "Não foi possível pedir ao Android (${e.javaClass.simpleName})", Toast.LENGTH_LONG).show()
        }
    }
}
