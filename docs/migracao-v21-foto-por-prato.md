# V21 — foto por prato (01/12/2026)

Decisão 1 de `docs/decisoes-contrato-ui.md`, alinhada com o Davi em 01/12: **cada prato tem a sua foto** e a
capa do post é a foto do 1º prato. Revê a V18 (25/10), que tinha levado as fotos para o post.

## O que a migration faz

| Passo | Efeito | Reversível? |
|---|---|---|
| `dishes.foto_id` → `fotos_meal(id)`, `UNIQUE` adiado até o commit | Cada prato aponta para a sua foto; dois pratos podem trocar de foto na mesma edição | Sim |
| `UPDATE dishes … f.ordem = posição do prato` | Em posts antigos, a k-ésima foto (ordem do post) vai para o k-ésimo prato (ordem dos pratos) | Sim (é só a ligação) |

- Prato sem foto correspondente (o post tinha menos fotos que pratos) fica com `foto_id` **nulo**; o card mostra
  `foto: null` nesse prato.
- Foto que sobra (o post tinha mais fotos que pratos) **continua no post**, sem prato, e não aparece no card.
  Nada é apagado; se o autor editar o post, ela sai (só ficam as fotos que estão em algum prato).
- O ciclo de vida da foto não muda: `fotos_meal` continua guardando a foto solta (24 h), o post e a ordem (agora a
  ordem dos pratos), e a moderação continua igual.

## Antes do merge

1. **Backup no Neon** (branch ou `pg_dump`) antes de o Render subir a versão com a V21.
2. Depois do deploy, confira:
   `select count(*) from dishes where foto_id is null` (pratos de posts antigos sem foto: o esperado é pouco ou 0) e
   `select count(*) from fotos_meal f where f.meal_id is not null and not exists (select 1 from dishes d where d.foto_id = f.id)`
   (fotos que sobraram sem prato).

## Contrato

- `MealRequest` perde `fotoIds`; cada `DishRequest` ganha `fotoId` obrigatório (o mesmo `fotoId` em dois pratos dá 400).
- Card: sai `fotos`; cada `dishes[i]` traz `foto` (aprovada) ou `null`.
- As fotos são validadas **antes** de gravar os pratos: um `fotoId` inexistente dá a mesma recusa 400 de uma foto
  de outra conta (antes, na publicação, virava erro de chave estrangeira).
- Coberto por `MigracaoFotoPorPratoTest` (V20 → V21) e pelos testes de publicação, edição, foto pendente e foto
  repetida em `JambuApiApplicationTests`.
