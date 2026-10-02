-- Reprocessar extrato (ADR-0010, entrega 4). So acrescenta (ADR-0009).
--
-- Reler um mes muda FATOS (uma linha corrigida, uma que entra, uma que sai), o que o
-- historico de decisoes (V11) nao cobre. Nos lotes de reprocessar, cada transacao afetada
-- guarda a fotografia completa antes e depois (fatos e decisoes, JSON): nulo antes = linha
-- nova; nulo depois = linha que saiu. E o que o desfazer usa para voltar o mes.
CREATE TABLE transaction_fact_change (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    batch_id       INTEGER NOT NULL REFERENCES change_batch (id),
    transaction_id INTEGER NOT NULL,  -- sem FK: a linha pode ter saido
    before         TEXT,
    after          TEXT
);

CREATE INDEX idx_transaction_fact_change_batch_id ON transaction_fact_change (batch_id);
CREATE INDEX idx_transaction_fact_change_transaction_id ON transaction_fact_change (transaction_id);

CREATE TRIGGER transaction_fact_change_no_update BEFORE UPDATE ON transaction_fact_change
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
CREATE TRIGGER transaction_fact_change_no_delete BEFORE DELETE ON transaction_fact_change
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
