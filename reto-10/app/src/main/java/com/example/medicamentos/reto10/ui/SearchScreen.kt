package com.example.medicamentos.reto10.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.medicamentos.reto10.R
import com.example.medicamentos.reto10.data.Price
import com.example.medicamentos.reto10.data.PriceEntry
import com.example.medicamentos.reto10.data.SearchMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onOpen: (PriceEntry) -> Unit,
    viewModel: SearchViewModel = viewModel(factory = SearchViewModel.Factory),
) {
    val params by viewModel.params.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val submit = {
        focus.clearFocus()
        viewModel.search()
    }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.title_search)) }) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                SearchForm(
                    params = params,
                    onTextChange = viewModel::onTextChange,
                    onModeChange = viewModel::onModeChange,
                    onOnlyCommercialChange = viewModel::onOnlyCommercialChange,
                    onSubmit = submit,
                )
            }
            when (val state = results) {
                null -> item { Intro() }
                Load.Loading -> item { LoadingBox() }
                is Load.Failed -> item { ErrorBox(state.error, onRetry = viewModel::search) }
                is Load.Ready -> {
                    val data = state.value
                    if (data.items.isEmpty()) {
                        item { EmptyResults() }
                    } else {
                        item {
                            Text(
                                stringResource(R.string.results_count, data.total),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(data.items, key = { it.cum }) { entry ->
                            PriceEntryCard(entry, onClick = { onOpen(entry) })
                        }
                        if (data.canLoadMore || data.moreError != null) {
                            item { LoadMoreFooter(data, onLoadMore = viewModel::loadMore) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchForm(
    params: SearchParams,
    onTextChange: (String) -> Unit,
    onModeChange: (SearchMode) -> Unit,
    onOnlyCommercialChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
) {
    val byName = params.mode == SearchMode.NAME
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SearchMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = params.mode == mode,
                    onClick = { onModeChange(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, SearchMode.entries.size),
                ) {
                    Text(stringResource(if (mode == SearchMode.NAME) R.string.mode_name else R.string.mode_cum))
                }
            }
        }
        OutlinedTextField(
            value = params.text,
            onValueChange = onTextChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(if (byName) R.string.search_hint_name else R.string.mode_cum)) },
            placeholder = if (byName) null else ({ Text(stringResource(R.string.search_hint_cum)) }),
            supportingText = {
                Text(stringResource(if (byName) R.string.search_support_name else R.string.search_support_cum))
            },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (params.text.isEmpty()) null else ({
                IconButton(onClick = { onTextChange("") }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.clear_search))
                }
            }),
            keyboardOptions = KeyboardOptions(
                // El teclado de teléfono trae el guion que lleva el CUM
                keyboardType = if (byName) KeyboardType.Text else KeyboardType.Phone,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        )
        // Filtro y botón en filas propias: con la letra grande del sistema no caben lado a lado
        FilterChip(
            selected = params.onlyCommercial,
            onClick = { onOnlyCommercialChange(!params.onlyCommercial) },
            label = { Text(stringResource(R.string.filter_commercial)) },
        )
        Button(onClick = onSubmit, enabled = params.isValid, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.search))
        }
    }
}

@Composable
private fun Intro() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.intro_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.intro_body), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun EmptyResults() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.no_results), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.no_results_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun PriceEntryCard(
    entry: PriceEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    extra: (@Composable () -> Unit)? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = if (highlighted) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.brand, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    entry.description,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(entry.lab, "CUM ${entry.cum}").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (entry.commercial == Price.NotRegulated) {
                    Text(
                        stringResource(R.string.institutional_only),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                extra?.invoke()
            }
            entry.referencePrice?.let {
                Text(formatMoney(it), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LoadMoreFooter(data: SearchResults, onLoadMore: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        when {
            data.loadingMore -> CircularProgressIndicator(Modifier.size(32.dp))
            data.moreError != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(data.moreError.message(), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = onLoadMore) { Text(stringResource(R.string.retry)) }
            }
            else -> OutlinedButton(onClick = onLoadMore) { Text(stringResource(R.string.load_more)) }
        }
    }
}
