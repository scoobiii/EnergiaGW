package com.example.energy_data_br.data

import com.example.energy_data_br.model.EnergySourceItem
import com.example.energy_data_br.model.GeoPoint
import com.example.energy_data_br.model.InfraHubType
import com.example.energy_data_br.model.IntegrationChecklistItem
import com.example.energy_data_br.model.MeasuredTagCount
import com.example.energy_data_br.model.OsmRegexFinding
import com.example.energy_data_br.model.OverpassCheckSpec
import com.example.energy_data_br.model.PipelineHub
import com.example.energy_data_br.model.PipelineSegment
import com.example.energy_data_br.model.PrTrackingSpec
import com.example.energy_data_br.model.RepoArchitectureItem
import com.example.energy_data_br.model.VerificationStatus
import com.example.ui.theme.ChartBiomassOlive
import com.example.ui.theme.ChartCoalAsh
import com.example.ui.theme.ChartNaturalGasSlate
import com.example.ui.theme.ChartNuclearViolet
import com.example.ui.theme.ChartOilRust
import com.example.ui.theme.EthanolAmber600
import com.example.ui.theme.GridBlue500
import com.example.ui.theme.SignalEmerald600

/**
 * Catálogo de referências públicas (energy-data-br).
 * Regra de honestidade técnica: não inventa geometria detalhada, capacidades ou medições.
 * Extensões e faixas vêm de publicações EPE/BEN 2025, BNDES, Transpetro e CanaOnline.
 * Geometria vetorial real de etanodutos permanece marcada como "A confirmar" até auditoria OSM.
 */
object EnergyCatalog {

    const val OIEE_TOTAL_LABEL = "762,9 TWh"
    const val OIEE_GROWTH_LABEL = "+5,5% vs 2023"
    const val RENEWABLE_SHARE_LABEL = "88,2%"
    const val WIND_SOLAR_COMBINED_LABEL = "23,7%"
    const val SOURCE_BEN_LABEL = "EPE · BEN 2025 (ano-base 2024)"
    const val OPENINFRAMAP_BASE_URL = "https://openinframap.org"
    const val OPENINFRAMAP_BRAZIL_HASH = "#4/-14.235/-51.925"
    const val OPENINFRAMAP_ANHANGUERA_HASH = "#15/-23.489/-46.774"
    const val OPENINFRAMAP_VECTOR_TILE_ENDPOINT = "https://openinframap.org/tiles/{z}/{x}/{y}.pbf"
    const val SIN_MAPS_URL = "https://sig.ons.org.br/app/"
    const val ONS_OPEN_DATA_URL = "https://dados.ons.org.br/"

    val energyMatrixSources: List<EnergySourceItem> = listOf(
        EnergySourceItem(
            id = "hydro",
            name = "Hidráulica",
            shareRangeLabel = "56,1% – 58,9%",
            shareMidpointPct = 57.5f,
            growthLabel = "Líder histórica (~433,4 TWh)",
            isRenewable = true,
            color = GridBlue500,
            sourceCitation = SOURCE_BEN_LABEL
        ),
        EnergySourceItem(
            id = "wind",
            name = "Eólica",
            shareRangeLabel = "13,2% – 14,1%",
            shareMidpointPct = 13.7f,
            growthLabel = "+12,4% ao ano",
            isRenewable = true,
            color = SignalEmerald600,
            sourceCitation = SOURCE_BEN_LABEL
        ),
        EnergySourceItem(
            id = "solar",
            name = "Solar fotovoltaica",
            shareRangeLabel = "7,0% – 9,3%",
            shareMidpointPct = 8.4f,
            growthLabel = "+39,6% ao ano (MMGD + centralizada)",
            isRenewable = true,
            color = EthanolAmber600,
            sourceCitation = SOURCE_BEN_LABEL
        ),
        EnergySourceItem(
            id = "biomass",
            name = "Biomassa",
            shareRangeLabel = "8,0% – 8,1%",
            shareMidpointPct = 8.1f,
            growthLabel = ">40% da geração térmica",
            isRenewable = true,
            color = ChartBiomassOlive,
            sourceCitation = SOURCE_BEN_LABEL
        ),
        EnergySourceItem(
            id = "natural_gas",
            name = "Gás natural",
            shareRangeLabel = "6,3% – 7,0%",
            shareMidpointPct = 6.7f,
            growthLabel = "Flexibilidade e despacho SIN",
            isRenewable = false,
            color = ChartNaturalGasSlate,
            sourceCitation = SOURCE_BEN_LABEL
        ),
        EnergySourceItem(
            id = "coal",
            name = "Carvão e derivados",
            shareRangeLabel = "~1,9%",
            shareMidpointPct = 1.9f,
            growthLabel = null,
            isRenewable = false,
            color = ChartCoalAsh,
            sourceCitation = SOURCE_BEN_LABEL
        ),
        EnergySourceItem(
            id = "nuclear",
            name = "Nuclear",
            shareRangeLabel = "~1,5%",
            shareMidpointPct = 1.5f,
            growthLabel = null,
            isRenewable = false,
            color = ChartNuclearViolet,
            sourceCitation = SOURCE_BEN_LABEL
        ),
        EnergySourceItem(
            id = "oil",
            name = "Derivados de petróleo",
            shareRangeLabel = "~1,5%",
            shareMidpointPct = 1.5f,
            growthLabel = null,
            isRenewable = false,
            color = ChartOilRust,
            sourceCitation = SOURCE_BEN_LABEL
        )
    )

    // Coordenadas aproximadas dos municípios-terminal (apenas referência visual esquemática)
    val pipelineHubs: List<PipelineHub> = listOf(
        PipelineHub(
            id = "uberaba",
            name = "Uberaba",
            state = "MG",
            coordinate = GeoPoint(-19.747, -47.939),
            hubType = InfraHubType.COLLECTOR,
            notes = "Origem do trecho norte para escoamento do Triângulo Mineiro e Centro-Oeste."
        ),
        PipelineHub(
            id = "ribeirao_preto",
            name = "Ribeirão Preto",
            state = "SP",
            coordinate = GeoPoint(-21.170, -47.810),
            hubType = InfraHubType.COLLECTOR,
            notes = "Polo coletor central do sistema de etanol paulista."
        ),
        PipelineHub(
            id = "paulinia",
            name = "Paulínia (REPLAN)",
            state = "SP",
            coordinate = GeoPoint(-22.761, -47.154),
            hubType = InfraHubType.REFINERY_HUB,
            notes = "Entroncamento logístico com a malha de polidutos integrada à Petrobras/Transpetro."
        ),
        PipelineHub(
            id = "guararema",
            name = "Guararema",
            state = "SP",
            coordinate = GeoPoint(-23.414, -46.036),
            hubType = InfraHubType.REFINERY_HUB,
            notes = "Entroncamento conectado a Paulínia via malha integrada, derivando para RMSP e Vale do Paraíba."
        ),
        PipelineHub(
            id = "guarulhos",
            name = "Guarulhos",
            state = "SP",
            coordinate = GeoPoint(-23.454, -46.533),
            hubType = InfraHubType.DISTRIBUTION,
            notes = "Terminal de distribuição na Grande São Paulo (operacional desde 2S/2021)."
        ),
        PipelineHub(
            id = "barueri",
            name = "Barueri",
            state = "SP",
            coordinate = GeoPoint(-23.511, -46.876),
            hubType = InfraHubType.DISTRIBUTION,
            notes = "Polo de distribuição da zona oeste da RMSP atendido pelo sistema integrado (coords mun. aprox.)."
        ),
        PipelineHub(
            id = "sao_caetano_do_sul",
            name = "São Caetano do Sul",
            state = "SP",
            coordinate = GeoPoint(-23.623, -46.551),
            hubType = InfraHubType.DISTRIBUTION,
            notes = "Terminal no ABC Paulista conectado na expansão Logum (operacional desde 1S/2022 · coords mun. aprox.)."
        ),
        PipelineHub(
            id = "sao_jose_dos_campos",
            name = "São José dos Campos",
            state = "SP",
            coordinate = GeoPoint(-23.189, -45.884),
            hubType = InfraHubType.DISTRIBUTION,
            notes = "Etapa final da expansão (~128 km) concluída em julho/2023 para atender o Vale do Paraíba (coords mun. aprox.)."
        ),
        PipelineHub(
            id = "maua",
            name = "Mauá (Expansão)",
            state = "SP",
            coordinate = GeoPoint(-23.668, -46.461),
            hubType = InfraHubType.DISTRIBUTION,
            notes = "Expansão / planejamento no ABC Paulista — traçado e status oficial pendentes de confirmação (coords mun. aprox.).",
            isExpansion = true
        ),
        PipelineHub(
            id = "rio_caxias",
            name = "Duque de Caxias / Ilha D'Água",
            state = "RJ",
            coordinate = GeoPoint(-22.785, -43.311),
            hubType = InfraHubType.PORT_TERMINAL,
            notes = "Acesso ao mercado fluminense e escoamento marítimo via rede integrada."
        )
    )

    // Corredores elétricos apenas ilustrativos entre macro-regiões SIN (sem traçado real de torres)
    val schematicPowerLinks: List<Pair<GeoPoint, GeoPoint>> = listOf(
        GeoPoint(-3.119, -60.021) to GeoPoint(-15.793, -47.882), // Norte -> CO
        GeoPoint(-8.047, -34.877) to GeoPoint(-12.971, -38.501), // NE costa
        GeoPoint(-12.971, -38.501) to GeoPoint(-19.916, -43.934), // NE -> SE
        GeoPoint(-15.793, -47.882) to GeoPoint(-22.906, -43.172), // CO -> SE
        GeoPoint(-22.906, -43.172) to GeoPoint(-25.428, -49.273), // SE -> Sul
        GeoPoint(-25.428, -49.273) to GeoPoint(-30.034, -51.217)  // PR -> RS
    )

    val pipelineSegments: List<PipelineSegment> = listOf(
        PipelineSegment(
            id = "logum_ub_rp",
            code = "ETA-01",
            name = "Uberaba (MG) → Ribeirão Preto (SP)",
            originHubId = "uberaba",
            destinationHubId = "ribeirao_preto",
            operatorName = "Logum Logística",
            lengthLabel = "~143 km",
            diameterNote = "Duto próprio 20 pol.",
            segmentType = "Etanoduto dedicado",
            sourceCitation = "InfoMoney / CanaOnline / NovaCana",
            status = VerificationStatus.TO_CONFIRM,
            osmCheckNote = "Confirmar tag man_made=pipeline + substance=ethanol no OSM."
        ),
        PipelineSegment(
            id = "logum_rp_pa",
            code = "ETA-02",
            name = "Ribeirão Preto (SP) → Paulínia (SP)",
            originHubId = "ribeirao_preto",
            destinationHubId = "paulinia",
            operatorName = "Logum Logística",
            lengthLabel = "~207 km",
            diameterNote = "Poliduto até REPLAN",
            segmentType = "Etanoduto / Poliduto",
            sourceCitation = "Transpetro / InfoMoney",
            status = VerificationStatus.TO_CONFIRM,
            osmCheckNote = "Verificar se está mapeado sob operator=Logum ou Transpetro."
        ),
        PipelineSegment(
            id = "logum_pa_gm",
            code = "ETA-03",
            name = "Paulínia (SP) → Guararema (SP)",
            originHubId = "paulinia",
            destinationHubId = "guararema",
            operatorName = "Rede integrada (Logum / Transpetro)",
            lengthLabel = "Extensão a confirmar",
            diameterNote = "Corredor integrado conectando REPLAN a Guararema",
            segmentType = "Poliduto integrado",
            sourceCitation = "Transpetro / NovaCana",
            status = VerificationStatus.TO_CONFIRM,
            osmCheckNote = "Conecta o eixo RMSP/Vale do Paraíba à malha principal; traçado exato pendente."
        ),
        PipelineSegment(
            id = "logum_gm_gr",
            code = "ETA-04",
            name = "Guararema (SP) → Guarulhos (SP)",
            originHubId = "guararema",
            destinationHubId = "guarulhos",
            operatorName = "Logum Logística",
            lengthLabel = "~63 km",
            diameterNote = "Parte da expansão de 128 km na RMSP",
            segmentType = "Etanoduto / Poliduto",
            sourceCitation = "Transpetro / CanaOnline",
            status = VerificationStatus.TO_CONFIRM,
            osmCheckNote = "Validar cobertura vetorial na Região Metropolitana de SP."
        ),
        PipelineSegment(
            id = "logum_gm_sjc",
            code = "ETA-05",
            name = "Guararema (SP) → São José dos Campos (SP)",
            originHubId = "guararema",
            destinationHubId = "sao_jose_dos_campos",
            operatorName = "Logum Logística",
            lengthLabel = "Extensão a confirmar",
            diameterNote = "Etapa final da expansão (~128 km) concluída em jul/2023",
            segmentType = "Etanoduto / Expansão concluída",
            sourceCitation = "NovaCana / Fecombustíveis / Argus",
            status = VerificationStatus.TO_CONFIRM,
            osmCheckNote = "Confirmar polilinha no Vale do Paraíba via Overpass ou fonte oficial."
        ),
        PipelineSegment(
            id = "logum_gr_scs",
            code = "ETA-06",
            name = "Guarulhos (SP) → São Caetano do Sul (SP)",
            originHubId = "guarulhos",
            destinationHubId = "sao_caetano_do_sul",
            operatorName = "Logum Logística",
            lengthLabel = "Extensão a confirmar",
            diameterNote = "Operacional desde 1S/2022 na expansão RMSP / ABC",
            segmentType = "Etanoduto / Poliduto",
            sourceCitation = "NovaCana / CanaOnline",
            status = VerificationStatus.TO_CONFIRM,
            osmCheckNote = "Validar se a interligação passa por derivação dedicada ou poliduto compartilhado."
        ),
        PipelineSegment(
            id = "logum_pa_bar",
            code = "ETA-07",
            name = "Paulínia (SP) → Barueri (SP)",
            originHubId = "paulinia",
            destinationHubId = "barueri",
            operatorName = "Rede integrada (Logum / Transpetro)",
            lengthLabel = "Extensão a confirmar",
            diameterNote = "Acesso dutoviário ao polo oeste da RMSP",
            segmentType = "Poliduto integrado",
            sourceCitation = "BrasilAgro / Brasil Inovador",
            status = VerificationStatus.TO_CONFIRM,
            osmCheckNote = "Confirmar rota exata entre Paulínia, Jundiaí e Barueri na base oficial."
        ),
        PipelineSegment(
            id = "logum_scs_maua",
            code = "EXP-01",
            name = "São Caetano do Sul (SP) → Mauá (SP)",
            originHubId = "sao_caetano_do_sul",
            destinationHubId = "maua",
            operatorName = "Expansão / Planejamento (a confirmar)",
            lengthLabel = "Extensão a confirmar",
            diameterNote = "Trecho tracejado: expansão planejada / em estudo",
            segmentType = "Expansão planejada",
            sourceCitation = "Solicitação de planejamento local (não confirmado como ativo)",
            status = VerificationStatus.TO_CONFIRM,
            osmCheckNote = "Representado tracejado até confirmação documental oficial ou OSM.",
            isExpansion = true
        ),
        PipelineSegment(
            id = "logum_pa_rj",
            code = "ETA-08",
            name = "Paulínia (SP) → Duque de Caxias / RJ",
            originHubId = "paulinia",
            destinationHubId = "rio_caxias",
            operatorName = "Rede integrada (Logum / Transpetro)",
            lengthLabel = "Extensão a confirmar",
            diameterNote = "Trecho subcontratado / integrado",
            segmentType = "Conexão interestadual",
            sourceCitation = "BNDES / NovaCana",
            status = VerificationStatus.TO_CONFIRM,
            osmCheckNote = "Não inventar km até separar trecho próprio vs integrado na fonte."
        )
    )

    val overpassChecks: List<OverpassCheckSpec> = listOf(
        OverpassCheckSpec(
            id = "osm_ethanol_br",
            title = "Dutos marcados substance=ethanol (BR)",
            description = "Verifica se o OpenStreetMap possui vias ou relações de dutos com tag explícita de etanol no recorte do Sudeste/Centro-Oeste.",
            osmTagHint = "man_made=pipeline · substance=ethanol",
            overpassQuery = "[out:json][timeout:25];(way[\"man_made\"=\"pipeline\"][\"substance\"=\"ethanol\"](-24.5,-50.5,-17.0,-42.5);relation[\"man_made\"=\"pipeline\"][\"substance\"=\"ethanol\"](-24.5,-50.5,-17.0,-42.5););out tags center 100;"
        ),
        OverpassCheckSpec(
            id = "osm_operator_logum",
            title = "Infraestrutura com operator~Logum",
            description = "Busca qualquer duto ou terminal atribuído à operadora Logum Logística no corredor MG/SP/RJ.",
            osmTagHint = "operator~\"Logum\"i",
            overpassQuery = "[out:json][timeout:25];(way[\"operator\"~\"Logum\",i](-24.5,-50.5,-17.0,-42.5);node[\"operator\"~\"Logum\",i](-24.5,-50.5,-17.0,-42.5);relation[\"operator\"~\"Logum\",i](-24.5,-50.5,-17.0,-42.5););out tags center 100;"
        ),
        OverpassCheckSpec(
            id = "osm_description_alcoolduto",
            title = "Dutos com description~Alcoolduto",
            description = "Consulta descoberta na medição real: alguns trechos não usam substance=ethanol e aparecem apenas com description=Alcoolduto.",
            osmTagHint = "man_made=pipeline · description~\"Alcoolduto\"i",
            overpassQuery = "[out:json][timeout:25];way[\"man_made\"=\"pipeline\"][\"description\"~\"alco+l|etanol|ethanol\",i](-34.0,-74.0,5.5,-34.0);out tags center 50;"
        ),
        OverpassCheckSpec(
            id = "osm_pipelines_sp_axis",
            title = "Amostra man_made=pipeline no eixo SP–MG",
            description = "Amostra de controle para checar se o Overpass está respondendo e qual a densidade geral de dutos no corredor Ribeirão–Paulínia.",
            osmTagHint = "man_made=pipeline (bbox Ribeirão–Paulínia)",
            overpassQuery = "[out:json][timeout:25];way[\"man_made\"=\"pipeline\"](-23.1,-48.2,-20.8,-46.8);out tags center 60;"
        ),
        OverpassCheckSpec(
            id = "osm_power_substations_rmsp",
            title = "Subestações elétricas (RMSP / Osasco / Anhanguera)",
            description = "Lista subestações (incluindo ETDs de distribuição e SEs de transmissão como Anhanguera 345/230 kV) no oeste da Grande São Paulo.",
            osmTagHint = "power=substation (bbox Osasco–Barueri–SP)",
            overpassQuery = "[out:json][timeout:25];(way[\"power\"=\"substation\"](-23.58,-46.92,-23.42,-46.68);node[\"power\"=\"substation\"](-23.58,-46.92,-23.42,-46.68););out tags center 100;"
        ),
        OverpassCheckSpec(
            id = "osm_power_lines_rmsp_hv",
            title = "Linhas 88 / 138 / 230 / 345 kV (Oeste RMSP)",
            description = "Audita linhas aéreas e subterrâneas mapeadas no entorno de Anhanguera/Osasco; tensão e operador dependem da colaboração OSM (BDGD ANEEL é a fonte oficial).",
            osmTagHint = "power=line|cable (bbox Osasco–Anhanguera)",
            overpassQuery = "[out:json][timeout:25];(way[\"power\"=\"line\"](-23.58,-46.92,-23.42,-46.68);way[\"power\"=\"cable\"](-23.58,-46.92,-23.42,-46.68););out tags center 100;"
        ),
        OverpassCheckSpec(
            id = "osm_power_plants_se",
            title = "Usinas e centrais geradoras (amostra SE/SIN)",
            description = "Complementa o mapa SIN/ONS com polígonos/nós de usinas (hidro, térmica, solar, eólica) no Sudeste.",
            osmTagHint = "power=plant (amostra SP–MG–RJ)",
            overpassQuery = "[out:json][timeout:25];(way[\"power\"=\"plant\"](-24.0,-48.5,-21.5,-44.5);node[\"power\"=\"plant\"](-24.0,-48.5,-21.5,-44.5););out tags center 80;"
        )
    )

    // Medição real executada em ~/energy-data-br via infra.buscar("duto")
    val measuredSubstanceTop: List<MeasuredTagCount> = listOf(
        MeasuredTagCount("Sem tag (None)", 1314),
        MeasuredTagCount("water", 934),
        MeasuredTagCount("gas", 733),
        MeasuredTagCount("oil", 392),
        MeasuredTagCount("rainwater", 51),
        MeasuredTagCount("sewage", 30),
        MeasuredTagCount("slurry", 23),
        MeasuredTagCount("hydrocarbons", 11),
        MeasuredTagCount("wastewater / fuel", 8, note = "8 cada"),
        MeasuredTagCount("drain / heat", 7, note = "drain 7 · heat 5")
    )

    val measuredOperatorTop: List<MeasuredTagCount> = listOf(
        MeasuredTagCount("Sem operador (None)", 2105),
        MeasuredTagCount("Petrobras Transporte SA", 175),
        MeasuredTagCount("UN-RNCE", 127),
        MeasuredTagCount("SC-GÁS", 109),
        MeasuredTagCount("UN-SEAL", 94),
        MeasuredTagCount("TAG", 87),
        MeasuredTagCount("Petrobras", 85)
    )

    val measuredEthanolMatches: List<OsmRegexFinding> = listOf(
        OsmRegexFinding(
            title = "OSBRA · Alcoolduto e Óleoduto",
            count = 1,
            tagsSummary = "operator=Petrobras Transporte SA (Transpetro) · underground · layer=-2 · source=bing",
            isFalsePositive = false
        ),
        OsmRegexFinding(
            title = "Trechos sem nome ou operador",
            count = 6,
            tagsSummary = "description=Alcoolduto · man_made=pipeline (3 underground layer=-1, 3 sem location)",
            isFalsePositive = false
        ),
        OsmRegexFinding(
            title = "Falsos positivos (Usina Alcoolvale)",
            count = 3,
            tagsSummary = "substance=water (1) · waste=bagasse (1) · substance=heat (1) — não são etanodutos",
            isFalsePositive = true
        )
    )

    val architectureRepos: List<RepoArchitectureItem> = listOf(
        RepoArchitectureItem(
            id = "dashboard",
            repoName = "Brazil-Energy-Matrix-Dashboard",
            roleLabel = "Camada visual & mapa",
            recommendationLevel = "ESCOLHA ÚNICA AGORA",
            isRecommendedSingleTarget = true,
            isAvoidedForMap = false,
            responsibilities = listOf(
                "Incorporar OpenInfraMap como camada visual interativa junto aos dados da matriz.",
                "Exibir etanodutos como overlay próprio com legenda de status da fonte.",
                "Consumir GeoJSON / tiles vetoriais (.pbf) sem acoplar ETL ou scraping ao front-end."
            ),
            artifacts = listOf("openinframap.org embed / MapLibre GL", "Layer toggle: Energia / Dutos", "Indicador de proveniência")
        ),
        RepoArchitectureItem(
            id = "data_br",
            repoName = "energy-data-br",
            roleLabel = "Dados, fontes & metadados",
            recommendationLevel = "REPOSITÓRIO DE DADOS",
            isRecommendedSingleTarget = false,
            isAvoidedForMap = false,
            responsibilities = listOf(
                "Armazenar e tratar rotas de etanodutos, fontes oficiais e metadados.",
                "Executar auditoria periódica via Overpass API / EPE / ANP com checksum SHA-256.",
                "Versionar GeoJSON limpo e relatórios de lacunas antes de publicar para o dashboard."
            ),
            artifacts = listOf("GeoJSON validado", "Schema de metadados + fontes", "Snapshots com SHA-256")
        ),
        RepoArchitectureItem(
            id = "mex_portal",
            repoName = "MEX-Portal",
            roleLabel = "Portal interno corporativo",
            recommendationLevel = "EVITAR NESTE ESCOPO",
            isRecommendedSingleTarget = false,
            isAvoidedForMap = true,
            responsibilities = listOf(
                "Manter separado do mapa público e da coleta de dados abertos de infraestrutura.",
                "Integrar apenas se houver requisito explícito de visualização interna da empresa."
            ),
            artifacts = listOf("Sem acoplamento direto", "Somente consumo interno se necessário")
        )
    )

    val energyDataBrPrs: List<PrTrackingSpec> = listOf(
        PrTrackingSpec(
            repo = "scoobiii/energy-data-br",
            number = 1,
            branch = "feat/openinframap-etanol-infra",
            targetBranch = "main",
            title = "Define OpenInfraMap and ethanol pipeline geospatial architecture",
            statusLabel = "MERGEÁVEL",
            isMergeable = true,
            commitsCount = 26,
            filesChanged = 19,
            additions = 1061,
            deletions = 311,
            checksSummary = "4/4 checks verdes (Ready to merge)",
            keyCommits = listOf(
                "bec761b · test(rules): cover hydro review threshold above 3 MW",
                "c5371a9 · docs(geo): define OpenInfraMap and ethanol pipeline data architecture",
                "+ 24 commits adicionais (OSM power, EPE ethanol plants, ANEEL parser, Python 3.9)"
            ),
            reviewNotes = listOf(
                "Entrega energy-data-geo osm-power e epe-ethanol-plants (pontos de produtores, não dutos).",
                "Camadas PIO da EPE são oleodutos planejados — não rotular como etanodutos LOGUM.",
                "Ativos ingeridos iniciam UNVERIFIED; ainda sem coleta Overpass/EPE/ANP ao vivo."
            )
        ),
        PrTrackingSpec(
            repo = "scoobiii/energy-data-br",
            number = 2,
            branch = "feat/openinframap-integration",
            targetBranch = "main",
            title = "feat(map): embed OpenInfraMap infrastructure layers",
            statusLabel = "NÃO MERGEÁVEL",
            isMergeable = false,
            commitsCount = 2,
            filesChanged = 4,
            additions = 214,
            deletions = 1,
            checksSummary = "0/4 checks passando (4 falhando)",
            keyCommits = listOf(
                "d1b7d2d · docs: document OpenInfraMap integration and data caveats",
                "b39dfe2 · feat(map): embed OpenInfraMap infrastructure layers"
            ),
            reviewNotes = listOf(
                "Provável causa: branch baseada na main antes do merge do PR #1 (que corrige pytest, Ubuntu 22.04 e Python 3.9).",
                "Usa source-layers corretas: petroleum_pipeline, other_pipeline e power_line.",
                "Aviso: petroleum_pipeline não comprova transporte de etanol. Fazer rebase após merge do PR #1."
            )
        )
    )

    val initialChecklist: List<IntegrationChecklistItem> = listOf(
        IntegrationChecklistItem(
            id = "chk_pr_diff",
            title = "Revisar diff e 4 checks do PR #1",
            detail = "Conferir os 8 commits (incluindo 8e074b9 feat(geo)) frente à descrição documentation-only e aguardar 4/4 checks verdes.",
            targetRepo = "energy-data-br"
        ),
        IntegrationChecklistItem(
            id = "chk_no_inference",
            title = "Bloquear inferência por proximidade",
            detail = "Não inferir duto, conexão elétrica, tensão, capacidade ou status operacional a partir de proximidade ou estilo visual.",
            targetRepo = "energy-data-br"
        ),
        IntegrationChecklistItem(
            id = "chk_provenance",
            title = "Exigir payload bruto, SHA-256 e licença",
            detail = "Cada coleta deve registrar bytes brutos, hash SHA-256, timestamp e atribuição (ex.: ODbL 1.0 © OpenStreetMap).",
            targetRepo = "energy-data-br"
        ),
        IntegrationChecklistItem(
            id = "chk_storage_gpkg",
            title = "Implementar SQLite/GeoPackage + API GeoJSON",
            detail = "Entregar coletores, versionamento e endpoints em PRs seguintes com estados de evidência VUC.",
            targetRepo = "energy-data-br"
        ),
        IntegrationChecklistItem(
            id = "chk_tile_engine",
            title = "Definir renderer para tiles .pbf",
            detail = "No dashboard, usar MapLibre GL / QGIS ou embed direto de openinframap.org com camada de etanodutos separada.",
            targetRepo = "Brazil-Energy-Matrix-Dashboard"
        ),
        IntegrationChecklistItem(
            id = "chk_mex_isolation",
            title = "Manter MEX-Portal desacoplado",
            detail = "Evitar acoplar o mapa público ou o catálogo aberto ao planejamento interno da MEX.",
            targetRepo = "MEX-Portal"
        )
    )

    // Contorno geográfico simplificado do Brasil (lat, lon) apenas para mapa esquemático offline
    val brazilOutline: List<GeoPoint> = listOf(
        GeoPoint(5.27, -60.21),
        GeoPoint(4.20, -51.60),
        GeoPoint(2.15, -50.80),
        GeoPoint(0.20, -49.90),
        GeoPoint(-0.55, -48.50),
        GeoPoint(-1.80, -44.60),
        GeoPoint(-2.85, -41.70),
        GeoPoint(-3.75, -38.50),
        GeoPoint(-5.78, -35.20),
        GeoPoint(-8.05, -34.87),
        GeoPoint(-10.90, -37.05),
        GeoPoint(-12.97, -38.50),
        GeoPoint(-15.70, -38.88),
        GeoPoint(-18.60, -39.70),
        GeoPoint(-20.30, -40.30),
        GeoPoint(-22.90, -42.00),
        GeoPoint(-23.95, -46.30),
        GeoPoint(-25.50, -48.40),
        GeoPoint(-28.60, -48.80),
        GeoPoint(-31.70, -51.40),
        GeoPoint(-33.75, -53.37),
        GeoPoint(-30.90, -55.40),
        GeoPoint(-30.10, -57.60),
        GeoPoint(-27.20, -53.80),
        GeoPoint(-25.50, -54.58),
        GeoPoint(-22.60, -55.80),
        GeoPoint(-19.90, -57.85),
        GeoPoint(-16.20, -58.40),
        GeoPoint(-13.50, -60.40),
        GeoPoint(-11.00, -65.30),
        GeoPoint(-9.80, -66.90),
        GeoPoint(-10.95, -69.55),
        GeoPoint(-7.50, -73.99),
        GeoPoint(-4.20, -70.00),
        GeoPoint(1.20, -69.80),
        GeoPoint(1.90, -67.10),
        GeoPoint(0.75, -64.10),
        GeoPoint(3.40, -64.30),
        GeoPoint(5.27, -60.21)
    )
}
