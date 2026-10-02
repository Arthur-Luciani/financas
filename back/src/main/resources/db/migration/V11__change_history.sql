-- Historico de decisoes (ADR-0010, entrega 2). So acrescenta (ADR-0009).
--
-- Um lote e uma acao do usuario ou do app (uma revisao, uma correcao na gaveta, uma
-- mudanca na tela Favorecidos, um import). Cada lote guarda o antes e o depois do que
-- mudou: as decisoes de cada transacao e a fotografia de cada favorecido. O estado atual
-- continua em bank_transaction e payee; o historico explica e (entrega 3) desfaz.
CREATE TABLE change_batch (
    id      INTEGER PRIMARY KEY AUTOINCREMENT,
    at      TEXT    NOT NULL,
    cause   TEXT    NOT NULL,  -- IMPORT | STARTUP | REVIEW | DRAWER | NOTES | PAYEE | UNDO
    summary TEXT    NOT NULL   -- "Revisão: Futebol → Hobbies › Futebol"
);

-- As decisoes de uma transacao antes e depois do lote. Os fatos (data, valor,
-- favorecido) nao entram: nao sao decisoes e nunca mudam por aqui. Sem FK para
-- bank_transaction: o historico sobrevive a uma linha que some ao reprocessar o extrato.
CREATE TABLE transaction_change (
    id                   INTEGER PRIMARY KEY AUTOINCREMENT,
    batch_id             INTEGER NOT NULL REFERENCES change_batch (id),
    transaction_id       INTEGER NOT NULL,
    category_id_before   INTEGER,
    source_before        TEXT,
    extraordinary_before INTEGER NOT NULL,
    title_before         TEXT,
    note_before          TEXT,
    category_id_after    INTEGER,
    source_after         TEXT,
    extraordinary_after  INTEGER NOT NULL,
    title_after          TEXT,
    note_after           TEXT
);

CREATE INDEX idx_transaction_change_transaction_id ON transaction_change (transaction_id);
CREATE INDEX idx_transaction_change_batch_id ON transaction_change (batch_id);

-- O cadastro de um favorecido antes e depois do lote, como fotografia JSON (apelido,
-- categoria padrao, "sou eu", nomes do extrato, regras). Nulo antes = foi criado; nulo
-- depois = deixou de existir (juntado em outro ou apagado). Sem FK para payee: o
-- favorecido pode nao existir mais.
CREATE TABLE payee_change (
    id       INTEGER PRIMARY KEY AUTOINCREMENT,
    batch_id INTEGER NOT NULL REFERENCES change_batch (id),
    payee_id INTEGER NOT NULL,
    before   TEXT,
    after    TEXT
);

CREATE INDEX idx_payee_change_payee_id ON payee_change (payee_id);
CREATE INDEX idx_payee_change_batch_id ON payee_change (batch_id);

-- So acrescentar: o banco recusa alterar ou apagar o historico.
CREATE TRIGGER change_batch_no_update BEFORE UPDATE ON change_batch
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
CREATE TRIGGER change_batch_no_delete BEFORE DELETE ON change_batch
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
CREATE TRIGGER transaction_change_no_update BEFORE UPDATE ON transaction_change
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
CREATE TRIGGER transaction_change_no_delete BEFORE DELETE ON transaction_change
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
CREATE TRIGGER payee_change_no_update BEFORE UPDATE ON payee_change
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
CREATE TRIGGER payee_change_no_delete BEFORE DELETE ON payee_change
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
