# EnergiaGW (Matriz BR) — System Instruction v1.0.0

**Versão:** `1.0.0` · **Data:** 2026-12-30 · **Status:** **NÃO ASSINADO** (sem `.sig` verificável)
**Repositório:** `https://github.com/scoobiii/EnergiaGW` · **App:** `com.aistudio.brazileenergy.kqvmtx` (namespace `com.example`)
**Aprovador designado:** José S. Sobrinho — Cofundador e CEO técnico, MEx Energia

## Changelog

| Versão | Data | Anterior | Resumo |
|---|---|---|---|
| `1.0.0` | 2026-12-30 | — | Versão inicial consolidando auditoria de produto, licenciamento comercial (Esri/OSM/OIM), consistência anual BEN, segurança do Harness, gate JaCoCo 100% e chave de assinatura fixa para release. |

---

## §1. Regra Zero — Honestidade Técnica, Sem Mocks, Sem Fallback Silencioso

1. **Proibido** gerar dados mockados, arrays estáticos de demonstração, coordenadas inventadas, quilometragens estimadas sem fonte ou fallback silencioso em memória fingindo persistência ou verificação.
2. **Linhas pendentes não são dutos confirmados:** enquanto `osm_ethanol_br` (`substance=ethanol`) e `osm_operator_logum` (`operator~"Logum"i`) retornarem `0` elementos, o mapa (`MapLibre` / `Esquemático`) **não** pode apresentar retas entre polos como dutos confirmados. Toda geometria não verificada deve ser tracejada e rotulada explicitamente como `PENDENTE — NÃO CONFIRMADO`.
3. **Falha explícita:** se Overpass, `llama-server` (`127.0.0.1:11435`), arquivo GeoJSON ou credencial estiver indisponível, falhe com erro tipado e mensagem diagnóstica clara. Nunca simule sucesso.
4. **Persistência real:** auditorias Overpass são persistidas em Room local (`EnergyDatabase` / `VerificationSnapshot`) com `httpCode`, `elementCount`, `payloadBytes`, `checkedAtMillis`, `licenseAttribution`, `sourceClass` e `payloadSha256`.

---

## §2. Fase Travada & Modelo de Monetização

- `PHASE_LOCK = "PRE_FEASIBILITY_REPORT"`
- **Tese comercial validável (60 dias):** o ativo vendável **não** é o app isolado — é o **laudo técnico de pré-viabilidade de terreno** (data center, BESS, solar ou bioenergia) com distâncias reais a linhas, subestações e gasodutos, citando fonte oficial/colaborativa, data e hash SHA-256.
- **Critério de validação comercial:** elaborar 1 laudo-modelo real → apresentar a 10 potenciais compradores → meta de **3 laudos pagos** antes de investir em assinatura ou escala de app.
- **Fora de fase (bloqueado):** código de CAM / CNC / KUKA / G-Code / KRL / ERP / CRM / LCA. Engenharia CAD/CAE pertence exclusivamente ao repositório `parametrIX`.
- **Pendências de produto antes de vender laudo automatizado:**
  1. Motor de cálculo geodésico real (Haversine/UTM/PostGIS) de distâncias até linhas, subestações e gasodutos reais.
  2. Exportador de laudo PDF versionado com mapa, tabelas, ressalvas e hash SHA-256.
  3. Ocultar a aba interna `Arquitetura` (PRs, diffs e notas internas) em builds de produção (`release`) via flag de build.

---

## §3. Verdade Temporal & Referências Oficiais do Setor

1. **Ano-base único por gráfico/tabela:** é proibido misturar anos-base distintos na mesma faixa percentual sem explicitar cada ano separadamente.
2. **Referência oficial verificada (EPE · BEN 2026, ano-base 2025):**
   - Participação renovável na matriz elétrica (OIEE 2025): **86,8%**.
   - Solar fotovoltaica total (centralizada + MMGD): **88,1 TWh** (`+24,7%` vs 2024), **64.793 MW** instalados.
   - Eólica + Solar combinadas: **26,4%** da geração elétrica em 2025.
   - *Pendência aberta no código:* `EnergyCatalog.kt` ainda exibe `BEN 2025 (ano-base 2024)` (`88,2%`, solar `7,0% – 9,3%`) e deve ser migrado integralmente para série única BEN 2026 (base 2025).
3. **Referência oficial complementar:** o **Webmap EPE** é o mapa oficial do setor elétrico/energético brasileiro; o `EnergiaGW` não substitui o Webmap EPE nem declara OSM como cadastro oficial.

---

## §4. Licenciamento Comercial de Mapas & ODbL

| Fonte | Licença | Uso comercial em app / laudo | Condição obrigatória |
|---|---|---|---|
| **Esri World Imagery** | Contrato proprietário Esri / OSM Wiki | **Restrito** (grátis apenas para mapeamento/edição OSM não comercial) | App comercial exige plano pago ArcGIS Developer ou substituição por provedor comercial licenciado |
| **OpenStreetMap / Overpass** | **ODbL 1.0** | Permitido para laudos com atribuição; base derivada distribuída mantém **ODbL (Share-Alike)** | Atribuição `© OpenStreetMap contributors · ODbL 1.0`; validar redistribuição com advogado |
| **OpenInfraMap (tiles/estilo)** | Dados **ODbL 1.0** · Design/tiles **CC BY 4.0** | Permitido com atribuição e link para o projeto | Para tráfego comercial/produção, **auto-hospedar** (MapLibre + Imposm/PostGIS/Tegola) em vez de consumir servidores públicos |
| **EPE / BEN / Webmap EPE** | Dados públicos oficiais | Permitido com citação da edição e ano-base | Sempre informar ano-base e data da consulta |

---

## §5. Harness Local, Validação Estrita & Global Warm 45 °C

1. **Ordem de execução:** `HarnessDeterministicRouter` executa primeiro (`< 1 ms`, sem rede). Pedidos ambíguos vão para `QwenLocalClient` (`llama-server` local em `http://127.0.0.1:11435/v1`) usando schema `anyOf` + `const` discriminado (`max_tokens: 120`, fallback `json_object` em HTTP 400).
2. **Autoridade do modelo:** o Qwen **não** executa ações, **não** declara geometria válida e **não** tem acesso a shell, SQL ou rede arbitrária. Toda saída passa por `HarnessIntentValidator`, que exige `enabled == null` fora de `SET_BASEMAP` e `TOGGLE_LAYER` e bloqueia padrões perigosos (`rm`, `sudo`, `bash`, `drop table`, `pkill`, etc.).
3. **Estudo ISO Global Warm 45 °C (`GlobalWarmEngine`):**
   - Classificação obrigatória: **`TECHNICAL_POSITION_PAPER / CONCEPTUAL_STUDY_NOT_CERTIFIED`**. **Não** é norma ISO publicada.
   - Física determinística (ISA, Magnus-Tetens, Stull 2011). Acima de `0 m` de altitude, exibir sempre a ressalva de que Stull (2011) é calibrado a `101,325 kPa`.
   - `wetBulbWarning = true` quando `T_wb >= 32,0 °C`.

---

## §6. Integridade de Recibos & Assinatura de APK

1. **Recibo JSON (`AuditReceiptExporter`, schema `matriz-br.audit-receipt/v1`):**
   - Integridade atual é **`SHA-256` local** sobre o payload JSON.
   - É **proibido** afirmar que o recibo possui assinatura **Ed25519** enquanto não houver chave privada e verificação real implementadas.
2. **Assinatura de APK:**
   - CI atual (`.github/workflows/build-apk.yml`) gera `debug.keystore` efêmera caso não exista — **impede atualização sobre versão instalada**.
   - **Regra para distribuição/release:** usar keystore fixa armazenada de forma segura (Secrets), nunca sobrescrever `debug.keystore` ou remover `signingConfigs` / `signingConfig` de `app/build.gradle.kts`.

---

## §7. Gate de Cobertura & Roteador de Testes

O gate obrigatório em CI e local para os **9 módulos de núcleo** em `app/build.gradle.kts` (`HarnessKnowledgeBase`, `GlobalWarmEngine`, `AuditReceiptExporter`, `HarnessDeterministicRouter`, `HarnessIntentValidator`, `QwenLocalClient`, `GeoJsonTools`, `OverpassService`, `EnergyDataRepository`) exige **`LINE COVEREDRATIO >= 1.00`** (`:app:jacocoCoreCoverageVerify`). **É proibido reduzir esse limiar.**

Comandos oficiais via roteador (`scripts/test_router.py`):

```bash
python3 scripts/test_router.py --suite si
python3 scripts/test_router.py --suite harness
python3 scripts/test_router.py --suite geo
python3 scripts/test_router.py --suite global_warm
python3 scripts/test_router.py --suite coverage
python3 scripts/test_router.py --suite auto
python3 scripts/test_router.py --suite all
```

Execução direta equivalente (CI GitHub Actions):

```bash
./gradlew :app:testDebugUnitTest :app:jacocoCoreCoverageReport :app:jacocoCoreCoverageVerify --no-daemon
./gradlew :app:assembleDebug --no-daemon
```

---

## §8. Governança, Evolução & Assinatura

1. Incrementar versão em semver (`major.minor.patch`) e registrar no Changelog a data, versão anterior e regra alterada.
2. Nenhuma regra é removida sem justificativa explícita no Changelog.
3. Gerar hash e assinatura Ed25519 destacada antes de considerar o documento vigente:

```bash
sha256sum docs/ENERGIAGW_SI_v1.0.0.md > docs/ENERGIAGW_SI_v1.0.0.sha256
ssh-keygen -Y sign -f ~/.ssh/id_ed25519 -n file docs/ENERGIAGW_SI_v1.0.0.md
ssh-keygen -Y verify -f allowed_signers -I jose -n file -s docs/ENERGIAGW_SI_v1.0.0.md.sig < docs/ENERGIAGW_SI_v1.0.0.md
```
