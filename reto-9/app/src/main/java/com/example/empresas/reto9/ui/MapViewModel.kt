package com.example.empresas.reto9.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.empresas.reto9.EmpresasApp
import com.example.empresas.reto9.R
import com.example.empresas.reto9.data.AddressGeocoder
import com.example.empresas.reto9.data.Company
import com.example.empresas.reto9.data.CompanyRepository
import com.example.empresas.reto9.data.DeviceLocation
import com.example.empresas.reto9.data.LatLon
import com.example.empresas.reto9.data.MapPreferences
import com.example.empresas.reto9.data.Poi
import com.example.empresas.reto9.data.PoiCategory
import com.example.empresas.reto9.data.PoiRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** Lo que muestra la tarjeta inferior al tocar un marcador. */
sealed interface MapSelection {
    data class OfPoi(val poi: Poi) : MapSelection
    data class OfCompany(val company: Company) : MapSelection
}

data class MapUiState(
    /** Punto alrededor del cual se buscan lugares; null hasta tener ubicación o dirección. */
    val center: LatLon? = null,
    val radiusKm: Int,
    val categories: Set<PoiCategory>,
    val showCompanies: Boolean,
    val pois: List<Poi> = emptyList(),
    val companies: List<Company> = emptyList(),
    val selection: MapSelection? = null,
    val busy: Boolean = false,
)

class MapViewModel(
    private val repository: CompanyRepository,
    private val poiRepository: PoiRepository,
    private val geocoder: AddressGeocoder,
    private val deviceLocation: DeviceLocation,
    private val preferences: MapPreferences,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val focusCompanyId: Long = savedStateHandle[ARG_COMPANY] ?: NO_COMPANY

    var state by mutableStateOf(
        MapUiState(
            radiusKm = preferences.radiusKm,
            categories = preferences.categories,
            showCompanies = preferences.showCompanies,
        )
    )
        private set

    private val _messages = Channel<Int>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    // Lo ya descargado para el centro y radio actuales: activar un filtro no repite peticiones
    private val fetched = mutableMapOf<PoiCategory, List<Poi>>()
    private var searchJob: Job? = null
    private var locationJob: Job? = null
    private var autoLocatePending = focusCompanyId == NO_COMPANY

    init {
        viewModelScope.launch {
            repository.version.collect {
                // Primero la consulta: copiar antes de suspender pisaría el centro elegido mientras tanto
                val companies = repository.located()
                state = state.copy(companies = companies)
            }
        }
        if (focusCompanyId != NO_COMPANY) viewModelScope.launch {
            val company = repository.getById(focusCompanyId) ?: return@launch
            val location = company.location ?: return@launch
            moveCenter(location)
            state = state.copy(selection = MapSelection.OfCompany(company))
        }
    }

    /** Al abrir el mapa sin empresa elegida se busca la ubicación una sola vez, no al rotar. */
    fun consumeAutoLocate(): Boolean = autoLocatePending.also { autoLocatePending = false }

    fun hasLocationPermission() = deviceLocation.hasPermission()

    fun onPermissionDenied() {
        _messages.trySend(R.string.error_location_permission)
    }

    fun useCurrentLocation() = locate(R.string.error_location_unavailable) { deviceLocation.current() }

    fun searchAddress(address: String) {
        if (address.isBlank()) return
        locate(R.string.error_address_not_found) { geocoder.locate(address.trim()) }
    }

    fun setRadius(km: Int) {
        if (km == state.radiusKm) return
        preferences.radiusKm = km
        state = state.copy(radiusKm = km)
        fetched.clear()
        refreshPois()
    }

    fun toggleCategory(category: PoiCategory) {
        val categories = if (category in state.categories) state.categories - category
        else state.categories + category
        preferences.categories = categories
        state = state.copy(categories = categories)
        refreshPois()
    }

    fun toggleCompanies() {
        val show = !state.showCompanies
        preferences.showCompanies = show
        state = state.copy(showCompanies = show)
    }

    fun select(selection: MapSelection?) {
        state = state.copy(selection = selection)
    }

    private fun locate(@StringRes errorMessage: Int, find: suspend () -> LatLon?) {
        locationJob?.cancel()
        locationJob = viewModelScope.launch {
            state = state.copy(busy = true)
            val location = find()
            if (location != null) {
                moveCenter(location)
            } else {
                _messages.send(errorMessage)
                state = state.copy(busy = searchJob?.isActive == true)
            }
        }
    }

    private fun moveCenter(center: LatLon) {
        state = state.copy(center = center, selection = null)
        fetched.clear()
        refreshPois()
    }

    /** Descarga las categorías que falten, mostrando cada una en cuanto llega. */
    private fun refreshPois() {
        val center = state.center ?: return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            state = state.copy(pois = visiblePois(), busy = true)
            try {
                (state.categories - fetched.keys).forEach { category ->
                    fetched[category] = poiRepository.nearby(center, state.radiusKm, category)
                    state = state.copy(pois = visiblePois())
                }
            } catch (_: IOException) {
                _messages.send(R.string.error_poi_search)
            }
            // Si esta búsqueda se cancela no se llega aquí: el indicador sigue para la que la reemplazó
            state = state.copy(busy = false)
        }
    }

    private fun visiblePois(): List<Poi> {
        val center = state.center ?: return emptyList()
        return state.categories.flatMap { fetched[it].orEmpty() }
            .distinctBy { it.id }
            .sortedBy { center.distanceMetersTo(it.location) }
    }

    companion object {
        const val ARG_COMPANY = "company"
        const val NO_COMPANY = -1L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as EmpresasApp
                MapViewModel(
                    app.repository,
                    app.pois,
                    app.geocoder,
                    app.deviceLocation,
                    app.mapPreferences,
                    createSavedStateHandle(),
                )
            }
        }
    }
}
