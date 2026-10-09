-- O histórico de decisões (ADR-0010 generalizado; ADR-0016). Só de inclusão: o banco recusa
-- UPDATE e DELETE.
--
-- Um lote é uma ação do usuário ou do app. Cada lote guarda o antes e o depois de cada agregado
-- que mudou (uma transação, uma conta; na R3, favorecido e regra) como fotografia JSON: nulo
-- antes = criado; nulo depois = apagado. O estado atual continua nas tabelas do Livro.
CREATE TABLE change_batch (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    at              TEXT    NOT NULL,
    cause           TEXT    NOT NULL,
    summary         TEXT    NOT NULL,
    -- o lote que este desfaz (desfazer o desfazer = refazer)
    undoes_batch_id INTEGER REFERENCES change_batch (id)
);

CREATE INDEX idx_change_batch_undoes ON change_batch (undoes_batch_id);

-- Sem FK para o agregado: o histórico sobrevive a um agregado que deixou de existir.
CREATE TABLE aggregate_change (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    batch_id       INTEGER NOT NULL REFERENCES change_batch (id),
    aggregate_type TEXT    NOT NULL,
    aggregate_id   INTEGER NOT NULL,
    before         TEXT,
    after          TEXT,
    CHECK (before IS NOT NULL OR after IS NOT NULL)
);

CREATE INDEX idx_aggregate_change_batch_id ON aggregate_change (batch_id);
CREATE INDEX idx_aggregate_change_aggregate ON aggregate_change (aggregate_type, aggregate_id);

CREATE TRIGGER change_batch_no_update BEFORE UPDATE ON change_batch
BEGIN SELECT RAISE(ABORT, 'O histórico é só de inclusão'); END;
CREATE TRIGGER change_batch_no_delete BEFORE DELETE ON change_batch
BEGIN SELECT RAISE(ABORT, 'O histórico é só de inclusão'); END;
CREATE TRIGGER aggregate_change_no_update BEFORE UPDATE ON aggregate_change
BEGIN SELECT RAISE(ABORT, 'O histórico é só de inclusão'); END;
CREATE TRIGGER aggregate_change_no_delete BEFORE DELETE ON aggregate_change
BEGIN SELECT RAISE(ABORT, 'O histórico é só de inclusão'); END;
