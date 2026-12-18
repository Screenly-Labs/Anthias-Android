package io.screenly.labs.anthias.backend.validation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class RequestValidatorsTest {

    @get:Rule
    val tmp = TemporaryFolder()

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
    fun `upload ids are 32 lowercase hex digits`() {
        assertTrue(RequestValidators.isValidUploadId("0123456789abcdef0123456789abcdef"))

        assertFalse(RequestValidators.isValidUploadId("0123456789ABCDEF0123456789ABCDEF"))
        assertFalse(RequestValidators.isValidUploadId("0123456789abcdef"))
        assertFalse(RequestValidators.isValidUploadId("0123456789abcdef0123456789abcdeg"))
        assertFalse(RequestValidators.isValidUploadId("../../0123456789abcdef0123456789"))
    }

    @Test
    fun `extensions are a dot and 1 to 10 lowercase letters or digits`() {
        assertTrue(RequestValidators.isValidExt(".mp4"))
        assertTrue(RequestValidators.isValidExt(".m3u8"))

        assertFalse(RequestValidators.isValidExt("mp4"))
        assertFalse(RequestValidators.isValidExt("."))
        assertFalse(RequestValidators.isValidExt(".MP4"))
        assertFalse(RequestValidators.isValidExt(".mp4/../x"))
        assertFalse(RequestValidators.isValidExt("." + "a".repeat(11)))
    }

    @Test
    fun `urls need http, https, rtsp or rtsps and a host`() {
        assertTrue(RequestValidators.isValidUrl("https://example.com"))
        assertTrue(RequestValidators.isValidUrl("http://example.com/a.mp4"))
        assertTrue(RequestValidators.isValidUrl("HTTPS://example.com"))
        assertTrue(RequestValidators.isValidUrl("rtsp://camera.local/stream"))
        assertTrue(RequestValidators.isValidUrl("rtsps://camera.local:322/stream"))

        assertFalse(RequestValidators.isValidUrl("https://"))
        assertFalse(RequestValidators.isValidUrl("javascript:alert(1)"))
        assertFalse(RequestValidators.isValidUrl("file:///sdcard/a.jpg"))
        assertFalse(RequestValidators.isValidUrl("ftp://example.com/a.mp4"))
        assertFalse(RequestValidators.isValidUrl("example.com"))
        assertFalse(RequestValidators.isValidUrl("http://exa mple.com"))
    }

    @Test
    fun `a local path must be an existing file directly inside the asset directory`() {
        val dir = tmp.newFolder("assets")
        val file = File(dir, "a.mp4").apply { writeText("x") }

        assertTrue(RequestValidators.isFileInside(file.path, dir.path))

        assertFalse(RequestValidators.isFileInside(File(dir, "missing.mp4").path, dir.path))
        assertFalse(RequestValidators.isFileInside(dir.path, dir.path))
        assertFalse(RequestValidators.isFileInside(File(dir, "sub").apply { mkdir() }.path, dir.path))
    }

    @Test
    fun `a path that escapes the asset directory is rejected`() {
        val dir = tmp.newFolder("assets")
        val outside = tmp.newFile("secret.txt")
        val nestedDir = File(dir, "sub").apply { mkdir() }
        val nested = File(nestedDir, "b.mp4").apply { writeText("x") }
        val link = File(dir, "link.mp4")
        Files.createSymbolicLink(link.toPath(), outside.toPath())

        assertFalse(RequestValidators.isFileInside("${dir.path}/../secret.txt", dir.path))
        assertFalse(RequestValidators.isFileInside(nested.path, dir.path))
        assertFalse(RequestValidators.isFileInside(link.path, dir.path))
    }

    @Test
    fun `a header value must be printable ASCII, as gapless requires`() {
        assertTrue(RequestValidators.isValidHeaderValue("Bearer abc.DEF-123"))
        assertTrue(RequestValidators.isValidHeaderValue("a\tb ~"))
        assertTrue(RequestValidators.isValidHeaderValue(""))

        assertFalse(RequestValidators.isValidHeaderValue("a\r\nX-Injected: 1"))
        assertFalse(RequestValidators.isValidHeaderValue("a\u0000"))
        assertFalse(RequestValidators.isValidHeaderValue("caf\u00e9"))
        assertFalse(RequestValidators.isValidHeaderValue("\u007f"))
    }
}
