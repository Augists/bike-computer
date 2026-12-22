package com.augists.bikecomputer.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.augists.bikecomputer.core.data.AppDatabase
import com.augists.bikecomputer.core.prefs.AppSettings
import com.augists.bikecomputer.core.prefs.SettingsRepository
import com.augists.bikecomputer.core.route.RouteImportResult
import com.augists.bikecomputer.core.route.RouteImporter
import com.augists.bikecomputer.ui.history.HistoryScreen
import com.augists.bikecomputer.ui.history.RideDetailScreen
import com.augists.bikecomputer.ui.nav.NavigateScreen
import com.augists.bikecomputer.ui.nav.RoutePreviewScreen
import com.augists.bikecomputer.ui.record.RecordScreen
import com.augists.bikecomputer.ui.route.RouteScreen
import com.augists.bikecomputer.ui.settings.SettingsScreen
import com.augists.bikecomputer.ui.stats.StatsScreen
import com.augists.bikecomputer.ui.theme.BikeComputerTheme
import com.augists.bikecomputer.ui.theme.BikeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
fun AppRoot(
    incomingGpxUri: Uri? = null,
    onConsumeIncomingGpx: () -> Unit = {},
) {
    val context = LocalContext.current
    val settingsRepository = remember(context) { SettingsRepository(context) }
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val view = LocalView.current

    BikeComputerTheme(nightMode = settings.nightMode) {
        val bgArgb = BikeTheme.colors.bg.toArgb()
        SideEffect {
            val activity = view.context as? ComponentActivity ?: return@SideEffect
            val barStyle = if (settings.nightMode) {
                SystemBarStyle.dark(bgArgb)
            } else {
                SystemBarStyle.light(bgArgb, bgArgb)
            }
            activity.enableEdgeToEdge(
                statusBarStyle = barStyle,
                navigationBarStyle = barStyle,
            )
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !settings.nightMode
            controller.isAppearanceLightNavigationBars = !settings.nightMode
        }
        val navController = rememberNavController()

        // 接收来自微信 / 文件管理器的外部 GPX 打开意图：自动导入、设为跟随并直达路线预览页
        LaunchedEffect(incomingGpxUri) {
            val uri = incomingGpxUri ?: return@LaunchedEffect
            onConsumeIncomingGpx()
            val dao = AppDatabase.get(context).rideDao()
            val result = RouteImporter.importFromUri(context, dao, uri)
            when (result) {
                is RouteImportResult.Success -> {
                    withContext(Dispatchers.IO) {
                        dao.clearActiveRoute()
                        dao.setActiveRoute(result.id)
                    }
                    Toast.makeText(context, "已导入路线「${result.name}」并设为跟随", Toast.LENGTH_SHORT).show()
                    navController.navigate(Routes.routePreview(result.id))
                }
                is RouteImportResult.Failure -> {
                    Toast.makeText(context, "无法导入 GPX：${result.reason}", Toast.LENGTH_LONG).show()
                }
            }
        }
        val animatedBg by animateColorAsState(
            targetValue = BikeTheme.colors.bg,
            animationSpec = tween(durationMillis = 200),
            label = "root_bg",
        )
        Surface(color = animatedBg, modifier = Modifier.fillMaxSize()) {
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
                    RouteScreen(
                        imperial = settings.imperialUnits,
                        onBack = { navController.popBackStack() },
                        onPreviewRoute = { id -> navController.navigate(Routes.routePreview(id)) },
                    )
                }
                composable(Routes.STATS) {
                    StatsScreen(
                        imperial = settings.imperialUnits,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(Routes.NAVIGATE) {
                    NavigateScreen(
                        imperial = settings.imperialUnits,
                        onBack = { navController.popBackStack() },
                        onPlanned = { routeId ->
                            navController.navigate(Routes.routePreview(routeId))
                        },
                    )
                }
                composable(Routes.ROUTE_PREVIEW) { entry ->
                    RoutePreviewScreen(
                        routeId = entry.arguments?.getString("routeId").orEmpty(),
                        imperial = settings.imperialUnits,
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
