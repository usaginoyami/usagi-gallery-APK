package com.usaginoyami.gallery

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GalleryViewModel(app: Application) : AndroidViewModel(app) {

    val favs = FavStore(app)
    val priv = PrivateStore(app)
    private val prefs = app.getSharedPreferences("usagi_gallery", android.content.Context.MODE_PRIVATE)

    var items by mutableStateOf<List<Media>>(emptyList())
        private set

    var trashed by mutableStateOf<List<Media>>(emptyList())
        private set

    var loaded by mutableStateOf(false)
        private set

    /** Aba Fotos agrupada por pasta (true) ou por dia (false). */
    var byFolder by mutableStateOf(prefs.getBoolean("byFolder", false))
        private set

    fun chooseByFolder(value: Boolean) {
        byFolder = value
        prefs.edit().putBoolean("byFolder", value).apply()
    }

    private var lastGeneration = -1L
    private var refreshing = false

    /** Lê o MediaStore de novo (depois de lixeira/apagar/mover: sempre lê). */
    fun refresh() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val gen = MediaRepo.generation(context)
            val (all, bin) = withContext(Dispatchers.IO) {
                MediaRepo.load(context, trashed = false) to MediaRepo.load(context, trashed = true)
            }
            items = all
            trashed = bin
            loaded = true
            lastGeneration = gen
        }
    }

    /** Ao voltar pro app ou quando o MediaStore avisa: só relê se algo realmente mudou (a galeria grande não é relida à toa). */
    fun refreshIfChanged() {
        if (refreshing) return
        val gen = MediaRepo.generation(getApplication<Application>())
        if (loaded && gen != -1L && gen == lastGeneration) return
        refreshing = true
        refresh()
        // libera o "em andamento" depois de um instante; refresh() em si é idempotente
        viewModelScope.launch {
            kotlinx.coroutines.delay(500)
            refreshing = false
        }
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val reload = Runnable { refreshIfChanged() }
    private val observer = object : android.database.ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            // várias notificações seguidas (ex.: rajada de fotos) viram uma só leitura
            handler.removeCallbacks(reload)
            handler.postDelayed(reload, 1200)
        }
    }

    init {
        val cr = app.contentResolver
        cr.registerContentObserver(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        cr.registerContentObserver(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    override fun onCleared() {
        handler.removeCallbacks(reload)
        getApplication<Application>().contentResolver.unregisterContentObserver(observer)
        super.onCleared()
    }

    // ---------- limpeza: duplicadas ----------

    var dupGroups by mutableStateOf<List<DupGroup>>(emptyList())
        private set
    var scanned by mutableStateOf(false)
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanDone by mutableStateOf(0)
        private set
    var scanTotal by mutableStateOf(0)
        private set
    private var scanJob: kotlinx.coroutines.Job? = null

    /** Compara por hash só os arquivos que já batem em tamanho/dimensões/duração. */
    fun scanDuplicates() {
        if (scanning) return
        val ctx = getApplication<Application>()
        val snapshot = items
        scanning = true
        scanDone = 0
        scanJob = viewModelScope.launch {
            try {
                val cands = CleanupLogic.candidateGroups(snapshot)
                scanTotal = cands.sumOf { it.size }
                val hashes = HashMap<Long, String>()
                withContext(Dispatchers.IO) {
                    for (g in cands) for (m in g) {
                        ensureActive()
                        ContentHash.sha256(ctx, m.uri)?.let { hashes[m.id] = it }
                        scanDone++
                    }
                }
                dupGroups = CleanupLogic.groupsFromHashes(cands, hashes)
                scanned = true
            } finally {
                scanning = false
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanning = false
    }

    // ---------- mover, copiar, limpar metadados ----------

    private fun <T> work(block: () -> T, done: (T) -> Unit) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { block() }
            done(r)
        }
    }

    fun copyItems(list: List<Media>, pathFor: (Media) -> String, done: (BatchResult) -> Unit) {
        val ctx = getApplication<Application>()
        work({ MediaWriter.copyAll(ctx, list, pathFor) }) { refresh(); done(it) }
    }

    fun applyMove(moves: List<Pair<Media, String>>, done: (BatchResult) -> Unit) {
        val ctx = getApplication<Application>()
        work({ MediaWriter.applyMove(ctx, moves) }) { refresh(); done(it) }
    }

    fun cleanItems(list: List<Media>, done: (BatchResult) -> Unit) {
        val ctx = getApplication<Application>()
        work({ MediaWriter.cleanAll(ctx, list) }) { refresh(); done(it) }
    }

    // ---------- pasta privada ----------

    var unlocked by mutableStateOf(false)
        private set

    var privateItems by mutableStateOf<List<Media>>(emptyList())
        private set

    fun hasPin(): Boolean = priv.hasPin()

    fun gate(): GateState = priv.gate()

    fun setPinAndUnlock(pin: String) {
        priv.setPin(pin)
        unlocked = true
        loadPrivate()
    }

    /** Confere o PIN. Devolve (acertou, estado do bloqueio). */
    fun tryUnlock(pin: String): Pair<Boolean, GateState> {
        val r = priv.attempt(pin, System.currentTimeMillis())
        if (r.first) { unlocked = true; loadPrivate() }
        return r
    }

    fun lock() {
        unlocked = false
        privateItems = emptyList()
        priv.clearCache()
    }

    fun loadPrivate() {
        work({ priv.migrateLegacy(); priv.toMedia(priv.load()) }) { privateItems = it }
    }

    /** Copia para a pasta privada. [done] recebe os itens copiados com sucesso (os originais ainda existem). */
    fun hide(list: List<Media>, done: (copied: List<Media>) -> Unit) {
        work({ priv.addAll(list) }) { loadPrivate(); done(it) }
    }

    fun restoreFromPrivate(ids: Set<Long>, done: (BatchResult) -> Unit) {
        work({ priv.restore(ids) }) { loadPrivate(); refresh(); done(it) }
    }

    fun deleteFromPrivate(ids: Set<Long>, done: (Int) -> Unit) {
        work({ priv.delete(ids) }) { loadPrivate(); done(it) }
    }
}
