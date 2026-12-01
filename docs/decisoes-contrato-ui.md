# Decisões do contrato UI × API (01/12/2026)

Princípio: **a UI está como o produto quer; a API se adapta a ela.** A UI só muda quando for mais
eficiente e não alterar a interface (ou quando a decisão abaixo pedir).

| # | Tema | Decisão | Consequência |
|---|---|---|---|
| 1 | Foto | **Uma foto por prato** (`Dish.imageUrl`). | Migration com `foto_id` em `dishes`; capa do post = foto do 1º prato. Revê a V18 (decisão do Davi em 25/10): **alinhar com o Davi**. Migration que transforma dados exige backup e nota. |
| 2 | `comeriaNovamente` | **Sai do contrato.** | Some de request/response; coluna fica opcional no banco (sem apagar dados). A UI usa só o User's Choice (`choiceDishId`). |
| 3 | Feed "Para você" | **Inclui os próprios posts.** | Remove `autor_id <> :usuario` da consulta; atualizar a RN-32 na doc. |
| 4 | Cadastro | **Pede `nome`; celular sai.** | Coluna `nome` nova; celular removido do cadastro **e do banco** (apaga PII existente: backup + nota antes). |
| 5 | Média do restaurante | **Média das notas gerais dos meals** (como a API). | A UI passa a exibir `notaMedia` da API em vez de calcular pela média dos pratos. |
| 6 | Em alta e busca | **No servidor.** | `GET /api/explorar/em-alta` e `GET /api/busca` paginados; a UI deixa de baixar tudo. |
| 7 | Limites e campos | **Até 50 pratos** (UI e API). `modalidade` opcional. `dataRefeicao` opcional: se ausente, o servidor usa a data atual; se informada, vale a informada. | `maxDishes = 50` na UI; `@Size(max = 50)` na API. |
| 8 | Links na crítica | **Só `https://`, validado** (tamanho máximo; nada de `javascript:`/`data:`). | Marcas (`bold`, `italic`, `link`, `dish`) validadas no servidor: offsets dentro do texto, `dishId` do próprio meal. |
| 9 | Imagens | **Foto aprovada é pública** pelo id (UUID), com cache de algumas horas. | `/api/fotos/{id}/conteudo` sem Bearer quando aprovada; pendente/reprovada continua só para o dono. Remoção por moderação leva até o fim do cache para sumir. |
| 10 | Preferências de aviso | **Só no aparelho** por ora. | Vai ao servidor quando houver push. |
| 11 | Repetir publicação (P1-5) | Mesma chave e mesmo conteúdo devolvem o **estado atual** da Meal; se ela foi excluída, **409 `meal_excluida`**. | Fim do snapshot `resposta_json` (V19). |

## Ordem de trabalho

1. **P1-5**: idempotência guarda só `resultado_id` (destrava mudar a `MealResponse`).
2. **Card único de Meal** (feed, `/meals/{id}`, perfil, restaurante): autor com nome e avatar,
   restaurante com nome/bairro/categoria, curtidas, comentários, `curtidaPorMim`, `salvaPorMim`.
3. **Contrato via OpenAPI** (P1-1): rotas canônicas (apagar aliases), DTOs em arquivos próprios,
   tipos gerados + Zod + mapper no app.
4. Features novas, uma por vez: salvos, listas, comentários em resposta, notificações, explorar/busca,
   recuperação de senha.
