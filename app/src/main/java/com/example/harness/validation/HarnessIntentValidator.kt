package com.example.harness.validation

import com.example.energy_data_br.data.EnergyCatalog
import com.example.harness.model.HarnessActionType
import com.example.harness.model.HarnessIntent
import com.example.harness.model.HarnessValidationResult
import org.json.JSONObject
import java.net.URI
import java.text.Normalizer

/**
 * Validador fechado e determinístico do Harness:
 * - Aceita apenas ações e alvos reais conhecidos pelo app.
 * - Bloqueia qualquer tentativa de shell, SQL, URL ou comando arbitrário.
 * - Nunca inventa coordenadas, quilometragens ou confirmações oficiais.
 */
object HarnessIntentValidator {

    const val DEFAULT_ENDPOINT = "http://127.0.0.1:11435/v1"

    val allowedTabs: Set<String> = setOf("overview", "map", "data", "architecture")
    val allowedMapModes: Set<String> = setOf("maplibre", "schematic", "web_oim")
    val allowedBasemaps: Set<String> = setOf("map", "satellite", "dark")
    val allowedLayers: Set<String> = setOf(
        "openinframap",
        "energy_data_br",
        "mex_planning",
        "ethanol",
        "power",
        "hubs"
    )
    val allowedStatusTargets: Set<String> = setOf("all", "ethanol", "matrix", "map", "data")
    val allowedKnowledgeTargets: Set<String> = setOf("iso_global_warm", "four_pipelines", "repos")
    val allowedEnergyDataTargets: Set<String> = setOf(
        "stats",
        "siga",
        "infra_etanolduto",
        "infra_duto",
        "infra_linha",
        "infra_subestacao",
        "infra_usina"
    )

    val allowedHubIds: Set<String> = EnergyCatalog.pipelineHubs.map { it.id }.toSet()
    val allowedOverpassIds: Set<String> = EnergyCatalog.overpassChecks.map { it.id }.toSet()

    private val forbiddenPatterns = listOf(
        Regex("\\b(rm|sudo|bash|sh|chmod|chown|curl|wget|python|node|pkill|kill|exit)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(drop\\s+table|delete\\s+from|insert\\s+into|update\\s+\\w+\\s+set|alter\\s+table)\\b", RegexOption.IGNORE_CASE),
        Regex("(;|&&|\\|\\||`|\\$\\()")
    )

    fun validateEndpoint(rawUrl: String): String? {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return null
            val host = uri.host?.lowercase() ?: return null
            val isLoopback = host == "127.0.0.1" || host == "localhost"
            when {
                scheme == "http" && isLoopback -> trimmed
                scheme == "https" -> trimmed
                else -> null
            }
        }.getOrNull()
    }

    fun validateRawModelOutput(raw: String): HarnessValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) {
            return HarnessValidationResult.Rejected("Resposta vazia do modelo.", raw)
        }

        val jsonText = extractFirstJsonObject(trimmed)
            ?: return HarnessValidationResult.Rejected(
                "Saída do modelo não contém um objeto JSON válido.",
                raw
            )

        val obj = runCatching { JSONObject(jsonText) }.getOrElse {
            return HarnessValidationResult.Rejected("JSON inválido: ${it.localizedMessage}", raw)
        }

        val rawAction = obj.optString("action").trim().uppercase()
        val action = HarnessActionType.entries.find { it.wireName == rawAction }
            ?: return HarnessValidationResult.Rejected(
                "Ação não permitida pelo Harness: '${rawAction.ifBlank { "vazio" }}'.",
                raw
            )

        val rawTarget = stripAccents(obj.optString("target").trim().lowercase())
        val explanation = obj.optString("explanation").trim().take(240)
        val enabled: Boolean? = if (obj.has("enabled") && !obj.isNull("enabled")) {
            when (val v = obj.opt("enabled")) {
                is Boolean -> v
                is String -> v.trim().lowercase().toBooleanStrictOrNull()
                else -> null
            }
        } else {
            null
        }

        if (containsForbiddenContent(rawTarget) || containsForbiddenContent(explanation)) {
            return HarnessValidationResult.Rejected(
                "Conteúdo bloqueado pela política de segurança do Harness (comando/injeção detectado).",
                raw
            )
        }

        val normalizedTarget = normalizeTarget(action, rawTarget)
            ?: return HarnessValidationResult.Rejected(
                "Alvo inválido para ${action.wireName}: '${rawTarget.ifBlank { "vazio" }}'.",
                raw
            )

        // Strict enabled contract: only SET_BASEMAP and TOGGLE_LAYER accept boolean enabled
        val allowsBooleanEnabled = action == HarnessActionType.SET_BASEMAP || action == HarnessActionType.TOGGLE_LAYER
        if (!allowsBooleanEnabled && enabled != null) {
            return HarnessValidationResult.Rejected(
                "Campo 'enabled' deve ser null para ${action.wireName} (recebido: $enabled).",
                raw
            )
        }

        val intent = HarnessIntent(
            action = action,
            target = normalizedTarget,
            enabled = enabled,
            explanation = explanation
        )

        val normalizedJson = JSONObject()
            .put("action", intent.action.wireName)
            .put("target", intent.target)
            .apply { if (intent.enabled != null) put("enabled", intent.enabled) }
            .apply { if (intent.explanation.isNotBlank()) put("explanation", intent.explanation) }
            .toString()

        return HarnessValidationResult.Valid(intent = intent, normalizedJson = normalizedJson)
    }

    private fun normalizeTarget(action: HarnessActionType, target: String): String? {
        return when (action) {
            HarnessActionType.SWITCH_TAB -> when (target) {
                "overview", "matriz", "home", "inicio" -> "overview"
                "map", "mapa" -> "map"
                "data", "dados", "auditoria" -> "data"
                "architecture", "arquitetura", "arch" -> "architecture"
                else -> target.takeIf { it in allowedTabs }
            }
            HarnessActionType.SET_MAP_MODE -> when (target) {
                "maplibre", "maplibre_3_layers", "3camadas" -> "maplibre"
                "schematic", "esquematico", "offline" -> "schematic"
                "web_oim", "oim", "openinframap", "web" -> "web_oim"
                else -> target.takeIf { it in allowedMapModes }
            }
            HarnessActionType.SET_BASEMAP -> when (target) {
                "satellite", "satelite", "sat", "esri_satellite" -> "satellite"
                "map", "mapa", "topo", "street" -> "map"
                "dark", "escuro", "night" -> "dark"
                else -> target.takeIf { it in allowedBasemaps }
            }
            HarnessActionType.TOGGLE_LAYER -> when (target) {
                "openinframap", "oim" -> "openinframap"
                "energy_data_br", "energydatabr", "logum" -> "energy_data_br"
                "mex_planning", "mex", "planejamento_mex" -> "mex_planning"
                "ethanol", "etanodutos" -> "ethanol"
                "power", "energia", "eletrica" -> "power"
                "hubs", "terminais" -> "hubs"
                else -> target.takeIf { it in allowedLayers }
            }
            HarnessActionType.FOCUS_HUB -> when {
                target in allowedHubIds -> target
                target.contains("paulinia") || target.contains("replan") -> "paulinia"
                target.contains("ribeirao") -> "ribeirao_preto"
                target.contains("uberaba") -> "uberaba"
                target.contains("guararema") -> "guararema"
                target.contains("guarulhos") -> "guarulhos"
                target.contains("barueri") -> "barueri"
                target.contains("sao caetano") || target.contains("scs") -> "sao_caetano_do_sul"
                target.contains("sao jose") || target.contains("sjc") -> "sao_jose_dos_campos"
                target.contains("maua") -> "maua"
                target.contains("caxias") || target.contains("rio") -> "rio_caxias"
                else -> null
            }
            HarnessActionType.RUN_OVERPASS_CHECK -> when {
                target in allowedOverpassIds -> target
                target == "all" || target == "auditoria" -> "all"
                target.contains("alcoolduto") || target.contains("description") -> "osm_description_alcoolduto"
                target.contains("logum") || target.contains("operator") -> "osm_operator_logum"
                target.contains("ethanol") || target.contains("etanol") -> "osm_ethanol_br"
                target.contains("pipeline") || target.contains("axis") -> "osm_pipelines_sp_axis"
                else -> null
            }
            HarnessActionType.STATUS_REPORT -> when {
                target.isBlank() -> "ethanol"
                target in allowedStatusTargets -> target
                target.contains("etanol") || target.contains("duto") -> "ethanol"
                target.contains("matriz") -> "matrix"
                else -> null
            }
            HarnessActionType.KNOWLEDGE_QUERY -> when {
                target in allowedKnowledgeTargets -> target
                target.contains("global_warm") || target.contains("global warm") || target.contains("iso") || target.contains("45") || target.contains("termo") || target.contains("800") -> "iso_global_warm"
                target.contains("4 duto") || target.contains("quatro") || target.contains("biodiesel") || target.contains("hidrogenio") || target.contains("h2") || target.contains("four_pipeline") -> "four_pipelines"
                target.contains("repo") || target.contains("parametrix") || target.contains("energiagw") || target.contains("mex") -> "repos"
                else -> null
            }
            HarnessActionType.QUERY_ENERGY_DATA_BR -> when (target) {
                "stats", "estatisticas", "resumo", "totais", "mmgd", "dessem" -> "stats"
                "siga", "usinas", "aneel", "uhe", "ufv", "eol", "ute" -> "siga"
                "infra_etanolduto", "etanolduto", "etanoldutos", "dutos_etanol", "dutos", "etanol", "alcoolduto", "infra/geojson" -> "infra_etanolduto"
                "infra_duto", "duto" -> "infra_duto"
                "infra_linha", "linha", "linhas" -> "infra_linha"
                "infra_subestacao", "subestacao", "subestacoes" -> "infra_subestacao"
                "infra_usina", "usina" -> "infra_usina"
                else -> target.takeIf { it in allowedEnergyDataTargets }
            }
        }
    }

    /**
     * Desambiguação determinística para modelos compactos (ex.: Qwen 0.5B):
     * quando o modelo acerta STATUS_REPORT ou KNOWLEDGE_QUERY mas troca o sub-alvo,
     * o Harness corrige o alvo pelas palavras-chave explícitas do pedido e sinaliza
     * de forma transparente que houve correção determinística.
     */
    fun refineStatusIntentForPrompt(intent: HarnessIntent, userPrompt: String): Pair<HarnessIntent, Boolean> {
        if (intent.action != HarnessActionType.STATUS_REPORT && intent.action != HarnessActionType.KNOWLEDGE_QUERY) {
            return intent to false
        }
        val p = stripAccents(userPrompt.trim().lowercase())
        val knowledgeTarget = when {
            p.contains("biodiesel") || p.contains("hidrogenio") || p.contains("h2") ||
                p.contains("gasoduto") || p.contains("4 duto") || p.contains("quatro duto") -> "four_pipelines"
            p.contains("repo") || p.contains("parametrix") || p.contains("energiagw") || p.contains("mex-portal") -> "repos"
            p.contains("global warm") || p.contains("iso") || p.contains("45") ||
                p.contains("termo") || p.contains("800 vdc") || p.contains("800vdc") || p.contains("hrsg") -> "iso_global_warm"
            else -> null
        }
        if (knowledgeTarget != null) {
            val refined = intent.copy(action = HarnessActionType.KNOWLEDGE_QUERY, target = knowledgeTarget, enabled = null)
            return refined to (refined != intent)
        }
        val statusTarget = when {
            p.contains("matriz") || p.contains("ben 2025") || p.contains("twh") -> "matrix"
            p.contains("etanoduto") || p.contains("alcoolduto") || p.contains("logum") -> "ethanol"
            else -> null
        }
        if (statusTarget != null) {
            val refined = intent.copy(action = HarnessActionType.STATUS_REPORT, target = statusTarget, enabled = null)
            return refined to (refined != intent)
        }
        return intent to false
    }

    private fun containsForbiddenContent(text: String): Boolean {
        if (text.isBlank()) return false
        return forbiddenPatterns.any { it.containsMatchIn(text) }
    }

    private fun stripAccents(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return normalized.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }

    internal fun extractFirstJsonObject(text: String): String? {
        val cleaned = text
            .replace("```json", "")
            .replace("```JSON", "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until cleaned.length) {
            val ch = cleaned[i]
            if (inString) {
                if (escape) {
                    escape = false
                } else if (ch == '\\') {
                    escape = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return cleaned.substring(start, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }
}
