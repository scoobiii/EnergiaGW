# Matriz BR

Aplicativo Android (Kotlin + Jetpack Compose + Material 3) para visualização da matriz energética brasileira e auditoria cartográfica de infraestrutura, separando explicitamente a **camada de dados (`energy_data_br`)** da **camada visual (`dashboard`)**.

> **Aviso de integridade dos dados:** OSM/OpenInfraMap é fonte colaborativa de descoberta (**ODbL 1.0**), **não** é registro regulatório oficial. Nenhuma conexão, tensão, capacidade, produto transportado ou status operacional é inferido por proximidade ou estilo visual. Em particular, `petroleum_pipeline` **não** comprova transporte de etanol.

---

## O que o app faz hoje

| Aba | Conteúdo real implementado |
|---|---|
| **Matriz** | Resumo da matriz elétrica com faixas públicas do **EPE · BEN 2025 (ano-base 2024)**: `762,9 TWh`, `88,2%` renovável, `23,7%` eólica + solar, gráfico interativo Canvas e aviso de status da fonte cartográfica. |
| **Mapa** | Três modos alternáveis: **MapLibre** (WebView endurecido com tiles `.pbf` de `openinframap.org` e `source-layers` `power_line`, `petroleum_pipeline` e `other_pipeline` + 3 toggles independentes: `OpenInfraMap`, `Energy Data BR` e `Planejamento MEx`), **Esquemático** (Canvas offline do Brasil com zoom/pan e terminais aproximados) e **Web OIM** (`openinframap.org` com focos `Brasil`, `Eixo MG–SP–RJ` e `Paulínia / REPLAN`). |
| **Dados** | Diagnóstico medido do snapshot `infra.buscar("duto")` (`energy-data-br`), 4 consultas **ao vivo** na API pública **Overpass (OpenStreetMap)** com cache local **Room** (`energy_data_br.db`), contagem de elementos, bytes, trecho bruto, atribuição **ODbL 1.0** e **SHA-256** do payload retornado, além dos 4 trechos públicos de referência da Logum. |
| **Arquitetura** | Separação recomendada entre `Brazil-Energy-Matrix-Dashboard`, `energy-data-br` e `MEX-Portal`, acompanhamento dos PRs **#1** e **#2** de `scoobiii/energy-data-br`, stack `MapLibre + GeoPackage + GDAL/PROJ + VUC`, cópia do endpoint `.pbf` e checklist interativo. |

---

## Arquitetura do código

```text
app/src/main/java/com/example/
├── MainActivity.kt                        # Edge-to-edge, NavigationBar/NavigationRail adaptativo, BackHandler
├── ui/theme/                              # Color.kt, Type.kt (Space Grotesk, Inter, JetBrains Mono), Theme.kt
├── energy_data_br/                        # Camada de dados, proveniência e cache offline
│   ├── model/EnergyModels.kt              # Modelos de matriz, dutos, proveniência e PR tracking
│   ├── data/EnergyCatalog.kt              # Referências públicas (BEN 2025, Logum, medição OSM, PRs #1 e #2)
│   ├── local/                             # Room v2 (energy_data_br.db) para snapshots Overpass
│   │   ├── EnergyDatabase.kt
│   │   ├── VerificationDao.kt
│   │   └── VerificationEntity.kt
│   ├── remote/OverpassService.kt          # Cliente OkHttp -> overpass-api.de com SHA-256 real
│   └── repository/EnergyDataRepository.kt # Fonte única entre catálogo, rede e Room
└── dashboard/                             # Camada visual e estado MVVM
    ├── DashboardViewModel.kt              # StateFlow + combine com histórico Room
    └── ui/
        ├── components/CommonComponents.kt # StatusPill, RepoTagChip, HashBadge
        └── screens/
            ├── OverviewScreen.kt
            ├── InfraMapScreen.kt
            ├── MapLibreThreeLayerView.kt  # MapLibre GL JS (MVT/PBF) sem iframe, setDOMContent seguro
            ├── PipelinesDataScreen.kt
            └── ArchitectureScreen.kt
```

---

## Limites e achados reais

- **Cobertura OSM de etanodutos (medição real em `~/energy-data-br`):**
  - `substance`: `None` (`1.314`), `water` (`934`), `gas` (`733`), `oil` (`392`) — `ethanol` não apareceu no top 12.
  - `operator`: `None` (`2.105`) — `Logum` não apareceu no top 15.
  - Regex `logum|etanol|ethanol|alco+l`: `10` itens = **`1`** multiproduto identificado (`OSBRA · Transpetro`), **`6`** `description=Alcoolduto` sem nome/operador e **`3`** falsos positivos (`Usina Alcoolvale`: água, bagaço e calor).
- **Camada `Planejamento MEx`:** mantida **vazia** por padrão até existir GeoJSON/GeoPackage real; nenhuma rota é inventada.
- **O que este app *não* implementa:** backend próprio, importação automática EPE/ANP/GeoPackage, leitura direta de `.mpk`/`.gpkg` ou assinatura Ed25519.
- **PRs acompanhados em `scoobiii/energy-data-br`:**
  - **PR #1** (`feat/openinframap-etanol-infra`): `26` commits, `19` arquivos (`+1.061/-311`), **`4/4` checks verdes** (mergeável).
  - **PR #2** (`feat/openinframap-integration`): `2` commits, `4` arquivos (`+214/-1`), **`0/4` checks passando** (rebase pendente após merge do PR #1).

---

## Requisitos e compilação

- **Android SDK / Gradle:** `compileSdk 37`, `targetSdk 37`, `minSdk 24`, `Java 11`, Kotlin + Jetpack Compose.
- **Permissões no manifesto:** apenas `INTERNET` e `ACCESS_NETWORK_STATE`.
- **Variáveis de ambiente:** nenhum segredo ou API key é exigido para os recursos atuais.

```bash
./gradlew :app:assembleDebug
```

---

## Endpoints utilizados

- **Overpass API (auditoria ao vivo):** `https://overpass-api.de/api/interpreter`
- **OpenInfraMap (tiles vetoriais MVT/PBF):** `https://openinframap.org/tiles/{z}/{x}/{y}.pbf`
- **OpenInfraMap (mapa web):** `https://openinframap.org/#4/-14.235/-51.925`

> Se algum endpoint externo bloquear CORS/referer ou estiver offline, o modo **Esquemático** e o histórico **Room** permanecem utilizáveis localmente.

---

## Download do APK pelo GitHub

O workflow [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) gera automaticamente o APK debug e seu checksum a cada push na `main` (ou via `workflow_dispatch`):

1. Acesse a aba **Releases** (`tag: latest`) para baixar **`matriz-br-debug.apk`** e **`matriz-br-debug.apk.sha256`** (ou baixe em **Actions → Build Android APK → Artifacts**).
2. Antes de instalar no Android, valide o hash:

```bash
sha256sum -c matriz-br-debug.apk.sha256
```

> Não versione o binário `.apk` diretamente no git; mantenha o download via **Releases** e **Artifacts**.

---

## Licença e atribuição

Dados e tiles do OpenStreetMap / OpenInfraMap são utilizados sob **ODbL 1.0 © OpenStreetMap contributors**. Dados de referência da matriz elétrica citam **EPE · Balanço Energético Nacional (BEN 2025, ano-base 2024)**.
