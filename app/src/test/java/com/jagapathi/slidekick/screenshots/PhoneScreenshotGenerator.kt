package com.jagapathi.slidekick.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.core.DataStore
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import coil3.EventListener
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.jagapathi.slidekick.data.AppSettings
import com.jagapathi.slidekick.data.AppTheme
import com.jagapathi.slidekick.data.MediaCacheManager
import com.jagapathi.slidekick.data.PhotoQuality
import com.jagapathi.slidekick.data.PreferenceRepository
import com.jagapathi.slidekick.data.ProfileAvatarStore
import com.jagapathi.slidekick.data.ProfileSessionManager
import com.jagapathi.slidekick.data.ViewerPreferences
import com.jagapathi.slidekick.model.AuthMethod
import com.jagapathi.slidekick.model.ImmichCredentials
import com.jagapathi.slidekick.model.TimelineQuery
import com.jagapathi.slidekick.model.UserProfile
import com.jagapathi.slidekick.network.AuthInterceptor
import com.jagapathi.slidekick.network.ImmichApiService
import com.jagapathi.slidekick.network.ServerDiagnosticsRunner
import com.jagapathi.slidekick.screensaver.ScreensaverFeedLoader
import com.jagapathi.slidekick.ui.albums.AlbumsScreen
import com.jagapathi.slidekick.ui.albums.AlbumsUiState
import com.jagapathi.slidekick.ui.albums.AlbumsViewModel
import com.jagapathi.slidekick.ui.main.components.MainNavItem
import com.jagapathi.slidekick.ui.main.components.TopNavigationBar
import com.jagapathi.slidekick.ui.search.PlacesUiState
import com.jagapathi.slidekick.ui.search.SearchScreen
import com.jagapathi.slidekick.ui.search.SearchViewModel
import com.jagapathi.slidekick.ui.settings.SettingsScreen
import com.jagapathi.slidekick.ui.settings.SettingsViewModel
import com.jagapathi.slidekick.ui.theme.SlidekickTheme
import com.jagapathi.slidekick.ui.timeline.AssetPosition
import com.jagapathi.slidekick.ui.timeline.AssetViewer
import com.jagapathi.slidekick.ui.timeline.HomeTimelineScreen
import com.jagapathi.slidekick.ui.timeline.MemoriesViewModel
import com.jagapathi.slidekick.ui.timeline.TimelineDefaults
import com.jagapathi.slidekick.ui.timeline.TimelineLayout
import com.jagapathi.slidekick.ui.timeline.TimelineUiState
import com.jagapathi.slidekick.ui.timeline.TimelineViewModel
import com.jagapathi.slidekick.ui.timeline.rememberTimelineDateFormats
import com.jagapathi.slidekick.ui.video.VideoPlayerFactory
import com.jagapathi.slidekick.util.MonotonicClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Opt-in Robolectric Native Graphics generator for portrait phone screenshots in
 * `fastlane/metadata/android/en-US/images/phoneScreenshots/` (1080×1920, 9:16).
 *
 * Skipped during normal `./gradlew testDebugUnitTest` runs. Run via `./tools/update-screenshots.sh`
 * (or pass `-Dslidekick.generateScreenshots=true` while `tools/mock-immich-server/mock_immich_server.py`
 * is running).
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalTestApi::class, ExperimentalTvMaterial3Api::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class PhoneScreenshotGenerator {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var outputDir: File
    private lateinit var serverUrl: String
    private lateinit var repository: PreferenceRepository
    private lateinit var apiService: ImmichApiService
    private lateinit var mediaHttpClient: OkHttpClient
    private lateinit var profile: UserProfile
    private val imageTracker = ImageLoadTracker()

    @Before
    fun setUp() {
        Assume.assumeTrue(
            "Set -Dslidekick.generateScreenshots=true (or run tools/update-screenshots.sh) to regenerate screenshots",
            java.lang.Boolean.getBoolean("slidekick.generateScreenshots")
        )

        serverUrl = (System.getProperty("slidekick.screenshots.serverUrl") ?: "http://127.0.0.1:2283").trimEnd('/')
        outputDir = resolveOutputDir()
        outputDir.mkdirs()

        val baseClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        val tempRepo = PreferenceRepository(
            InMemoryDataStore(AppSettings(theme = AppTheme.Dark)),
            CoroutineScope(Dispatchers.Unconfined)
        )
        val bootstrapApi = ImmichApiService(
            client = ImmichApiService.createDefaultClient(baseClient),
            config = tempRepo
        )
        val login = runBlocking {
            bootstrapApi.login(serverUrl, "demo@example.com", "password")
        }
        profile = UserProfile(
            id = UserProfile.idFor(serverUrl, login.userId),
            name = login.name?.takeIf { it.isNotBlank() } ?: "Demo User",
            profilePictureUrl = null,
            credentials = ImmichCredentials(
                serverUrl = serverUrl,
                accessToken = login.accessToken,
                authMethod = AuthMethod.SessionToken
            ),
            email = login.userEmail?.takeIf { it.isNotBlank() } ?: "demo@example.com",
            userId = login.userId
        )

        repository = PreferenceRepository(
            InMemoryDataStore(
                AppSettings(
                    theme = AppTheme.Dark,
                    profiles = listOf(profile),
                    activeProfileId = profile.id,
                    viewer = ViewerPreferences(photoQuality = PhotoQuality.Fullsize)
                )
            ),
            CoroutineScope(Dispatchers.Unconfined)
        )
        apiService = ImmichApiService(
            client = ImmichApiService.createDefaultClient(baseClient),
            config = repository
        )
        mediaHttpClient = baseClient.newBuilder()
            .addNetworkInterceptor(AuthInterceptor(repository))
            .build()

        val appContext = ApplicationProvider.getApplicationContext<Application>()
        imageTracker.reset()
        val imageLoader = ImageLoader.Builder(appContext)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { mediaHttpClient }))
            }
            .eventListenerFactory { imageTracker }
            .crossfade(0)
            .build()
        SingletonImageLoader.setUnsafe(imageLoader)
    }

    @Test
    fun capturePhoneTimeline() {
        val timelineVm = TimelineViewModel(
            query = TimelineQuery.Library,
            apiService = apiService,
            repository = repository,
            videoPlayerFactory = noopPlayerFactory()
        ).apply { setColumns(TimelineDefaults.CompactColumns) }
        val memoriesVm = MemoriesViewModel(
            apiService = apiService,
            repository = repository,
            videoPlayerFactory = noopPlayerFactory(),
            clock = MonotonicClock { 1_000L }
        )

        composeRule.setContent {
            ScreenshotFrame {
                MainTabShell(selectedTab = MainNavItem.Home, profile = profile) {
                    HomeTimelineScreen(
                        refreshTick = 0,
                        onRefreshingChange = {},
                        onSignInAgain = {},
                        memoriesViewModel = memoriesVm,
                        timelineViewModel = timelineVm
                    )
                }
            }
        }

        waitUntilReady {
            val state = timelineVm.state.value as? TimelineUiState.Ready ?: return@waitUntilReady false
            state.layout.columns == TimelineDefaults.CompactColumns &&
                state.layout.months.firstOrNull()?.assets?.isNotEmpty() == true &&
                memoriesVm.state.value.memories.isNotEmpty()
        }
        composeRule.mainClock.advanceTimeBy(3_000L)
        waitForImages(minCompleted = 14)

        saveRootScreenshot("1.jpg")
    }

    @Test
    fun capturePhonePhotoViewer() {
        val timelineVm = createLoadedTimelineViewModel()
        val layout = (timelineVm.state.value as TimelineUiState.Ready).layout
        val position = findPreferredPhotoPosition(layout)

        composeRule.setContent {
            ScreenshotFrame {
                val formats = rememberTimelineDateFormats()
                AssetViewer(
                    layout = layout,
                    startPosition = position,
                    formats = formats,
                    thumbnailUrl = timelineVm::thumbnailUrl,
                    previewUrl = timelineVm::previewUrl,
                    videoUrl = timelineVm::videoUrl,
                    createPlayer = noopPlayerFactory()::create,
                    onLoadMonth = { timelineVm.loadMonths(it..it) },
                    onDismiss = {},
                    fullsizeUrl = timelineVm::fullsizeUrl,
                    viewerPreferences = ViewerPreferences(photoQuality = PhotoQuality.Preview),
                    loadAssetInfo = timelineVm::loadAssetInfo,
                    loadStack = timelineVm::loadStack
                )
            }
        }

        waitForImages(minCompleted = 1)
        composeRule.waitForIdle()

        saveDialogScreenshot("2.jpg")
    }

    @Test
    fun capturePhoneDetailsDrawer() {
        val timelineVm = createLoadedTimelineViewModel()
        val layout = (timelineVm.state.value as TimelineUiState.Ready).layout
        val position = findPreferredPhotoPosition(layout)

        composeRule.setContent {
            ScreenshotFrame {
                val formats = rememberTimelineDateFormats()
                AssetViewer(
                    layout = layout,
                    startPosition = position,
                    formats = formats,
                    thumbnailUrl = timelineVm::thumbnailUrl,
                    previewUrl = timelineVm::previewUrl,
                    videoUrl = timelineVm::videoUrl,
                    createPlayer = noopPlayerFactory()::create,
                    onLoadMonth = { timelineVm.loadMonths(it..it) },
                    onDismiss = {},
                    fullsizeUrl = timelineVm::fullsizeUrl,
                    viewerPreferences = ViewerPreferences(photoQuality = PhotoQuality.Fullsize),
                    loadAssetInfo = timelineVm::loadAssetInfo,
                    loadStack = timelineVm::loadStack
                )
            }
        }

        waitForImages(minCompleted = 1)
        composeRule.onNodeWithText("Details").performScrollTo().performClick()
        waitUntilReady {
            composeRule.onAllNodes(hasText("MP", substring = true))
                .fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodes(hasText("ISO", substring = true))
                    .fetchSemanticsNodes().isNotEmpty()
        }
        waitForImages(minCompleted = 1)

        saveDialogScreenshot("3.jpg")
    }

    @Test
    fun capturePhoneAlbums() {
        val albumsVm = AlbumsViewModel(
            apiService = apiService,
            repository = repository,
            clock = MonotonicClock { 1_000L }
        )

        composeRule.setContent {
            ScreenshotFrame {
                MainTabShell(selectedTab = MainNavItem.Albums, profile = profile) {
                    AlbumsScreen(
                        onAlbumClick = {},
                        focusAlbumId = null,
                        onAlbumFocused = {},
                        viewModel = albumsVm
                    )
                }
            }
        }

        waitUntilReady { albumsVm.state.value is AlbumsUiState.Ready }
        waitForImages(minCompleted = 6)

        saveRootScreenshot("4.jpg")
    }

    @Test
    fun capturePhoneSearchAndPlaces() {
        val searchVm = SearchViewModel(
            apiService = apiService,
            repository = repository,
            videoPlayerFactory = noopPlayerFactory(),
            clock = MonotonicClock { 1_000L }
        )

        composeRule.setContent {
            ScreenshotFrame {
                MainTabShell(selectedTab = MainNavItem.Search, profile = profile) {
                    SearchScreen(
                        onPlaceClick = {},
                        focusPlaceId = null,
                        onPlaceFocused = {},
                        viewModel = searchVm
                    )
                }
            }
        }

        waitUntilReady { searchVm.placesState.value is PlacesUiState.Ready }
        waitForImages(minCompleted = 6)

        saveRootScreenshot("5.jpg")
    }

    @Test
    fun capturePhoneSettings() {
        val sessionManager = ProfileSessionManager(
            repository = repository,
            apiService = apiService,
            avatarStore = ProfileAvatarStore(tempFolder.newFolder("phone-avatars-settings")),
            clearMediaCaches = {},
            clockMillis = { 1_000L }
        )
        val cacheManager = object : MediaCacheManager {
            override suspend fun diskCacheSizeBytes(): Long = 48L * 1024L * 1024L
            override suspend fun clearCaches() = Unit
        }
        val settingsVm = SettingsViewModel(
            repository = repository,
            sessionManager = sessionManager,
            screensaverFeedLoader = ScreensaverFeedLoader(apiService),
            mediaCacheManager = cacheManager,
            diagnosticsRunner = ServerDiagnosticsRunner(apiService, MonotonicClock { 1_000L })
        )

        composeRule.setContent {
            ScreenshotFrame {
                SettingsScreen(
                    viewModel = settingsVm,
                    onForgotPin = {},
                    onBackClick = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNode(hasText("Viewer & Slideshow") and hasClickAction())
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        saveRootScreenshot("6.jpg")
    }

    private fun createLoadedTimelineViewModel(): TimelineViewModel {
        val vm = TimelineViewModel(
            query = TimelineQuery.Library,
            apiService = apiService,
            repository = repository,
            videoPlayerFactory = noopPlayerFactory()
        ).apply { setColumns(TimelineDefaults.CompactColumns) }
        waitUntilReady {
            val state = vm.state.value as? TimelineUiState.Ready ?: return@waitUntilReady false
            state.layout.months.isNotEmpty()
        }
        val monthsCount = (vm.state.value as TimelineUiState.Ready).layout.months.size
        val toLoad = minOf(monthsCount - 1, 14)
        vm.loadMonths(0..toLoad)
        waitUntilReady {
            val state = vm.state.value as? TimelineUiState.Ready ?: return@waitUntilReady false
            (0..toLoad).all { idx -> state.layout.months[idx].assets?.isNotEmpty() == true }
        }
        return vm
    }

    private fun findPreferredPhotoPosition(layout: TimelineLayout): AssetPosition {
        var bestWithCityAndFeature: AssetPosition? = null
        var bestWithCity: AssetPosition? = null
        var firstPhoto: AssetPosition? = null

        for (monthIdx in layout.months.indices) {
            val assets = layout.months[monthIdx].assets.orEmpty()
            for (assetIdx in assets.indices) {
                val asset = assets[assetIdx]
                if (!asset.isImage) continue
                val pos = AssetPosition(monthIdx, assetIdx)
                if (firstPhoto == null) firstPhoto = pos
                val hasCity = !asset.city.isNullOrBlank()
                val hasFeature = asset.livePhotoVideoId != null || (asset.stackCount > 1)
                if (hasCity && hasFeature && bestWithCityAndFeature == null) {
                    bestWithCityAndFeature = pos
                }
                if (hasCity && bestWithCity == null) {
                    bestWithCity = pos
                }
            }
        }
        return bestWithCityAndFeature ?: bestWithCity ?: firstPhoto ?: AssetPosition(0, 0)
    }

    private fun waitUntilReady(timeoutMs: Long = 20_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            if (condition()) return
            Thread.sleep(50)
        }
        composeRule.waitForIdle()
        check(condition()) { "Timed out waiting for UI state after ${timeoutMs}ms" }
    }

    private fun waitForImages(minCompleted: Int, timeoutMs: Long = 25_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var settledAt = 0L
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            val completed = imageTracker.completedCount.get()
            val inFlight = imageTracker.inFlightCount.get()
            if (completed >= minCompleted && inFlight == 0) {
                if (settledAt == 0L) {
                    settledAt = System.currentTimeMillis()
                } else if (System.currentTimeMillis() - settledAt >= 300L) {
                    composeRule.waitForIdle()
                    return
                }
            } else {
                settledAt = 0L
            }
            Thread.sleep(50)
        }
        composeRule.waitForIdle()
    }

    private fun saveRootScreenshot(filename: String) {
        composeRule.waitForIdle()
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        writeScaledJpeg(bitmap, filename)
    }

    private fun saveDialogScreenshot(filename: String) {
        composeRule.waitForIdle()
        val bitmap = composeRule.onNode(isDialog()).captureToImage().asAndroidBitmap()
        writeScaledJpeg(bitmap, filename)
    }

    private fun writeScaledJpeg(source: Bitmap, filename: String) {
        val scaled = if (source.width == TARGET_WIDTH && source.height == TARGET_HEIGHT) {
            source
        } else {
            val out = Bitmap.createBitmap(TARGET_WIDTH, TARGET_HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(
                source,
                null,
                android.graphics.Rect(0, 0, TARGET_WIDTH, TARGET_HEIGHT),
                paint
            )
            out
        }
        val target = File(outputDir, filename)
        FileOutputStream(target).use { stream ->
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
        }
    }

    private fun resolveOutputDir(): File {
        System.getProperty("slidekick.screenshots.outputDir")?.takeIf { it.isNotBlank() }?.let {
            return File(it)
        }
        val cwd = File(System.getProperty("user.dir") ?: ".")
        val rel = "fastlane/metadata/android/en-US/images/phoneScreenshots"
        val candidates = listOf(
            File(cwd, rel),
            File(cwd.parentFile ?: cwd, rel)
        )
        return candidates.firstOrNull { it.parentFile?.exists() == true } ?: File(cwd, rel)
    }

    private fun noopPlayerFactory() = VideoPlayerFactory {
        StillFrameVideoPlayer(durationMs = 26_000L, positionMs = 0L)
    }

    @Composable
    private fun ScreenshotFrame(content: @Composable () -> Unit) {
        SlidekickTheme(appTheme = AppTheme.Dark) {
            Surface(modifier = Modifier.fillMaxSize()) {
                content()
            }
        }
    }

    @Composable
    private fun MainTabShell(
        selectedTab: MainNavItem,
        profile: UserProfile,
        content: @Composable () -> Unit
    ) {
        val tabRequesters = remember { MainNavItem.entries.associateWith { FocusRequester() } }
        Column(modifier = Modifier.fillMaxSize()) {
            Box(Modifier.focusGroup().focusRestorer()) {
                TopNavigationBar(
                    selectedItem = selectedTab,
                    onItemSelected = {},
                    onRefreshClick = {},
                    isRefreshing = false,
                    onSettingsClick = {},
                    onSwitchProfileClick = {},
                    onAddProfileClick = {},
                    onSignOutClick = {},
                    showSwitchProfile = false,
                    tabFocusRequesters = tabRequesters,
                    profileId = profile.id,
                    profileName = profile.name,
                    profileEmail = profile.email
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .focusGroup()
            ) {
                content()
            }
        }
    }

    private class ImageLoadTracker : EventListener() {
        val inFlightCount = AtomicInteger(0)
        val completedCount = AtomicInteger(0)

        fun reset() {
            inFlightCount.set(0)
            completedCount.set(0)
        }

        override fun onStart(request: ImageRequest) {
            inFlightCount.incrementAndGet()
        }

        override fun onSuccess(request: ImageRequest, result: SuccessResult) {
            inFlightCount.decrementAndGet()
            completedCount.incrementAndGet()
        }

        override fun onError(request: ImageRequest, result: ErrorResult) {
            inFlightCount.decrementAndGet()
        }

        override fun onCancel(request: ImageRequest) {
            inFlightCount.decrementAndGet()
        }
    }

    private class InMemoryDataStore(initial: AppSettings) : DataStore<AppSettings> {
        private val state = MutableStateFlow(initial)
        override val data: Flow<AppSettings> = state
        override suspend fun updateData(transform: suspend (t: AppSettings) -> AppSettings): AppSettings =
            transform(state.value).also { state.value = it }
    }

    private class StillFrameVideoPlayer(
        private val durationMs: Long,
        private val positionMs: Long
    ) : SimpleBasePlayer(Looper.getMainLooper()) {

        override fun getState(): State {
            val commands = Player.Commands.Builder()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_STOP)
                .add(Player.COMMAND_SET_MEDIA_ITEM)
                .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_TIMELINE)
                .add(Player.COMMAND_SET_VIDEO_SURFACE)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_RELEASE)
                .build()
            val item = MediaItemData.Builder("demo-video")
                .setDurationUs(durationMs * 1000L)
                .build()
            return State.Builder()
                .setAvailableCommands(commands)
                .setPlaybackState(Player.STATE_READY)
                .setPlayWhenReady(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaylist(listOf(item))
                .setContentPositionMs(PositionSupplier.getConstant(positionMs))
                .setContentBufferedPositionMs(PositionSupplier.getConstant(durationMs))
                .build()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> =
            Futures.immediateVoidFuture()

        override fun handlePrepare(): ListenableFuture<*> =
            Futures.immediateVoidFuture()

        override fun handleStop(): ListenableFuture<*> =
            Futures.immediateVoidFuture()

        override fun handleRelease(): ListenableFuture<*> =
            Futures.immediateVoidFuture()

        override fun handleSetMediaItems(
            mediaItems: List<androidx.media3.common.MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<*> = Futures.immediateVoidFuture()

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int
        ): ListenableFuture<*> = Futures.immediateVoidFuture()

        override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> =
            Futures.immediateVoidFuture()

        override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> =
            Futures.immediateVoidFuture()
    }

    companion object {
        private const val TARGET_WIDTH = 1080
        private const val TARGET_HEIGHT = 1920
        private const val JPEG_QUALITY = 90
    }
}
