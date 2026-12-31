package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.AppLanguage
import com.example.service.AutomationBridge
import com.example.ui.AppRoute
import com.example.ui.AppStrings
import com.example.ui.MainViewModel
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SandboxScreen
import com.example.ui.screens.ScriptEditorScreen
import com.example.ui.screens.ScriptsScreen
import com.example.ui.stringsFor
import com.example.ui.theme.TapFlowTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val sandboxState by viewModel.sandboxState.collectAsStateWithLifecycle()
            val strings = remember(uiState.settings.language) {
                stringsFor(uiState.settings.language)
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.refreshAccessibilityConnectionStatus()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            TapFlowTheme(darkTheme = uiState.settings.isDarkTheme) {
                TapFlowAppShell(
                    viewModel = viewModel,
                    uiState = uiState,
                    sandboxState = sandboxState,
                    strings = strings,
                )
            }
        }
    }
}

private data class TopLevelNavItem(
    val route: AppRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

@Composable
private fun TapFlowAppShell(
    viewModel: MainViewModel,
    uiState: com.example.ui.MainUiState,
    sandboxState: com.example.ui.SandboxState,
    strings: AppStrings,
) {
    val context = LocalContext.current
    val dm = context.resources.displayMetrics
    val screenW = dm.widthPixels.toFloat()
    val screenH = dm.heightPixels.toFloat()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val topLevelItems = listOf(
        TopLevelNavItem(
            route = AppRoute.Dashboard,
            label = strings.navDashboard,
            selectedIcon = Icons.Rounded.Dashboard,
            unselectedIcon = Icons.Outlined.Dashboard,
            testTag = "nav_dashboard",
        ),
        TopLevelNavItem(
            route = AppRoute.Scripts,
            label = strings.navScripts,
            selectedIcon = Icons.Rounded.Layers,
            unselectedIcon = Icons.Outlined.Layers,
            testTag = "nav_scripts",
        ),
        TopLevelNavItem(
            route = AppRoute.Sandbox,
            label = strings.navSandbox,
            selectedIcon = Icons.Rounded.Speed,
            unselectedIcon = Icons.Outlined.Speed,
            testTag = "nav_sandbox",
        ),
    )

    val isTopLevelDestination = currentDestination?.let { dest ->
        dest.hasRoute<AppRoute.Dashboard>() ||
            dest.hasRoute<AppRoute.Scripts>() ||
            dest.hasRoute<AppRoute.Sandbox>()
    } ?: true

    fun navigateTopLevel(route: AppRoute) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var snackbarIsError by remember { mutableStateOf(true) }

    fun showSnackbarMessage(message: String, isError: Boolean) {
        snackbarIsError = isError
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        AutomationBridge.warningEvents.collect { msg ->
            snackbarIsError = true
            snackbarHostState.showSnackbar(msg)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = if (snackbarIsError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (snackbarIsError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                    )
                }
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        if (!useRail && isTopLevelDestination) {
                            NavigationBar(
                                windowInsets = WindowInsets(0, 0, 0, 0),
                                containerColor = MaterialTheme.colorScheme.surface,
                            ) {
                                topLevelItems.forEach { item ->
                                    val selected = currentDestination?.hasRoute(item.route::class) == true
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(item.route) },
                                        modifier = Modifier.testTag(item.testTag),
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label,
                                            )
                                        },
                                        label = { Text(item.label) },
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        )
                        Text(
                            text = if (strings.language == AppLanguage.EN) {
                                "Version ${BuildConfig.VERSION_NAME} • Created by admindaj"
                            } else {
                                "Phiên bản ${BuildConfig.VERSION_NAME} • Được tạo bởi admindaj"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .testTag("app_footer_credit"),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail && isTopLevelDestination) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        topLevelItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                modifier = Modifier.testTag(item.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                    )
                                },
                                label = { Text(item.label) },
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = AppRoute.Dashboard,
                    ) {
                        composable<AppRoute.Dashboard> {
                            DashboardScreen(
                                uiState = uiState,
                                strings = strings,
                                onOpenAccessibilitySettings = {
                                    context.startActivity(viewModel.openAccessibilitySettingsIntent())
                                },
                                onOpenAppInfoSettings = {
                                    try {
                                        context.startActivity(viewModel.openAppInfoSettingsIntent())
                                    } catch (_: Exception) {
                                        context.startActivity(viewModel.openAccessibilitySettingsIntent())
                                    }
                                },
                                onToggleOverlay = {
                                    viewModel.toggleOverlay(screenW, screenH)
                                },
                                onToggleExecution = { viewModel.toggleExecution() },
                                onLaunchQuickMode = { mode ->
                                    if (uiState.isServiceConnected) {
                                        viewModel.launchQuickMode(mode, screenW, screenH)
                                    } else {
                                        viewModel.createNewProfile(
                                            name = mode.localizedName(uiState.settings.language),
                                            mode = mode,
                                            screenWidth = screenW,
                                            screenHeight = screenH,
                                        ) { createdId ->
                                            navController.navigate(AppRoute.ScriptEditor(createdId))
                                        }
                                    }
                                },
                                onEditActiveProfile = { id ->
                                    navController.navigate(AppRoute.ScriptEditor(id))
                                },
                                onNavigateToScripts = { navigateTopLevel(AppRoute.Scripts) },
                                onToggleDarkTheme = { viewModel.toggleDarkTheme(it) },
                                onToggleHaptic = { viewModel.toggleHapticFeedback(it) },
                                onSelectLanguage = { viewModel.setLanguage(it) },
                            )
                        }

                        composable<AppRoute.Scripts> {
                            ScriptsScreen(
                                profiles = uiState.profiles,
                                activeProfileId = uiState.activeProfile?.profile?.id,
                                isServiceConnected = uiState.isServiceConnected,
                                strings = strings,
                                onCreateProfile = { name, mode ->
                                    viewModel.createNewProfile(name, mode, screenW, screenH) { id ->
                                        navController.navigate(AppRoute.ScriptEditor(id))
                                    }
                                },
                                onSelectProfile = { viewModel.selectProfile(it) },
                                onEditProfile = { id ->
                                    navController.navigate(AppRoute.ScriptEditor(id))
                                },
                                onLoadToOverlay = { viewModel.loadProfileToOverlay(it) },
                                onDuplicateProfile = { viewModel.duplicateProfile(it) },
                                onDeleteProfile = { viewModel.deleteProfile(it) },
                                onImportFromUri = { uri, onResult ->
                                    viewModel.importScriptFromUri(uri, onResult)
                                },
                                onWriteJsonToUri = { uri, content, onComplete ->
                                    viewModel.writeJsonToUri(uri, content, onComplete)
                                },
                                onBuildTemplateJson = {
                                    viewModel.buildTemplateJson(screenW, screenH)
                                },
                                onExportProfileJson = { item ->
                                    viewModel.exportProfileJson(item)
                                },
                                onSuggestedFileName = { rawName ->
                                    viewModel.suggestedExportFileName(rawName)
                                },
                                onShowMessage = { msg, isError ->
                                    showSnackbarMessage(msg, isError)
                                },
                            )
                        }

                        composable<AppRoute.ScriptEditor> { entry ->
                            val route: AppRoute.ScriptEditor = entry.toRoute()
                            val profileState by viewModel
                                .observeProfile(route.profileId)
                                .collectAsStateWithLifecycle(initialValue = null)

                            ScriptEditorScreen(
                                profileWithSteps = profileState,
                                isServiceConnected = uiState.isServiceConnected,
                                strings = strings,
                                onBack = { navController.popBackStack() },
                                onSave = { profile, steps ->
                                    viewModel.saveProfile(profile, steps)
                                },
                                onLoadToOverlay = { profile, steps ->
                                    viewModel.saveAndLoadToOverlay(profile, steps)
                                },
                            )
                        }

                        composable<AppRoute.Sandbox> {
                            SandboxScreen(
                                sandboxState = sandboxState,
                                activeProfile = uiState.activeProfile,
                                isServiceConnected = uiState.isServiceConnected,
                                isOverlayVisible = uiState.isOverlayVisible,
                                strings = strings,
                                onHitTarget = { viewModel.onSandboxHit(it) },
                                onResetStats = { viewModel.resetSandboxStats() },
                                onToggleSimulation = { viewModel.toggleInAppSimulation() },
                                onToggleOverlay = { viewModel.toggleOverlay(screenW, screenH) },
                            )
                        }
                    }
                }
            }
        }
    }
}
