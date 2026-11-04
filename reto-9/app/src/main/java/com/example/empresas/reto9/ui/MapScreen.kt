package com.example.empresas.reto9.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.empresas.reto9.R
import com.example.empresas.reto9.data.DeviceLocation
import com.example.empresas.reto9.data.LatLon
import com.example.empresas.reto9.data.MapPreferences
import com.example.empresas.reto9.data.PoiCategory
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    onBack: () -> Unit,
    onOpenCompany: (Long) -> Unit,
    viewModel: MapViewModel = viewModel(factory = MapViewModel.Factory),
) {
    val state = viewModel.state
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    var editingRadius by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) viewModel.useCurrentLocation() else viewModel.onPermissionDenied()
    }
    val locate = {
        if (viewModel.hasLocationPermission()) viewModel.useCurrentLocation()
        else permissionLauncher.launch(DeviceLocation.PERMISSIONS)
    }

    LaunchedEffect(Unit) {
        if (viewModel.consumeAutoLocate()) locate()
    }
    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(resources.getString(it)) }
    }

    // Solo cambian con los datos: elegir un marcador no vuelve a dibujar el mapa
    val pins = remember(state.pois, state.companies, state.showCompanies) {
        val poiPins = state.pois.map { poi ->
            MapPin(poi.name, poi.location, poi.category.color) { viewModel.select(MapSelection.OfPoi(poi)) }
        }
        val companyPins = if (!state.showCompanies) emptyList() else state.companies.mapNotNull { company ->
            company.location?.let { location ->
                MapPin(company.name, location, COMPANY_COLOR) { viewModel.select(MapSelection.OfCompany(company)) }
            }
        }
        // Primero las empresas, para que su nombre tenga prioridad sobre el de los lugares
        companyPins + poiPins
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_map)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { editingRadius = true }) {
                        Icon(Icons.Filled.Settings, stringResource(R.string.configure_radius))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = locate) {
                Icon(Icons.Filled.LocationOn, stringResource(R.string.my_location))
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            AddressSearchField(onSearch = viewModel::searchAddress)
            CategoryFilters(state, viewModel)
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Box(Modifier.fillMaxSize()) {
                OsmMap(state.center, state.radiusKm, pins, Modifier.fillMaxSize())
                MapStatus(state, Modifier.align(Alignment.TopStart).padding(8.dp))
                state.selection?.let { selection ->
                    SelectionCard(
                        selection = selection,
                        center = state.center,
                        onClose = { viewModel.select(null) },
                        onOpenCompany = onOpenCompany,
                        // Deja libres el botón de ubicación y el crédito de OpenStreetMap
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, end = 88.dp, bottom = 32.dp),
                    )
                }
            }
        }
    }

    if (editingRadius) {
        RadiusDialog(
            initialKm = state.radiusKm,
            onConfirm = {
                viewModel.setRadius(it)
                editingRadius = false
            },
            onDismiss = { editingRadius = false },
        )
    }
}

@Composable
private fun AddressSearchField(onSearch: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        placeholder = { Text(stringResource(R.string.map_search_hint)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) IconButton(onClick = { text = "" }) {
                Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.clear_search))
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            focus.clearFocus()
            onSearch(text)
        }),
    )
}

@Composable
private fun CategoryFilters(state: MapUiState, viewModel: MapViewModel) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PoiCategory.entries.forEach { category ->
            ColoredFilterChip(
                label = stringResource(category.label),
                color = category.color,
                selected = category in state.categories,
                onClick = { viewModel.toggleCategory(category) },
            )
        }
        ColoredFilterChip(
            label = stringResource(R.string.companies_filter),
            color = COMPANY_COLOR,
            selected = state.showCompanies,
            onClick = viewModel::toggleCompanies,
        )
    }
}

/** El punto de color sirve también de leyenda de los marcadores. */
@Composable
private fun ColoredFilterChip(label: String, color: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Box(Modifier.size(12.dp).background(Color(color), CircleShape)) },
    )
}

@Composable
private fun MapStatus(state: MapUiState, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(8.dp), tonalElevation = 2.dp, shadowElevation = 2.dp) {
        Text(
            if (state.center == null) stringResource(R.string.map_status_no_center)
            else stringResource(R.string.map_status, state.radiusKm, state.pois.size),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SelectionCard(
    selection: MapSelection,
    center: LatLon?,
    onClose: () -> Unit,
    onOpenCompany: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val name: String
    val kind: String
    val location: LatLon?
    val company = (selection as? MapSelection.OfCompany)?.company
    when (selection) {
        is MapSelection.OfPoi -> {
            name = selection.poi.name
            kind = stringResource(selection.poi.category.label)
            location = selection.poi.location
        }
        is MapSelection.OfCompany -> {
            name = selection.company.name
            kind = stringResource(R.string.company_marker)
            location = selection.company.location
        }
    }
    ElevatedCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(start = 16.dp, top = 12.dp, bottom = 12.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (center != null && location != null) {
                        stringResource(R.string.selection_details, kind, center.distanceMetersTo(location) / 1_000f)
                    } else kind,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (company != null) {
                    if (company.address.isNotBlank()) Text(company.address, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { onOpenCompany(company.id) }) {
                        Text(stringResource(R.string.open_company))
                    }
                }
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Clear, stringResource(R.string.close))
            }
        }
    }
}

@Composable
private fun RadiusDialog(initialKm: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableFloatStateOf(initialKm.toFloat()) }
    val min = MapPreferences.MIN_RADIUS_KM
    val max = MapPreferences.MAX_RADIUS_KM
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.radius_title)) },
        text = {
            Column {
                Text(stringResource(R.string.radius_value, value.roundToInt()), style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    valueRange = min.toFloat()..max.toFloat(),
                    steps = max - min - 1,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.roundToInt()) }) { Text(stringResource(R.string.apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
