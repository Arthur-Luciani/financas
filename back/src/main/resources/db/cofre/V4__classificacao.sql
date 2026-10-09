-- A Classificação (R3; ADR-0012, ADR-0014, ADR-0017): favorecidos, regras, a resolução gravada de
-- cada transação e o que o usuário dispensou.

-- As categorias de receita do automático (SystemAccount INCOME e YIELD; ADR-0014, item 12): as
-- entradas sem regra vão para Receitas, e os rendimentos da conta para Rendimentos. Posição = ordem
-- do enum. O nome é único: uma categoria de receita de topo que o usuário já tenha criado com o mesmo
-- nome vira a de sistema (com o que já está nela); outra conta com o nome é renomeada.
UPDATE account SET system_code = 'INCOME', name = 'Receitas'
WHERE system_code IS NULL AND parent_id IS NULL AND klass = 'INCOME' AND type = 'CATEGORY'
    AND name = 'Receitas' COLLATE NOCASE;
UPDATE account SET name = name || ' (antiga)' WHERE system_code IS NULL AND name = 'Receitas' COLLATE NOCASE;
INSERT INTO account (name, klass, type, position, system_code)
SELECT 'Receitas', 'INCOME', 'CATEGORY', 3, 'INCOME'
WHERE NOT EXISTS (SELECT 1 FROM account WHERE system_code = 'INCOME');

UPDATE account SET system_code = 'YIELD', name = 'Rendimentos'
WHERE system_code IS NULL AND parent_id IS NULL AND klass = 'INCOME' AND type = 'CATEGORY'
    AND name = 'Rendimentos' COLLATE NOCASE;
UPDATE account SET name = name || ' (antiga)' WHERE system_code IS NULL AND name = 'Rendimentos' COLLATE NOCASE;
INSERT INTO account (name, klass, type, position, system_code)
SELECT 'Rendimentos', 'INCOME', 'CATEGORY', 4, 'YIELD'
WHERE NOT EXISTS (SELECT 1 FROM account WHERE system_code = 'YIELD');

-- Favorecido (ADR-0008, ADR-0014, item 7): o padrão (apelido, conta padrão, "sou eu"). Em "sou eu",
-- default_account_id é a conta sua para onde vão as saídas (nula = "Contas próprias não
-- acompanhadas").
CREATE TABLE payee (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    nickname           TEXT,
    default_account_id INTEGER REFERENCES account (id),
    self               INTEGER NOT NULL DEFAULT 0 CHECK (self IN (0, 1))
);

-- Os identificadores do favorecido: documento (só dígitos), conta (banco|agência|número) e nome
-- (normalizado). Cada um pertence a no máximo um favorecido.
CREATE TABLE payee_identifier (
    kind     TEXT    NOT NULL CHECK (kind IN ('DOCUMENT', 'ACCOUNT', 'NAME')),
    value    TEXT    NOT NULL,
    payee_id INTEGER NOT NULL REFERENCES payee (id) ON DELETE CASCADE,
    PRIMARY KEY (kind, value)
);

CREATE INDEX idx_payee_identifier_payee_id ON payee_identifier (payee_id);

-- Regra (ADR-0012): condições sobre o lançamento de fato (todas precisam casar; ao menos uma, regra
-- do domínio) e o que ela dá. A menor prioridade vale antes. Texto já normalizado; meios como
-- "PIX,TED"; valores sem sinal, em TEXT decimal.
CREATE TABLE rule (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    priority           INTEGER NOT NULL,
    enabled            INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    payee_id           INTEGER REFERENCES payee (id),
    counterparty_op    TEXT CHECK (counterparty_op IN ('IS', 'CONTAINS', 'STARTS_WITH')),
    counterparty_text  TEXT,
    description_op     TEXT CHECK (description_op IN ('IS', 'CONTAINS', 'STARTS_WITH')),
    description_text   TEXT,
    channels           TEXT,
    direction          TEXT CHECK (direction IN ('IN', 'OUT')),
    amount_min         TEXT,
    amount_max         TEXT,
    day_min            INTEGER,
    day_max            INTEGER,
    account_id         INTEGER REFERENCES account (id),
    document           TEXT,
    title              TEXT,
    counter_account_id INTEGER REFERENCES account (id),
    extraordinary      INTEGER NOT NULL DEFAULT 0 CHECK (extraordinary IN (0, 1)),
    CHECK (title IS NOT NULL OR counter_account_id IS NOT NULL OR extraordinary = 1)
);

CREATE INDEX idx_rule_payee_id ON rule (payee_id);

-- A resolução gravada (ADR-0012, item 9; ADR-0017): o que o cadastro dá a cada transação, para as
-- telas só lerem. Derivada (refeita ao fim de cada lote), fora do histórico; sai junto com a
-- transação. Sem FK para favorecido e regra: é refeita quando eles mudam.
CREATE TABLE transaction_resolution (
    transaction_id        INTEGER PRIMARY KEY REFERENCES ledger_transaction (id) ON DELETE CASCADE,
    payee_id              INTEGER,
    payee_name            TEXT,
    name                  TEXT,
    name_source           TEXT NOT NULL CHECK (name_source IN ('MANUAL', 'RULE', 'NICKNAME', 'REPORTED')),
    name_rule_id          INTEGER,
    account_rule_id       INTEGER,
    extraordinary_rule_id INTEGER
);

-- "Não sugerir de novo" (ADR-0012, item 7) e "não é a mesma coisa" (ADR-0014, item 6), pela
-- assinatura da sugestão.
CREATE TABLE rule_suggestion_dismissed (
    signature TEXT PRIMARY KEY
);

CREATE TABLE join_suggestion_dismissed (
    signature TEXT PRIMARY KEY
);
