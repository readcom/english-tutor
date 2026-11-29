package eu.readcom.englishtutor.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import eu.readcom.englishtutor.data.AppDatabase
import eu.readcom.englishtutor.data.SecurePrefs
import eu.readcom.englishtutor.service.TutorSessionController

@Composable
fun EnglishTutorNav(
    controller: TutorSessionController,
    database: AppDatabase,
    prefs: SecurePrefs
) {
    val navController = rememberNavController()
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route ?: "drive"

    val navItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = TutorColors.Sky,
        selectedTextColor = TutorColors.Sky,
        indicatorColor = TutorColors.Sky.copy(alpha = 0.14f),
        unselectedIconColor = TutorColors.TextSecondary,
        unselectedTextColor = TutorColors.TextSecondary
    )

    Scaffold(
        containerColor = TutorColors.BgDeep,
        bottomBar = {
            NavigationBar(
                containerColor = TutorColors.SurfaceCard,
                tonalElevation = 0.dp
            ) {
                NavigationBarItem(
                    selected = currentRoute == "drive",
                    onClick = { navController.navigate("drive") { launchSingleTop = true } },
                    icon = { Icon(Icons.Rounded.DirectionsCar, contentDescription = "Jízda") },
                    label = { Text("Jízda") },
                    colors = navItemColors
                )
                NavigationBarItem(
                    selected = currentRoute == "history",
                    onClick = { navController.navigate("history") { launchSingleTop = true } },
                    icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = "Rozbory") },
                    label = { Text("Rozbory") },
                    colors = navItemColors
                )
                NavigationBarItem(
                    selected = currentRoute == "settings",
                    onClick = { navController.navigate("settings") { launchSingleTop = true } },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = "Nastavení") },
                    label = { Text("Nastavení") },
                    colors = navItemColors
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "drive",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("drive") {
                DriveScreen(controller = controller)
            }
            composable("history") {
                HistoryScreen(database = database, controller = controller)
            }
            composable("settings") {
                SettingsScreen(prefs = prefs)
            }
        }
    }
}
