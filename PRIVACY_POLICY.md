# Política de Privacidade — Matriz BR

Última atualização: 29/12/2026

O aplicativo **Matriz BR** (`com.aistudio.brazileenergy.kqvmtx`) foi desenvolvido para visualização da matriz energética brasileira e auditoria de infraestrutura cartográfica aberta.

## 1. Coleta de dados pessoais
- **Não coletamos**, não vendemos e não compartilhamos dados pessoais, localização GPS, contatos, câmera, microfone ou identificadores de publicidade.
- O aplicativo **não exige login ou conta**.

## 2. Permissões utilizadas
- **`INTERNET` e `ACCESS_NETWORK_STATE`**: usadas exclusivamente para consultar a API pública Overpass (OpenStreetMap) quando você aciona a auditoria e para carregar o mapa/tiles públicos do OpenInfraMap.
- **Armazenamento (sem permissão ampla)**: a importação/exportação de arquivos `.geojson` usa o seletor nativo do Android (Storage Access Framework). Apenas o arquivo escolhido explicitamente pelo usuário é lido.

## 3. Armazenamento local
- Os resultados das consultas Overpass (contagem de elementos, tamanho em bytes, trecho bruto, timestamp e hash SHA-256) ficam salvos **apenas localmente** no dispositivo em banco SQLite (Room).
- Você pode apagar todo o cache a qualquer momento dentro do aplicativo (**Dados → Limpar cache** ou **Sobre & Privacidade**).

## 4. Fontes e serviços de terceiros
- **OpenStreetMap / Overpass API / OpenInfraMap:** dados colaborativos sob licença **ODbL 1.0 © OpenStreetMap contributors** (sujeitos às políticas desses provedores ao realizar requisições de rede).
- **EPE — Balanço Energético Nacional (BEN 2025, ano-base 2024):** referências públicas agregadas.

## 5. Contato
Dúvidas sobre privacidade ou atribuição de dados: `sobrinhosj@gmail.com`.
