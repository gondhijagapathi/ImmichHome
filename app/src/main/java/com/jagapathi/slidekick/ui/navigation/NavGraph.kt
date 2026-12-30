package com.jagapathi.slidekick.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.jagapathi.slidekick.model.AuthMethod
import com.jagapathi.slidekick.model.UserProfile
import com.jagapathi.slidekick.ui.albums.AlbumScreen
import com.jagapathi.slidekick.ui.auth.AuthScreen
import com.jagapathi.slidekick.ui.auth.AuthViewModel
import com.jagapathi.slidekick.ui.main.MainScreen
import com.jagapathi.slidekick.ui.main.MainViewModel
import com.jagapathi.slidekick.ui.people.PersonScreen
import com.jagapathi.slidekick.ui.profiles.ProfilesScreen
import com.jagapathi.slidekick.ui.profiles.ProfilesViewModel
import com.jagapathi.slidekick.ui.search.PlaceScreen
import com.jagapathi.slidekick.ui.settings.SettingsCategory
import com.jagapathi.slidekick.ui.settings.SettingsScreen
import com.jagapathi.slidekick.ui.settings.SettingsViewModel
import kotlinx.serialization.Serializable

@Serializable
data class Auth(
    val prefillServerUrl: String? = null,
    val prefillEmail: String? = null,
    val prefillAuthMethod: AuthMethod = AuthMethod.SessionToken,
    val resetPinProfileId: String? = null,
    val resetPinForName: String? = null,
    val reauthProfileId: String? = null,
    val reauthForName: String? = null,
    val isReauthenticating: Boolean = false
)

@Serializable
data object Profiles

/** Keyed by [profileId] so switching profiles creates fresh tab state and ViewModels. */
@Serializable
data class Main(val profileId: String)

@Serializable
data class Settings(val initialCategory: String = SettingsCategory.Appearance.name)

@Serializable
data class Album(val id: String)

@Serializable
data class Person(val id: String)

@Serializable
data class Place(
    val city: String,
    val state: String? = null,
    val country: String? = null
)

@Composable
fun NavGraph(
    navController: NavHostController,
    startDestination: Any,
    activeProfile: () -> UserProfile? = { null },
    consumeOpenScreensaverSettings: () -> Boolean = { false }
) {
    fun replaceRoot(destination: Any) {
        navController.navigate(destination) {
            popUpTo(navController.graph.id) { inclusive = true }
        }
    }

    fun openForgotPin(entry: NavBackStackEntry, profile: UserProfile) {
        if (!entry.isResumed()) return
        navController.navigate(
            Auth(
                prefillServerUrl = profile.credentials.serverUrl,
                prefillEmail = profile.email,
                prefillAuthMethod = profile.credentials.authMethod,
                resetPinProfileId = profile.id,
                resetPinForName = profile.name
            )
        )
    }

    fun openSignInAgain(entry: NavBackStackEntry) {
        if (!entry.isResumed()) return
        val profile = activeProfile()
        navController.navigate(
            Auth(
                prefillServerUrl = profile?.credentials?.serverUrl,
                prefillEmail = profile?.email,
                prefillAuthMethod = profile?.credentials?.authMethod ?: AuthMethod.SessionToken,
                reauthProfileId = profile?.id,
                reauthForName = profile?.name?.takeIf { it.isNotBlank() },
                isReauthenticating = true
            )
        )
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { fadeIn(tween(RouteEnterMillis)) },
        exitTransition = { fadeOut(tween(RouteExitMillis)) },
        popEnterTransition = { fadeIn(tween(RouteEnterMillis)) },
        popExitTransition = { fadeOut(tween(RouteExitMillis)) }
    ) {
        composable<Auth> { entry ->
            val route = entry.toRoute<Auth>()
            val authViewModel = hiltViewModel<AuthViewModel, AuthViewModel.Factory> { factory ->
                factory.create(route)
            }

            AuthScreen(
                viewModel = authViewModel,
                onLoginSuccess = { profileId -> replaceRoot(Main(profileId)) }
            )
        }

        composable<Profiles> { entry ->
            val profilesViewModel: ProfilesViewModel = hiltViewModel()

            ProfilesScreen(
                viewModel = profilesViewModel,
                onOpenProfile = { profileId ->
                    replaceRoot(Main(profileId))
                    if (consumeOpenScreensaverSettings()) {
                        navController.navigate(Settings(SettingsCategory.Screensaver.name))
                    }
                },
                onAddProfile = { serverUrl ->
                    if (entry.isResumed()) navController.navigate(Auth(prefillServerUrl = serverUrl))
                },
                onForgotPin = { profile -> openForgotPin(entry, profile) },
                onActiveProfileRemoved = {
                    // Drop any prior Main screen for the deleted profile so Back can't return to it.
                    if (navController.previousBackStackEntry != null) replaceRoot(Profiles)
                },
                onAllProfilesRemoved = { replaceRoot(Auth()) }
            )
        }

        composable<Main> { entry ->
            val mainViewModel: MainViewModel = hiltViewModel()

            MainScreen(
                viewModel = mainViewModel,
                onNavigateToSettings = {
                    if (entry.isResumed()) navController.navigate(Settings())
                },
                onSwitchProfile = {
                    if (entry.isResumed()) navController.navigate(Profiles)
                },
                onAddProfile = { serverUrl ->
                    if (entry.isResumed()) navController.navigate(Auth(prefillServerUrl = serverUrl))
                },
                onSignInAgain = { openSignInAgain(entry) },
                onOpenAlbum = { albumId ->
                    if (entry.isResumed()) navController.navigate(Album(albumId))
                },
                onOpenPerson = { personId ->
                    if (entry.isResumed()) navController.navigate(Person(personId))
                },
                onOpenPlace = { city, state, country ->
                    if (entry.isResumed()) navController.navigate(Place(city, state, country))
                },
                onLogoutSuccess = { hasRemainingProfiles ->
                    replaceRoot(if (hasRemainingProfiles) Profiles else Auth())
                }
            )
        }

        composable<Settings> { entry ->
            val route = entry.toRoute<Settings>()
            val initialCategory = SettingsCategory.entries.find { it.name == route.initialCategory }
                ?: SettingsCategory.Appearance
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            SettingsScreen(
                viewModel = settingsViewModel,
                onForgotPin = { profile -> openForgotPin(entry, profile) },
                onBackClick = {
                    if (entry.isResumed()) navController.popBackStack()
                },
                initialCategory = initialCategory
            )
        }

        composable<Album> { entry ->
            AlbumScreen(
                albumId = entry.toRoute<Album>().id,
                onSignInAgain = { openSignInAgain(entry) },
                onBack = {
                    if (entry.isResumed()) navController.popBackStack()
                }
            )
        }

        composable<Person> { entry ->
            PersonScreen(
                personId = entry.toRoute<Person>().id,
                onSignInAgain = { openSignInAgain(entry) },
                onBack = {
                    if (entry.isResumed()) navController.popBackStack()
                }
            )
        }

        composable<Place> { entry ->
            val place = entry.toRoute<Place>()
            PlaceScreen(
                city = place.city,
                state = place.state,
                country = place.country,
                onSignInAgain = { openSignInAgain(entry) }
            )
        }
    }
}

private const val RouteEnterMillis = 150
private const val RouteExitMillis = 120

// A second press while a screen is already leaving would otherwise open or close two screens.
private fun NavBackStackEntry.isResumed() = lifecycle.currentState == Lifecycle.State.RESUMED
