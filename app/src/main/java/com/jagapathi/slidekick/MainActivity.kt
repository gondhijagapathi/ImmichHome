package com.jagapathi.slidekick

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.jagapathi.slidekick.data.AppSettings
import com.jagapathi.slidekick.data.PreferenceRepository
import com.jagapathi.slidekick.network.needsLocalNetworkPermission
import com.jagapathi.slidekick.ui.navigation.Auth
import com.jagapathi.slidekick.ui.navigation.Main
import com.jagapathi.slidekick.ui.navigation.NavGraph
import com.jagapathi.slidekick.ui.navigation.Profiles
import com.jagapathi.slidekick.ui.navigation.Settings
import com.jagapathi.slidekick.ui.settings.SettingsCategory
import com.jagapathi.slidekick.ui.theme.SlidekickTheme
import com.jagapathi.slidekick.ui.theme.isDarkTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var repository: PreferenceRepository

    private val relaunchTick = MutableStateFlow(0)
    private val openScreensaverSettings = MutableStateFlow(false)
    private val localNetworkPromptPending = MutableStateFlow(false)
    private var startupLocalNetworkPrompted = false

    private val requestLocalNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            localNetworkPromptPending.value = false
        }

    @OptIn(ExperimentalTvMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startupLocalNetworkPrompted = savedInstanceState?.getBoolean(KEY_STARTUP_LAN_PROMPTED) == true
        if (savedInstanceState == null && isScreensaverSettingsIntent(intent)) {
            openScreensaverSettings.value = true
        }
        keepSplashScreenUntilSettingsLoad()

        setContent {
            // Subscribe only to readiness and theme so background profile refreshes don't
            // recompose the root theme and navigation host.
            val isLoaded by repository.isLoaded.collectAsStateWithLifecycle()
            if (!isLoaded) return@setContent

            val needsStartupPrompt = remember {
                if (startupLocalNetworkPrompted || Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) {
                    false
                } else {
                    val profiles = repository.settings.value?.profiles.orEmpty()
                    profiles.any { needsLocalNetworkPermission(it.credentials.serverUrl) }.also { needed ->
                        if (needed) {
                            startupLocalNetworkPrompted = true
                            localNetworkPromptPending.value = true
                        }
                    }
                }
            }
            LaunchedEffect(needsStartupPrompt) {
                if (needsStartupPrompt) {
                    requestLocalNetworkPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                }
            }

            val waitingForLocalNetwork by localNetworkPromptPending.collectAsStateWithLifecycle()
            val theme by repository.theme.collectAsStateWithLifecycle()
            // Decided once: later logins, profile switches, and logouts navigate explicitly.
            // Open directly when a single unlocked profile is active; otherwise show the picker.
            val startDestination: Any = remember {
                initialDestinationFor(repository.settings.value ?: AppSettings())
            }

            val isDark = theme.isDarkTheme()
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }

            SlidekickTheme(appTheme = theme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    // The opaque Surface now covers the whole window; drop the theme's window
                    // background once composed to avoid a full-screen overdraw pass every frame.
                    DisposableEffect(Unit) {
                        window.setBackgroundDrawable(null)
                        onDispose {}
                    }
                    // Wait for the initial Android 17 local-network permission prompt to settle
                    // before mounting screens so returning LAN users don't hit an immediate failure.
                    if (waitingForLocalNetwork) return@Surface

                    val navController = rememberNavController()
                    val tick by relaunchTick.collectAsStateWithLifecycle()
                    val wantsScreensaverSettings by openScreensaverSettings.collectAsStateWithLifecycle()

                    // On Android 12+, Back moves the root singleTask activity to the back instead of
                    // finishing it. When reopened from the TV launcher, return to the picker if
                    // multiple profiles exist or the active profile is PIN-locked.
                    LaunchedEffect(tick) {
                        if (tick == 0) return@LaunchedEffect
                        val current = repository.settings.value ?: return@LaunchedEffect
                        val destination: Any = when {
                            current.profiles.isEmpty() -> Auth()
                            shouldShowProfilePicker(current) -> Profiles
                            else -> return@LaunchedEffect
                        }
                        val alreadyRoot = navController.previousBackStackEntry == null && when (destination) {
                            is Profiles -> navController.currentDestination?.hasRoute<Profiles>() == true
                            is Auth -> navController.currentDestination?.hasRoute<Auth>() == true
                            else -> false
                        }
                        if (!alreadyRoot) {
                            navController.navigate(destination) {
                                popUpTo(navController.graph.id) { inclusive = true }
                            }
                        }
                    }

                    // Deep-link from Android TV's Screensaver settings picker when a single unlocked
                    // profile is active (locked or multi-profile setups still pass through Profiles first).
                    LaunchedEffect(wantsScreensaverSettings, tick) {
                        if (!wantsScreensaverSettings) return@LaunchedEffect
                        val current = repository.settings.value ?: return@LaunchedEffect
                        if (current.profiles.isEmpty()) {
                            openScreensaverSettings.value = false
                            return@LaunchedEffect
                        }
                        if (shouldShowProfilePicker(current)) return@LaunchedEffect
                        openScreensaverSettings.value = false
                        navController.navigate(Settings(SettingsCategory.Screensaver.name)) {
                            launchSingleTop = true
                        }
                    }

                    // Keep interactive UI clear of status/navigation bars, cutouts, and IME on
                    // mobile devices (no-op on Android TV where safeDrawing insets are zero).
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                    ) {
                        NavGraph(
                            navController = navController,
                            startDestination = startDestination,
                            activeProfile = { repository.activeProfile.value },
                            consumeOpenScreensaverSettings = {
                                val pending = openScreensaverSettings.value
                                if (pending) openScreensaverSettings.value = false
                                pending
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_STARTUP_LAN_PROMPTED, startupLocalNetworkPrompted)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val fromScreensaverSettings = isScreensaverSettingsIntent(intent)
        if (fromScreensaverSettings) {
            openScreensaverSettings.value = true
        } else if (intent.action == Intent.ACTION_MAIN) {
            openScreensaverSettings.value = false
        }
        // Enforce profile picker / PIN on both launcher relaunches (ACTION_MAIN) and external
        // component launches with no action (such as Android TV's DreamService settingsActivity).
        if (intent.action == Intent.ACTION_MAIN || intent.action == null || fromScreensaverSettings) {
            relaunchTick.value++
        }
    }

    /**
     * Holds the system splash screen until settings are read, so the first frame already has
     * the chosen theme and the right screen instead of flashing defaults.
     */
    private fun keepSplashScreenUntilSettingsLoad() {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!repository.isLoaded.value) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    companion object {
        private const val KEY_STARTUP_LAN_PROMPTED = "startup_local_network_prompted"
        private const val SCREENSAVER_SETTINGS_ALIAS_SUFFIX = ".ScreensaverSettingsActivity"

        internal fun isScreensaverSettingsIntent(intent: Intent?): Boolean =
            intent?.component?.className?.endsWith(SCREENSAVER_SETTINGS_ALIAS_SUFFIX) == true

        internal fun shouldShowProfilePicker(settings: AppSettings): Boolean {
            val active = settings.activeProfile
            return settings.profiles.isNotEmpty() &&
                (settings.profiles.size > 1 || active == null || active.hasPin)
        }

        internal fun initialDestinationFor(settings: AppSettings): Any {
            val active = settings.activeProfile
            return when {
                settings.profiles.isEmpty() -> Auth()
                settings.profiles.size == 1 && active != null && !active.hasPin -> Main(active.id)
                else -> Profiles
            }
        }
    }
}
