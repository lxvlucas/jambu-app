-- Salvos (01/12/2026): a pessoa salva posts e restaurantes para ver depois (aba Eatlist do app).
-- Só tabelas novas: nenhum dado existente muda.

CREATE TABLE meals_salvas (
    usuario_id uuid NOT NULL REFERENCES usuarios(id),
    meal_id uuid NOT NULL REFERENCES meals(id),
    salva_em timestamptz NOT NULL,
    PRIMARY KEY (usuario_id, meal_id)
);
-- Lista "meus salvos", do mais recente para o mais antigo, por cursor (salva_em, meal_id).
CREATE INDEX idx_meals_salvas_usuario ON meals_salvas (usuario_id, salva_em DESC, meal_id DESC);
-- "salvaPorMim" no card e limpeza por post.
CREATE INDEX idx_meals_salvas_meal ON meals_salvas (meal_id);

CREATE TABLE restaurantes_salvos (
    usuario_id uuid NOT NULL REFERENCES usuarios(id),
    restaurante_id uuid NOT NULL REFERENCES restaurantes(id),
    salvo_em timestamptz NOT NULL,
    PRIMARY KEY (usuario_id, restaurante_id)
);
CREATE INDEX idx_restaurantes_salvos_usuario ON restaurantes_salvos (usuario_id, salvo_em DESC, restaurante_id DESC);
