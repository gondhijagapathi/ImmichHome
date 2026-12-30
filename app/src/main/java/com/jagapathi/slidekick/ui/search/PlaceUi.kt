package com.jagapathi.slidekick.ui.search

import androidx.compose.runtime.Immutable
import com.jagapathi.slidekick.model.ImmichAssetDto
import com.jagapathi.slidekick.ui.components.GridRows

/** One city card shown on the Search & Places tab. */
@Immutable
data class PlaceUi(
    /** Case-folded unique key used for LazyVerticalGrid keys and focus restoration. */
    val id: String,
    val city: String,
    val state: String?,
    val country: String?,
    val coverAssetId: String,
    val coverThumbhash: String?,
    val coverUrl: String
) {
    val subtitle: String?
        get() = listOfNotNull(
            state?.takeIf { it.isNotBlank() && !it.equals(city, ignoreCase = true) },
            country?.takeIf { it.isNotBlank() }
        ).joinToString(", ").takeIf { it.isNotEmpty() }
}

/**
 * Turns the representative city assets from `GET /api/search/cities` into sorted, deduplicated
 * [PlaceUi] cards.
 */
internal fun List<ImmichAssetDto>.toPlaces(thumbnailUrl: (assetId: String) -> String): List<PlaceUi> {
    val seen = LinkedHashSet<String>()
    val result = ArrayList<PlaceUi>(size)
    for (asset in this) {
        if (!asset.isTimelineVisible) continue
        val city = asset.exifInfo?.city?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        val state = asset.exifInfo.state?.trim()?.takeIf { it.isNotEmpty() }
        val country = asset.exifInfo.country?.trim()?.takeIf { it.isNotEmpty() }
        val key = placeKey(city, state, country)
        if (!seen.add(key)) continue
        result += PlaceUi(
            id = key,
            city = city,
            state = state,
            country = country,
            coverAssetId = asset.id,
            coverThumbhash = asset.thumbhash?.takeIf { it.isNotBlank() },
            coverUrl = thumbnailUrl(asset.id)
        )
    }
    return result.sortedWith(
        compareBy(String.CASE_INSENSITIVE_ORDER) { it: PlaceUi -> it.city }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.state.orEmpty() }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.country.orEmpty() }
    )
}

internal fun placeKey(city: String, state: String?, country: String?): String {
    val trimmedCity = city.trim()
    val effectiveState = state?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals(trimmedCity, ignoreCase = true) }
        ?.lowercase()
        .orEmpty()
    val effectiveCountry = country?.trim()?.takeIf { it.isNotEmpty() }?.lowercase().orEmpty()
    return "${trimmedCity.lowercase()}|$effectiveState|$effectiveCountry"
}

/** Grid row mapping for vertical [com.jagapathi.slidekick.ui.components.ColumnFocus] across Places cards. */
internal fun placeRows(places: List<PlaceUi>, columns: Int): GridRows<String> {
    val ids = places.map { it.id }
    val indices = HashMap<String, Int>(ids.size)
    ids.forEachIndexed { index, id -> indices[id] = index }
    return GridRows(columns, ids.size, cellAt = ids::get, indexOf = indices::get)
}
