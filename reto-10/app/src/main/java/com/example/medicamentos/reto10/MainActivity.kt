package com.example.medicamentos.reto10

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.medicamentos.reto10.ui.CompareScreen
import com.example.medicamentos.reto10.ui.CompareViewModel
import com.example.medicamentos.reto10.ui.DetailScreen
import com.example.medicamentos.reto10.ui.DetailViewModel
import com.example.medicamentos.reto10.ui.SearchScreen
import com.example.medicamentos.reto10.ui.theme.Reto10Theme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Reto10Theme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "search") {
                    composable("search") {
                        SearchScreen(onOpen = { nav.navigate(detailRoute(it.cum)) })
                    }
                    composable("detail/{${DetailViewModel.ARG_CUM}}") { entry ->
                        DetailScreen(
                            onBack = { nav.popIfCurrent(entry) },
                            onCompare = { nav.navigate(compareRoute(it.marketId, it.cum)) },
                        )
                    }
                    composable("compare/{${CompareViewModel.ARG_MARKET}}/{${CompareViewModel.ARG_CUM}}") { entry ->
                        CompareScreen(
                            onBack = { nav.popIfCurrent(entry) },
                            onOpen = { nav.navigate(detailRoute(it.cum)) },
                        )
                    }
                }
            }
        }
    }

    private fun detailRoute(cum: String) = "detail/${Uri.encode(cum)}"

    private fun compareRoute(marketId: String, cum: String) =
        "compare/${Uri.encode(marketId)}/${Uri.encode(cum)}"

    /** Vuelve atrás solo si esa pantalla sigue activa, por si se pulsa dos veces. */
    private fun NavHostController.popIfCurrent(entry: NavBackStackEntry) {
        if (currentBackStackEntry == entry) popBackStack()
    }
}
