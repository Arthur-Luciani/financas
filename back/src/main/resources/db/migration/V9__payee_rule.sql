-- Regras com condicao do favorecido (ADR-0008, entrega 3): "saida de R$ 55 para o
-- Beltrano e Futebol". A primeira da lista (position) que casar vale; o que ela nao
-- define vem do padrao do favorecido (apelido, categoria padrao).
CREATE TABLE payee_rule (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    payee_id    INTEGER NOT NULL REFERENCES payee (id) ON DELETE CASCADE,
    position    INTEGER NOT NULL,
    direction   TEXT,                -- IN | OUT | nulo = qualquer uma
    amount_min  TEXT,                -- decimal em texto, valor absoluto; nulo = sem piso
    amount_max  TEXT,                -- nulo = sem teto; exato = min igual a max
    description TEXT,                -- igual a descricao do extrato ("TED CONTA SALARIO")
    title       TEXT,                -- nome que a regra da
    category_id INTEGER REFERENCES category (id),
    created_at  TEXT    NOT NULL,
    updated_at  TEXT    NOT NULL,
    CHECK (direction IS NOT NULL OR amount_min IS NOT NULL OR amount_max IS NOT NULL OR description IS NOT NULL),
    CHECK (title IS NOT NULL OR category_id IS NOT NULL)
);

CREATE INDEX idx_payee_rule_payee_id ON payee_rule (payee_id);

-- Recorrentes passam a ser agrupados pela identidade de classificacao: a regra que da
-- nome, o favorecido cadastrado ou a chave do extrato. Os ignorados ganham o prefixo.
CREATE TABLE recurring_ignored_new (
    group_key  TEXT PRIMARY KEY,
    created_at TEXT NOT NULL
);

INSERT OR IGNORE INTO recurring_ignored_new (group_key, created_at)
    SELECT COALESCE((SELECT 'payee:' || a.payee_id FROM payee_alias a
                     WHERE a.counterparty_key = r.counterparty_key),
                    'key:' || r.counterparty_key),
           r.created_at
    FROM recurring_ignored r;

DROP TABLE recurring_ignored;
ALTER TABLE recurring_ignored_new RENAME TO recurring_ignored;
