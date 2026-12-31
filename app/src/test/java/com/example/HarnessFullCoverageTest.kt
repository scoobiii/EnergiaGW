package com.example

import com.example.harness.data.HarnessKnowledgeBase
import com.example.harness.model.HarnessActionType
import com.example.harness.model.HarnessIntent
import com.example.harness.model.HarnessValidationResult
import com.example.harness.validation.HarnessDeterministicRouter
import com.example.harness.validation.HarnessIntentValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HarnessFullCoverageTest {

    @Test
    fun deterministicRouter_coversAllBranches() {
        assertNull(HarnessDeterministicRouter.routeOrNull("   "))
        assertNull(HarnessDeterministicRouter.routeOrNull("sudo rm -rf /"))
        assertNull(HarnessDeterministicRouter.routeOrNull("pergunta completamente livre sobre clima"))
        assertNull(HarnessDeterministicRouter.routeOrNull("openinframap"))

        assertEquals("iso_global_warm", HarnessDeterministicRouter.routeOrNull("fale sobre hrsg e 800vdc")?.target)
        assertEquals("four_pipelines", HarnessDeterministicRouter.routeOrNull("qual gasoduto e etanol existe?")?.target)
        assertEquals("repos", HarnessDeterministicRouter.routeOrNull("mostrar parametrix")?.target)

        assertEquals("osm_description_alcoolduto", HarnessDeterministicRouter.routeOrNull("rodar auditoria osm alcoolduto")?.target)
        assertEquals("osm_operator_logum", HarnessDeterministicRouter.routeOrNull("executar overpass logum")?.target)
        assertEquals("osm_ethanol_br", HarnessDeterministicRouter.routeOrNull("consultar osm ethanol")?.target)
        assertEquals("all", HarnessDeterministicRouter.routeOrNull("auditoria osm")?.target)

        assertEquals("guararema", HarnessDeterministicRouter.routeOrNull("focar guararema")?.target)
        assertEquals("guarulhos", HarnessDeterministicRouter.routeOrNull("focar guarulhos")?.target)
        assertEquals("barueri", HarnessDeterministicRouter.routeOrNull("focar barueri")?.target)
        assertEquals("sao_caetano_do_sul", HarnessDeterministicRouter.routeOrNull("focar são caetano do sul")?.target)
        assertEquals("sao_caetano_do_sul", HarnessDeterministicRouter.routeOrNull("focar scs")?.target)
        assertEquals("sao_jose_dos_campos", HarnessDeterministicRouter.routeOrNull("focar são josé dos campos")?.target)
        assertEquals("sao_jose_dos_campos", HarnessDeterministicRouter.routeOrNull("focar sjc")?.target)
        assertEquals("maua", HarnessDeterministicRouter.routeOrNull("focar mauá")?.target)
        assertEquals("rio_caxias", HarnessDeterministicRouter.routeOrNull("focar duque de caxias")?.target)

        assertEquals(true, HarnessDeterministicRouter.routeOrNull("ativar satélite")?.enabled)
        assertEquals(false, HarnessDeterministicRouter.routeOrNull("desativar mapa escuro")?.enabled)
        assertEquals(false, HarnessDeterministicRouter.routeOrNull("ocultar openinframap")?.enabled)
        assertEquals(true, HarnessDeterministicRouter.routeOrNull("mostrar oim")?.enabled)

        assertEquals("ethanol", HarnessDeterministicRouter.routeOrNull("status etanodutos")?.target)
        assertEquals("matrix", HarnessDeterministicRouter.routeOrNull("status matriz ben")?.target)
    }

    @Test
    fun intentValidator_coversAllActionsNormalizationAndRefinementBranches() {
        assertNull(HarnessIntentValidator.validateEndpoint("   "))
        assertNull(HarnessIntentValidator.validateEndpoint("://invalid"))
        assertTrue(HarnessIntentValidator.validateRawModelOutput("   ") is HarnessValidationResult.Rejected)
        assertTrue(HarnessIntentValidator.validateRawModelOutput("{bad json") is HarnessValidationResult.Rejected)
        assertTrue(HarnessIntentValidator.validateRawModelOutput("{a::1}") is HarnessValidationResult.Rejected)
        assertTrue(HarnessIntentValidator.validateRawModelOutput("""{"a":1""") is HarnessValidationResult.Rejected)

        // Escaped quotes inside JSON string
        val escaped = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"SWITCH_TAB","target":"matriz","enabled":null,"explanation":"Ir \"agora\""}"""
        )
        assertTrue(escaped is HarnessValidationResult.Valid)
        assertEquals("overview", (escaped as HarnessValidationResult.Valid).intent.target)

        val validPairs = listOf(
            """{"action":"SWITCH_TAB","target":"mapa"}""" to "map",
            """{"action":"SWITCH_TAB","target":"dados"}""" to "data",
            """{"action":"SWITCH_TAB","target":"arquitetura"}""" to "architecture",
            """{"action":"SET_MAP_MODE","target":"3camadas"}""" to "maplibre",
            """{"action":"SET_MAP_MODE","target":"esquematico"}""" to "schematic",
            """{"action":"SET_MAP_MODE","target":"oim"}""" to "web_oim",
            """{"action":"SET_BASEMAP","target":"topo","enabled":"true"}""" to "map",
            """{"action":"SET_BASEMAP","target":"escuro","enabled":123}""" to "dark",
            """{"action":"TOGGLE_LAYER","target":"oim","enabled":true}""" to "openinframap",
            """{"action":"TOGGLE_LAYER","target":"logum","enabled":false}""" to "energy_data_br",
            """{"action":"TOGGLE_LAYER","target":"mex","enabled":true}""" to "mex_planning",
            """{"action":"TOGGLE_LAYER","target":"etanodutos","enabled":true}""" to "ethanol",
            """{"action":"TOGGLE_LAYER","target":"energia","enabled":false}""" to "power",
            """{"action":"TOGGLE_LAYER","target":"terminais","enabled":true}""" to "hubs",
            """{"action":"FOCUS_HUB","target":"ribeirao"}""" to "ribeirao_preto",
            """{"action":"FOCUS_HUB","target":"uberaba"}""" to "uberaba",
            """{"action":"FOCUS_HUB","target":"guararema"}""" to "guararema",
            """{"action":"FOCUS_HUB","target":"guarulhos"}""" to "guarulhos",
            """{"action":"FOCUS_HUB","target":"barueri"}""" to "barueri",
            """{"action":"FOCUS_HUB","target":"sao caetano"}""" to "sao_caetano_do_sul",
            """{"action":"FOCUS_HUB","target":"scs"}""" to "sao_caetano_do_sul",
            """{"action":"FOCUS_HUB","target":"sao jose"}""" to "sao_jose_dos_campos",
            """{"action":"FOCUS_HUB","target":"sjc"}""" to "sao_jose_dos_campos",
            """{"action":"FOCUS_HUB","target":"maua"}""" to "maua",
            """{"action":"FOCUS_HUB","target":"caxias"}""" to "rio_caxias",
            """{"action":"RUN_OVERPASS_CHECK","target":"auditoria"}""" to "all",
            """{"action":"RUN_OVERPASS_CHECK","target":"alcoolduto"}""" to "osm_description_alcoolduto",
            """{"action":"RUN_OVERPASS_CHECK","target":"logum"}""" to "osm_operator_logum",
            """{"action":"RUN_OVERPASS_CHECK","target":"etanol"}""" to "osm_ethanol_br",
            """{"action":"RUN_OVERPASS_CHECK","target":"pipeline"}""" to "osm_pipelines_sp_axis",
            """{"action":"STATUS_REPORT","target":""}""" to "ethanol",
            """{"action":"STATUS_REPORT","target":"etanol"}""" to "ethanol",
            """{"action":"STATUS_REPORT","target":"matriz"}""" to "matrix",
            """{"action":"STATUS_REPORT","target":"data"}""" to "data",
            """{"action":"KNOWLEDGE_QUERY","target":"global warm"}""" to "iso_global_warm",
            """{"action":"KNOWLEDGE_QUERY","target":"quatro dutos"}""" to "four_pipelines",
            """{"action":"KNOWLEDGE_QUERY","target":"parametrix"}""" to "repos"
        )
        validPairs.forEach { (json, expectedTarget) ->
            val res = HarnessIntentValidator.validateRawModelOutput(json)
            assertTrue("Expected valid for $json but got $res", res is HarnessValidationResult.Valid)
            assertEquals(expectedTarget, (res as HarnessValidationResult.Valid).intent.target)
        }

        val invalidTargets = listOf(
            """{"action":"SWITCH_TAB","target":"nope"}""",
            """{"action":"SET_MAP_MODE","target":"nope"}""",
            """{"action":"SET_BASEMAP","target":"nope"}""",
            """{"action":"TOGGLE_LAYER","target":"nope"}""",
            """{"action":"RUN_OVERPASS_CHECK","target":"nope"}""",
            """{"action":"KNOWLEDGE_QUERY","target":"nope"}""",
            """{"action":"STATUS_REPORT","target":"ethanol","explanation":"a;b"}"""
        )
        invalidTargets.forEach { json ->
            assertTrue("Expected rejected for $json", HarnessIntentValidator.validateRawModelOutput(json) is HarnessValidationResult.Rejected)
        }

        // refineStatusIntentForPrompt branches
        val focus = HarnessIntent(HarnessActionType.FOCUS_HUB, "paulinia")
        assertFalse(HarnessIntentValidator.refineStatusIntentForPrompt(focus, "iso 45").second)

        val statusBase = HarnessIntent(HarnessActionType.STATUS_REPORT, "data")
        assertEquals("repos", HarnessIntentValidator.refineStatusIntentForPrompt(statusBase, "repos parametrix").first.target)
        assertEquals("iso_global_warm", HarnessIntentValidator.refineStatusIntentForPrompt(statusBase, "paper global warm").first.target)
        assertEquals("matrix", HarnessIntentValidator.refineStatusIntentForPrompt(statusBase, "matriz ben 2025").first.target)
        assertEquals("ethanol", HarnessIntentValidator.refineStatusIntentForPrompt(statusBase, "auditoria logum").first.target)
        assertFalse(HarnessIntentValidator.refineStatusIntentForPrompt(statusBase, "status geral").second)
    }

    @Test
    fun knowledgeBase_coversAllReportsAndNullAndNonNullCounts() {
        val defaultPt = HarnessKnowledgeBase.computePsychrometricPoint("ref", 25.0, 50.0, 101.325)
        assertEquals(0.0, defaultPt.densityDropVsIsoPct, 0.0001)
        assertEquals(1.0, defaultPt.minOversizeFactor, 0.0001)

        val nullReport = HarnessKnowledgeBase.buildFourPipelinesReport(null, null, null)
        assertTrue(nullReport.summary.contains("n/m"))
        assertNotNull(nullReport.evidences.first().sha256)

        val repoReport = HarnessKnowledgeBase.buildIntegratedReposReport()
        assertTrue(repoReport.summary.contains("scoobiii/parametrIX"))
        assertTrue(repoReport.summary.contains("scoobiii/EnergiaGW"))
        assertEquals(64, repoReport.evidences.first().sha256?.length)
    }
}
