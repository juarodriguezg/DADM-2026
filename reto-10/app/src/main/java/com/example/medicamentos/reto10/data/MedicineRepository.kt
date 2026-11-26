package com.example.medicamentos.reto10.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Cómo interpretar el texto de búsqueda. */
enum class SearchMode { NAME, CUM }

/**
 * Consulta dos servicios web de datos.gov.co:
 * - nauz-qkjw: precio máximo de venta de medicamentos por presentación (MinSalud).
 * - i7cb-raxc: código único de medicamentos vigentes (INVIMA), para validar el registro sanitario.
 */
class MedicineRepository(private val client: SocrataClient) {

    /**
     * Busca presentaciones por nombre (marca o principio activo; todas las palabras deben aparecer)
     * o por CUM ("19914262-1" exacto, o solo el expediente "19914262" para ver todas sus presentaciones).
     */
    suspend fun search(
        text: String,
        mode: SearchMode,
        onlyCommercial: Boolean,
        offset: Int,
        limit: Int,
    ): List<PriceEntry> {
        val params = mapOf(
            "\$where" to whereClause(text, mode, onlyCommercial),
            "\$order" to "medicamento ASC, cum ASC",
            "\$limit" to limit.toString(),
            "\$offset" to offset.toString(),
        )
        return client.query(PRICES, params).mapObjects(::parsePrice)
    }

    suspend fun count(text: String, mode: SearchMode, onlyCommercial: Boolean): Int {
        val params = mapOf(
            "\$select" to "count(*) AS total",
            "\$where" to whereClause(text, mode, onlyCommercial),
        )
        return client.query(PRICES, params).optJSONObject(0)?.optString("total")?.toIntOrNull() ?: 0
    }

    suspend fun byCum(cum: String): PriceEntry? {
        val params = mapOf("cum" to cum, "\$limit" to "1")
        return client.query(PRICES, params).mapObjects(::parsePrice).firstOrNull()
    }

    /** Todas las presentaciones del mismo mercado relevante (mismo principio activo, forma y vía). */
    suspend fun sameMarket(marketId: String): List<PriceEntry> {
        val params = mapOf("id_mr" to marketId, "\$limit" to "1000")
        return client.query(PRICES, params).mapObjects(::parsePrice)
    }

    /** null si el CUM no aparece en el INVIMA. */
    suspend fun invima(entry: PriceEntry): InvimaRecord? {
        val params = mapOf(
            "expedientecum" to entry.expediente,
            "consecutivocum" to entry.consecutivo,
            "\$limit" to "50",
        )
        // Cada fila combina un principio activo con un rol (fabricante, importador…). Si no está
        // entre los vigentes se busca en el de otros estados (vencido, cancelado, suspendido…)
        val rows = client.query(INVIMA, params).mapObjects { it }
            .ifEmpty { client.query(INVIMA_OTHER, params).mapObjects { it } }
        val first = rows.firstOrNull() ?: return null
        return InvimaRecord(
            product = first.text("producto"),
            holder = first.text("titular"),
            sanitaryRegistry = first.text("registrosanitario"),
            registryStatus = first.text("estadoregistro"),
            expiresOn = first.text("fechavencimiento"),
            packaging = first.text("descripcioncomercial"),
            cumStatus = first.text("estadocum"),
            medicalSample = first.text("muestramedica").equals("Si", ignoreCase = true),
            route = first.text("viaadministracion"),
            dosageForm = first.text("formafarmaceutica"),
            atc = first.text("atc"),
            atcDescription = first.text("descripcionatc"),
            activeIngredients = rows.map { row ->
                listOf(row.text("principioactivo"), row.text("cantidad"), row.text("unidadmedida"))
                    .filter { it.isNotEmpty() }.joinToString(" ")
            }.filter { it.isNotEmpty() }.distinct(),
            roles = rows.map { it.text("tiporol") to it.text("nombrerol") }
                .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }.distinct(),
        )
    }

    private fun whereClause(text: String, mode: SearchMode, onlyCommercial: Boolean): String {
        val conditions = mutableListOf<String>()
        when (mode) {
            SearchMode.NAME -> normalize(text).split(' ').filter { it.isNotEmpty() }.forEach {
                conditions += "upper(medicamento) like '%${it.escapeSoql()}%'"
            }
            SearchMode.CUM -> {
                val cum = text.filter { it.isDigit() || it == '-' }
                conditions += if ('-' in cum) "cum = '$cum'" else "cum like '$cum-%'"
            }
        }
        if (onlyCommercial) conditions += "upper($COMMERCIAL) != 'NO REGULADO'"
        return conditions.joinToString(" AND ")
    }

    /**
     * Los nombres del dataset van casi siempre sin tilde ("ACIDO", "LOSARTAN"), así que se quitan
     * las del texto escrito para que "ácido" también encuentre resultados.
     */
    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .uppercase(Locale.ROOT)
            .replace(Regex("[^A-Z0-9+./ ]"), " ")
            .trim()

    private fun String.escapeSoql() = replace("'", "''")

    private fun parsePrice(row: JSONObject) = PriceEntry(
        cum = row.text("cum"),
        marketId = row.text("id_mr"),
        market = row.text("mercado_relevante"),
        fullName = row.text("medicamento"),
        amount = row.text("cantidad_por_unidad_de_medida").toDoubleOrNull(),
        unit = row.text("unidad_de_medida"),
        institutional = Price.parse(row.text(INSTITUTIONAL)),
        ipsMargin = row.text("margen_para_ips").toDoubleOrNull(),
        commercial = Price.parse(row.text(COMMERCIAL)),
        finalCommercial = Price.parse(row.text(FINAL_COMMERCIAL)),
        circular = row.text("circular_cnpmdm"),
        validFrom = row.text("fecha_de_inicio_vigencia_precio_maximo_de_venta").substringBefore('T'),
    )

    /** optString devuelve "null" cuando el campo viene como JSON null; el servicio omite los vacíos. */
    private fun JSONObject.text(key: String): String =
        if (isNull(key)) "" else optString(key).trim()

    private fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T): List<T> =
        List(length()) { transform(getJSONObject(it)) }

    private companion object {
        const val PRICES = "nauz-qkjw"
        const val INVIMA = "i7cb-raxc"
        const val INVIMA_OTHER = "spzp-dfuc"
        const val INSTITUTIONAL = "precio_maximo_de_venta_transaccion_primaria_secundaria_y_final_institucional"
        const val COMMERCIAL = "precio_maximo_de_venta_transaccion_primaria_y_secundaria_comercial"
        const val FINAL_COMMERCIAL = "precio_maximo_de_venta_transaccion_final_comercial"
    }
}
