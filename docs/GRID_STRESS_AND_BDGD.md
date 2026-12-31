# Snapshots Agendados, Grafo de Estresse e Requisitos BDGD / pandapower

## 1. Arquitetura híbrida (fora do celular)

- **Tiles (OpenInfraMap / OSM — `ODbL 1.0`):** camada leve de mapa e descoberta física.
- **Snapshots leves agendados (`.github/workflows/sync-snapshots.yml`):** executa `scripts/build_snapshot.py` diariamente às `06:00 UTC` (ou sob demanda), gerando GeoJSON RFC 7946 + catálogo CKAN ANEEL + `manifest.json` com `generated_at_utc` e `SHA-256` por arquivo na release `snapshots` (sem sobrescrever o APK `latest`).
- **Verificação no app (`SnapshotClient.kt`):** baixa `manifest.json` via HTTPS/loopback e valida integridade `SHA-256` antes de confiar em qualquer artefato.

## 2. O que o Teste de Estresse de Grafo mede hoje

`GridTopologyAnalyzer.kt` executa algoritmos exatos de teoria dos grafos (**Tarjan** + contingência **N-1**):
- Componentes conexos (ilhas estruturais).
- **Pontes** (linhas únicas / trechos radiais).
- **Pontos de articulação** (nós críticos / gargalos de conectividade).
- Impacto **N-1** por remoção de aresta (quantos nós ficam desconectados do maior componente).

**Limite honesto (`TOPOLOGY_ONLY_NOT_POWER_FLOW`):** esse resultado mede apenas **conectividade estrutural**. Não calcula corrente, MVA carregado, tensão (`vm_pu`), proteção ou causa de apagão.

## 3. O que é exigido para sobrecarga real, pré-apagão e diagnóstico Enel

O app e os scripts **não** geram capacidades, impedâncias, telemetria ou DEC/FEC fictícios. Para simulação elétrica real via `scripts/power_flow_bdgd.py`:

| Requisito | Fonte oficial / Ferramenta | Status |
|---|---|---|
| Capacidade de transformadores (`sn_mva`, `vk_percent`, `pfe_kw`), impedâncias (`r`, `x`, `max_i_ka`) e topologia MT/BT | **BDGD ANEEL** (Dados Abertos / GIS) | Pendente de carga oficial |
| Solver de fluxo de potência AC Newton-Raphson | **`pandapower`** (`pip install pandapower`) | Executor pronto (`MISSING_PANDAPOWER` se ausente) |
| Histórico de quedas e qualidade | **ANEEL Interrupções / DEC-FEC** por conjunto | Validador pronto (`validate_dec_fec_records`) |
| Sobrecarga em tempo real, chaveamento e causa exata de queda | **SCADA / DMS** da distribuidora (ex.: Enel) | Indisponível em dados abertos/OSM |

## 4. Comandos locais

```bash
PYTHONPATH=scripts python3 -m unittest discover -s scripts -p "test_*.py" -v
python3 scripts/build_snapshot.py --out-dir dist/snapshots
python3 scripts/build_snapshot.py --out-dir dist/snapshots --verify
python3 scripts/power_flow_bdgd.py --input bdgd_oficial.json --dec-fec dec_fec.json
```
