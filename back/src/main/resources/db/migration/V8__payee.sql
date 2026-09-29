-- Favorecido como cadastro (ADR-0008, entrega 2): reune os nomes do extrato (aliases,
-- chaves normalizadas), um apelido, a categoria padrao (o antigo "sempre para este
-- favorecido") e a marcacao "sou eu". Criado sob demanda: chave sem cadastro funciona
-- como antes.
CREATE TABLE payee (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    nickname            TEXT,
    default_category_id INTEGER REFERENCES category (id),
    is_self             INTEGER NOT NULL DEFAULT 0,
    created_at          TEXT    NOT NULL,
    updated_at          TEXT    NOT NULL
);

-- Cada chave do extrato pertence a no maximo um favorecido.
CREATE TABLE payee_alias (
    counterparty_key TEXT    PRIMARY KEY,
    payee_id         INTEGER NOT NULL REFERENCES payee (id) ON DELETE CASCADE
);

CREATE INDEX idx_payee_alias_payee_id ON payee_alias (payee_id);

-- Cada regra antiga vira um favorecido com o mesmo id, a chave como alias e a categoria
-- como padrao. As transacoes RULE continuam certas sem backfill.
INSERT INTO payee (id, default_category_id, created_at, updated_at)
    SELECT id, category_id, created_at, updated_at FROM categorization_rule;

INSERT INTO payee_alias (counterparty_key, payee_id)
    SELECT counterparty_key, id FROM categorization_rule;

DROP TABLE categorization_rule;
