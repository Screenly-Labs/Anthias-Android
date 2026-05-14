package io.screenly.anthias.android.backend.dto

import kotlinx.serialization.Serializable

@Serializable
data class PlaybackErrorResponse(
    val id: Long,
    val assetId: String,
    val assetName: String?,
    val errorMessage: String,
    val timestamp: String
)
