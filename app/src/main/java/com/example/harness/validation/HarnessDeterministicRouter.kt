package com.example.harness.validation

import com.example.harness.model.HarnessActionType
import com.example.harness.model.HarnessIntent
import java.text.Normalizer

/**
 * Roteador determinístico executado antes do Qwen local:
 * resolve comandos claros em < 1 ms com 100% de consistência semântica,
 * mesmo quando o modelo compacto (0.5B) está offline ou oscila.
 * Pedidos ambíguos seguem para o Qwen com schema anyOf estrito.
 */
object HarnessDeterministicRouter {

    fun routeOrNull(rawPrompt: String): HarnessIntent? {
        val p = stripAccents(rawPrompt.trim().lowercase())
        if (p.isBlank()) return null

        // Never route dangerous inputs
        if (Regex("\\b(rm|sudo|bash|sh|drop\\s+table|delete\\s+from|pkill|kill|exit)\\b").containsMatchIn(p)) {
            return null
        }

        // 1. QUERY_ENERGY_DATA_BR (loopback API http://127.0.0.1:8080)
        if (p.contains("/siga") || p.contains("siga") ||
            (p.contains("usina") && (p.contains("aneel") || p.contains("8080") || p.contains("api") || p.contains("energy")))
        ) {
            return HarnessIntent(
                action = HarnessActionType.QUERY_ENERGY_DATA_BR,
                target = "siga",
                enabled = null,
                explanation = "SIGA local"
            )
        }
        val hasLocalApiCue = p.contains("8080") || p.contains("api") || p.contains("geojson") || p.contains("sqlite") || p.contains("/infra/geojson") || p.contains("infra ")
        if (hasLocalApiCue) {
            val infraTarget = when {
                p.contains("subestacao") || p.contains("subestacoes") -> "infra_subestacao" to "Subestação :8080"
                p.contains("tipo=linha") || (p.contains("linha") && (p.contains("8080") || p.contains("/infra/geojson") || p.contains("infra"))) -> "infra_linha" to "Linha :8080"
                p.contains("tipo=usina") || (p.contains("usina") && (p.contains("/infra/geojson") || p.contains("infra"))) -> "infra_usina" to "Usina OSM :8080"
                p.contains("tipo=duto") && !p.contains("etanolduto") -> "infra_duto" to "Duto :8080"
                p.contains("/infra/geojson") || p.contains("etanolduto") || p.contains("duto") || p.contains("dutos") -> "infra_etanolduto" to "Etanolduto :8080"
                else -> null
            }
            if (infraTarget != null) {
                return HarnessIntent(
                    action = HarnessActionType.QUERY_ENERGY_DATA_BR,
                    target = infraTarget.first,
                    enabled = null,
                    explanation = infraTarget.second
                )
            }
        }
        if (p.contains("/stats") || p == "stats" || p == "energy-data-br" ||
            ((p.contains("stats") || p.contains("estatistica") || p.contains("mmgd") || p.contains("dessem")) &&
                (p.contains("8080") || p.contains("api") || p.contains("energy") || p.contains("local") || p.contains("sqlite")))
        ) {
            return HarnessIntent(
                action = HarnessActionType.QUERY_ENERGY_DATA_BR,
                target = "stats",
                enabled = null,
                explanation = "Stats :8080"
            )
        }

        // 2. KNOWLEDGE_QUERY (papers, 4-pipeline audit, integrated repos)
        if (p.contains("global warm") || p.contains("iso 45") || (p.contains("iso") && p.contains("45")) ||
            p.contains("termotrig") || p.contains("hrsg") || p.contains("800 vdc") || p.contains("800vdc")
        ) {
            return HarnessIntent(
                action = HarnessActionType.KNOWLEDGE_QUERY,
                target = "iso_global_warm",
                enabled = null,
                explanation = "Paper ISO Global Warm"
            )
        }
        if (p.contains("4 duto") || p.contains("quatro duto") || p.contains("biodiesel") ||
            p.contains("hidrogenio") || p.contains("h2") || (p.contains("gasoduto") && p.contains("etanol"))
        ) {
            return HarnessIntent(
                action = HarnessActionType.KNOWLEDGE_QUERY,
                target = "four_pipelines",
                enabled = null,
                explanation = "Auditoria 4 dutos"
            )
        }
        if (p.contains("repo") || p.contains("parametrix") || p.contains("energiagw") || p.contains("mex-portal")) {
            return HarnessIntent(
                action = HarnessActionType.KNOWLEDGE_QUERY,
                target = "repos",
                enabled = null,
                explanation = "Repos integrados"
            )
        }

        // 2. RUN_OVERPASS_CHECK
        if ((p.contains("auditoria") || p.contains("executar") || p.contains("rodar") || p.contains("consultar")) &&
            (p.contains("osm") || p.contains("overpass"))
        ) {
            val target = when {
                p.contains("alcoolduto") -> "osm_description_alcoolduto"
                p.contains("logum") -> "osm_operator_logum"
                p.contains("ethanol") -> "osm_ethanol_br"
                else -> "all"
            }
            return HarnessIntent(
                action = HarnessActionType.RUN_OVERPASS_CHECK,
                target = target,
                enabled = null,
                explanation = "Auditoria Overpass"
            )
        }

        // 3. FOCUS_HUB (prioritized over generic "mapa" mentions like "mostrar uberaba no mapa")
        val hubTarget = when {
            p.contains("ribeirao") -> "ribeirao_preto"
            p.contains("paulinia") || p.contains("replan") -> "paulinia"
            p.contains("uberaba") -> "uberaba"
            p.contains("guararema") -> "guararema"
            p.contains("guarulhos") -> "guarulhos"
            p.contains("barueri") -> "barueri"
            p.contains("sao caetano") || p.contains("scs") -> "sao_caetano_do_sul"
            p.contains("sao jose") || p.contains("sjc") -> "sao_jose_dos_campos"
            p.contains("maua") -> "maua"
            p.contains("caxias") || p.contains("duque de caxias") -> "rio_caxias"
            else -> null
        }
        if (hubTarget != null) {
            return HarnessIntent(
                action = HarnessActionType.FOCUS_HUB,
                target = hubTarget,
                enabled = null,
                explanation = "Focar $hubTarget"
            )
        }

        // 4. SET_BASEMAP
        val isDisable = p.contains("desativar") || p.contains("desligar") || p.contains("ocultar") || p.contains("remover")
        val isEnable = p.contains("ativar") || p.contains("ligar") || p.contains("mostrar") || p.contains("usar")
        if (p.contains("satelite")) {
            return HarnessIntent(
                action = HarnessActionType.SET_BASEMAP,
                target = "satellite",
                enabled = if (isDisable) false else true,
                explanation = if (isDisable) "Desativar satélite" else "Ativar satélite"
            )
        }
        if (p.contains("escuro") || p.contains("dark")) {
            return HarnessIntent(
                action = HarnessActionType.SET_BASEMAP,
                target = "dark",
                enabled = if (isDisable) false else true,
                explanation = if (isDisable) "Desativar escuro" else "Ativar escuro"
            )
        }

        // 5. TOGGLE_LAYER
        if (p.contains("openinframap") || p.contains("oim")) {
            if (isDisable || isEnable) {
                return HarnessIntent(
                    action = HarnessActionType.TOGGLE_LAYER,
                    target = "openinframap",
                    enabled = !isDisable,
                    explanation = if (isDisable) "Ocultar OpenInfraMap" else "Mostrar OpenInfraMap"
                )
            }
        }

        // 6. STATUS_REPORT (live app state)
        if (p.contains("status") && (p.contains("etanoduto") || p.contains("etanol") || p.contains("alcoolduto"))) {
            return HarnessIntent(
                action = HarnessActionType.STATUS_REPORT,
                target = "ethanol",
                enabled = null,
                explanation = "Status etanodutos"
            )
        }
        if (p.contains("status") && (p.contains("matriz") || p.contains("ben"))) {
            return HarnessIntent(
                action = HarnessActionType.STATUS_REPORT,
                target = "matrix",
                enabled = null,
                explanation = "Status matriz"
            )
        }

        return null
    }

    private fun stripAccents(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return normalized.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }
}
