package io.screenly.labs.anthias.backend.services

import io.screenly.labs.anthias.backend.database.AssetDao
import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.database.PlaybackErrorDao
import io.screenly.labs.anthias.backend.database.PlaybackErrorEntity
import io.screenly.labs.anthias.backend.models.FOREVER_US
import io.screenly.labs.anthias.backend.models.TOUCH_HOME_ERROR
import io.screenly.labs.anthias.backend.validation.ApiError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The `/api/v2/assets` touch rules: `interactive`, `idle_timeout_s`, `allowed_sites` and `touch_home`. */
class AssetTouchRulesTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakeAssetDao : AssetDao {
        val rows = linkedMapOf<String, AssetEntity>()
        override suspend fun getAll() = rows.values.sortedBy { it.playOrder }
        override fun observeEnabled(): Flow<List<AssetEntity>> = flowOf(rows.values.toList())
        override suspend fun getById(id: String) = rows[id]
        override suspend fun getMaxOrder() = rows.values.maxOfOrNull { it.playOrder }
        override suspend fun getAllNames() = rows.values.map { it.name }
        override suspend fun insert(asset: AssetEntity) { rows[asset.assetId] = asset }
        override suspend fun update(asset: AssetEntity) { rows[asset.assetId] = asset }
        override suspend fun deleteById(id: String) = if (rows.remove(id) != null) 1 else 0
        override suspend fun updateOrder(
            id: String,
            order: Int
        ) { rows[id]?.let { rows[id] = it.copy(playOrder = order) } }
        override suspend fun disableAsset(id: String) { rows[id]?.let { rows[id] = it.copy(isEnabled = false) } }
        override suspend fun getAllUris() = rows.values.map { it.uri }
        override suspend fun getAllIds() = rows.keys.toList()
        override suspend fun getEnabledMimetypes() = rows.values.filter { it.isEnabled }.map { it.mimetype }
        override suspend fun clearOtherTouchHome(id: String) {
            rows.replaceAll { k, v -> if (k != id && v.touchHome) v.copy(touchHome = false) else v }
        }
        override suspend fun updateTouchHome(
            id: String,
            value: Boolean
        ) { rows[id]?.let { rows[id] = it.copy(touchHome = value) } }
    }

    private class NoErrors : PlaybackErrorDao {
        override suspend fun insert(error: PlaybackErrorEntity) = Unit
        override suspend fun getAll() = emptyList<PlaybackErrorEntity>()
        override suspend fun deleteByAssetId(assetId: String) = Unit
    }

    private val dao = FakeAssetDao()
    private val service by lazy {
        AssetService(dao, NoErrors(), ThumbnailService(tmp.root.path), tmp.root.path)
    }

    private fun page(id: String, mimetype: String = "webpage", metadata: String = "{}") {
        dao.rows[id] = AssetEntity(
            assetId = id, name = id, uri = "https://example.com/$id", mimetype = mimetype, startDate = 0,
            endDate = FOREVER_US, duration = 20, isEnabled = true, playOrder = dao.rows.size, metadata = metadata,
        )
    }

    private fun patch(id: String, body: String) =
        runBlocking { service.updateAsset(id, Json.parseToJsonElement(body).jsonObject, partial = true)!! }

    private fun fieldError(e: ApiError, field: String): String =
        e.body.jsonObject.getValue(field).jsonArray.first().let { (it as JsonPrimitive).content }

    @Test
    fun `an ordinary asset reads as not interactive, with the defaults`() {
        page("a")
        val v2 = runBlocking { service.getAsset("a")!! }
        assertFalse(v2.interactive)
        assertEquals(60, v2.idleTimeoutS)
        assertEquals(emptyList<String>(), v2.allowedSites)
        assertFalse(v2.touchHome)
    }

    @Test
    fun `the touch settings are stored in metadata and read back`() {
        page("a")
        val v2 = patch("a", """{"interactive": true, "idle_timeout_s": 90, "allowed_sites": ["Booking.example.com"]}""")
        assertTrue(v2.interactive)
        assertEquals(90, v2.idleTimeoutS)
        assertEquals(listOf("booking.example.com"), v2.allowedSites)
        assertEquals(JsonPrimitive(true), v2.metadata["interactive"])
    }

    @Test
    fun `the idle timeout outside 5 to 3600 and an invalid site are 400s`() {
        page("a")
        assertThrows(ApiError::class.java) { patch("a", """{"idle_timeout_s": 4}""") }
        assertThrows(ApiError::class.java) { patch("a", """{"idle_timeout_s": 3601}""") }
        assertThrows(ApiError::class.java) { patch("a", """{"allowed_sites": ["not valid"]}""") }
    }

    @Test
    fun `only an interactive web page can be the touch home asset`() {
        page("plain")
        page("img", mimetype = "image", metadata = """{"interactive": true}""")
        val plain = assertThrows(ApiError::class.java) { patch("plain", """{"touch_home": true}""") }
        assertEquals(TOUCH_HOME_ERROR, fieldError(plain, "touch_home"))
        assertThrows(ApiError::class.java) { patch("img", """{"touch_home": true}""") }

        // Made interactive in the same request: allowed.
        assertTrue(patch("plain", """{"interactive": true, "touch_home": true}""").touchHome)
    }

    @Test
    fun `there is only ever one touch home asset`() {
        page("a", metadata = """{"interactive": true}""")
        page("b", metadata = """{"interactive": true}""")
        assertTrue(patch("a", """{"touch_home": true}""").touchHome)
        assertTrue(patch("b", """{"touch_home": true}""").touchHome)
        assertFalse(dao.rows.getValue("a").touchHome)
        assertTrue(dao.rows.getValue("b").touchHome)

        assertFalse(patch("b", """{"touch_home": false}""").touchHome)
        assertEquals(0, dao.rows.values.count { it.touchHome })
    }

    @Test
    fun `an asset that stops being interactive stops being home`() {
        page("a", metadata = """{"interactive": true}""")
        patch("a", """{"touch_home": true}""")
        val v2 = patch("a", """{"interactive": false}""")
        assertFalse(v2.touchHome)
        assertFalse(dao.rows.getValue("a").touchHome)
    }

    @Test
    fun `an edit that leaves interactive alone keeps the home asset`() {
        page("a", metadata = """{"interactive": true}""")
        patch("a", """{"touch_home": true}""")
        assertTrue(patch("a", """{"name": "Menu"}""").touchHome)
    }

    @Test
    fun `creating a touch home asset that isn't an interactive page is a 400`() {
        val body = """{"name": "x", "uri": "https://example.com", "start_date": "2026-01-01T00:00:00Z",
            "end_date": "2027-01-01T00:00:00Z", "duration": 10, "mimetype": "webpage", "is_enabled": true,
            "touch_home": true}"""
        val e = assertThrows(ApiError::class.java) {
            runBlocking { service.createAsset(Json.parseToJsonElement(body).jsonObject) }
        }
        assertEquals(TOUCH_HOME_ERROR, fieldError(e, "touch_home"))
        assertTrue(dao.rows.isEmpty())
    }
}
