package com.aistudio.rakanstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.aistudio.rakanstudio.ui.screens.BedroomFilmScreen
import com.aistudio.rakanstudio.ui.screens.ConstitutionScreen
import com.aistudio.rakanstudio.ui.screens.FilmStudioScreen
import com.aistudio.rakanstudio.ui.screens.HubScreen
import com.aistudio.rakanstudio.ui.screens.LastSoldierScreen
import com.aistudio.rakanstudio.ui.screens.MotionStudioScreen
import com.aistudio.rakanstudio.ui.screens.ReleasesScreen
import com.aistudio.rakanstudio.ui.screens.SettingsScreen
import com.aistudio.rakanstudio.ui.screens.Studio3dNativeScreen
import com.aistudio.rakanstudio.ui.screens.Studio3dScreen
import com.aistudio.rakanstudio.ui.theme.RakanStudioTheme
import com.aistudio.rakanstudio.ui.viewmodel.ConstitutionTab
import com.aistudio.rakanstudio.ui.viewmodel.ConstitutionViewModel
import com.aistudio.rakanstudio.ui.viewmodel.StudioViewModel
import com.aistudio.rakanstudio.ui.viewmodel.UpdateViewModel
import kotlinx.serialization.Serializable

@Serializable
object HubRoute

@Serializable
data class StudioRoute(
    val studioId: String,
    val projectId: String? = null,
    val presetId: String? = null,
)

@Serializable
data class ConstitutionRoute(val initialTab: String = "CHAPTERS")

@Serializable
object ReleasesRoute

@Serializable
object SettingsRoute

@Serializable
object BedroomFilmRoute

@Serializable
object LastSoldierRoute

@Serializable
object FilmStudioRoute

@Serializable
object Studio3dRoute

@Serializable
object Studio3dWebRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as RakanApplication

        setContent {
            RakanStudioTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val navController = rememberNavController()
                    val savedProjects by app.localRepository.projects.collectAsStateWithLifecycle(initialValue = emptyList())
                    // One shared update center instance for the whole app session.
                    val updateViewModel: UpdateViewModel = viewModel()
                    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
                    // Re-check silently whenever the app comes back to the front
                    // (throttled), so a new release is noticed without opening Settings.
                    LifecycleResumeEffect(Unit) {
                        updateViewModel.checkIfStale()
                        onPauseOrDispose { }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = HubRoute,
                    ) {
                        composable<HubRoute> {
                            HubScreen(
                                catalogRepo = app.catalogRepository,
                                localRepo = app.localRepository,
                                savedProjects = savedProjects,
                                onOpenStudio = { studioId, projectId, presetId ->
                                    navController.navigate(StudioRoute(studioId, projectId, presetId))
                                },
                                onOpenConstitution = { tab -> navController.navigate(ConstitutionRoute(tab.name)) },
                                onOpenReleases = { navController.navigate(ReleasesRoute) },
                                onOpenBedroomFilm = { navController.navigate(BedroomFilmRoute) },
                                onOpenLastSoldier = { navController.navigate(LastSoldierRoute) },
                                onOpenFilmStudio = { navController.navigate(FilmStudioRoute) },
                                onOpenStudio3d = { navController.navigate(Studio3dRoute) },
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                updateAvailable = updateState.hasPendingUpdate,
                                updateVersionLabel = updateState.available?.versionName,
                            )
                        }

                        composable<StudioRoute> { entry ->
                            val route = entry.toRoute<StudioRoute>()
                            val vm: StudioViewModel = viewModel(
                                key = "studio_${route.studioId}_${route.projectId}_${route.presetId}",
                                factory = viewModelFactory {
                                    initializer {
                                        StudioViewModel(
                                            studioId = route.studioId,
                                            initialProjectId = route.projectId,
                                            initialPresetId = route.presetId,
                                            catalogRepo = app.catalogRepository,
                                            localRepo = app.localRepository,
                                        )
                                    }
                                },
                            )
                            MotionStudioScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onOpenReleases = { navController.navigate(ReleasesRoute) },
                            )
                        }

                        composable<ConstitutionRoute> { entry ->
                            val route = entry.toRoute<ConstitutionRoute>()
                            val vm: ConstitutionViewModel = viewModel(
                                key = "constitution_${route.initialTab}",
                                factory = viewModelFactory {
                                    initializer {
                                        ConstitutionViewModel(
                                            constitutionRepo = app.constitutionRepository,
                                            localRepo = app.localRepository,
                                        ).also {
                                            val tab = runCatching { ConstitutionTab.valueOf(route.initialTab) }
                                                .getOrDefault(ConstitutionTab.CHAPTERS)
                                            it.selectTab(tab)
                                        }
                                    }
                                },
                            )
                            ConstitutionScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable<FilmStudioRoute> {
                            FilmStudioScreen(onBack = { navController.popBackStack() })
                        }

                        composable<SettingsRoute> {
                            SettingsScreen(
                                viewModel = updateViewModel,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable<ReleasesRoute> {
                            ReleasesScreen(
                                versionName = BuildConfig.VERSION_NAME,
                                versionCode = BuildConfig.VERSION_CODE,
                                onBack = { navController.popBackStack() },
                                updateState = updateState,
                                onCheckUpdates = { updateViewModel.checkForUpdates(silent = false) },
                                onOpenUpdateCenter = { navController.navigate(SettingsRoute) },
                            )
                        }

                        composable<BedroomFilmRoute> {
                            BedroomFilmScreen(
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable<LastSoldierRoute> {
                            LastSoldierScreen(
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable<Studio3dRoute> {
                            Studio3dNativeScreen(
                                onBack = { navController.popBackStack() },
                                onOpenWeb = { navController.navigate(Studio3dWebRoute) },
                            )
                        }

                        composable<Studio3dWebRoute> {
                            Studio3dScreen(
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}
