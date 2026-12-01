-- P1-5: a idempotência da publicação passa a guardar só a referência ao resultado (resultado_id).
-- A resposta repetida é remontada da Meal, no formato atual; o snapshot em JSON deixa de existir.
-- Nenhuma informação se perde: resultado_id (FK para meals) e hash_requisicao continuam.
-- Backup antes de aplicar em ambiente com dados: ver docs/fundacao.md (seção Concorrência).
ALTER TABLE publicacoes_idempotentes DROP COLUMN resposta_json;
