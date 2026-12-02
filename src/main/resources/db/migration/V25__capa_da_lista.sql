-- Capa própria da lista (01/12/2026): foto 1:1 enviada pela dona, com a mesma moderação das outras fotos.
-- Nenhum dado existente muda: só troca o CHECK de dimensões de `fotos` (aceita também 1:1) e cria `fotos_lista`.
-- Todas as fotos já gravadas são 3:4 e continuam válidas no CHECK novo.

-- Os dois CHECKs de dimensão da V3 têm nome gerado pelo Postgres (o da largura cita a altura, e o nome muda por
-- isso): acha-os pela definição e falha se não forem exatamente dois.
DO $$
DECLARE
    restricao record;
    removidas integer := 0;
BEGIN
    FOR restricao IN
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'fotos'::regclass AND contype = 'c'
          AND (pg_get_constraintdef(oid) LIKE '%largura >= 600%' OR pg_get_constraintdef(oid) LIKE '%altura >= 800%')
    LOOP
        EXECUTE format('ALTER TABLE fotos DROP CONSTRAINT %I', restricao.conname);
        removidas := removidas + 1;
    END LOOP;
    IF removidas <> 2 THEN
        RAISE EXCEPTION 'Esperava 2 CHECKs de dimensão em fotos, achou %', removidas;
    END IF;
END $$;

ALTER TABLE fotos ADD CONSTRAINT ck_foto_dimensoes CHECK (
    (largura * 4 = altura * 3 AND largura BETWEEN 600 AND 1080 AND altura BETWEEN 800 AND 1440)
    OR (largura = altura AND largura BETWEEN 600 AND 1080)
);

-- Como fotos_perfil: `lista_ativa_id` só é preenchido na capa atual (UNIQUE garante uma por lista).
CREATE TABLE fotos_lista (
    id uuid PRIMARY KEY REFERENCES fotos(id),
    lista_id uuid NOT NULL REFERENCES listas(id),
    lista_ativa_id uuid UNIQUE REFERENCES listas(id),
    CONSTRAINT ck_foto_lista_ativa_mesma_lista CHECK (lista_ativa_id IS NULL OR lista_ativa_id = lista_id)
);
CREATE INDEX idx_fotos_lista_lista ON fotos_lista(lista_id, id);
