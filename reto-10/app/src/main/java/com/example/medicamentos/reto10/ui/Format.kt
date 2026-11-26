package com.example.medicamentos.reto10.ui

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale

/** Estado de una carga desde el servicio web. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Failed(val error: LoadError) : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

enum class LoadError { OFFLINE, TIMEOUT, SERVICE }

fun IOException.toLoadError() = when (this) {
    is UnknownHostException -> LoadError.OFFLINE
    is SocketTimeoutException -> LoadError.TIMEOUT
    else -> LoadError.SERVICE
}

private val COLOMBIA = Locale.Builder().setLanguage("es").setRegion("CO").build()

/** "$ 118.300" o "$ 1.259.292,5"; con decimales solo si los tiene. */
fun formatMoney(value: Double): String {
    val decimals = when {
        value >= 100 -> 1
        value >= 1 -> 2
        else -> 4 // precio por mg de presentaciones grandes, p. ej. $ 0,0213
    }
    return "$ " + formatNumber(value, decimals)
}

/** 3000.0 → "3.000"; 6.944 → "6,944". */
fun formatNumber(value: Double, maxDecimals: Int = 3): String =
    NumberFormat.getNumberInstance(COLOMBIA).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = maxDecimals
    }.format(value)

/** "2026-08-19" → "19 ago 2026". */
fun formatIsoDate(iso: String): String = reformat(iso, "yyyy-MM-dd")

/**
 * Las fechas del INVIMA vienen como "05/22/2007" (mes/día/año). Algunos registros traen
 * "01/01/3000" como marcador en lugar de una fecha real; esos se devuelven vacíos.
 */
fun formatInvimaDate(text: String): String =
    if ((text.substringAfterLast('/').toIntOrNull() ?: 0) >= 2900) "" else reformat(text, "MM/dd/yyyy")

private fun reformat(text: String, pattern: String): String = try {
    val date = SimpleDateFormat(pattern, Locale.ROOT).apply { isLenient = false }.parse(text)
    if (date == null) text else SimpleDateFormat("d MMM yyyy", COLOMBIA).format(date)
} catch (_: java.text.ParseException) {
    text
}
