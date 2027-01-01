package com.jagapathi.slidekick.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import com.jagapathi.slidekick.data.MediaCacheManager
import com.jagapathi.slidekick.model.AuthMethod
import com.jagapathi.slidekick.network.PairingServerFactory
import com.jagapathi.slidekick.network.PairingSession
import com.jagapathi.slidekick.network.PairingSessionInfo
import com.jagapathi.slidekick.network.PairingSubmission
import com.jagapathi.slidekick.network.ServerDiagnosticsRunner
import com.jagapathi.slidekick.screensaver.ScreensaverFeedLoader
import com.jagapathi.slidekick.testing.FakeImmich
import com.jagapathi.slidekick.testing.respondJson
import com.jagapathi.slidekick.ui.auth.AuthScreen
import com.jagapathi.slidekick.ui.auth.AuthViewModel
import com.jagapathi.slidekick.ui.components.PinEntryDialog
import com.jagapathi.slidekick.ui.main.components.MainNavItem
import com.jagapathi.slidekick.ui.main.components.TopNavigationBar
import com.jagapathi.slidekick.ui.navigation.Auth
import com.jagapathi.slidekick.ui.settings.SettingsScreen
import com.jagapathi.slidekick.ui.settings.SettingsViewModel
import com.jagapathi.slidekick.ui.theme.SlidekickTheme
import com.jagapathi.slidekick.ui.timeline.AssetPosition
import com.jagapathi.slidekick.ui.timeline.AssetViewer
import com.jagapathi.slidekick.ui.timeline.TimelineAsset
import com.jagapathi.slidekick.ui.timeline.TimelineLayout
import com.jagapathi.slidekick.ui.timeline.TimelineMonth
import com.jagapathi.slidekick.ui.timeline.rememberTimelineDateFormats
import com.jagapathi.slidekick.util.MonotonicClock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.YearMonth

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xhdpi")
class MobileTouchAndCompactUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun authScreenAllowsDirectTouchTypingAndCompactDialogsOnPortraitPhone() {
        val immich = FakeImmich(handler = { respondJson("{}") })
        runBlocking { immich.repository.clearCredentials() }
        val vm = AuthViewModel(
            route = Auth(),
            sessionManager = immich.sessionManager(tempFolder.newFolder("mobile-auth")),
            pairingServerFactory = object : PairingServerFactory {
                override fun start(
                    prefillServerUrl: String,
                    defaultAuthMethod: AuthMethod,
                    onSubmitted: (PairingSubmission) -> Unit,
                    onLockedOut: () -> Unit
                ): PairingSession = object : PairingSession {
                    override val info = PairingSessionInfo(
                        qrUrl = "http://192.168.1.10:45123/pair/test-token",
                        manualUrl = "http://192.168.1.10:45123",
                        shortCode = "135790",
                        expiresAtElapsedMillis = (System.nanoTime() / 1_000_000L) + 180_000L
                    )
                    override fun close() = Unit
                }
            }
        )

        composeRule.setContent {
            SlidekickTheme {
                AuthScreen(viewModel = vm, onLoginSuccess = {})
            }
        }

        // Touch typing works immediately without pressing a D-pad OK/Enter key.
        composeRule.onNodeWithText("Server URL").performScrollTo().performClick()
        composeRule.onNodeWithText("Server URL").performTextInput("https://photos.example.com")
        composeRule.onNodeWithText("Email").performScrollTo().performClick()
        composeRule.onNodeWithText("Email").performTextInput("user@example.com")
        composeRule.onNodeWithText("Password").performScrollTo().performClick()
        composeRule.onNodeWithText("Password").performTextInput("secret-pass")

        composeRule.waitForIdle()
        assertEquals("https://photos.example.com", vm.serverUrl.value)
        assertEquals("user@example.com", vm.email.value)
        assertEquals("secret-pass", vm.password.value)

        // Custom HTTP headers dialog fits portrait width and accepts touch typing.
        composeRule.onNodeWithText("Custom HTTP headers").performScrollTo().performClick()
        composeRule.onNodeWithText("Header name").performClick()
        composeRule.onNodeWithText("Header name").performTextInput("CF-Access-Client-Id")
        composeRule.onNodeWithText("Header value").performClick()
        composeRule.onNodeWithText("Header value").performTextInput("token-123")
        composeRule.onNodeWithText("Add header").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Done").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, vm.customHeaders.value.size)

        // Phone pairing dialog stacks vertically and fits portrait width.
        composeRule.onNodeWithText("Sign in from phone").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodes(hasText("135790", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("QR code to open the local TV sign-in page on your phone")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performScrollTo().assertIsDisplayed().performClick()
    }

    @Test
    fun topNavigationBarSupportsTouchSwitchingAndUtilityButtonsOnPortraitPhone() {
        var selectedTab = MainNavItem.Home
        var settingsClicks = 0

        composeRule.setContent {
            SlidekickTheme {
                var selected by remember { mutableStateOf(MainNavItem.Home) }
                val requesters = remember { MainNavItem.entries.associateWith { FocusRequester() } }
                TopNavigationBar(
                    selectedItem = selected,
                    onItemSelected = {
                        selected = it
                        selectedTab = it
                    },
                    onRefreshClick = {},
                    isRefreshing = false,
                    onSettingsClick = { settingsClicks++ },
                    onSwitchProfileClick = {},
                    onAddProfileClick = {},
                    onSignOutClick = {},
                    showSwitchProfile = false,
                    tabFocusRequesters = requesters,
                    profileId = "p1",
                    profileName = "Demo"
                )
            }
        }

        composeRule.onNodeWithText("Slidekick").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Settings").assertIsDisplayed().performClick()
        assertEquals(1, settingsClicks)

        composeRule.onNodeWithText("Albums").performScrollTo().performClick()
        assertEquals(MainNavItem.Albums, selectedTab)

        composeRule.onNodeWithText("Search").performScrollTo().performClick()
        assertEquals(MainNavItem.Search, selectedTab)
    }

    @Test
    fun settingsScreenUsesCompactChipsAndPinDialogAcceptsTouchOnPortraitPhone() {
        val immich = FakeImmich(handler = { respondJson("{}") })
        val cacheManager = object : MediaCacheManager {
            override suspend fun diskCacheSizeBytes(): Long = 0L
            override suspend fun clearCaches() = Unit
        }
        val vm = SettingsViewModel(
            repository = immich.repository,
            sessionManager = immich.sessionManager(tempFolder.newFolder("mobile-settings")),
            screensaverFeedLoader = ScreensaverFeedLoader(immich.apiService),
            mediaCacheManager = cacheManager,
            diagnosticsRunner = ServerDiagnosticsRunner(immich.apiService, MonotonicClock { 0L })
        )

        composeRule.setContent {
            SlidekickTheme {
                SettingsScreen(
                    viewModel = vm,
                    onForgotPin = {},
                    onBackClick = {}
                )
            }
        }

        composeRule.onNode(hasText("Viewer & Slideshow") and hasClickAction())
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("Standard (Preview)").assertIsDisplayed()
        composeRule.onNodeWithText("Full-screen photo quality").performClick()
        composeRule.onNodeWithText("4K / Fullsize").assertIsDisplayed()
    }

    @Test
    fun pinEntryDialogAcceptsTouchTapsOnPortraitPhone() {
        var submittedPin: String? = null

        composeRule.setContent {
            SlidekickTheme {
                PinEntryDialog(
                    title = "Enter PIN",
                    subtitle = "Alice",
                    onDismiss = {},
                    onPinComplete = { submittedPin = it }
                )
            }
        }

        composeRule.onNodeWithText("1").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("2").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("3").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("4").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("1234", submittedPin)
    }

    @Test
    fun assetViewerSupportsTouchTapSwipeAndCloseOnPortraitPhone() {
        val imageUri = "memory://test-viewer-sample"
        val cacheKey = MemoryCache.Key(imageUri)
        val memoryCache = SingletonImageLoader.get(ApplicationProvider.getApplicationContext()).memoryCache
        memoryCache?.set(cacheKey, MemoryCache.Value(ColorImage(color = 0xFF336699.toInt(), width = 64, height = 64)))
        try {
            val assets = listOf(
                TimelineAsset(
                    id = "a1",
                    takenAt = LocalDateTime.of(2025, 6, 10, 12, 0),
                    isImage = true,
                    isFavorite = false,
                    duration = null,
                    thumbhash = null,
                    city = "Bengaluru",
                    country = "India"
                ),
                TimelineAsset(
                    id = "a2",
                    takenAt = LocalDateTime.of(2025, 6, 9, 14, 0),
                    isImage = true,
                    isFavorite = false,
                    duration = null,
                    thumbhash = null,
                    city = "Mysuru",
                    country = "India"
                )
            )
            val layout = TimelineLayout(
                months = listOf(TimelineMonth("2025-06-01", YearMonth.of(2025, 6), 2, assets)),
                columns = 4
            )
            var dismissedAt: AssetPosition? = null

            composeRule.setContent {
                SlidekickTheme {
                    val formats = rememberTimelineDateFormats()
                    AssetViewer(
                        layout = layout,
                        startPosition = AssetPosition(0, 0),
                        formats = formats,
                        thumbnailUrl = { imageUri },
                        previewUrl = { imageUri },
                        videoUrl = { null },
                        createPlayer = { error("Unused for still images") },
                        onLoadMonth = {},
                        onDismiss = { dismissedAt = it }
                    )
                }
            }

            composeRule.onNodeWithText("1 of 2").assertIsDisplayed()
            composeRule.onNodeWithText("Can't load this photo").assertDoesNotExist()

            // Swipe left moves to the next photo.
            composeRule.onNode(isDialog()).performTouchInput { swipeLeft() }
            composeRule.onNodeWithText("2 of 2").assertIsDisplayed()

            // Swipe right moves back to the previous photo.
            composeRule.onNode(isDialog()).performTouchInput { swipeRight() }
            composeRule.onNodeWithText("1 of 2").assertIsDisplayed()

            // Tap immediately hides details (without waiting for the 4s auto-hide timer), then restores them.
            composeRule.onNode(isDialog()).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("1 of 2").assertDoesNotExist()

            composeRule.onNode(isDialog()).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("1 of 2").assertIsDisplayed()

            composeRule.onNodeWithContentDescription("Close").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertNotNull(dismissedAt)
            assertEquals(AssetPosition(0, 0), dismissedAt)
        } finally {
            memoryCache?.remove(cacheKey)
        }
    }
}
