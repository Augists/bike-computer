package com.augists.bikecomputer.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.ui.history.HistoryScreen
import com.augists.bikecomputer.ui.history.RideDetailScreen
import com.augists.bikecomputer.ui.nav.NavigateScreen
import com.augists.bikecomputer.ui.nav.RoutePreviewScreen
import com.augists.bikecomputer.ui.record.RecordScreen
import com.augists.bikecomputer.ui.route.RouteScreen
import com.augists.bikecomputer.ui.settings.SettingsScreen
import com.augists.bikecomputer.ui.stats.StatsScreen
import com.augists.bikecomputer.ui.theme.Bg
import com.augists.bikecomputer.ui.theme.BikeComputerTheme

object Routes {
    const val RECORD = "record"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val ROUTES = "routes"
    const val STATS = "stats"
    const val NAVIGATE = "navigate"
    const val ROUTE_PREVIEW = "route_preview/{routeId}"

    fun routePreview(routeId: String) = "route_preview/$routeId"
    const val RIDE_DETAIL = "ride/{rideId}"

    fun rideDetail(rideId: String) = "ride/$rideId"
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val settingsRepository = remember(context) { SettingsRepository(context) }
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    BikeComputerTheme {
        val navController = rememberNavController()
        Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = Routes.RECORD,
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
            ) {
                composable(Routes.RECORD) {
                    RecordScreen(
                        onOpenHistory = { navController.navigate(Routes.HISTORY) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenRideDetail = { id -> navController.navigate(Routes.rideDetail(id)) },
                        onOpenRoutes = { navController.navigate(Routes.ROUTES) },
                        onOpenNavigate = { navController.navigate(Routes.NAVIGATE) },
                        onOpenRoutePreview = { id -> navController.navigate(Routes.routePreview(id)) },
                    )
                }
                composable(Routes.HISTORY) {
                    HistoryScreen(
                        imperial = settings.imperialUnits,
                        onBack = { navController.popBackStack() },
                        onOpenRide = { id -> navController.navigate(Routes.rideDetail(id)) },
                        onOpenStats = { navController.navigate(Routes.STATS) },
                    )
                }
                composable(Routes.RIDE_DETAIL) { entry ->
                    RideDetailScreen(
                        rideId = entry.arguments?.getString("rideId").orEmpty(),
                        imperial = settings.imperialUnits,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.ROUTES) {
                    RouteScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.STATS) {
                    StatsScreen(
                        imperial = settings.imperialUnits,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(Routes.NAVIGATE) {
                    NavigateScreen(
                        onBack = { navController.popBackStack() },
                        onPlanned = { routeId ->
                            navController.navigate(Routes.routePreview(routeId))
                        },
                    )
                }
                composable(Routes.ROUTE_PREVIEW) { entry ->
                    RoutePreviewScreen(
                        routeId = entry.arguments?.getString("routeId").orEmpty(),
                        onBack = { navController.popBackStack() },
                        onStart = {
                            navController.popBackStack(Routes.RECORD, inclusive = false)
                        },
                    )
                }
            }
        }
    }
}
