package io.screenly.labs.anthias.backend.dto

import kotlinx.serialization.Serializable

@Serializable
data class PlaybackErrorResponse(
    val id: Long,
    val assetId: String,
    val assetName: String?,
    val errorMessage: String,
    val timestamp: String
)
