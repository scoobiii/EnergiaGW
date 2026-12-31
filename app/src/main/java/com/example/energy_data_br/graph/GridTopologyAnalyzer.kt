package com.example.energy_data_br.graph

import com.example.energy_data_br.model.PipelineHub
import com.example.energy_data_br.model.PipelineSegment
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class GraphNode(
    val id: String,
    val label: String
)

data class GraphEdge(
    val id: String,
    val fromId: String,
    val toId: String,
    val label: String
)

data class EdgeContingency(
    val edgeId: String,
    val label: String,
    val componentsAfter: Int,
    val isolatedNodesFromMain: Int
)

data class TopologyStressReport(
    val sourceLabel: String,
    val sourceClass: String,
    val analysisScope: String,
    val nodeCount: Int,
    val edgeCount: Int,
    val connectedComponents: Int,
    val bridges: List<String>,
    val articulationPoints: List<String>,
    val worstEdgeContingency: EdgeContingency?,
    val contingencies: List<EdgeContingency>,
    val electricalReadinessMissing: List<String>
)

/**
 * Analisador topológico determinístico (Tarjan + contingência N-1).
 *
 * Limite explícito: mede apenas conectividade estrutural (linhas radiais, nós gargalo e ilhamento).
 * NÃO calcula sobrecarga elétrica (MVA), impedâncias, tensão ou causa de apagões (requer BDGD ANEEL,
 * solver pandapower, DEC/FEC e SCADA da distribuidora).
 */
object GridTopologyAnalyzer {

    const val SCOPE_TOPOLOGY_ONLY = "TOPOLOGY_ONLY_NOT_POWER_FLOW"

    val defaultElectricalRequirements: List<String> = listOf(
        "BDGD ANEEL (sn_mva, impedâncias r/x, max_i_ka)",
        "Solver AC pandapower (runpp)",
        "Registros oficiais DEC/FEC e interrupções ANEEL",
        "SCADA / chaveamentos em tempo real da distribuidora"
    )

    fun analyze(
        nodes: List<GraphNode>,
        edges: List<GraphEdge>,
        sourceLabel: String,
        sourceClass: String
    ): TopologyStressReport {
        val nodeById = nodes.associateBy { it.id }
        val validEdges = edges.filter {
            it.fromId in nodeById && it.toId in nodeById && it.fromId != it.toId
        }
        val adj = mutableMapOf<String, MutableList<Pair<String, String>>>()
        nodeById.keys.forEach { adj[it] = mutableListOf() }
        validEdges.forEach { e ->
            adj.getValue(e.fromId).add(e.toId to e.id)
            adj.getValue(e.toId).add(e.fromId to e.id)
        }

        val components = countComponents(nodeById.keys, validEdges, skipEdgeId = null)
        val disc = mutableMapOf<String, Int>()
        val low = mutableMapOf<String, Int>()
        val bridges = mutableListOf<String>()
        val articulation = mutableSetOf<String>()
        var timer = 0

        fun dfs(u: String, parentId: String?, parentEdgeId: String?) {
            disc[u] = timer
            low[u] = timer
            timer++
            var children = 0
            for ((v, edgeId) in adj.getValue(u)) {
                if (edgeId == parentEdgeId) continue
                if (v !in disc) {
                    children++
                    dfs(v, u, edgeId)
                    low[u] = minOf(low.getValue(u), low.getValue(v))
                    if (parentId != null && low.getValue(v) >= disc.getValue(u)) {
                        articulation.add(u)
                    }
                    if (low.getValue(v) > disc.getValue(u)) {
                        bridges.add(edgeId)
                    }
                } else {
                    low[u] = minOf(low.getValue(u), disc.getValue(v))
                }
            }
            if (parentId == null && children > 1) {
                articulation.add(u)
            }
        }

        nodeById.keys.sorted().forEach { id ->
            if (id !in disc) dfs(id, parentId = null, parentEdgeId = null)
        }

        val contingencies = validEdges.map { e ->
            val sizes = componentSizes(nodeById.keys, validEdges, skipEdgeId = e.id)
            val mainSize = sizes.maxOrNull() ?: 0
            EdgeContingency(
                edgeId = e.id,
                label = e.label,
                componentsAfter = sizes.size,
                isolatedNodesFromMain = nodeById.size - mainSize
            )
        }.sortedWith(compareByDescending<EdgeContingency> { it.componentsAfter }.thenByDescending { it.isolatedNodesFromMain })

        return TopologyStressReport(
            sourceLabel = sourceLabel,
            sourceClass = sourceClass,
            analysisScope = SCOPE_TOPOLOGY_ONLY,
            nodeCount = nodeById.size,
            edgeCount = validEdges.size,
            connectedComponents = components,
            bridges = bridges.sorted(),
            articulationPoints = articulation.sorted(),
            worstEdgeContingency = contingencies.firstOrNull(),
            contingencies = contingencies,
            electricalReadinessMissing = defaultElectricalRequirements
        )
    }

    fun analyzePipelineCatalog(
        hubs: List<PipelineHub>,
        segments: List<PipelineSegment>
    ): TopologyStressReport {
        val nodes = hubs.map { GraphNode(id = it.id, label = "${it.name} (${it.state})") }
        val edges = segments.map {
            GraphEdge(id = it.id, fromId = it.originHubId, toId = it.destinationHubId, label = it.name)
        }
        return analyze(
            nodes = nodes,
            edges = edges,
            sourceLabel = "Catálogo de referência (${hubs.size} polos)",
            sourceClass = "REFERÊNCIA ESQUEMÁTICA — não é rede elétrica nem SCADA"
        )
    }

    fun analyzeGeoJson(
        rawGeoJson: String,
        sourceLabel: String
    ): Result<TopologyStressReport> {
        val root = runCatching { JSONObject(rawGeoJson) }.getOrElse {
            return Result.failure(IllegalArgumentException("GeoJSON inválido para análise de grafo: ${it.message}"))
        }
        val features = root.optJSONArray("features")
            ?: return Result.failure(IllegalArgumentException("GeoJSON sem array 'features'."))

        val nodes = linkedMapOf<String, GraphNode>()
        val edges = mutableListOf<GraphEdge>()

        fun registerLine(coords: JSONArray, edgeId: String, label: String) {
            if (coords.length() < 2) return
            val start = coords.optJSONArray(0) ?: return
            val end = coords.optJSONArray(coords.length() - 1) ?: return
            if (start.length() < 2 || end.length() < 2) return
            val fromId = snapKey(start.getDouble(1), start.getDouble(0))
            val toId = snapKey(end.getDouble(1), end.getDouble(0))
            nodes.putIfAbsent(fromId, GraphNode(fromId, fromId))
            nodes.putIfAbsent(toId, GraphNode(toId, toId))
            edges.add(GraphEdge(id = edgeId, fromId = fromId, toId = toId, label = label))
        }

        for (i in 0 until features.length()) {
            val feature = features.optJSONObject(i) ?: continue
            val geom = feature.optJSONObject("geometry") ?: continue
            val type = geom.optString("type")
            val props = feature.optJSONObject("properties")
            val label = props?.optString("name").orEmpty()
                .ifBlank { props?.optString("nome").orEmpty() }
                .ifBlank { "feicao_$i" }
            val coords = geom.optJSONArray("coordinates") ?: continue
            when (type) {
                "LineString" -> registerLine(coords, "edge_$i", label)
                "MultiLineString" -> {
                    for (j in 0 until coords.length()) {
                        val part = coords.optJSONArray(j) ?: continue
                        registerLine(part, "edge_${i}_$j", "$label #$j")
                    }
                }
            }
        }

        return Result.success(
            analyze(
                nodes = nodes.values.toList(),
                edges = edges,
                sourceLabel = sourceLabel,
                sourceClass = "GeoJSON importado/OSM (ODbL 1.0) — topologia sem fluxo elétrico"
            )
        )
    }

    private fun snapKey(lat: Double, lon: Double): String =
        String.format(Locale.US, "%.4f,%.4f", lat, lon)

    private fun countComponents(
        nodeIds: Set<String>,
        edges: List<GraphEdge>,
        skipEdgeId: String?
    ): Int = componentSizes(nodeIds, edges, skipEdgeId).size

    private fun componentSizes(
        nodeIds: Set<String>,
        edges: List<GraphEdge>,
        skipEdgeId: String?
    ): List<Int> {
        val adj = mutableMapOf<String, MutableList<String>>()
        nodeIds.forEach { adj[it] = mutableListOf() }
        edges.forEach { e ->
            if (e.id != skipEdgeId) {
                adj.getValue(e.fromId).add(e.toId)
                adj.getValue(e.toId).add(e.fromId)
            }
        }
        val visited = mutableSetOf<String>()
        val sizes = mutableListOf<Int>()
        nodeIds.forEach { start ->
            if (visited.add(start)) {
                val queue = ArrayDeque<String>()
                queue.add(start)
                var count = 0
                while (queue.isNotEmpty()) {
                    val cur = queue.removeFirst()
                    count++
                    adj.getValue(cur).forEach { next ->
                        if (visited.add(next)) queue.add(next)
                    }
                }
                sizes.add(count)
            }
        }
        return sizes
    }
}
