package br.com.scanbr.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import br.com.scanbr.ui.details.DetailsScreen
import br.com.scanbr.ui.explore.ExploreScreen
import br.com.scanbr.ui.home.HomeScreen
import br.com.scanbr.ui.library.LibraryScreen
import br.com.scanbr.ui.reader.ReaderScreen
import br.com.scanbr.ui.settings.SettingsScreen
import br.com.scanbr.ui.theme.ScanColors

object Routes {
    const val HOME = "home"
    const val EXPLORE = "explore"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val DETAILS = "details/{mangaId}"
    const val READER = "reader/{mangaId}/{chapterId}"
    fun details(mangaId: String) = "details/$mangaId"
    fun reader(mangaId: String, chapterId: String) = "reader/$mangaId/$chapterId"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Início", Icons.Outlined.Home),
    Tab(Routes.EXPLORE, "Explorar", Icons.Outlined.Explore),
    Tab(Routes.LIBRARY, "Biblioteca", Icons.Outlined.LibraryBooks),
    Tab(Routes.SETTINGS, "Ajustes", Icons.Outlined.Settings),
)

@Composable
fun AppNav(nav: NavHostController = rememberNavController()) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showBar = tabs.any { it.route == route }

    Scaffold(
        containerColor = ScanColors.Background,
        bottomBar = {
            if (showBar) NavigationBar(containerColor = Color14) {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = route == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        // O leitor ocupa a tela toda; as demais telas respeitam a barra inferior.
        val mod = if (route == Routes.READER) Modifier else Modifier.padding(padding)
        NavHost(nav, startDestination = Routes.HOME, modifier = mod) {
            val openManga: (String) -> Unit = { nav.navigate(Routes.details(it)) }
            val openChapter: (String, String) -> Unit = { m, c -> nav.navigate(Routes.reader(m, c)) }

            composable(Routes.HOME) { HomeScreen(onOpenManga = openManga, onOpenChapter = openChapter) }
            composable(Routes.EXPLORE) { ExploreScreen(onOpenManga = openManga) }
            composable(Routes.LIBRARY) { LibraryScreen(onOpenManga = openManga, onOpenChapter = openChapter) }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(Routes.DETAILS, arguments = listOf(navArgument("mangaId") { type = NavType.StringType })) {
                DetailsScreen(
                    mangaId = it.arguments!!.getString("mangaId")!!,
                    onBack = { nav.popBackStack() },
                    onOpenChapter = openChapter,
                )
            }
            composable(
                Routes.READER,
                arguments = listOf(
                    navArgument("mangaId") { type = NavType.StringType },
                    navArgument("chapterId") { type = NavType.StringType },
                ),
            ) {
                ReaderScreen(
                    mangaId = it.arguments!!.getString("mangaId")!!,
                    chapterId = it.arguments!!.getString("chapterId")!!,
                    onBack = { nav.popBackStack() },
                    onOpenChapter = { c ->
                        nav.navigate(Routes.reader(it.arguments!!.getString("mangaId")!!, c)) {
                            popUpTo(Routes.READER) { inclusive = true }
                        }
                    },
                )
            }
        }
    }
}

private val Color14 = androidx.compose.ui.graphics.Color(0xFF14171C)
