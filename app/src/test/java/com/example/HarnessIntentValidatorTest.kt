package com.example

import com.example.harness.model.HarnessActionType
import com.example.harness.model.HarnessValidationResult
import com.example.harness.validation.HarnessIntentValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HarnessIntentValidatorTest {

    @Test
    fun validateEndpoint_allowsLoopbackAndHttps_rejectsRemoteHttp() {
        assertEquals(
            "http://127.0.0.1:11435/v1",
            HarnessIntentValidator.validateEndpoint("http://127.0.0.1:11435/v1/")
        )
        assertEquals(
            "http://localhost:11435/v1",
            HarnessIntentValidator.validateEndpoint("http://localhost:11435/v1")
        )
        assertEquals(
            "https://example.org/v1",
            HarnessIntentValidator.validateEndpoint("https://example.org/v1")
        )
        assertNull(HarnessIntentValidator.validateEndpoint("http://192.168.1.50:11435/v1"))
        assertNull(HarnessIntentValidator.validateEndpoint("http://evil.com/v1"))
        assertNull(HarnessIntentValidator.validateEndpoint("file:///etc/passwd"))
    }

    @Test
    fun validateRawModelOutput_acceptsAllowlistedSatelliteAndHubIntents() {
        val sat = HarnessIntentValidator.validateRawModelOutput(
            """```json
            {"action":"SET_BASEMAP","target":"satelite","explanation":"Ativar satélite"}
            ```"""
        )
        assertTrue(sat is HarnessValidationResult.Valid)
        val satIntent = (sat as HarnessValidationResult.Valid).intent
        assertEquals(HarnessActionType.SET_BASEMAP, satIntent.action)
        assertEquals("satellite", satIntent.target)

        val hub = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"FOCUS_HUB","target":"Paulínia REPLAN","explanation":"Focar terminal"}"""
        )
        // Accent normalized check: paulinia/replan match
        assertTrue(hub is HarnessValidationResult.Valid)
        assertEquals("paulinia", (hub as HarnessValidationResult.Valid).intent.target)

        val layer = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"TOGGLE_LAYER","target":"openinframap","enabled":false}"""
        )
        assertTrue(layer is HarnessValidationResult.Valid)
        val layerIntent = (layer as HarnessValidationResult.Valid).intent
        assertEquals(false, layerIntent.enabled)
    }

    @Test
    fun validateRawModelOutput_rejectsUnknownActionShellAndSql() {
        val unknown = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"EXEC_SHELL","target":"ls -la"}"""
        )
        assertTrue(unknown is HarnessValidationResult.Rejected)

        val shell = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"STATUS_REPORT","target":"ethanol","explanation":"rm -rf /"}"""
        )
        assertTrue(shell is HarnessValidationResult.Rejected)

        val sql = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"STATUS_REPORT","target":"ethanol","explanation":"DROP TABLE verification_history"}"""
        )
        assertTrue(sql is HarnessValidationResult.Rejected)

        val garbage = HarnessIntentValidator.validateRawModelOutput("Desculpe, não entendi.")
        assertTrue(garbage is HarnessValidationResult.Rejected)

        val badTarget = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"FOCUS_HUB","target":"marte"}"""
        )
        assertTrue(badTarget is HarnessValidationResult.Rejected)

        assertNotNull((badTarget as HarnessValidationResult.Rejected).reason)

        // Mismatched action/target observed in Qwen 0.5B must be rejected strictly
        val mismatch = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"SET_BASEMAP","target":"ribeirao_preto","enabled":true,"explanation":"Focar em ribeirao preto"}"""
        )
        assertTrue(mismatch is HarnessValidationResult.Rejected)

        val badStatus = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"STATUS_REPORT","target":"marte"}"""
        )
        assertTrue(badStatus is HarnessValidationResult.Rejected)

        // Strict enabled contract: non-toggle actions MUST have enabled == null
        val focusWithEnabled = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"FOCUS_HUB","target":"paulinia","enabled":true,"explanation":"Ir"}"""
        )
        assertTrue(focusWithEnabled is HarnessValidationResult.Rejected)

        val statusWithEnabled = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"STATUS_REPORT","target":"ethanol","enabled":true,"explanation":"Status"}"""
        )
        assertTrue(statusWithEnabled is HarnessValidationResult.Rejected)

        val knowledgeWithEnabled = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"KNOWLEDGE_QUERY","target":"repos","enabled":true,"explanation":"Repos"}"""
        )
        assertTrue(knowledgeWithEnabled is HarnessValidationResult.Rejected)

        val basemapWithHub = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"SET_BASEMAP","target":"uberaba","enabled":true,"explanation":"Erro"}"""
        )
        assertTrue(basemapWithHub is HarnessValidationResult.Rejected)
    }

    @Test
    fun deterministicRouter_passesAllEightRegressionCases() {
        val router = com.example.harness.validation.HarnessDeterministicRouter
        val cases = listOf(
            Triple("focar em ribeirao preto", HarnessActionType.FOCUS_HUB, "ribeirao_preto") to null,
            Triple("ir para paulinia", HarnessActionType.FOCUS_HUB, "paulinia") to null,
            Triple("mostrar uberaba no mapa", HarnessActionType.FOCUS_HUB, "uberaba") to null,
            Triple("ativar mapa escuro", HarnessActionType.SET_BASEMAP, "dark") to true,
            Triple("desativar satelite", HarnessActionType.SET_BASEMAP, "satellite") to false,
            Triple("status dos quatro dutos", HarnessActionType.KNOWLEDGE_QUERY, "four_pipelines") to null,
            Triple("consultar o paper Global Warm", HarnessActionType.KNOWLEDGE_QUERY, "iso_global_warm") to null,
            Triple("status geral dos repositorios", HarnessActionType.KNOWLEDGE_QUERY, "repos") to null
        )

        cases.forEach { (expected, expectedEnabled) ->
            val (prompt, expAction, expTarget) = expected
            val result = router.routeOrNull(prompt)
            assertNotNull("Router returned null for: $prompt", result)
            assertEquals("Action mismatch for: $prompt", expAction, result!!.action)
            assertEquals("Target mismatch for: $prompt", expTarget, result.target)
            assertEquals("Enabled mismatch for: $prompt", expectedEnabled, result.enabled)
        }
    }

    @Test
    fun knowledgeBase_matchesDeterministicPhysicsAndAcceptsPaperTargets() {
        val isoIntent = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"KNOWLEDGE_QUERY","target":"iso_global_warm","enabled":null,"explanation":"Paper 45C"}"""
        )
        assertTrue(isoIntent is HarnessValidationResult.Valid)
        assertEquals("iso_global_warm", (isoIntent as HarnessValidationResult.Valid).intent.target)

        val fourIntent = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"KNOWLEDGE_QUERY","target":"four_pipelines","enabled":null,"explanation":"4 dutos"}"""
        )
        assertTrue(fourIntent is HarnessValidationResult.Valid)
        assertEquals("four_pipelines", (fourIntent as HarnessValidationResult.Valid).intent.target)

        val reposIntent = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"KNOWLEDGE_QUERY","target":"repos","enabled":null,"explanation":"Repos"}"""
        )
        assertTrue(reposIntent is HarnessValidationResult.Valid)
        assertEquals("repos", (reposIntent as HarnessValidationResult.Valid).intent.target)

        val pts = com.example.harness.data.HarnessKnowledgeBase.referencePoints()
        assertEquals(1.2203, pts[0].moistAirDensityKgM3, 0.0005)
        assertEquals(1.1086, pts[1].moistAirDensityKgM3, 0.0005)
        assertEquals(1.0857, pts[2].moistAirDensityKgM3, 0.0005)
        assertEquals(37.47, pts[2].wetBulbStullC, 0.05)
        assertEquals(1.1240, pts[2].minOversizeFactor, 0.0005)
        assertEquals(0.9846, pts[3].moistAirDensityKgM3, 0.0005)
        assertEquals(1.2393, pts[3].minOversizeFactor, 0.0005)

        val flows = com.example.harness.data.HarnessKnowledgeBase.computeFuelFlows()
        assertEquals(240.0, flows[0].kgPerHour, 0.2)
        assertEquals(483.9, flows[1].kgPerHour, 0.2)
        assertEquals(322.6, flows[2].kgPerHour, 0.2)
        assertEquals(100.0, flows[3].kgPerHour, 0.2)

        val report = com.example.harness.data.HarnessKnowledgeBase.buildIsoGlobalWarmReport()
        assertTrue(report.summary.contains("1250.0 A"))
        assertTrue(report.summary.contains("1562.5 A"))
        assertTrue(report.summary.contains("1029.0 kWf"))
        assertTrue(report.summary.contains("1764.0 kWf"))
        assertTrue(report.evidences.first().sha256?.length == 64)

        val fourReport = com.example.harness.data.HarnessKnowledgeBase.buildFourPipelinesReport(0, 0, 7)
        assertTrue(fourReport.summary.contains("Nenhuma cidade no Brasil"))
        assertTrue(fourReport.summary.contains("Paulínia"))
        assertTrue(fourReport.summary.contains("description~Alcoolduto: 7"))

        // Real Qwen 0.5B output observed on device: STATUS_REPORT/ethanol for 4-pipeline question
        val rawQwen = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"STATUS_REPORT","target":"ethanol","enabled":null,"explanation":"Status"}"""
        ) as HarnessValidationResult.Valid
        val (refined, changed) = HarnessIntentValidator.refineStatusIntentForPrompt(
            intent = rawQwen.intent,
            userPrompt = "qual cidade tem gasoduto etanolduto biodiesel e h2"
        )
        assertTrue(changed)
        assertEquals(HarnessActionType.KNOWLEDGE_QUERY, refined.action)
        assertEquals("four_pipelines", refined.target)
    }
}
