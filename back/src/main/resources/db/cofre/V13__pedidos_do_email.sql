-- #404 (ADR-0042): o resultado da busca do pedido de cada gasto no email. Fato externo, sem lote e sem histórico.
-- Guarda só o que foi extraído e o Message-ID; nunca o corpo do email. `result` = FOUND (achou o pedido), NOTHING
-- (nenhum email com aquele valor) ou AMBIGUOUS (mais de um pedido servia, ou a disputa empatou). A transação removida
-- pela fonte leva o resultado junto.
CREATE TABLE order_search (
    transaction_id INTEGER PRIMARY KEY REFERENCES ledger_transaction (id) ON DELETE CASCADE,
    result         TEXT NOT NULL CHECK (result IN ('FOUND', 'NOTHING', 'AMBIGUOUS')),
    store          TEXT,
    order_number   TEXT,
    order_date     TEXT,
    total          TEXT,
    installment    TEXT,
    items          TEXT,
    translator     TEXT,
    message_id     TEXT,
    searched_at    TEXT NOT NULL
);

CREATE INDEX order_search_message ON order_search (message_id);
