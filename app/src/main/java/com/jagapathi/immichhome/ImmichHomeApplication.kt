package com.jagapathi.immichhome

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.jagapathi.immichhome.data.PreferenceRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import javax.inject.Provider

@HiltAndroidApp
class ImmichHomeApplication : Application(), SingletonImageLoader.Factory {

    // Injected eagerly so DataStore reading and Keystore decryption start in parallel with
    // Activity launch and Compose setup rather than waiting for MainActivity.onCreate.
    @Inject
    lateinit var preferenceRepository: PreferenceRepository

    @Inject
    lateinit var imageLoader: Provider<ImageLoader>

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader.get()
}
