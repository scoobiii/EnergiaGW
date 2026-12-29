package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.local.EnergyDatabase
import com.example.energy_data_br.local.VerificationEntity
import com.example.energy_data_br.model.VerificationStatus
import com.example.energy_data_br.remote.OverpassService
import com.example.energy_data_br.repository.EnergyDataRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OverpassAndRepositoryTest {

    private lateinit var db: EnergyDatabase
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val sampleSpec = EnergyCatalog.overpassChecks.first()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, EnergyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun stubClient(code: Int, body: String): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("stub")
                .body(body.toResponseBody(jsonType))
                .build()
        }
        .build()

    @Test
    fun overpassService_parsesElementsWithAllFallbackLabelsAndCapsSamples() = runBlocking {
        val payload = """
            {
              "elements": [
                {"type":"way","id":1,"tags":{"name":"OSBRA"}},
                {"type":"way","id":2,"tags":{"operator":"Transpetro"}},
                {"type":"way","id":3,"tags":{"substance":"ethanol"}},
                {"type":"way","id":4},
                {"type":"way","id":5,"tags":{"name":"IgnoredExtra"}},
                {"type":"way","id":6,"tags":{"name":"AlsoIgnored"}}
              ]
            }
        """.trimIndent()
        val service = OverpassService(stubClient(200, payload))
        val snap = service.runCheck(sampleSpec)

        assertEquals(VerificationStatus.VERIFIED_OSM, snap.status)
        assertEquals(200, snap.httpCode)
        assertEquals(6, snap.elementCount)
        assertEquals(64, snap.payloadSha256.length)
        assertTrue(snap.payloadBytes > 0)
        assertNull(snap.errorMessage)
        assertEquals("OSBRA · Transpetro · ethanol · way #4", snap.sampleNames)
    }

    @Test
    fun overpassService_handlesEmptyElementsAndMissingElementsArray() = runBlocking {
        val emptySnap = OverpassService(stubClient(200, """{"elements":[]}""")).runCheck(sampleSpec)
        assertEquals(VerificationStatus.NO_DATA_FOUND, emptySnap.status)
        assertEquals(0, emptySnap.elementCount)

        val missingSnap = OverpassService(stubClient(200, """{"version":0.6}""")).runCheck(sampleSpec)
        assertEquals(VerificationStatus.NO_DATA_FOUND, missingSnap.status)
        assertEquals(0, missingSnap.elementCount)
    }

    @Test
    fun overpassService_handlesHttpErrorsInvalidJsonAndNetworkException() = runBlocking {
        val err500 = OverpassService(stubClient(500, "Server error")).runCheck(sampleSpec)
        assertEquals(VerificationStatus.OFFLINE_ERROR, err500.status)
        assertEquals(500, err500.httpCode)
        assertEquals("Overpass retornou HTTP 500", err500.errorMessage)

        val err503 = OverpassService(stubClient(503, "")).runCheck(sampleSpec)
        assertEquals(VerificationStatus.OFFLINE_ERROR, err503.status)
        assertEquals(503, err503.httpCode)
        assertEquals(64, err503.payloadSha256.length)

        val badJson = OverpassService(stubClient(200, "{broken")).runCheck(sampleSpec)
        assertEquals(VerificationStatus.OFFLINE_ERROR, badJson.status)
        assertNotNull(badJson.errorMessage)

        val ioClient = OkHttpClient.Builder()
            .addInterceptor { throw IOException("network down") }
            .build()
        val ioErr = OverpassService(ioClient).runCheck(sampleSpec)
        assertEquals(VerificationStatus.OFFLINE_ERROR, ioErr.status)
        assertEquals(0, ioErr.httpCode)
        assertEquals("network down", ioErr.errorMessage)
    }

    @Test
    fun energyDataRepository_persistsReadsUnknownStatusFallbackAndClears() = runBlocking {
        val payload = """{"elements":[{"type":"way","id":10,"tags":{"name":"Duto Teste"}}]}"""
        val repo = EnergyDataRepository(
            verificationDao = db.verificationDao(),
            overpassService = OverpassService(stubClient(200, payload))
        )

        assertTrue(repo.energySources.isNotEmpty())
        assertTrue(repo.pipelineHubs.isNotEmpty())
        assertTrue(repo.pipelineSegments.isNotEmpty())
        assertTrue(repo.overpassChecks.isNotEmpty())
        assertTrue(repo.architectureRepos.isNotEmpty())
        assertTrue(repo.initialChecklist.isNotEmpty())

        val result = repo.executeOverpassCheck(sampleSpec)
        assertEquals(VerificationStatus.VERIFIED_OSM, result.status)

        // Insert a row with unknown statusCode to verify safe domain fallback
        db.verificationDao().insert(
            VerificationEntity(
                specId = "legacy",
                title = "Legacy",
                osmTagHint = "legacy",
                statusCode = "UNKNOWN_STATUS",
                httpCode = 200,
                elementCount = 0,
                payloadSha256 = "a".repeat(64),
                payloadBytes = 10,
                licenseAttribution = "ODbL 1.0",
                sourceClass = "Descoberta",
                rawSnippet = "",
                sampleNames = "",
                errorMessage = null,
                checkedAtMillis = 1L
            )
        )

        val rows = repo.verificationHistory.first()
        assertEquals(2, rows.size)
        assertTrue(rows.any { it.specId == "legacy" && it.status == VerificationStatus.OFFLINE_ERROR })

        repo.clearHistory()
        assertTrue(repo.verificationHistory.first().isEmpty())
    }
}
