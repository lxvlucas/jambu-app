# V25 — capa própria da lista (01/12/2026)

A lista da Eatlist ganha capa própria: uma foto **1:1** enviada pela dona (`POST /api/listas/{id}/capa`).

## O que a migration faz

| Passo | Efeito | Reversível? |
|---|---|---|
| `DROP` dos 2 CHECKs de dimensão de `fotos` (V3) | Achados pela definição (o nome foi gerado pelo Postgres); a migration falha se não achar exatamente 2 | Sim |
| `ck_foto_dimensoes` | Aceita 3:4 (600–1080 × 800–1440, como antes) **ou** 1:1 (600–1080) | Sim |
| `fotos_lista` | Tabela nova, como `fotos_perfil`: `lista_ativa_id` só na capa atual (`UNIQUE`) | Sim |

Nenhum dado é apagado ou transformado: todas as fotos atuais são 3:4 e continuam válidas no CHECK novo (o
Postgres confere as linhas existentes ao criar o CHECK; se alguma não passar, a migration inteira volta).

## Antes do merge

1. **Backup no Neon** (branch ou `pg_dump`) antes de o Render subir a versão com a V25.
2. Depois do deploy: `select conname from pg_constraint where conrelid = 'fotos'::regclass and contype = 'c'`
   deve listar `ck_foto_dimensoes` e não os dois CHECKs antigos de largura/altura.

## Contrato

- `ListaResponse` e `ListaResumoResponse` ganham `capa` (obrigatório, anulável): a capa aprovada ou `null`.
- Capa pendente ou reprovada não aparece; a anterior sai na hora em que a nova chega (como a foto de perfil).
- Coberto por `ProcessadorImagemFotoTest` (1:1) e `JambuApiApplicationTests.capaQuadradaDaListaSoPelaDonaSubstituiAAnteriorEEPublica`.
