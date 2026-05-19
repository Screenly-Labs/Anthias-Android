package io.screenly.anthias.android.backend.models

data class Asset(
    val assetId: String,
    val name: String?,
    val uri: String?,
    val mimetype: String?,
    val startDate: Long?,
    val endDate: Long?,
    val duration: Long?,           // user override, ms
    val defaultDurationMs: Long,  // auto-detected, ms
    val isEnabled: Boolean,
    val nocache: Boolean,
    val playOrder: Int,
    val playDays: List<Int>?,
    val playTimeFrom: String?,
    val playTimeTo: String?,
    val refreshIntervalS: Int?,
    val width: Int?,
    val height: Int?,
)

val Asset.isActive: Boolean
    get() = isEnabled
