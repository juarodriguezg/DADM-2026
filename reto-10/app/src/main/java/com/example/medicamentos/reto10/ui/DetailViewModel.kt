package com.example.medicamentos.reto10.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.medicamentos.reto10.MedicamentosApp
import com.example.medicamentos.reto10.data.InvimaRecord
import com.example.medicamentos.reto10.data.MedicineRepository
import com.example.medicamentos.reto10.data.PriceEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Ficha de una presentación por su CUM. Se vuelve a consultar el precio en vez de recibirlo de la
 * lista, así la misma pantalla sirve cuando el CUM llegue por otro lado (p. ej. un escáner).
 */
class DetailViewModel(
    private val repository: MedicineRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    val cum: String = checkNotNull(savedState[ARG_CUM])

    /** Ready(null) si el CUM no tiene precio regulado. */
    private val _price = MutableStateFlow<Load<PriceEntry?>>(Load.Loading)
    val price: StateFlow<Load<PriceEntry?>> = _price.asStateFlow()

    /** Ready(null) si el INVIMA no tiene ese CUM. */
    private val _invima = MutableStateFlow<Load<InvimaRecord?>>(Load.Loading)
    val invima: StateFlow<Load<InvimaRecord?>> = _invima.asStateFlow()

    init {
        loadPrice()
    }

    fun loadPrice() {
        _price.value = Load.Loading
        viewModelScope.launch {
            try {
                val entry = repository.byCum(cum)
                _price.value = Load.Ready(entry)
                if (entry != null) loadInvima(entry)
            } catch (e: IOException) {
                _price.value = Load.Failed(e.toLoadError())
            }
        }
    }

    fun retryInvima() {
        val entry = (_price.value as? Load.Ready)?.value ?: return
        viewModelScope.launch { loadInvima(entry) }
    }

    private suspend fun loadInvima(entry: PriceEntry) {
        _invima.value = Load.Loading
        _invima.value = try {
            Load.Ready(repository.invima(entry))
        } catch (e: IOException) {
            Load.Failed(e.toLoadError())
        }
    }

    companion object {
        const val ARG_CUM = "cum"

        val Factory = viewModelFactory {
            initializer {
                DetailViewModel(
                    (this[APPLICATION_KEY] as MedicamentosApp).repository,
                    createSavedStateHandle(),
                )
            }
        }
    }
}
