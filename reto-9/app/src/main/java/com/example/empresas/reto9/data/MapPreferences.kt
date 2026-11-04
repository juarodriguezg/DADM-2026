package com.example.empresas.reto9.data

import android.content.Context
import androidx.core.content.edit

/** Preferencias del mapa guardadas con SharedPreferences. */
class MapPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    var radiusKm: Int
        get() = prefs.getInt(KEY_RADIUS, DEFAULT_RADIUS_KM).coerceIn(MIN_RADIUS_KM, MAX_RADIUS_KM)
        set(value) = prefs.edit { putInt(KEY_RADIUS, value) }

    var categories: Set<PoiCategory>
        get() = prefs.getStringSet(KEY_CATEGORIES, null)
            ?.let { names -> PoiCategory.entries.filter { it.name in names }.toSet() }
            ?: DEFAULT_CATEGORIES
        set(value) = prefs.edit { putStringSet(KEY_CATEGORIES, value.map { it.name }.toSet()) }

    var showCompanies: Boolean
        get() = prefs.getBoolean(KEY_SHOW_COMPANIES, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_COMPANIES, value) }

    companion object {
        const val MIN_RADIUS_KM = 1
        const val MAX_RADIUS_KM = 20
        private const val DEFAULT_RADIUS_KM = 2
        private val DEFAULT_CATEGORIES = setOf(PoiCategory.HOSPITAL, PoiCategory.TOURISM)

        private const val FILE_NAME = "map_preferences"
        private const val KEY_RADIUS = "radius_km"
        private const val KEY_CATEGORIES = "categories"
        private const val KEY_SHOW_COMPANIES = "show_companies"
    }
}
