package io.screenly.labs.anthias.backend.dto

import kotlinx.serialization.Serializable

@Serializable
data class ErrorResponse(
    val error: String,
    val detail: String? = null
)
