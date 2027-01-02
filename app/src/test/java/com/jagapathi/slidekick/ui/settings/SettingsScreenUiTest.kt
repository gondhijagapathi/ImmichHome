package com.jagapathi.slidekick.ui.settings

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import com.jagapathi.slidekick.data.MediaCacheManager
import com.jagapathi.slidekick.network.ServerDiagnosticsRunner
import com.jagapathi.slidekick.screensaver.ScreensaverFeedLoader
import com.jagapathi.slidekick.testing.FakeImmich
import com.jagapathi.slidekick.testing.respondJson
import com.jagapathi.slidekick.ui.theme.SlidekickTheme
import com.jagapathi.slidekick.util.MonotonicClock
import io.ktor.http.HttpStatusCode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class SettingsScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun dpadTraversesAllCategoriesAndOperatesViewerDiagnosticsCacheAndSourceCodeQr() {
        var now = 200L
        val immich = FakeImmich(
            handler = { request ->
                when (request.url.encodedPath) {
                    "/api/server/ping" -> {
                        now += 12L
                        respondJson("""{"res":"pong"}""")
                    }
                    "/api/server/version" -> respondJson("""{"major":3,"minor":2,"patch":2}""")
                    "/api/users/me" -> respondJson("""{"id":"user-1","name":"Demo User","email":"user@example.com"}""")
                    else -> respondJson("{}", HttpStatusCode.NotFound)
                }
            }
        )
        var clearedCount = 0
        var fakeBytes = 10_485_760L
        val cacheManager = object : MediaCacheManager {
            override suspend fun diskCacheSizeBytes(): Long = fakeBytes
            override suspend fun clearCaches() {
                clearedCount++
                fakeBytes = 0L
            }
        }
        val vm = SettingsViewModel(
            repository = immich.repository,
            sessionManager = immich.sessionManager(tempFolder.newFolder("settings-ui")),
            screensaverFeedLoader = ScreensaverFeedLoader(immich.apiService),
            mediaCacheManager = cacheManager,
            diagnosticsRunner = ServerDiagnosticsRunner(immich.apiService, MonotonicClock { now })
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

        // Initial focus lands on Appearance category; D-pad Down moves through every category.
        val appearanceNode = composeRule.onNode(hasText("Appearance") and hasClickAction())
        appearanceNode.assertIsFocused()

        appearanceNode.performKeyInput { pressKey(Key.DirectionDown) }
        val viewerCategory = composeRule.onNode(hasText("Viewer & Slideshow") and hasClickAction())
        viewerCategory.assertIsFocused()

        // Press remote OK (DirectionCenter) to select Viewer & Slideshow.
        viewerCategory.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Standard (Preview)").assertIsDisplayed()
        composeRule.onNodeWithText("Full-screen photo quality").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("4K / Fullsize").assertIsDisplayed()

        // Navigate down to Server & About via D-pad and press OK.
        viewerCategory.performKeyInput {
            pressKey(Key.DirectionDown) // Screensaver
            pressKey(Key.DirectionDown) // Profile
            pressKey(Key.DirectionDown) // Server & About
        }
        val aboutCategory = composeRule.onNode(hasText("Server & About") and hasClickAction())
        aboutCategory.assertIsFocused()
        aboutCategory.performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onNodeWithText("Test server connection").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodes(hasText("Connected · 12 ms")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Immich server v3.2.2").assertIsDisplayed()

        val aboutList = composeRule.onNode(hasScrollToNodeAction())
        aboutList.performScrollToNode(hasText("Clear photo cache"))
        composeRule.onNodeWithText("Clear photo cache").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodes(hasText("Photo cache cleared.")).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, clearedCount)

        aboutList.performScrollToNode(hasText("Source code on GitHub"))
        composeRule.onNodeWithText("Source code on GitHub").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription("QR code for the Slidekick GitHub repository")
            .assertIsDisplayed()
        composeRule.onNodeWithText(SettingsViewModel.SOURCE_CODE_URL).assertIsDisplayed()
        composeRule.onNodeWithText("Close").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodes(hasText("Close")).fetchSemanticsNodes().isEmpty()
        }

        aboutList.performScrollToNode(hasText("Privacy policy"))
        composeRule.onNodeWithText("Privacy policy").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription("QR code for the Slidekick privacy policy")
            .assertIsDisplayed()
        composeRule.onNodeWithText(SettingsViewModel.PRIVACY_POLICY_URL).assertIsDisplayed()
        composeRule.onNodeWithText("Close").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodes(hasText("Close")).fetchSemanticsNodes().isEmpty()
        }

        aboutList.performScrollToNode(hasText("Buy me a coffee"))
        composeRule.onNodeWithText("Buy me a coffee").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription("QR code for the Slidekick Buy Me a Coffee page")
            .assertIsDisplayed()
        composeRule.onNodeWithText(SettingsViewModel.SUPPORT_URL).assertIsDisplayed()
        composeRule.onNodeWithText("Close").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodes(hasText("Close")).fetchSemanticsNodes().isEmpty()
        }
    }
}
