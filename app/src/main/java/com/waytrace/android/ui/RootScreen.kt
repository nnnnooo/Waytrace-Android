package com.waytrace.android.ui

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.waytrace.android.data.PlaceEntry

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    TabItem("today", "今天", Icons.Filled.Today),
    TabItem("places", "足迹", Icons.Filled.Place),
    TabItem("regions", "省市县", Icons.Filled.Map),
    TabItem("trips", "旅程", Icons.Filled.Luggage),
    TabItem("stats", "统计", Icons.Filled.BarChart)
)

@Composable
fun RootScreen() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = tabs.any { it.route == currentRoute }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { navController.switchTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "today",
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            composable("today") {
                TodayScreen(
                    onOpenMap = { day -> navController.navigate("map/$day") },
                    onOpenStay = { stayId -> navController.navigate("stay/$stayId") },
                    onOpenSettings = { navController.navigate("settings") }
                )
            }

            composable("places") {
                WorldScreen(
                    onOpenCountry = { code -> navController.navigate("country/${Uri.encode(code)}") },
                    onOpenCity = { name -> navController.navigate("city/${Uri.encode(name)}") },
                    onOpenProvince = { name -> navController.navigate("province/${Uri.encode(name)}") },
                    onOpenPlaces = { navController.navigate("placesManage") },
                    onOpenPassport = { navController.navigate("passport") },
                    onOpenMustSee = { navController.navigate("mustsee") },
                    onOpenBlindBox = { navController.navigate("blindbox") },
                    onOpenWorldMap = { navController.navigate("worldMap") },
                    onOpenPhotoImport = { navController.navigate("photoImport") },
                    onOpenSettings = { navController.navigate("settings") }
                )
            }

            composable("passport") {
                PassportScreen(
                    onBack = { navController.popBackStack() },
                    onOpenVisaWallet = { navController.navigate("visaWallet") }
                )
            }

            composable("visaWallet") {
                VisaWalletScreen(onBack = { navController.popBackStack() })
            }

            composable("mustsee") {
                MustSeeScreen(onBack = { navController.popBackStack() })
            }

            composable("blindbox") {
                BlindBoxScreen(onBack = { navController.popBackStack() })
            }

            composable("worldMap") {
                WorldMapScreen(onBack = { navController.popBackStack() })
            }

            composable("photoImport") {
                PhotoImportScreen(onBack = { navController.popBackStack() })
            }

            composable("placesManage") {
                PlacesManagementScreen(
                    onBack = { navController.popBackStack() },
                    // 只传 id：整对象放 remember 会在旋转屏幕后丢失
                    onOpenEditor = { entry -> navController.navigate("placeEditor/${Uri.encode(entry.id)}") }
                )
            }

            composable("placeEditor/{entryId}") { backStackEntry ->
                val id = backStackEntry.arguments?.getString("entryId")
                // 按 id 在后台重建数据源，避免主线程扫全库，同时保留配置变化后的恢复能力
                var loaded by remember(id) { mutableStateOf(false) }
                var entry by remember(id) { mutableStateOf<PlaceEntry?>(null) }
                androidx.compose.runtime.LaunchedEffect(id) {
                    entry = if (id == null) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.waytrace.android.data.PlaceIndex
                            .build(com.waytrace.android.data.Store.allRules(), com.waytrace.android.data.Store.allStays())
                            .firstOrNull { it.id == id }
                    }
                    loaded = true
                }
                if (!loaded) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize())
                } else if (entry == null) {
                    androidx.compose.runtime.LaunchedEffect(Unit) { navController.popBackStack() }
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize())
                } else {
                    PlaceRuleEditorScreen(
                        entry = entry!!,
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            composable("regions") {
                ChinaRegionsScreen(onOpenFullScreen = { navController.navigate("regionsFull") })
            }

            composable("regionsFull") {
                ChinaRegionsScreen(onOpenFullScreen = { navController.popBackStack() })
            }

            composable("country/{code}") { entry ->
                val code = Uri.decode(entry.arguments?.getString("code") ?: "")
                CountryDetailScreen(
                    countryCode = code,
                    onBack = { navController.popBackStack() },
                    onOpenStay = { stayId -> navController.navigate("stay/$stayId") }
                )
            }

            composable("province/{name}") { entry ->
                val name = Uri.decode(entry.arguments?.getString("name") ?: "")
                ProvinceDetailScreen(
                    provinceName = name,
                    onBack = { navController.popBackStack() },
                    onOpenStay = { stayId -> navController.navigate("stay/$stayId") }
                )
            }

            composable("city/{name}") { entry ->
                val name = Uri.decode(entry.arguments?.getString("name") ?: "")
                CityDetailScreen(
                    cityName = name,
                    onBack = { navController.popBackStack() },
                    onOpenStay = { stayId -> navController.navigate("stay/$stayId") }
                )
            }

            composable("trips") {
                TripsScreen(onOpenTrip = { id -> navController.navigate("trip/${Uri.encode(id)}") })
            }

            composable("trip/{tripId}") { entry ->
                val id = Uri.decode(entry.arguments?.getString("tripId") ?: "")
                TripDetailScreen(
                    tripId = id,
                    onBack = { navController.popBackStack() },
                    onOpenStay = { stayId -> navController.navigate("stay/$stayId") }
                )
            }

            composable("stats") {
                StatsScreen(
                    onOpenRoutes = { navController.navigate("routes") },
                    onOpenYearReport = { navController.navigate("yearReport") },
                    onOpenJourney = { navController.navigate("journey") },
                    onOpenFirsts = { navController.navigate("firsts") },
                    onOpenPortrait = { navController.navigate("portrait") },
                    onOpenMilestones = { navController.navigate("milestones") }
                )
            }

            composable("routes") {
                AllRoutesScreen(onBack = { navController.popBackStack() })
            }

            composable("yearReport") {
                YearReportScreen(onBack = { navController.popBackStack() })
            }

            composable("milestones") {
                MilestonesScreen(onBack = { navController.popBackStack() })
            }

            composable("portrait") {
                PortraitScreen(onBack = { navController.popBackStack() })
            }

            composable("journey") {
                JourneyRouteScreen(onBack = { navController.popBackStack() })
            }

            composable("firsts") {
                FirstsScreen(onBack = { navController.popBackStack() })
            }
            composable("map/{dayMillis}") { entry ->
                val day = entry.arguments?.getString("dayMillis")?.toLongOrNull()
                    ?: com.waytrace.android.core.TimeX.dayStart(System.currentTimeMillis())
                FullScreenMapScreen(onBack = { navController.popBackStack() }, dayMillis = day)
            }
            composable("stay/{stayId}") { entry ->
                StayDetailScreen(
                    stayId = entry.arguments?.getString("stayId") ?: "",
                    onBack = { navController.popBackStack() }
                )
            }
            composable("settings") {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenCalendarExport = { navController.navigate("calendarExport") },
                    onOpenProfile = { navController.navigate("profileEditor") },
                    onOpenPrivacyZones = { navController.navigate("privacyZones") },
                    onOpenDiagnostics = { navController.navigate("diagnostics") },
                    onOpenPhotoImport = { navController.navigate("photoImport") }
                )
            }
            composable("calendarExport") {
                CalendarExportScreen(onBack = { navController.popBackStack() })
            }
            composable("profileEditor") {
                ProfileEditorScreen(onBack = { navController.popBackStack() })
            }
            composable("privacyZones") {
                PrivacyZonesScreen(onBack = { navController.popBackStack() })
            }
            composable("diagnostics") {
                LocationDiagnosticsScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
