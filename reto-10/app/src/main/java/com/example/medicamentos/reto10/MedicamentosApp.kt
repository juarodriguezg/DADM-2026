package com.example.medicamentos.reto10

import android.app.Application
import com.example.medicamentos.reto10.data.MedicineRepository
import com.example.medicamentos.reto10.data.SocrataClient

/** Un único repositorio para toda la app. */
class MedicamentosApp : Application() {
    val repository by lazy { MedicineRepository(SocrataClient(USER_AGENT)) }

    private companion object {
        const val USER_AGENT = "PreciosMedicamentos-Reto10/1.0 (curso DADM; Android)"
    }
}
