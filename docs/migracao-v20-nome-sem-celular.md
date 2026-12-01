# V20 — nome e bio no usuário, celular removido (01/12/2026)

Decisão 4 de `docs/decisoes-contrato-ui.md`: o cadastro pede **nome** (como a tela do app) e não pede
mais celular. O celular nunca foi exibido nem usado para login.

## O que a migration faz

| Passo | Efeito | Reversível? |
|---|---|---|
| `ADD COLUMN nome varchar(60)` + `UPDATE usuarios SET nome = username` | Contas existentes ganham **nome provisório igual ao username** | Sim (é dado derivado) |
| `nome NOT NULL` + `CHECK (nome = btrim(nome) AND char_length(nome) BETWEEN 1 AND 60)` | Nome sempre presente, sem espaços nas pontas | Sim |
| `ADD COLUMN bio varchar(160) NOT NULL DEFAULT ''` | Bio vazia para todos | Sim |
| `DROP COLUMN celular` | **Apaga o celular de todas as contas (PII)** | **Não**, só pelo backup |

## Antes do merge (obrigatório)

1. **Backup no Neon** do banco de produção: crie uma branch do Neon (ou um snapshot ou `pg_dump`) **antes**
   de o Render subir a versão com a V20. Guarde o backup fora do repositório (nunca em `.local/`).
2. Depois do deploy, confira no Neon:
   `select count(*) from usuarios where nome is null` deve dar `0`, e
   `select column_name from information_schema.columns where table_name = 'usuarios' and column_name = 'celular'`
   não deve retornar linhas.
3. Quando o backup não for mais necessário, apague-o: ele contém os celulares que a V20 removeu.

## Contrato

- `POST /api/auth/cadastro`: `{ username, email, nome, senha }`; `celular` enviado dá 400 (a API recusa campos
  desconhecidos).
- `PUT /api/usuarios/me`: `{ username, email, nome, bio? }`.
- `ContaResponse`: `{ id, username, email, nome, bio }`; o perfil público, o card (autor), os comentários, os
  seguidores e a busca passam a trazer `nome`.
- Coberto por `MigracaoNomeSemCelularTest` (V19 → V20) e pelos testes `cadastroPedeNomeENaoPedeCelular` e
  `contaAtualizaNomeEBioEPerfilCardComentarioESeguidoresMostram`.
