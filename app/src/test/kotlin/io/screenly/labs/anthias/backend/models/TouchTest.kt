package io.screenly.labs.anthias.backend.models

import io.screenly.labs.anthias.backend.validation.ApiError
import io.screenly.labs.anthias.backend.validation.JsonFields
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The touch rules from Anthias's `app/models.py` and `AssetSerializerV2`. */
class TouchTest {
    private fun json(s: String): JsonElement = Json.parseToJsonElement(s)

    private fun fold(body: String, metadata: MutableMap<String, JsonElement> = mutableMapOf()) =
        metadata.also { foldTouchFields(JsonFields(json(body).jsonObject), it) }

    @Test
    fun `the idle timeout is clamped, and garbage is the default rather than off`() {
        assertEquals(60, clampIdleTimeout(null))
        assertEquals(90, clampIdleTimeout(JsonPrimitive(90)))
        assertEquals(5, clampIdleTimeout(JsonPrimitive(0)))
        assertEquals(3600, clampIdleTimeout(JsonPrimitive(99_999)))
        assertEquals(60, clampIdleTimeout(JsonPrimitive("soon")))
        assertEquals(60, clampIdleTimeout(JsonPrimitive(true)))
    }

    @Test
    fun `only a JSON true makes a page interactive`() {
        assertTrue(isInteractiveValue(JsonPrimitive(true)))
        assertFalse(isInteractiveValue(JsonPrimitive("true")))
        assertFalse(isInteractiveValue(JsonPrimitive("false")))
        assertFalse(isInteractiveValue(JsonPrimitive(1)))
        assertFalse(isInteractiveValue(null))
    }

    @Test
    fun `allowed sites are hosts, wildcard hosts or origins, in canonical form`() {
        assertEquals("booking.example.com", normalizeAllowedSite(JsonPrimitive(" Booking.Example.com ")))
        assertEquals("*.example.com", normalizeAllowedSite(JsonPrimitive("*.example.com")))
        assertEquals(
            "https://pay.example.com:8443",
            normalizeAllowedSite(JsonPrimitive("https://pay.example.com:8443/path?q"))
        )
        assertEquals("10.0.0.5", normalizeAllowedSite(JsonPrimitive("10.0.0.5")))
        listOf("not valid", "ftp://x.example.com", "https://user:pw@x.example.com", "-bad.example.com", "", "*.")
            .forEach { assertNull(it, normalizeAllowedSite(JsonPrimitive(it))) }
        assertNull(normalizeAllowedSite(JsonPrimitive(5)))
    }

    @Test
    fun `on read, invalid entries and duplicates are dropped and anything but a list is none`() {
        assertEquals(
            listOf("a.example.com", "*.b.example.com"),
            normalizeAllowedSites(json("""["a.example.com", "A.example.com", "no good", "*.b.example.com"]""")),
        )
        assertEquals(emptyList<String>(), normalizeAllowedSites(json(""""a.example.com"""")))
        assertEquals(
            MAX_ALLOWED_SITES,
            normalizeAllowedSites(
                JsonArray(
                    (1..80).map {
                        JsonPrimitive("h$it.example.com")
                    }
                )
            ).size
        )
    }

    @Test
    fun `on write, an invalid entry or too many is a 400`() {
        assertEquals(listOf("a.example.com"), validateAllowedSites(json("""["a.example.com", "a.example.com"]""")))
        val bad =
            assertThrows(ApiError::class.java) { validateAllowedSites(json("""["a.example.com", "not valid"]""")) }
        assertTrue(bad.body.jsonObject.getValue("allowed_sites").toString().contains("not valid"))
        assertThrows(ApiError::class.java) {
            validateAllowedSites(JsonArray((1..51).map { JsonPrimitive("h$it.example.com") }))
        }
        assertThrows(ApiError::class.java) { validateAllowedSites(json("""{"a": 1}""")) }
    }

    @Test
    fun `interactive false drops the key, and the idle timeout is kept`() {
        val metadata = fold("""{"interactive": true, "idle_timeout_s": 90}""")
        assertEquals(JsonPrimitive(true), metadata["interactive"])
        assertEquals(JsonPrimitive(90), metadata["idle_timeout_s"])

        fold("""{"interactive": false}""", metadata)
        assertFalse("interactive" in metadata)
        assertEquals(JsonPrimitive(90), metadata["idle_timeout_s"])
    }

    @Test
    fun `the idle timeout must be 5 to 3600 seconds`() {
        assertThrows(ApiError::class.java) { fold("""{"idle_timeout_s": 4}""") }
        assertThrows(ApiError::class.java) { fold("""{"idle_timeout_s": 3601}""") }
        assertEquals(JsonPrimitive(5), fold("""{"idle_timeout_s": 5}""")["idle_timeout_s"])
    }

    @Test
    fun `an empty site list drops the key, and other metadata is kept`() {
        val metadata = mutableMapOf<String, JsonElement>("width" to JsonPrimitive(1920))
        fold("""{"allowed_sites": ["A.example.com"]}""", metadata)
        assertEquals(json("""["a.example.com"]"""), metadata["allowed_sites"])
        fold("""{"allowed_sites": []}""", metadata)
        assertFalse("allowed_sites" in metadata)
        assertEquals(JsonPrimitive(1920), metadata["width"])
    }

    @Test
    fun `an interactive page stays on its own site and its allowed sites`() {
        val own = setOf("https://kiosk.example.com")
        val sites = listOf("booking.example.com", "*.maps.example.com", "https://pay.example.com:8443")
        fun allowed(url: String) = isAllowedNavigation(url, own, sites)

        assertTrue(allowed("https://kiosk.example.com/menu"))
        assertTrue(allowed("https://kiosk.example.com:443/menu"))
        assertFalse(allowed("http://kiosk.example.com/menu")) // another scheme is another site
        assertFalse(allowed("https://kiosk.example.com:8080/"))
        assertTrue(allowed("http://booking.example.com:8080/slot")) // a host: any scheme and port
        assertTrue(allowed("https://maps.example.com/"))
        assertTrue(allowed("https://eu.maps.example.com/"))
        assertTrue(allowed("https://pay.example.com:8443/checkout"))
        assertFalse(allowed("https://pay.example.com/checkout"))
        assertFalse(allowed("https://evil.example.org/"))
        assertFalse(allowed("intent://scan/#Intent;end"))
        assertFalse(allowed("mailto:someone@example.com"))
    }

    @Test
    fun `origins leave out the default port`() {
        assertEquals("https://a.example.com", originOf("HTTPS://A.example.com:443/x"))
        assertEquals("http://a.example.com:8000", originOf("http://a.example.com:8000/"))
        assertNull(originOf("file:///sdcard/x.html"))
    }
}
