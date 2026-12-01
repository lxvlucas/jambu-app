-- Decisão 1 (01/12/2026, alinhada com o Davi; revê a V18): cada prato tem a sua foto e a capa do post é a
-- foto do 1º prato. O ciclo de vida da foto (solta 24 h, dona, remoção, moderação) continua em fotos_meal.
-- Transforma dados: faça backup no Neon antes de aplicar (docs/migracao-v21-foto-por-prato.md).

ALTER TABLE dishes ADD COLUMN foto_id uuid REFERENCES fotos_meal(id);
-- Adiado até o commit: na edição, dois pratos podem trocar de foto entre si na mesma transação.
ALTER TABLE dishes ADD CONSTRAINT uq_dish_foto UNIQUE (foto_id) DEFERRABLE INITIALLY DEFERRED;

-- Posts antigos: a k-ésima foto do post (fotos_meal.ordem) vai para o k-ésimo prato (dishes.ordem).
-- Pratos sem foto correspondente ficam com foto_id nulo; fotos que sobram continuam no post, sem prato.
UPDATE dishes d SET foto_id = f.id
FROM (SELECT id, meal_id, row_number() OVER (PARTITION BY meal_id ORDER BY ordem) AS n FROM dishes) dn
JOIN fotos_meal f ON f.meal_id = dn.meal_id AND f.ordem = dn.n
WHERE d.id = dn.id;
