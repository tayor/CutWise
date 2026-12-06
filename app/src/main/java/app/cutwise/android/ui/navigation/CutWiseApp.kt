package app.cutwise.android.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Carpenter
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Carpenter
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navigation
import app.cutwise.android.AppContainer
import app.cutwise.android.R
import app.cutwise.android.core.preferences.WorkshopSettings
import app.cutwise.android.feature.cutmode.CutModeScreen
import app.cutwise.android.feature.editor.WorkspaceScreen
import app.cutwise.android.feature.editor.WorkspaceViewModel
import app.cutwise.android.feature.inventory.InventoryScreen
import app.cutwise.android.feature.inventory.InventoryViewModel
import app.cutwise.android.feature.projects.ProjectsScreen
import app.cutwise.android.feature.projects.ProjectsViewModel
import app.cutwise.android.feature.results.ResultsScreen
import app.cutwise.android.feature.settings.SettingsScreen
import app.cutwise.android.feature.settings.SettingsViewModel
import app.cutwise.android.ui.theme.CutWiseTheme

object CutWiseRoutes {
    const val PROJECTS = "projects"
    const val OFFCUTS = "offcuts"
    const val SETTINGS = "settings"
    const val PROJECT_GRAPH = "project_graph"
    const val WORKSPACE = "workspace/{projectId}"
    const val RESULTS = "results/{projectId}"
    const val CUT_MODE = "cut_mode/{projectId}"

    fun workspace(projectId: Long) = "workspace/$projectId"
    fun results(projectId: Long) = "results/$projectId"
    fun cutMode(projectId: Long) = "cut_mode/$projectId"
}

private data class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topLevelDestinations = listOf(
    TopLevelDestination(CutWiseRoutes.PROJECTS, R.string.nav_projects, Icons.Filled.Carpenter, Icons.Outlined.Carpenter, "nav_projects"),
    TopLevelDestination(CutWiseRoutes.OFFCUTS, R.string.nav_offcuts, Icons.Filled.Inventory2, Icons.Outlined.Inventory2, "nav_offcuts"),
    TopLevelDestination(CutWiseRoutes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
fun CutWiseApp(container: AppContainer) {
    val settings by container.preferences.settingsFlow.collectAsStateWithLifecycle(initialValue = WorkshopSettings())

    CutWiseTheme(themeMode = settings.blueprintThemeMode) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route
        val isTopLevel = currentRoute in topLevelDestinations.map { it.route }

        fun navigateTopLevel(route: String) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (isTopLevel && !useRail) {
                        Column {
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                tonalElevation = 0.dp
                            ) {
                                topLevelDestinations.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(dest.route) },
                                        icon = {
                                            Icon(
                                                if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(dest.labelRes)) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isTopLevel && useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            topLevelDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = CutWiseRoutes.PROJECTS,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(CutWiseRoutes.PROJECTS) {
                            val vm: ProjectsViewModel = viewModel(
                                factory = ProjectsViewModel.Factory(container.repository, container.preferences)
                            )
                            ProjectsScreen(
                                viewModel = vm,
                                onOpenProject = { projectId ->
                                    navController.navigate(CutWiseRoutes.workspace(projectId))
                                }
                            )
                        }

                        composable(CutWiseRoutes.OFFCUTS) {
                            val vm: InventoryViewModel = viewModel(
                                factory = InventoryViewModel.Factory(container.repository, container.preferences)
                            )
                            InventoryScreen(viewModel = vm)
                        }

                        composable(CutWiseRoutes.SETTINGS) {
                            val vm: SettingsViewModel = viewModel(
                                factory = SettingsViewModel.Factory(container.preferences, container.repository)
                            )
                            SettingsScreen(viewModel = vm)
                        }

                        navigation(
                            route = CutWiseRoutes.PROJECT_GRAPH,
                            startDestination = CutWiseRoutes.WORKSPACE
                        ) {
                            composable(
                                route = CutWiseRoutes.WORKSPACE,
                                arguments = listOf(navArgument("projectId") { type = NavType.LongType; defaultValue = 0L })
                            ) { entry ->
                                val parentEntry = remember(entry) {
                                    navController.getBackStackEntry(CutWiseRoutes.PROJECT_GRAPH)
                                }
                                val projectId = entry.arguments?.getLong("projectId") ?: 0L
                                val vm: WorkspaceViewModel = viewModel(
                                    key = "workspace_$projectId",
                                    viewModelStoreOwner = parentEntry,
                                    factory = WorkspaceViewModel.Factory(
                                        projectId, container.repository, container.preferences, container.optimizer
                                    )
                                )
                                WorkspaceScreen(
                                    viewModel = vm,
                                    onBack = { navController.popBackStack() },
                                    onOpenResults = { navController.navigate(CutWiseRoutes.results(projectId)) }
                                )
                            }

                            composable(
                                route = CutWiseRoutes.RESULTS,
                                arguments = listOf(navArgument("projectId") { type = NavType.LongType; defaultValue = 0L })
                            ) { entry ->
                                val parentEntry = remember(entry) {
                                    navController.getBackStackEntry(CutWiseRoutes.PROJECT_GRAPH)
                                }
                                val projectId = entry.arguments?.getLong("projectId") ?: 0L
                                val vm: WorkspaceViewModel = viewModel(
                                    key = "workspace_$projectId",
                                    viewModelStoreOwner = parentEntry,
                                    factory = WorkspaceViewModel.Factory(
                                        projectId, container.repository, container.preferences, container.optimizer
                                    )
                                )
                                ResultsScreen(
                                    viewModel = vm,
                                    pdfGenerator = container.pdfGenerator,
                                    onBack = { navController.popBackStack() },
                                    onStartCutMode = { navController.navigate(CutWiseRoutes.cutMode(projectId)) }
                                )
                            }

                            composable(
                                route = CutWiseRoutes.CUT_MODE,
                                arguments = listOf(navArgument("projectId") { type = NavType.LongType; defaultValue = 0L })
                            ) { entry ->
                                val parentEntry = remember(entry) {
                                    navController.getBackStackEntry(CutWiseRoutes.PROJECT_GRAPH)
                                }
                                val projectId = entry.arguments?.getLong("projectId") ?: 0L
                                val vm: WorkspaceViewModel = viewModel(
                                    key = "workspace_$projectId",
                                    viewModelStoreOwner = parentEntry,
                                    factory = WorkspaceViewModel.Factory(
                                        projectId, container.repository, container.preferences, container.optimizer
                                    )
                                )
                                CutModeScreen(
                                    viewModel = vm,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
