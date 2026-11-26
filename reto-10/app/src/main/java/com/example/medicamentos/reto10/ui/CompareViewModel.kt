package com.example.medicamentos.reto10.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.medicamentos.reto10.MedicamentosApp
import com.example.medicamentos.reto10.data.MedicineRepository
import com.example.medicamentos.reto10.data.PriceEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Todas las presentaciones del mismo mercado relevante (mismo principio activo, forma y vía),
 * ordenadas por precio por mg/UI/… para comparar marcas y tamaños de caja.
 */
class CompareViewModel(
    private val repository: MedicineRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val marketId: String = checkNotNull(savedState[ARG_MARKET])
    val currentCum: String = checkNotNull(savedState[ARG_CUM])

    private val _entries = MutableStateFlow<Load<List<PriceEntry>>>(Load.Loading)
    val entries: StateFlow<Load<List<PriceEntry>>> = _entries.asStateFlow()

    init {
        load()
    }

    fun load() {
        _entries.value = Load.Loading
        viewModelScope.launch {
            _entries.value = try {
                val sorted = repository.sameMarket(marketId).sortedWith(
                    compareBy<PriceEntry, Double?>(nullsLast()) { it.pricePerUnit }.thenBy { it.fullName },
                )
                Load.Ready(sorted)
            } catch (e: IOException) {
                Load.Failed(e.toLoadError())
            }
        }
    }

    companion object {
        const val ARG_MARKET = "market"
        const val ARG_CUM = "cum"

        val Factory = viewModelFactory {
            initializer {
                CompareViewModel(
                    (this[APPLICATION_KEY] as MedicamentosApp).repository,
                    createSavedStateHandle(),
                )
            }
        }
    }
}
