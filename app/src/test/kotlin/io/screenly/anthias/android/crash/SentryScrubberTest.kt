package io.screenly.anthias.android.crash

import io.sentry.Breadcrumb
import io.sentry.SentryEvent
import io.sentry.protocol.Message
import io.sentry.protocol.Request
import io.sentry.protocol.SentryException
import io.sentry.protocol.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SentryScrubberTest {

    private fun scrub(text: String) = SentryScrubber.scrub(text)

    @Test
    fun `removes URLs`() {
        assertEquals(
            "Failed to load [url] after 3 tries",
            scrub("Failed to load https://cdn.example.com/a/b.mp4?token=x after 3 tries")
        )
        assertEquals("Source error: [url]", scrub("Source error: rtsp://10.0.0.5:554/stream"))
        assertEquals("open [url]", scrub("open file:///storage/emulated/0/Movies/promo.mp4"))
    }

    @Test
    fun `removes file paths`() {
        assertEquals(
            "[path]: open failed: ENOENT (No such file or directory)",
            scrub(
                "/storage/emulated/0/Android/data/io.screenly.anthias.android/files/assets/abc.mp4: " +
                    "open failed: ENOENT (No such file or directory)",
            ),
        )
    }

    @Test
    fun `removes IP addresses`() {
        assertEquals("failed to connect to /[ip] (port 8000)", scrub("failed to connect to /192.168.1.20 (port 8000)"))
        assertEquals("peer [ip] closed", scrub("peer fe80::1c2b:3cff:fe4d%wlan0 closed"))
        assertEquals("peer [ip] closed", scrub("peer 2001:db8:85a3:0:0:8a2e:370:7334 closed"))
    }

    @Test
    fun `removes host names and e-mail addresses`() {
        assertEquals(
            "Unable to resolve host \"[host]\": No address",
            scrub("Unable to resolve host \"signage.example.com\": No address")
        )
        assertEquals("owner [email]", scrub("owner jane@example.com"))
    }

    @Test
    fun `keeps code, mime types, times and versions`() {
        val kept = listOf(
            "Attempt to invoke virtual method 'int java.lang.String.length()' on a null object reference",
            "Unsupported mimetype image/webp",
            "Scheduled at 12:30:45",
            "Expected io.screenly.anthias.android.player state",
            "Version 2026.05.7 is current",
        )
        kept.forEach { assertEquals(it, scrub(it)) }
    }

    @Test
    fun `scrubs events and drops request, server name and user details`() {
        val event = SentryEvent().apply {
            message = Message().apply { formatted = "Playback failed for https://example.com/x.mp4" }
            exceptions = listOf(SentryException().apply { value = "/sdcard/x.mp4 (Permission denied)" })
            request = Request().apply { url = "http://192.168.1.20:8000/api" }
            serverName = "lobby-screen"
            user = User().apply {
                id = "install-id"
                ipAddress = "192.168.1.20"
                username = "admin"
            }
            setTag("asset", "https://example.com/x.mp4")
            setExtra("host", "10.1.2.3")
        }

        SentryScrubber.scrub(event)

        assertEquals("Playback failed for [url]", event.message?.formatted)
        assertEquals("[path] (Permission denied)", event.exceptions?.single()?.value)
        assertNull(event.request)
        assertNull(event.serverName)
        assertEquals("install-id", event.user?.id)
        assertNull(event.user?.ipAddress)
        assertNull(event.user?.username)
        assertEquals("[url]", event.getTag("asset"))
        assertEquals("[ip]", event.getExtra("host"))
    }

    @Test
    fun `scrubs breadcrumbs`() {
        val breadcrumb = Breadcrumb.http("https://example.com/feed.json", "GET").apply {
            message = "fetching /data/user/0/io.screenly.anthias.android/cache/feed.json"
        }

        SentryScrubber.scrub(breadcrumb)

        assertEquals("fetching [path]", breadcrumb.message)
        assertEquals("[url]", breadcrumb.getData("url"))
    }
}
