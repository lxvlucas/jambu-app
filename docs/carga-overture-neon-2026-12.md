# Carga Overture no Neon (produção) — 02/12/2026

O catálogo de produção estava **vazio**: no APK, a busca por "aka" não achava nada
(`restaurantes` sem linhas; `aka` em `buscas_sem_resultado`). Recebeu a mesma carga
validada localmente em [23/10](carga-overture-2026-10-23.md).

## Resultado

`select situacao, count(*) from restaurantes group by 1;` no Neon:

| situacao | count |
|---|---|
| ATIVO | 966 |
| PROVISORIO | 67 |

Igual à carga local: 1.033 registros de alimentação da Grande São Luís. Os provisórios
são possíveis duplicatas; continuam selecionáveis e aguardam revisão dos founders.

## Como foi feito

- **Release Overture:** `2026-10-21.0`. **Licenças:** CDLA-Permissive-2.0, Apache-2.0, CC0-1.0
  (atribuição guardada em `atribuicao_catalogo` de cada registro).
- **Backup:** branch de backup do Neon criada antes da carga (Backup & Restore).
- **Caminho:** API local (`scripts/iniciar-dev.ps1`) com `JAMBU_DB_*` do Neon só no terminal,
  `JAMBU_REVISORES_RESTAURANTES` com o id do founder apenas nessa sessão e
  `JAMBU_GOOGLE_PLACES_HABILITADO=false`; login na API local e
  `scripts/importar-overture.ps1` com o GeoJSON filtrado de `.local/` (fora do Git).
  Nenhuma migration nova: o Neon já estava na V25.
- **Google Places desligado em produção** (`JAMBU_GOOGLE_PLACES_HABILITADO=false` no Render, que já
  é o padrão de `application.properties`). Sem Places, quem não acha o restaurante o cria pelo app
  (`POST /api/restaurantes/cadastros`), e ele nasce PROVISORIO.

## Tropeços (para a próxima carga)

- `iniciar-dev.ps1` precisa de `JAMBU_AUTH_CHAVE_REPETICAO`; gerar com
  `scripts/configurar-autenticacao.ps1`, que **só roda no PowerShell 7** (`pwsh`): no Windows
  PowerShell 5.1, `RandomNumberGenerator.GetBytes(32)` não existe.
- A URL do Neon precisa ir no formato JDBC (`jdbc:postgresql://<host>/<db>?sslmode=require`),
  com usuário e senha em `JAMBU_DB_USER`/`JAMBU_DB_PASSWORD`, não dentro da URL. Preferir o host
  sem `-pooler` (o Flyway usa lock de sessão).
- O login no `importar-overture.ps1` é a conta do Jambu do revisor, não o usuário do banco.
