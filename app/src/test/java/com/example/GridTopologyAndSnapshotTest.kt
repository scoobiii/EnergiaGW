package com.example

import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.graph.GraphEdge
import com.example.energy_data_br.graph.GraphNode
import com.example.energy_data_br.graph.GridTopologyAnalyzer
import com.example.energy_data_br.remote.SnapshotClient
import com.example.energy_data_br.remote.SnapshotManifestStatus
import com.example.harness.data.HarnessKnowledgeBase
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GridTopologyAndSnapshotTest {

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun stubClient(handler: (Request) -> Response): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain -> handler(chain.request()) }
        .build()

    private fun resp(req: Request, code: Int, body: String): Response = Response.Builder()
        .request(req)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("stub")
        .body(body.toResponseBody(jsonType))
        .build()

    @Test
    fun topologyAnalyzer_findsBridgesArticulationPointsAndDisconnection() {
        // Two triangles linked by bridge e_bridge, plus isolated node Z
        val nodes = listOf("A", "B", "C", "D", "E", "Z").map { GraphNode(it, it) }
        val edges = listOf(
            GraphEdge("e_ab", "A", "B", "AB"),
            GraphEdge("e_bc", "B", "C", "BC"),
            GraphEdge("e_ca", "C", "A", "CA"),
            GraphEdge("e_bridge", "C", "D", "Bridge CD"),
            GraphEdge("e_de", "D", "E", "DE"),
            // Self-loop and invalid reference ignored safely
            GraphEdge("e_self", "A", "A", "Self"),
            GraphEdge("e_bad", "A", "NOPE", "Bad")
        )
        val report = GridTopologyAnalyzer.analyze(nodes, edges, "Teste", "TEST_ONLY")
        assertEquals(GridTopologyAnalyzer.SCOPE_TOPOLOGY_ONLY, report.analysisScope)
        assertEquals(6, report.nodeCount)
        assertEquals(5, report.edgeCount)
        assertEquals(2, report.connectedComponents) // {A,B,C,D,E} and {Z}
        assertTrue(report.bridges.contains("e_bridge"))
        assertTrue(report.bridges.contains("e_de"))
        assertTrue(report.articulationPoints.contains("C"))
        assertTrue(report.articulationPoints.contains("D"))
        assertEquals("e_bridge", report.worstEdgeContingency?.edgeId)
        assertEquals(3, report.worstEdgeContingency?.componentsAfter)
        assertEquals(4, report.electricalReadinessMissing.size)

        // Root with >1 DFS children triggers root articulation branch
        val star = GridTopologyAnalyzer.analyze(
            nodes = listOf("R", "L1", "L2").map { GraphNode(it, it) },
            edges = listOf(
                GraphEdge("e1", "R", "L1", "R-L1"),
                GraphEdge("e2", "R", "L2", "R-L2")
            ),
            sourceLabel = "Star",
            sourceClass = "TEST"
        )
        assertTrue(star.articulationPoints.contains("R"))

        // Empty graph covers null worstEdgeContingency
        val empty = GridTopologyAnalyzer.analyze(emptyList(), emptyList(), "Empty", "TEST")
        assertEquals(0, empty.nodeCount)
        assertEquals(null, empty.worstEdgeContingency)

        // Catalog adapter: all hubs (including Guararema, Guarulhos, Barueri, SCS, SJC, Mauá) form 1 connected component
        val cat = GridTopologyAnalyzer.analyzePipelineCatalog(
            EnergyCatalog.pipelineHubs,
            EnergyCatalog.pipelineSegments
        )
        assertEquals(EnergyCatalog.pipelineHubs.size, cat.nodeCount)
        assertEquals(1, cat.connectedComponents)
        assertTrue(EnergyCatalog.pipelineSegments.any { it.destinationHubId == "maua" && it.isExpansion })
        assertTrue(EnergyCatalog.pipelineHubs.any { it.id == "maua" && it.isExpansion })
        assertTrue(EnergyCatalog.pipelineHubs.any { it.id == "barueri" })
        assertTrue(EnergyCatalog.pipelineHubs.any { it.id == "sao_caetano_do_sul" })
        assertTrue(EnergyCatalog.pipelineHubs.any { it.id == "sao_jose_dos_campos" })
        assertTrue(cat.sourceClass.contains("ESQUEMÁTICA"))
    }

    @Test
    fun topologyAnalyzer_parsesGeoJsonLineStringMultiLineStringAndErrors() {
        val gj = """
            {
              "type": "FeatureCollection",
              "features": [
                {"type":"Feature","properties":{"name":"L1"},"geometry":{"type":"LineString","coordinates":[[-47.1,-22.7],[-47.8,-21.1]]}},
                {"type":"Feature","properties":{"nome":"L2"},"geometry":{"type":"MultiLineString","coordinates":[[[-47.8,-21.1],[-47.9,-19.7]],[[-47.9,-19.7]]]}},
                {"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[[-47.9,-19.7],[-46.6,-23.5]]}},
                {"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[-46.6,-23.5]}},
                {"type":"Feature","geometry":{"type":"LineString","coordinates":[[-46.6,-23.5]]}}
              ]
            }
        """.trimIndent()
        val ok = GridTopologyAnalyzer.analyzeGeoJson(gj, "OSM")
        assertTrue(ok.isSuccess)
        val rep = ok.getOrThrow()
        assertEquals(3, rep.edgeCount)
        assertTrue(rep.bridges.size >= 2)

        assertTrue(GridTopologyAnalyzer.analyzeGeoJson("{bad", "Bad").isFailure)
        assertTrue(GridTopologyAnalyzer.analyzeGeoJson("""{"ok":true}""", "NoFeatures").isFailure)
    }

    @Test
    fun snapshotClient_fetchesValidatesAndVerifiesSha256() = runBlocking {
        val validManifest = """
            {
              "schema": "matriz-br.snapshot-manifest/v1",
              "generated_at_utc": "2026-12-31T06:00:00Z",
              "ok_count": 1,
              "error_count": 1,
              "artifacts": [
                {"name":"overpass_etanolduto","file":"infra.geojson","status":"ok","record_count":3,"bytes":120,"sha256":"abc123","license":"ODbL 1.0","verification_status":"UNVERIFIED","error_message":null},
                {"name":"aneel_siga_catalog","file":"aneel.json","status":"error","record_count":null,"bytes":null,"sha256":null,"license":"Dados Abertos","verification_status":"OFFICIAL_PUBLIC","error_message":"timeout"}
              ]
            }
        """.trimIndent()

        val client = SnapshotClient(
            stubClient { req ->
                when (req.url.encodedPath) {
                    "/ok/manifest.json" -> resp(req, 200, validManifest)
                    "/bad-json/manifest.json" -> resp(req, 200, "not-json")
                    "/bad-schema/manifest.json" -> resp(req, 200, """{"schema":"other/v0","artifacts":[]}""")
                    "/no-artifacts/manifest.json" -> resp(req, 200, """{"schema":"matriz-br.snapshot-manifest/v1"}""")
                    else -> resp(req, 404, "missing")
                }
            }
        )

        val loaded = client.fetchManifest("https://example.com/ok/manifest.json")
        assertTrue(loaded is SnapshotManifestStatus.Loaded)
        loaded as SnapshotManifestStatus.Loaded
        assertEquals(1, loaded.manifest.okCount)
        assertEquals(1, loaded.manifest.errorCount)
        assertEquals(2, loaded.manifest.artifacts.size)
        assertEquals(3, loaded.manifest.artifacts[0].recordCount)
        assertEquals("timeout", loaded.manifest.artifacts[1].errorMessage)

        // Error branches
        assertTrue(client.fetchManifest("http://evil.example/manifest.json") is SnapshotManifestStatus.Offline)
        assertTrue(client.fetchManifest("https://example.com/404/manifest.json") is SnapshotManifestStatus.Offline)
        assertTrue(client.fetchManifest("https://example.com/bad-json/manifest.json") is SnapshotManifestStatus.Offline)
        assertTrue(client.fetchManifest("https://example.com/bad-schema/manifest.json") is SnapshotManifestStatus.Offline)
        assertTrue(client.fetchManifest("https://example.com/no-artifacts/manifest.json") is SnapshotManifestStatus.Offline)

        // Default parameter branch (no live network call thanks to stubClient)
        assertTrue(client.fetchManifest() is SnapshotManifestStatus.Offline)

        // IOException + default constructor
        val ioClient = SnapshotClient(OkHttpClient.Builder().addInterceptor { throw IOException("offline") }.build())
        assertTrue(ioClient.fetchManifest("https://example.com/ok/manifest.json") is SnapshotManifestStatus.Offline)
        assertTrue(SnapshotClient().fetchManifest("http://evil.example/m.json") is SnapshotManifestStatus.Offline)

        // SHA-256 verification helper
        val sample = "{\"ok\":true}"
        val expected = HarnessKnowledgeBase.sha256Hex(sample)
        assertTrue(client.verifyArtifactSha256(sample, expected))
        assertFalse(client.verifyArtifactSha256(sample, "0".repeat(64)))
    }
}
