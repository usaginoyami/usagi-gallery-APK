package com.usaginoyami.gallery

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GalleryViewModel(app: Application) : AndroidViewModel(app) {

    val favs = FavStore(app)

    var items by mutableStateOf<List<Media>>(emptyList())
        private set

    var trashed by mutableStateOf<List<Media>>(emptyList())
        private set

    var loaded by mutableStateOf(false)
        private set

    /** Lê o MediaStore de novo (ao abrir o app, ao voltar pra ele e depois de lixeira/apagar). */
    fun refresh() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val (all, bin) = withContext(Dispatchers.IO) {
                MediaRepo.load(context, trashed = false) to MediaRepo.load(context, trashed = true)
            }
            items = all
            trashed = bin
            loaded = true
        }
    }
}
