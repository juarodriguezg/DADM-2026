package com.example.empresas.reto9

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.empresas.reto9.ui.CompanyFormScreen
import com.example.empresas.reto9.ui.CompanyFormViewModel
import com.example.empresas.reto9.ui.CompanyListScreen
import com.example.empresas.reto9.ui.MapScreen
import com.example.empresas.reto9.ui.MapViewModel
import com.example.empresas.reto9.ui.theme.Reto9Theme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Reto9Theme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "list") {
                    composable("list") {
                        CompanyListScreen(
                            onAdd = { nav.navigate("form/${CompanyFormViewModel.NEW_COMPANY}") },
                            onOpen = { nav.navigate("form/${it.id}") },
                            onOpenMap = { nav.navigate("map") },
                            onShowOnMap = { nav.navigate("map?${MapViewModel.ARG_COMPANY}=${it.id}") },
                        )
                    }
                    composable(
                        "form/{${CompanyFormViewModel.ARG_ID}}",
                        arguments = listOf(navArgument(CompanyFormViewModel.ARG_ID) { type = NavType.LongType }),
                    ) { entry ->
                        CompanyFormScreen(onDone = { nav.popIfCurrent(entry) })
                    }
                    composable(
                        "map?${MapViewModel.ARG_COMPANY}={${MapViewModel.ARG_COMPANY}}",
                        arguments = listOf(
                            navArgument(MapViewModel.ARG_COMPANY) {
                                type = NavType.LongType
                                defaultValue = MapViewModel.NO_COMPANY
                            },
                        ),
                    ) { entry ->
                        MapScreen(
                            onBack = { nav.popIfCurrent(entry) },
                            onOpenCompany = { nav.navigate("form/$it") },
                        )
                    }
                }
            }
        }
    }

    /** Vuelve atrás solo si esa pantalla sigue activa, por si se pulsa dos veces. */
    private fun NavHostController.popIfCurrent(entry: NavBackStackEntry) {
        if (currentBackStackEntry == entry) popBackStack()
    }
}
