package com.example.medicamentos.reto10.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.medicamentos.reto10.R
import com.example.medicamentos.reto10.data.PriceEntry
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareScreen(
    onBack: () -> Unit,
    onOpen: (PriceEntry) -> Unit,
    viewModel: CompareViewModel = viewModel(factory = CompareViewModel.Factory),
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_compare)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (val state = entries) {
                Load.Loading -> item { LoadingBox() }
                is Load.Failed -> item { ErrorBox(state.error, onRetry = viewModel::load) }
                is Load.Ready -> {
                    val list = state.value
                    val current = list.firstOrNull { it.cum == viewModel.currentCum }
                    // Varias presentaciones pueden empatar en el precio más bajo; se marcan todas
                    val lowest = list.firstOrNull()?.pricePerUnit
                    item { Summary(list, current) }
                    items(list, key = { it.cum }) { entry ->
                        PriceEntryCard(
                            entry = entry,
                            highlighted = entry.cum == viewModel.currentCum,
                            onClick = { if (entry.cum != viewModel.currentCum) onOpen(entry) },
                            extra = { UnitPrice(entry, cheapest = lowest != null && entry.pricePerUnit == lowest) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Summary(list: List<PriceEntry>, current: PriceEntry?) {
    val unit = current?.unit ?: list.firstOrNull()?.unit.orEmpty()
    val market = current?.market ?: list.firstOrNull()?.market.orEmpty()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.compare_intro, list.size, market, unit),
                style = MaterialTheme.typography.bodyMedium,
            )
            val cheapest = list.firstOrNull()?.pricePerUnit
            val mine = current?.pricePerUnit
            if (cheapest != null && mine != null && mine > 0) {
                val saving = ((1 - cheapest / mine) * 100).roundToInt()
                Text(
                    if (saving > 0) {
                        stringResource(R.string.compare_saving, saving, unit)
                    } else {
                        stringResource(R.string.compare_is_cheapest, unit)
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }
}

@Composable
private fun UnitPrice(entry: PriceEntry, cheapest: Boolean) {
    val perUnit = entry.pricePerUnit ?: return
    Text(
        buildString {
            append(stringResource(R.string.per_unit, formatMoney(perUnit), entry.unit))
            if (cheapest) append(" · ").append(stringResource(R.string.compare_cheapest))
        },
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (cheapest) FontWeight.Bold else FontWeight.Normal,
        color = MaterialTheme.colorScheme.primary,
    )
}
