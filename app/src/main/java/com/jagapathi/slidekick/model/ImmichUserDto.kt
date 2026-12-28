package com.jagapathi.slidekick.model

import com.jagapathi.slidekick.util.InstantSerializer
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class ImmichUserDto(
    val id: String,
    val email: String? = null,
    val name: String? = null,
    val profileImagePath: String? = null,
    @Serializable(with = InstantSerializer::class) val profileChangedAt: Instant? = null
)
