package io.screenly.anthias.android.crash

import io.sentry.Breadcrumb
import io.sentry.SentryEvent
import io.sentry.protocol.User

/**
 * Strips anything that could identify a site from Sentry events and
 * breadcrumbs: URLs, file paths, IP addresses, host names and e-mail
 * addresses in messages, plus the request, user and server name.
 */
object SentryScrubber {
    /** Fewer colons than this is a time or a port, not an IPv6 address. */
    private const val MIN_IPV6_COLONS = 3

    private val URL = Regex("""\b[a-zA-Z][a-zA-Z0-9+.\-]*:/{1,3}[^\s'"<>()\[\]{}]+""")
    private val EMAIL = Regex("""\b[\w.%+\-]+@[\w\-]+(?:\.[\w\-]+)+\b""")
    private val IPV4 = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")
    private val IPV6 = Regex("""(?<![\w:])(?:[0-9a-fA-F]{0,4}:){2,7}[0-9a-fA-F]{0,4}(?:%\w+)?(?![\w:])""")
    private val PATH = Regex("""(?<![\w.:/\[\]])/\w[^\s'"<>:,;()\[\]]*""")
    private val HOST = Regex("""\b(?:[a-z0-9](?:[a-z0-9\-]*[a-z0-9])?\.)+[a-z]{2,63}\b(?![.\w(])""")

    // Lower-case dotted names that are code, not hosts (package names in messages).
    private val CODE_ROOTS = setOf(
        "android", "androidx", "dalvik", "java", "javax", "kotlin", "kotlinx",
        "libcore", "okhttp3", "okio", "coil3", "sun",
    )
    private val CODE_PREFIXES = listOf("io.screenly.", "io.sentry.", "io.ktor.", "com.google.", "org.jetbrains.")

    fun scrub(text: String?): String? {
        if (text.isNullOrEmpty()) return text
        return text
            .replace(URL, "[url]")
            .replace(EMAIL, "[email]")
            .replace(IPV4, "[ip]")
            .replace(IPV6) { m ->
                val v = m.value
                if (v.contains("::") || v.count { it == ':' } >= MIN_IPV6_COLONS) "[ip]" else v
            }
            .replace(PATH, "[path]")
            .replace(HOST) { m ->
                val v = m.value
                if (v.substringBefore('.') in CODE_ROOTS || CODE_PREFIXES.any { v.startsWith(it) }) v else "[host]"
            }
    }

    fun scrub(event: SentryEvent): SentryEvent {
        event.message?.let { msg ->
            msg.formatted = scrub(msg.formatted)
            msg.message = scrub(msg.message)
            msg.params = msg.params?.map { scrub(it) ?: it }
        }
        event.exceptions?.forEach { it.value = scrub(it.value) }
        event.breadcrumbs?.forEach { scrub(it) }
        event.tags?.toMap()?.forEach { (key, value) -> event.setTag(key, scrub(value) ?: value) }
        event.extras?.toMap()?.forEach { (key, value) ->
            if (value is String) event.setExtra(key, scrub(value) ?: value)
        }

        event.request = null
        event.serverName = null
        // Keep only the SDK's random installation id, so crash-free user counts work.
        event.user = event.user?.id?.let { id -> User().apply { this.id = id } }
        return event
    }

    fun scrub(breadcrumb: Breadcrumb): Breadcrumb {
        breadcrumb.message = scrub(breadcrumb.message)
        breadcrumb.data.toMap().forEach { (key, value) ->
            if (value is String) breadcrumb.setData(key, scrub(value) ?: value)
        }
        return breadcrumb
    }
}
