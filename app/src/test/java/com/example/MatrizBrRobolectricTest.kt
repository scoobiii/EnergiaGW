package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dashboard.DashboardTab
import com.example.dashboard.DashboardViewModel
import com.example.dashboard.MapMode
import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.data.GeoJsonParseResult
import com.example.energy_data_br.data.GeoJsonTools
import com.example.energy_data_br.local.EnergyDatabase
import com.example.energy_data_br.local.VerificationEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MatrizBrRobolectricTest {

    private lateinit var db: EnergyDatabase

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

    @Test
    fun geoJsonTools_validatesFeatureCollectionAndRejectsBadInput() {
        val validJson = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "geometry": { "type": "LineString", "coordinates": [[-47.9, -19.7], [-47.8, -21.1]] },
                  "properties": { "name": "Corredor Teste" }
                }
              ]
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val ok = GeoJsonTools.parseAndValidate("teste.geojson", validJson)
        assertTrue(ok is GeoJsonParseResult.Valid)
        val layer = (ok as GeoJsonParseResult.Valid).layer
        assertEquals(1, layer.featureCount)
        assertEquals("LineString", layer.geometryTypes)
        assertEquals(64, layer.sha256.length)

        val bad = GeoJsonTools.parseAndValidate("bad.geojson", "{not-json".toByteArray(Charsets.UTF_8))
        assertTrue(bad is GeoJsonParseResult.Invalid)
        val empty = GeoJsonTools.parseAndValidate("empty.geojson", """{"type":"FeatureCollection","features":[]}""".toByteArray())
        assertTrue(empty is GeoJsonParseResult.Invalid)
    }

    @Test
    fun geoJsonTools_exportsEnergyDataBrHubsAndSegments() {
        val exported = GeoJsonTools.buildEnergyDataBrGeoJson(
            hubs = EnergyCatalog.pipelineHubs,
            segments = EnergyCatalog.pipelineSegments
        )
        val parsed = GeoJsonTools.parseAndValidate("energy_data_br_ref.geojson", exported.toByteArray(Charsets.UTF_8))
        assertTrue(parsed is GeoJsonParseResult.Valid)
        val layer = (parsed as GeoJsonParseResult.Valid).layer
        assertEquals(EnergyCatalog.pipelineHubs.size + EnergyCatalog.pipelineSegments.size, layer.featureCount)
    }

    @Test
    fun roomDatabase_insertsObservesAndClearsVerificationSnapshot() = runBlocking {
        val dao = db.verificationDao()
        val entity = VerificationEntity(
            specId = "osm_ethanol_br",
            title = "Teste Overpass",
            osmTagHint = "substance=ethanol",
            statusCode = "NO_DATA_FOUND",
            httpCode = 200,
            elementCount = 0,
            payloadSha256 = "0".repeat(64),
            payloadBytes = 128,
            licenseAttribution = "ODbL 1.0 © OpenStreetMap contributors",
            sourceClass = "Descoberta colaborativa (não oficial)",
            rawSnippet = "{\"elements\":[]}",
            sampleNames = "",
            errorMessage = null,
            checkedAtMillis = 1700000000000L
        )

        dao.insert(entity)
        val afterInsert = dao.observeAll().first()
        assertEquals(1, afterInsert.size)
        assertEquals("ODbL 1.0 © OpenStreetMap contributors", afterInsert.first().licenseAttribution)
        assertEquals(128, afterInsert.first().payloadBytes)

        dao.clearAll()
        val afterClear = dao.observeAll().first()
        assertTrue(afterClear.isEmpty())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun dashboardViewModel_handlesTabsLayersAndMexImport() = runBlocking {
        val testDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher()
        kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
        try {
            val app = ApplicationProvider.getApplicationContext<android.app.Application>()
            val repo = com.example.energy_data_br.repository.EnergyDataRepository(db.verificationDao())
            val vm = DashboardViewModel(app, repo)

            vm.selectTab(DashboardTab.MAP)
            val afterTab = kotlinx.coroutines.withTimeout(5000) {
                vm.uiState.first { it.activeTab == DashboardTab.MAP }
            }
            assertEquals(MapMode.MAPLIBRE_3_LAYERS, afterTab.mapMode)
            assertEquals(com.example.dashboard.MapBasemap.MAP, afterTab.mapBasemap)

            vm.setMapBasemap(com.example.dashboard.MapBasemap.SATELLITE)
            val afterSat = kotlinx.coroutines.withTimeout(5000) {
                vm.uiState.first { it.mapBasemap == com.example.dashboard.MapBasemap.SATELLITE }
            }
            assertEquals(com.example.dashboard.MapBasemap.SATELLITE, afterSat.mapBasemap)

            val validFeature = """
                {"type":"Feature","geometry":{"type":"Point","coordinates":[-47.15,-22.76]},"properties":{"name":"REPLAN"}}
            """.trimIndent().toByteArray(Charsets.UTF_8)

            vm.importMexGeoJson("replan.geojson", validFeature)
            val afterImport = kotlinx.coroutines.withTimeout(5000) {
                vm.uiState.first { it.importedMexLayer != null }
            }
            assertNotNull(afterImport.importedMexLayer)
            assertTrue(afterImport.mlShowMexPlanning)

            vm.clearImportedMexLayer()
            val afterClear = kotlinx.coroutines.withTimeout(5000) {
                vm.uiState.first { it.importedMexLayer == null }
            }
            assertNull(afterClear.importedMexLayer)
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }
}
