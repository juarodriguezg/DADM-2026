package com.example.medicamentos.reto10.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.medicamentos.reto10.R
import com.example.medicamentos.reto10.data.InvimaRecord
import com.example.medicamentos.reto10.data.Price
import com.example.medicamentos.reto10.data.PriceEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onCompare: (PriceEntry) -> Unit,
    viewModel: DetailViewModel = viewModel(factory = DetailViewModel.Factory),
) {
    val price by viewModel.price.collectAsStateWithLifecycle()
    val invima by viewModel.invima.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_detail)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (val state = price) {
                Load.Loading -> LoadingBox()
                is Load.Failed -> ErrorBox(state.error, onRetry = viewModel::loadPrice)
                is Load.Ready -> {
                    val entry = state.value
                    if (entry == null) {
                        NotFound(viewModel.cum)
                    } else {
                        Header(entry)
                        PriceCard(entry)
                        PresentationCard(entry)
                        InvimaCard(invima, onRetry = viewModel::retryInvima)
                        Button(onClick = { onCompare(entry) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.compare))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotFound(cum: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.not_found_title, cum), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.not_found_body), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Header(entry: PriceEntry) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(entry.brand, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(entry.description, style = MaterialTheme.typography.bodyLarge)
        if (entry.lab.isNotEmpty()) {
            Text(entry.lab, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PriceCard(entry: PriceEntry) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.max_price), style = MaterialTheme.typography.labelLarge)
            entry.referencePrice?.let {
                Text(formatMoney(it), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            }
            entry.pricePerUnit?.let {
                Text(
                    stringResource(R.string.per_unit, formatMoney(it), entry.unit),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            ChannelRow(
                stringResource(R.string.channel_institutional),
                stringResource(R.string.channel_institutional_desc),
                entry.institutional,
            )
            ChannelRow(
                stringResource(R.string.channel_commercial),
                stringResource(R.string.channel_commercial_desc),
                entry.commercial,
            )
            // Solo unas pocas presentaciones antiguas traen precio al público
            if (entry.finalCommercial != Price.Missing) {
                ChannelRow(
                    stringResource(R.string.channel_final),
                    stringResource(R.string.channel_final_desc),
                    entry.finalCommercial,
                )
            }
            entry.ipsMargin?.takeIf { it > 0 }?.let {
                Text(stringResource(R.string.ips_margin, formatMoney(it)), style = MaterialTheme.typography.bodySmall)
            }
            if (entry.circular.isNotEmpty()) {
                Text(
                    stringResource(R.string.source_circular, entry.circular, formatIsoDate(entry.validFrom)),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun ChannelRow(title: String, description: String, price: Price) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        when (price) {
            is Price.Regulated -> StatusLabel(stringResource(R.string.regulated), ok = true)
            Price.NotRegulated -> StatusLabel(stringResource(R.string.not_regulated), ok = false)
            Price.Missing -> Text("—")
        }
    }
}

@Composable
private fun StatusLabel(text: String, ok: Boolean) {
    val color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Info, contentDescription = null, tint = color)
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
private fun PresentationCard(entry: PriceEntry) {
    SectionCard(stringResource(R.string.section_presentation)) {
        InfoRow(stringResource(R.string.label_cum), entry.cum)
        InfoRow(stringResource(R.string.label_market), entry.market)
        entry.amount?.let { InfoRow(stringResource(R.string.label_amount), "${formatNumber(it)} ${entry.unit}") }
        InfoRow(stringResource(R.string.label_lab), entry.lab)
    }
}

@Composable
private fun InvimaCard(state: Load<InvimaRecord?>, onRetry: () -> Unit) {
    SectionCard(stringResource(R.string.section_invima)) {
        when (state) {
            Load.Loading -> LoadingBox()
            is Load.Failed -> ErrorBox(state.error, onRetry = onRetry)
            is Load.Ready -> {
                val record = state.value
                if (record == null) {
                    Text(stringResource(R.string.invima_missing), style = MaterialTheme.typography.bodyMedium)
                } else {
                    InvimaDetails(record)
                }
            }
        }
    }
}

@Composable
private fun InvimaDetails(record: InvimaRecord) {
    val active = record.registryStatus.equals("Vigente", ignoreCase = true)
    StatusLabel(record.registryStatus.ifEmpty { "—" }, ok = active)
    if (record.medicalSample) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Text(
                stringResource(R.string.medical_sample),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    InfoRow(stringResource(R.string.label_product), record.product)
    InfoRow(stringResource(R.string.label_registry), record.sanitaryRegistry)
    InfoRow(stringResource(R.string.label_expires), formatInvimaDate(record.expiresOn))
    InfoRow(stringResource(R.string.label_packaging), record.packaging)
    InfoRow(stringResource(R.string.label_cum_status), record.cumStatus)
    InfoRow(stringResource(R.string.label_holder), record.holder)
    InfoRow(stringResource(R.string.label_form), record.dosageForm)
    InfoRow(stringResource(R.string.label_route), record.route)
    InfoRow(
        stringResource(R.string.label_atc),
        listOf(record.atc, record.atcDescription).filter { it.isNotEmpty() }.joinToString(" · "),
    )
    InfoRow(stringResource(R.string.label_ingredients), record.activeIngredients.joinToString("\n"))
    record.roles.forEach { (role, name) -> InfoRow(role.lowercase().replaceFirstChar { it.uppercase() }, name) }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}
