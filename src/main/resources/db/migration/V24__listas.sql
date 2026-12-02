-- Listas da Eatlist (01/12/2026): a pessoa junta posts e restaurantes numa lista; outras pessoas podem salvá-la.
-- Só tabelas novas: nenhum dado existente muda. A capa própria (foto 1:1) chega numa migration seguinte.

CREATE TABLE listas (
    id uuid PRIMARY KEY,
    dono_id uuid NOT NULL REFERENCES usuarios(id),
    titulo varchar(40) NOT NULL CHECK (titulo = btrim(titulo) AND char_length(titulo) BETWEEN 1 AND 40),
    descricao varchar(150) NOT NULL DEFAULT '',
    criada_em timestamptz NOT NULL,
    atualizada_em timestamptz NOT NULL
);
CREATE INDEX idx_listas_dono ON listas (dono_id, atualizada_em DESC);

-- Cada item é um post OU um restaurante; a ordem é a de inclusão.
CREATE TABLE lista_itens (
    lista_id uuid NOT NULL REFERENCES listas(id) ON DELETE CASCADE,
    ordem integer NOT NULL CHECK (ordem >= 1),
    meal_id uuid REFERENCES meals(id),
    restaurante_id uuid REFERENCES restaurantes(id),
    CONSTRAINT ck_lista_item_um_tipo CHECK ((meal_id IS NULL) <> (restaurante_id IS NULL)),
    PRIMARY KEY (lista_id, ordem),
    CONSTRAINT uq_lista_meal UNIQUE (lista_id, meal_id),
    CONSTRAINT uq_lista_restaurante UNIQUE (lista_id, restaurante_id)
);

CREATE TABLE listas_salvas (
    usuario_id uuid NOT NULL REFERENCES usuarios(id),
    lista_id uuid NOT NULL REFERENCES listas(id) ON DELETE CASCADE,
    salva_em timestamptz NOT NULL,
    PRIMARY KEY (usuario_id, lista_id)
);

-- Criar lista com Idempotency-Key: a mesma chave e o mesmo conteúdo devolvem a mesma lista.
CREATE TABLE listas_idempotentes (
    dono_id uuid NOT NULL REFERENCES usuarios(id),
    chave varchar(128) NOT NULL,
    hash_requisicao char(64) NOT NULL,
    lista_id uuid NOT NULL REFERENCES listas(id) ON DELETE CASCADE,
    criada_em timestamptz NOT NULL,
    PRIMARY KEY (dono_id, chave)
);
