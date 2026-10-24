-- #262 (ADR-0033, item 4): a marca de revisão. Cada transação que sai da fila por uma decisão da revisão
-- aponta para a transação escolhida (a escolhida aponta para si mesma): é o que agrupa as que saíram
-- juntas. Rastreada pelo histórico; o desfazer da decisão a apaga. As revisadas antes desta migração ficam
-- sem marca.
CREATE TABLE review_mark (
    transaction_id INTEGER PRIMARY KEY REFERENCES ledger_transaction (id) ON DELETE CASCADE,
    decided_with   INTEGER NOT NULL
);

CREATE INDEX review_mark_decided_with ON review_mark (decided_with);
