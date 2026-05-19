package io.screenly.anthias.android.backend.dto

import kotlinx.serialization.Serializable

@Serializable
data class ErrorResponse(
    val error: String,
    val detail: String? = null
)
