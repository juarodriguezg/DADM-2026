package com.example.medicamentos.reto10.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.medicamentos.reto10.MedicamentosApp
import com.example.medicamentos.reto10.data.MedicineRepository
import com.example.medicamentos.reto10.data.PriceEntry
import com.example.medicamentos.reto10.data.SearchMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** Los parámetros que la pantalla envía al servicio web. */
data class SearchParams(
    val text: String = "",
    val mode: SearchMode = SearchMode.NAME,
    val onlyCommercial: Boolean = false,
) {
    /** Evita consultas demasiado amplias: 3 letras para nombres, 4 dígitos para el CUM. */
    val isValid: Boolean
        get() = when (mode) {
            SearchMode.NAME -> text.count { it.isLetterOrDigit() } >= 3
            SearchMode.CUM -> text.count { it.isDigit() } >= 4
        }
}

data class SearchResults(
    val params: SearchParams,
    val items: List<PriceEntry>,
    val total: Int,
    val loadingMore: Boolean = false,
    val moreError: LoadError? = null,
) {
    val canLoadMore: Boolean get() = items.size < total
}

class SearchViewModel(private val repository: MedicineRepository) : ViewModel() {

    private val _params = MutableStateFlow(SearchParams())
    val params: StateFlow<SearchParams> = _params.asStateFlow()

    /** null antes de la primera búsqueda. */
    private val _results = MutableStateFlow<Load<SearchResults>?>(null)
    val results: StateFlow<Load<SearchResults>?> = _results.asStateFlow()

    private var job: Job? = null

    fun onTextChange(value: String) = _params.update { it.copy(text = value) }

    fun onModeChange(mode: SearchMode) {
        if (mode == _params.value.mode) return
        _params.update { it.copy(mode = mode, text = "") }
        job?.cancel()
        _results.value = null
    }

    /** El filtro se aplica al momento si ya hay resultados en pantalla. */
    fun onOnlyCommercialChange(value: Boolean) {
        _params.update { it.copy(onlyCommercial = value) }
        if (_results.value != null) search()
    }

    fun search() {
        val params = _params.value
        if (!params.isValid) return
        job?.cancel()
        _results.value = Load.Loading
        job = viewModelScope.launch {
            _results.value = try {
                // La página y el total se piden a la vez para no esperar dos veces
                coroutineScope {
                    val total = async { repository.count(params.text, params.mode, params.onlyCommercial) }
                    val page = async { fetch(params, offset = 0) }
                    Load.Ready(SearchResults(params, page.await(), total.await()))
                }
            } catch (e: IOException) {
                Load.Failed(e.toLoadError())
            }
        }
    }

    fun loadMore() {
        val current = (_results.value as? Load.Ready)?.value ?: return
        if (current.loadingMore || !current.canLoadMore) return
        _results.value = Load.Ready(current.copy(loadingMore = true, moreError = null))
        job = viewModelScope.launch {
            _results.value = try {
                val next = fetch(current.params, offset = current.items.size)
                // Si el conjunto cambió entre páginas, el total queda corto; se corrige al llegar al final
                val total = if (next.size < PAGE_SIZE) current.items.size + next.size else current.total
                // distinctBy: la lista usa el CUM como clave y no puede repetirse
                val items = (current.items + next).distinctBy { it.cum }
                Load.Ready(current.copy(items = items, total = total, loadingMore = false))
            } catch (e: IOException) {
                Load.Ready(current.copy(loadingMore = false, moreError = e.toLoadError()))
            }
        }
    }

    private suspend fun fetch(params: SearchParams, offset: Int) =
        repository.search(params.text, params.mode, params.onlyCommercial, offset, PAGE_SIZE)

    companion object {
        const val PAGE_SIZE = 40

        val Factory = viewModelFactory {
            initializer { SearchViewModel((this[APPLICATION_KEY] as MedicamentosApp).repository) }
        }
    }
}
