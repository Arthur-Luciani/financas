-- Extrato mensal importado. (account, period) e unico: importar o mesmo mes duas vezes
-- nunca duplica nada. Valores monetarios em TEXT decimal ("28477.60") para nao perder
-- precisao (SQLite nao tem DECIMAL); datas em TEXT ISO-8601.
CREATE TABLE statement (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    account         TEXT    NOT NULL,
    period          TEXT    NOT NULL,  -- "2026-08"
    opening_balance TEXT    NOT NULL,
    closing_balance TEXT    NOT NULL,
    file_hash       TEXT    NOT NULL,
    imported_at     TEXT    NOT NULL,
    UNIQUE (account, period)
);

-- Movimentacao da conta. "bank_transaction" porque "transaction" e palavra reservada em SQL.
CREATE TABLE bank_transaction (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    statement_id    INTEGER NOT NULL REFERENCES statement (id),
    line_number     INTEGER NOT NULL,  -- ordem no extrato (base 0)
    posted_on       TEXT    NOT NULL,
    purchased_on    TEXT,
    kind            TEXT    NOT NULL,
    description     TEXT    NOT NULL,
    counterparty    TEXT,
    document_number TEXT,
    amount          TEXT    NOT NULL,  -- negativo = saida
    created_at      TEXT    NOT NULL,
    UNIQUE (statement_id, line_number)
);

CREATE INDEX idx_bank_transaction_posted_on ON bank_transaction (posted_on);
