-- Decisão 4 (01/12/2026): o cadastro pede nome e não pede mais celular.
-- Transforma dados e apaga PII: faça backup no Neon antes de aplicar (docs/migracao-v20-nome-sem-celular.md).

-- Contas antigas recebem nome provisório = username (a pessoa troca em "Editar perfil").
ALTER TABLE usuarios ADD COLUMN nome varchar(60);
UPDATE usuarios SET nome = username;
ALTER TABLE usuarios
    ALTER COLUMN nome SET NOT NULL,
    ADD CONSTRAINT ck_usuario_nome CHECK (nome = btrim(nome) AND char_length(nome) BETWEEN 1 AND 60);

ALTER TABLE usuarios ADD COLUMN bio varchar(160) NOT NULL DEFAULT '';

-- O celular nunca foi exibido nem usado para login; sai do banco junto com o dado.
ALTER TABLE usuarios DROP COLUMN celular;
