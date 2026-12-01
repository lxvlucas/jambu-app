-- Decisões 7 e 8 (01/12/2026): User's Choice (um prato do post) e marcas da crítica (bold, italic, link https, dish).
-- Só colunas novas: posts antigos ficam sem Choice e sem marcas. Nenhum dado é transformado.

-- Adiado até o commit: na publicação a Meal é inserida antes dos pratos.
ALTER TABLE meals ADD COLUMN choice_dish_id uuid REFERENCES dishes(id) DEFERRABLE INITIALLY DEFERRED;

-- Marcas validadas pela API; a marca "dish" guarda a posição do prato (a ordem dos pratos é regravada a cada edição).
ALTER TABLE meals ADD COLUMN review_marcas jsonb NOT NULL DEFAULT '[]';
