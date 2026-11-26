package com.example.medicamentos.reto10.data

/** Precio de un canal de venta: con tope fijado por el Gobierno, sin regular, o sin dato. */
sealed interface Price {
    data class Regulated(val value: Double) : Price
    data object NotRegulated : Price
    data object Missing : Price

    companion object {
        fun parse(raw: String?): Price {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return Missing
            if (text.equals("No regulado", ignoreCase = true)) return NotRegulated
            return text.toDoubleOrNull()?.let(::Regulated) ?: Missing
        }
    }
}

/**
 * Una presentación comercial con precio máximo de venta (dataset nauz-qkjw de MinSalud).
 * El CUM (código único de medicamento) identifica la presentación exacta: expediente-consecutivo.
 */
data class PriceEntry(
    val cum: String,
    val marketId: String,
    /** Mercado relevante: principio activo, forma y vía, p. ej. "AMLODIPINO + LOSARTAN - Sólido - Oral". */
    val market: String,
    val fullName: String,
    val amount: Double?,
    val unit: String,
    val institutional: Price,
    val ipsMargin: Double?,
    val commercial: Price,
    val finalCommercial: Price,
    val circular: String,
    val validFrom: String,
) {
    private val parts = fullName.split(" - ").map { it.trim() }

    /** Nombre comercial, la primera parte del texto ("ARANDA"). */
    val brand: String get() = parts.first()

    /** Laboratorio, la última parte del texto ("FARMA"). */
    val lab: String get() = if (parts.size > 2) parts.last() else ""

    /** Lo que hay entre la marca y el laboratorio: concentración, forma, vía y cantidad. */
    val description: String
        get() = if (parts.size > 2) parts.subList(1, parts.size - 1).joinToString(" · ") else fullName

    /** El precio de referencia para el público: el comercial si está regulado, si no el institucional. */
    val referencePrice: Double?
        get() = (finalCommercial as? Price.Regulated)?.value
            ?: (commercial as? Price.Regulated)?.value
            ?: (institutional as? Price.Regulated)?.value

    /** Precio por mg (o UI, mcg…) para comparar presentaciones de distinto tamaño. */
    val pricePerUnit: Double?
        get() {
            val price = referencePrice ?: return null
            val total = amount?.takeIf { it > 0 } ?: return null
            return price / total
        }

    val expediente: String get() = cum.substringBefore('-')
    val consecutivo: String get() = cum.substringAfter('-', "")
}

/** Ficha del registro sanitario en el INVIMA para un CUM (dataset i7cb-raxc). */
data class InvimaRecord(
    val product: String,
    val holder: String,
    val sanitaryRegistry: String,
    val registryStatus: String,
    val expiresOn: String,
    val packaging: String,
    val cumStatus: String,
    val medicalSample: Boolean,
    val route: String,
    val dosageForm: String,
    val atc: String,
    val atcDescription: String,
    val activeIngredients: List<String>,
    /** Fabricante, importador, etc. con su nombre. */
    val roles: List<Pair<String, String>>,
)
