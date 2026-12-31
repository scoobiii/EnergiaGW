package com.example.energy_data_br.remote

import com.example.harness.data.HarnessKnowledgeBase
import com.example.harness.validation.HarnessIntentValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class CkanPortalSource(
    val label: String,
    val titlePt: String,
    val subtitlePt: String,
    val baseUrl: String,
    val portalUrl: String,
    val defaultQuery: String,
    val dictionaryTitle: String
) {
    ANEEL_BDGD(
        label = "BDGD",
        titlePt = "BDGD · Distribuição",
        subtitlePt = "Todas distribuidoras (88/138 kV → 13,8 kV → trafos 440/380/220 V)",
        baseUrl = AneelBdgdClient.CKAN_BASE_URL,
        portalUrl = AneelBdgdClient.PORTAL_ARCGIS_URL,
        defaultQuery = "BDGD",
        dictionaryTitle = "Camadas oficiais BDGD (.gdb — QGIS/GDAL/pandapower)"
    ),
    ANEEL_SIGA(
        label = "SIGA",
        titlePt = "SIGA · Geração (Status)",
        subtitlePt = "Usinas outorgadas, em construção e em operação de todos os agentes",
        baseUrl = AneelBdgdClient.CKAN_BASE_URL,
        portalUrl = "https://dadosabertos.aneel.gov.br/dataset/siga-sistema-de-informacoes-de-geracao-da-aneel",
        defaultQuery = "SIGA",
        dictionaryTitle = "Campos principais do SIGA (CSV diário/mensal / DataStore)"
    ),
    ANEEL_SIGET(
        label = "SIGET",
        titlePt = "SIGET · Transmissão",
        subtitlePt = "Subestações, linhas, módulos, obras e RAP de todas transmissoras",
        baseUrl = AneelBdgdClient.CKAN_BASE_URL,
        portalUrl = "https://dadosabertos.aneel.gov.br/dataset/sistema-de-gestao-da-transmissao-siget",
        defaultQuery = "SIGET",
        dictionaryTitle = "Recursos oficiais do SIGET (CSV / Parquet / PDF)"
    ),
    ONS_REDE(
        label = "ONS",
        titlePt = "ONS · Rede de Operação",
        subtitlePt = "Subestações (≥69 kV), linhas (≥230 kV) e capacidade de transformação",
        baseUrl = AneelBdgdClient.ONS_CKAN_BASE_URL,
        portalUrl = "https://dados.ons.org.br/",
        defaultQuery = "subestacao linha transmissao transformador",
        dictionaryTitle = "Bases oficiais ONS (CSV / XLSX / Parquet via CKAN)"
    )
}

data class BdgdLayerSpec(
    val code: String,
    val title: String,
    val voltageRole: String
)

data class VoltageChainStage(
    val level: String,
    val role: String,
    val operatorAndSource: String,
    val colorHex: Long
)

data class BdgdResourceItem(
    val name: String,
    val format: String,
    val url: String,
    val sizeBytes: Long?
)

data class BdgdPackageSummary(
    val id: String,
    val title: String,
    val metadataModified: String,
    val resources: List<BdgdResourceItem>
)

sealed interface AneelBdgdStatus {
    data object Idle : AneelBdgdStatus
    data object Loading : AneelBdgdStatus
    data class Loaded(
        val query: String,
        val packages: List<BdgdPackageSummary>,
        val totalMatched: Int,
        val payloadSha256: String,
        val fetchedAtMillis: Long,
        val latencyMs: Long,
        val source: CkanPortalSource = CkanPortalSource.ANEEL_BDGD
    ) : AneelBdgdStatus
    data class Error(val reason: String) : AneelBdgdStatus
}

/**
 * Queries official Brazilian energy Open Data CKAN APIs:
 * ANEEL (BDGD, SIGA, SIGET) and ONS (Rede de Operação). Zero mock data.
 */
class AneelBdgdClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {

    companion object {
        const val PORTAL_ARCGIS_URL = "https://dadosabertos-aneel.opendata.arcgis.com"
        const val DEFAULT_QUERY = "BDGD Enel_SP"
        const val CKAN_BASE_URL = "https://dadosabertos.aneel.gov.br/api/3/action/package_search"
        const val ONS_CKAN_BASE_URL = "https://dados.ons.org.br/api/3/action/package_search"

        fun buildSearchUrl(query: String, rows: Int = 8, baseUrl: String = CKAN_BASE_URL): String {
            val encoded = URLEncoder.encode(query.trim(), Charsets.UTF_8.name())
            return "$baseUrl?q=$encoded&rows=${rows.coerceIn(1, 20)}"
        }

        fun formatBytes(bytes: Long?): String? {
            if (bytes == null || bytes <= 0L) return null
            return when {
                bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
                bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
                else -> "$bytes B"
            }
        }

        fun presetsFor(source: CkanPortalSource): List<Pair<String, String>> = when (source) {
            CkanPortalSource.ANEEL_BDGD -> listOf(
                "Todas" to "BDGD",
                "Enel SP" to "BDGD Enel_SP",
                "CPFL" to "BDGD CPFL",
                "Cemig" to "BDGD Cemig",
                "Equatorial" to "BDGD Equatorial",
                "Neoenergia" to "BDGD Neoenergia",
                "Energisa" to "BDGD Energisa",
                "Copel" to "BDGD Copel",
                "Light" to "BDGD Light"
            )
            CkanPortalSource.ANEEL_SIGA -> listOf(
                "Todas usinas" to "SIGA",
                "Empreend." to "SIGA empreendimentos geracao",
                "RALIE" to "RALIE expansao geracao",
                "Solar/Eólica" to "SIGA UFV EOL",
                "Hidrelétrica" to "SIGA UHE"
            )
            CkanPortalSource.ANEEL_SIGET -> listOf(
                "Todos ativos" to "SIGET",
                "Subestações" to "SIGET subestacao",
                "Linhas LT" to "SIGET linha transmissao",
                "Módulos" to "SIGET modulo",
                "RAP/Contratos" to "SIGET RAP contrato"
            )
            CkanPortalSource.ONS_REDE -> listOf(
                "Todos rede" to "subestacao linha transmissao transformador",
                "Subestações" to "subestacao rede operacao",
                "Linhas LT" to "linha transmissao rede operacao",
                "Transform." to "capacidade transformacao",
                "Usinas/Carga" to "usina geracao carga"
            )
        }

        val coreLayers: List<BdgdLayerSpec> = listOf(
            BdgdLayerSpec("SUB", "Subestações", "ETDs e SEs de distribuição (ex.: 88/13,8 kV)"),
            BdgdLayerSpec("CTMT", "Circuitos MT", "Alimentadores 13,8 kV que saem da ETD"),
            BdgdLayerSpec("SSDMT", "Rede MT", "Segmentos de distribuição média tensão (13,8 kV)"),
            BdgdLayerSpec("UNTRMT", "Transformadores MT→BT", "Cabines/trafos 13,8 kV → 440/380/220 V"),
            BdgdLayerSpec("SSDAT", "Rede AT", "Subtransmissão subterrânea/aérea (88/138 kV)"),
            BdgdLayerSpec("UNTRAT", "Transformadores AT→MT", "Rebaixamento 88/138 → 13,8 kV nas ETDs")
        )

        val sigaLayers: List<BdgdLayerSpec> = listOf(
            BdgdLayerSpec("CodCEG", "Código único CEG", "Chave oficial do empreendimento gerador"),
            BdgdLayerSpec("DscFaseUsina", "Fase / Status", "Operação, Construção ou Outorgada"),
            BdgdLayerSpec("DatEntradaOperacao", "Entrada em operação", "Data comercial da unidade geradora"),
            BdgdLayerSpec("MdaPotenciaFiscalizadaKw", "Potência fiscalizada", "Capacidade ativa em kW por usina"),
            BdgdLayerSpec("SigTipoGeracao", "Fonte energética", "UHE, UFV, EOL, UTE, PCH, CGH")
        )

        val sigetLayers: List<BdgdLayerSpec> = listOf(
            BdgdLayerSpec("LT-ORIG/DEST", "Módulos e conexões", "Subestação de origem e destino por resolução"),
            BdgdLayerSpec("CRONOGRAMA", "Status de implantação", "Datas previstas vs. realizadas de obras"),
            BdgdLayerSpec("CONTRATOS", "Agentes transmissores", "Concessões, termos de liberação e RAP")
        )

        val onsLayers: List<BdgdLayerSpec> = listOf(
            BdgdLayerSpec("SUB-OP", "Subestação Rede Operação", "Cadastro ≥ 69 kV (inclui 88/138/230/345/500 kV)"),
            BdgdLayerSpec("LT-OP", "Linhas de Transmissão", "Cadastro ≥ 230 kV, agente, tensão e comprimento"),
            BdgdLayerSpec("CAP-TR", "Capacidade Transformação", "MVA nominal, tensões terminais e proprietário")
        )

        fun dictionaryFor(source: CkanPortalSource): List<BdgdLayerSpec> = when (source) {
            CkanPortalSource.ANEEL_BDGD -> coreLayers
            CkanPortalSource.ANEEL_SIGA -> sigaLayers
            CkanPortalSource.ANEEL_SIGET -> sigetLayers
            CkanPortalSource.ONS_REDE -> onsLayers
        }

        val voltageChainStages: List<VoltageChainStage> = listOf(
            VoltageChainStage(
                level = "500 / 440 / 345 / 230 kV",
                role = "Rede Básica (SIN) — transporte em extra-alta tensão entre regiões e polos.",
                operatorAndSource = "ONS (SIN Maps / dados.ons.org.br) · ANEEL SIGET · ISA CTEEP / Furnas",
                colorHex = 0xFFC084FCL
            ),
            VoltageChainStage(
                level = "SE de Fronteira (ex.: Anhanguera)",
                role = "Subestação compartilhada com transformadores AT/AT que rebaixam 345/230 kV para 88 kV.",
                operatorAndSource = "ONS (Capacidade de Transformação) · ANEEL SIGET (Módulos)",
                colorHex = 0xFFEF4444L
            ),
            VoltageChainStage(
                level = "88 / 138 kV",
                role = "Subtransmissão local que leva potência da SE de fronteira até as ETDs dos bairros.",
                operatorAndSource = "Distribuidora (ex.: Enel SP) · ONS (≥69 kV) · BDGD SSDAT",
                colorHex = 0xFFEAB308L
            ),
            VoltageChainStage(
                level = "ETD (88/138 → 13,8 kV)",
                role = "Estação Transformadora de Distribuição onde saem os alimentadores de média tensão.",
                operatorAndSource = "BDGD ANEEL (SUB e UNTRAT) — capacidade real em .gdb",
                colorHex = 0xFFF59E0BL
            ),
            VoltageChainStage(
                level = "13,8 kV (Rede MT da rua)",
                role = "Circuitos primários aéreos ou subterrâneos que atendem ruas e indústrias.",
                operatorAndSource = "BDGD ANEEL (CTMT e SSDMT) — não consta no OSM/OIM",
                colorHex = 0xFF10B981L
            ),
            VoltageChainStage(
                level = "Cabine 13,8 kV → 440 / 380 / 220 V",
                role = "Trafo MT→BT: 440 V (trifásico industrial), 380 V (comercial/industrial), 220 V (secundário).",
                operatorAndSource = "BDGD ANEEL (UNTRMT) ou carta de viabilidade da distribuidora",
                colorHex = 0xFF06B6D4L
            )
        )
    }

    suspend fun searchPackages(
        query: String = DEFAULT_QUERY,
        baseUrl: String? = null,
        source: CkanPortalSource = CkanPortalSource.ANEEL_BDGD
    ): AneelBdgdStatus = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().ifBlank { source.defaultQuery }
        val resolvedBase = baseUrl ?: source.baseUrl
        val rawUrl = buildSearchUrl(cleanQuery, baseUrl = resolvedBase)
        val validatedUrl = HarnessIntentValidator.validateEndpoint(rawUrl)
            ?: return@withContext AneelBdgdStatus.Error("URL da API ${source.label} rejeitada (use HTTPS ou loopback).")

        val startMs = System.currentTimeMillis()
        val req = Request.Builder()
            .url(validatedUrl)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", "MatrizBR-Android/1.1")
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code} na API CKAN (${source.label})")
                }
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                parseCkanResponse(cleanQuery, body, elapsed, source = source).getOrThrow()
            }
        }.getOrElse { err ->
            AneelBdgdStatus.Error(err.localizedMessage ?: err.javaClass.simpleName)
        }
    }

    fun parseCkanResponse(
        query: String,
        rawJson: String,
        latencyMs: Long,
        source: CkanPortalSource = CkanPortalSource.ANEEL_BDGD
    ): Result<AneelBdgdStatus.Loaded> {
        val root = runCatching { JSONObject(rawJson) }.getOrElse {
            return Result.failure(IllegalArgumentException("JSON inválido retornado pela API (${source.label})."))
        }
        if (!root.optBoolean("success", false)) {
            return Result.failure(IllegalStateException("Resposta CKAN (${source.label}) retornou success=false."))
        }
        val resultObj = root.optJSONObject("result")
            ?: return Result.failure(IllegalArgumentException("Resposta CKAN sem campo 'result'."))
        val totalMatched = resultObj.optInt("count", 0)
        val resultsArr = resultObj.optJSONArray("results")
            ?: return Result.failure(IllegalArgumentException("Resposta CKAN sem lista 'results'."))

        val packages = (0 until resultsArr.length()).mapNotNull { i ->
            val pkg = resultsArr.optJSONObject(i) ?: return@mapNotNull null
            val resArr = pkg.optJSONArray("resources")
            val resources = if (resArr == null) {
                emptyList()
            } else {
                (0 until resArr.length()).mapNotNull { j ->
                    val r = resArr.optJSONObject(j) ?: return@mapNotNull null
                    val url = r.optString("url")
                    if (url.isBlank()) return@mapNotNull null
                    val size = if (r.isNull("size")) null else r.optLong("size").takeIf { it > 0L }
                    BdgdResourceItem(
                        name = r.optString("name").ifBlank { r.optString("description").ifBlank { "Recurso" } },
                        format = r.optString("format").ifBlank { "n/d" }.uppercase(),
                        url = url,
                        sizeBytes = size
                    )
                }
            }
            BdgdPackageSummary(
                id = pkg.optString("name").ifBlank { pkg.optString("id") },
                title = pkg.optString("title").ifBlank { "Pacote ${source.label}" },
                metadataModified = pkg.optString("metadata_modified"),
                resources = resources
            )
        }

        val digest = HarnessKnowledgeBase.sha256Hex(rawJson)
        return Result.success(
            AneelBdgdStatus.Loaded(
                query = query,
                packages = packages,
                totalMatched = totalMatched,
                payloadSha256 = digest,
                fetchedAtMillis = System.currentTimeMillis(),
                latencyMs = latencyMs,
                source = source
            )
        )
    }
}
