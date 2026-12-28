package com.jagapathi.slidekick.di

import javax.inject.Qualifier

/**
 * The HTTP client for images and videos, which adds the session token to requests for the signed-in
 * server since those requests are made by libraries rather than [com.jagapathi.slidekick.network.ImmichApiService].
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MediaHttpClient
