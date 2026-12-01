package io.screenly.labs.anthias.backend.models

import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.validation.ApiError
import io.screenly.labs.anthias.backend.validation.JsonFields
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.net.URI
import java.net.URISyntaxException

/*
 * Touch: interactive web pages and touch to start, as in Anthias (`app/models.py`). `interactive`,
 * `idle_timeout_s` and `allowed_sites` live in the asset's metadata; `touch_home` is a column.
 */

const val IDLE_TIMEOUT_S_DEFAULT = 60
const val IDLE_TIMEOUT_S_MIN = 5
const val IDLE_TIMEOUT_S_MAX = 3600

/** Caps on `allowed_sites`, so a pasted blob can't grow the row or the per-navigation check. */
const val MAX_ALLOWED_SITES = 50
const val MAX_ALLOWED_SITE_LEN = 260

const val TOUCH_HOME_ERROR = "Only an interactive web page asset can be the touch home asset."

private const val MAX_HOST_LEN = 253
private const val BAD_SITES_SHOWN = 5
private const val HTTP_PORT = 80
private const val HTTPS_PORT = 443
private val HOST_LABEL = Regex("^(?!-)[a-z0-9-]{1,63}(?<!-)$")

/**
 * `metadata.idle_timeout_s` as an int in range. Garbage or a missing value is the default, not 0:
 * there is no "off", and 0 would reset the page the moment the finger lifts.
 */
fun clampIdleTimeout(value: JsonElement?): Int {
    val p = value as? JsonPrimitive ?: return IDLE_TIMEOUT_S_DEFAULT
    if (p.booleanOrNull != null && !p.isString) return IDLE_TIMEOUT_S_DEFAULT
    val n = p.contentOrNull?.toIntOrNull() ?: p.doubleOrNull?.toInt() ?: return IDLE_TIMEOUT_S_DEFAULT
    return n.coerceIn(IDLE_TIMEOUT_S_MIN, IDLE_TIMEOUT_S_MAX)
}

/** Only a JSON `true`: a hand-edited `"false"` must not open a screen to input. */
fun isInteractiveValue(value: JsonElement?): Boolean =
    (value as? JsonPrimitive)?.let { !it.isString && it.booleanOrNull == true } == true

val AssetEntity.isWebPage: Boolean get() = "web" in mimetype

val AssetEntity.isInteractive: Boolean get() = isInteractiveValue(metadataObject()["interactive"])

fun AssetEntity.idleTimeoutS(): Int = clampIdleTimeout(metadataObject()["idle_timeout_s"])

fun AssetEntity.allowedSites(): List<String> = normalizeAllowedSites(metadataObject()["allowed_sites"])

/** Only an interactive web page can be the touch home asset. */
val AssetEntity.canBeTouchHome: Boolean get() = isWebPage && isInteractive

private fun validHost(host: String): Boolean =
    host.isNotEmpty() && host.length <= MAX_HOST_LEN && host.split('.').all { HOST_LABEL.matches(it) }

/**
 * One `allowed_sites` entry in canonical form, or null if invalid: a host (`booking.example.com`),
 * a host and its subdomains (`*.example.com`), or an origin (`https://pay.example.com:8443`, any
 * path dropped). Lower-cased; IPv4 addresses pass as hosts; IPv6, credentials and other schemes
 * don't.
 */
@Suppress("ReturnCount") // one return per way an entry can be wrong
fun normalizeAllowedSite(value: JsonElement?): String? {
    val p = value as? JsonPrimitive ?: return null
    if (!p.isString) return null
    val entry = p.content.trim().lowercase()
    if (entry.isEmpty() || entry.length > MAX_ALLOWED_SITE_LEN) return null
    if ("://" in entry) {
        val uri = try {
            URI(entry)
        } catch (_: URISyntaxException) {
            return null
        }
        val host = uri.host.orEmpty()
        if (uri.scheme !in setOf("http", "https") || uri.rawUserInfo != null || !validHost(host)) return null
        return "${uri.scheme}://$host" + if (uri.port != -1) ":${uri.port}" else ""
    }
    val wildcard = entry.startsWith("*.")
    val host = if (wildcard) entry.removePrefix("*.") else entry
    if (!validHost(host)) return null
    return if (wildcard) "*.$host" else host
}

/** On read: valid entries, canonical and without duplicates, capped. Anything but a list is none. */
fun normalizeAllowedSites(value: JsonElement?): List<String> {
    val array = value as? JsonArray ?: return emptyList()
    return array.mapNotNull(::normalizeAllowedSite).distinct().take(MAX_ALLOWED_SITES)
}

/** On write (the v2 API): the canonical list, or a 400 naming the entries that aren't valid. */
fun validateAllowedSites(value: JsonElement?): List<String> {
    val array = value as? JsonArray ?: throw ApiError.field(
        "allowed_sites",
        "Expected a list of items but got type \"${value?.let { it::class.simpleName }}\".",
    )
    if (array.size > MAX_ALLOWED_SITES) {
        throw ApiError.field("allowed_sites", "Not a valid site list: at most $MAX_ALLOWED_SITES entries.")
    }
    val bad = array.filter { normalizeAllowedSite(it) == null }
    if (bad.isNotEmpty()) {
        throw ApiError.field(
            "allowed_sites",
            "Not a valid site (use a host such as booking.example.com, *.example.com, or an origin such as " +
                "https://pay.example.com): " +
                bad.take(BAD_SITES_SHOWN).joinToString(", ") { (it as? JsonPrimitive)?.content ?: it.toString() },
        )
    }
    return array.mapNotNull(::normalizeAllowedSite).distinct()
}

/**
 * The write side of `interactive`, `idle_timeout_s` and `allowed_sites`, folded into [metadata]
 * (Anthias's `_fold_interactive`). `interactive: false` and an empty list drop their keys, so an
 * ordinary asset's metadata stays clean; the idle timeout is kept, so switching interactive off and
 * on again keeps a tuned value. Returns whether any of them was in the request.
 */
fun foldTouchFields(f: JsonFields, metadata: MutableMap<String, JsonElement>): Boolean {
    val interactive = f.boolean("interactive")
    val idle = f.long("idle_timeout_s", min = IDLE_TIMEOUT_S_MIN.toLong(), max = IDLE_TIMEOUT_S_MAX.toLong())
    val sites = if (f.has("allowed_sites")) validateAllowedSites(f.element("allowed_sites")) else null
    interactive?.let { if (it) metadata["interactive"] = JsonPrimitive(true) else metadata.remove("interactive") }
    idle?.let { metadata["idle_timeout_s"] = JsonPrimitive(it.toInt()) }
    sites?.let {
        if (it.isEmpty()) {
            metadata.remove(
                "allowed_sites"
            )
        } else {
            metadata["allowed_sites"] = JsonArray(it.map(::JsonPrimitive))
        }
    }
    return interactive != null || idle != null || sites != null
}

/**
 * Whether [url] is one an interactive page may open: the same scheme, host and port as one of
 * [origins] (the asset's own site, and where its own redirects landed), or a match for one of the
 * asset's [allowedSites]. Anything that isn't http or https is refused.
 */
@Suppress("ReturnCount")
fun isAllowedNavigation(url: String, origins: Set<String>, allowedSites: List<String>): Boolean {
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        return false
    }
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase() ?: return false
    if (scheme != "http" && scheme != "https") return false
    val origin = originOf(url) ?: return false
    if (origin in origins) return true
    return allowedSites.any { site ->
        when {
            "://" in site -> origin == originOf(site)
            site.startsWith("*.") -> site.removePrefix("*.").let { host == it || host.endsWith(".$it") }
            else -> host == site
        }
    }
}

/** `scheme://host[:port]`, lower-case, with the scheme's default port left out; null if not a web URL. */
@Suppress("ReturnCount") // one return per way a URL isn't a web origin
fun originOf(url: String): String? {
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        return null
    }
    val scheme = uri.scheme?.lowercase()?.takeIf { it == "http" || it == "https" } ?: return null
    val host = uri.host?.lowercase() ?: return null
    val port = uri.port.takeIf { it != -1 && it != defaultPort(scheme) }
    return "$scheme://$host" + (port?.let { ":$it" } ?: "")
}

private fun defaultPort(scheme: String) = if (scheme == "https") HTTPS_PORT else HTTP_PORT
