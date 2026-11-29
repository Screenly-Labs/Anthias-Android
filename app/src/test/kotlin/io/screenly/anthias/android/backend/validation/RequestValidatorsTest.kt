package io.screenly.anthias.android.backend.validation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestValidatorsTest {

    @Test
    fun `asset ids are 1 to 64 letters, digits, dashes or underscores`() {
        assertTrue(RequestValidators.isValidAssetId("a"))
        assertTrue(RequestValidators.isValidAssetId("0f1e2d3c4b5a69788796a5b4c3d2e1f0"))
        assertTrue(RequestValidators.isValidAssetId("my_asset-1"))
        assertTrue(RequestValidators.isValidAssetId("x".repeat(64)))

        assertFalse(RequestValidators.isValidAssetId(""))
        assertFalse(RequestValidators.isValidAssetId("x".repeat(65)))
        assertFalse(RequestValidators.isValidAssetId("../etc"))
        assertFalse(RequestValidators.isValidAssetId("a b"))
        assertFalse(RequestValidators.isValidAssetId("a.b"))
    }

    @Test
    fun `file names reject path separators, null bytes and blank or long names`() {
        assertTrue(RequestValidators.isValidFileName("video.mp4"))
        assertTrue(RequestValidators.isValidFileName("My holiday (1).jpg"))
        assertTrue(RequestValidators.isValidFileName("x".repeat(256)))

        assertFalse(RequestValidators.isValidFileName(""))
        assertFalse(RequestValidators.isValidFileName("x".repeat(257)))
        assertFalse(RequestValidators.isValidFileName("../video.mp4"))
        assertFalse(RequestValidators.isValidFileName("dir/video.mp4"))
        assertFalse(RequestValidators.isValidFileName("dir\\video.mp4"))
        assertFalse(RequestValidators.isValidFileName("video\u0000.mp4"))
    }

    @Test
    fun `a missing uri and local paths are allowed`() {
        assertTrue(RequestValidators.isValidUri(null, null))
        assertTrue(RequestValidators.isValidUri("", "video"))
        assertTrue(RequestValidators.isValidUri("/data/user/0/assets/a.mp4", "video/mp4"))
        assertTrue(RequestValidators.isValidUri("file:///sdcard/a.jpg", "image/jpeg"))
    }

    @Test
    fun `http and https are allowed for any content type, case-insensitively`() {
        assertTrue(RequestValidators.isValidUri("https://example.com", "text/html"))
        assertTrue(RequestValidators.isValidUri("http://example.com/a.mp4", "video/mp4"))
        assertTrue(RequestValidators.isValidUri("HTTPS://example.com", null))
    }

    @Test
    fun `rtsp is only allowed for an rtsp stream`() {
        assertTrue(RequestValidators.isValidUri("rtsp://camera.local/stream", "application/x-rtsp"))
        assertTrue(RequestValidators.isValidUri("rtsps://camera.local/stream", "application/x-rtsp"))

        assertFalse(RequestValidators.isValidUri("rtsp://camera.local/stream", "video/mp4"))
        assertFalse(RequestValidators.isValidUri("rtsp://camera.local/stream", null))
    }

    @Test
    fun `other schemes are rejected`() {
        assertFalse(RequestValidators.isValidUri("javascript:alert(1)", "text/html"))
        assertFalse(RequestValidators.isValidUri("ftp://example.com/a.mp4", "video/mp4"))
        assertFalse(RequestValidators.isValidUri("content://media/external/1", "image/jpeg"))
        assertFalse(RequestValidators.isValidUri("example.com", "text/html"))
    }

    @Test
    fun `dates are ordered when start is not after end`() {
        assertTrue(RequestValidators.areDatesOrdered("2026-01-01T00:00:00Z", "2026-12-31T23:59:59Z"))
        assertTrue(RequestValidators.areDatesOrdered("2026-06-01T12:00:00Z", "2026-06-01T12:00:00Z"))
        assertFalse(RequestValidators.areDatesOrdered("2026-12-31T00:00:00Z", "2026-01-01T00:00:00Z"))
    }

    @Test
    fun `a missing or unparseable date does not fail the ordering check`() {
        assertTrue(RequestValidators.areDatesOrdered(null, "2026-01-01T00:00:00Z"))
        assertTrue(RequestValidators.areDatesOrdered("2026-01-01T00:00:00Z", null))
        assertTrue(RequestValidators.areDatesOrdered(null, null))
        assertTrue(RequestValidators.areDatesOrdered("not a date", "2026-01-01T00:00:00Z"))
    }
}
