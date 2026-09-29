-- Subcategorias (um nivel so: parent_id aponta para uma categoria de topo) e arquivamento.
-- "position" passa a ser a ordem entre irmaos (topo entre si; subcategorias dentro da mae).
-- Categoria arquivada some das opcoes, mas continua no historico; nunca e apagada porque
-- transacoes e regras apontam para ela.
ALTER TABLE category ADD COLUMN parent_id INTEGER REFERENCES category (id);
ALTER TABLE category ADD COLUMN archived INTEGER NOT NULL DEFAULT 0;

CREATE INDEX idx_category_parent_id ON category (parent_id);
