-- Regra como agregado proprio (ADR-0012, entrega 1). So acrescenta (ADR-0009): a
-- payee_rule deixa de ser lida e escrita e so sai numa release seguinte.
--
-- Uma lista so, em ordem de prioridade (menor vale antes). O favorecido e uma condicao,
-- sem FK: uma regra de um favorecido que deixou de existir nao casa com nada, e o
-- desfazer nao depende da ordem em que favorecidos e regras voltam.
CREATE TABLE rule (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    priority          INTEGER NOT NULL,
    enabled           INTEGER NOT NULL DEFAULT 1,
    payee_id          INTEGER,         -- favorecido cadastrado; nulo = qualquer
    counterparty_op   TEXT,            -- IS | CONTAINS | STARTS_WITH
    counterparty_text TEXT,            -- normalizado (maiusculas, sem acento)
    description_op    TEXT,            -- IS | CONTAINS | STARTS_WITH
    description_text  TEXT,
    kinds             TEXT,            -- "PIX_SENT,DEBIT_CARD"; nulo = qualquer
    direction         TEXT,            -- IN | OUT | nulo = qualquer
    amount_min        TEXT,            -- decimal em texto, valor absoluto
    amount_max        TEXT,
    day_min           INTEGER,         -- dia do mes do lancamento
    day_max           INTEGER,
    title             TEXT,
    category_id       INTEGER REFERENCES category (id),
    extraordinary     INTEGER NOT NULL DEFAULT 0,
    created_at        TEXT    NOT NULL,
    updated_at        TEXT    NOT NULL,
    CHECK (title IS NOT NULL OR category_id IS NOT NULL OR extraordinary = 1)
);

-- as regras de favorecido viram regras com a condicao "favorecido = X"; a ordem global
-- respeita a de cada favorecido (regras de favorecidos diferentes nao se sobrepoem)
INSERT INTO rule (priority, payee_id, description_op, description_text, direction, amount_min, amount_max,
                  title, category_id, created_at, updated_at)
    SELECT ROW_NUMBER() OVER (ORDER BY payee_id, position), payee_id,
           CASE WHEN description IS NULL THEN NULL ELSE 'IS' END, UPPER(TRIM(description)),
           direction, amount_min, amount_max, title, category_id, created_at, updated_at
    FROM payee_rule;

-- recorrentes ignorados pelo nome da regra (payee:3:FUTEBOL) passam a ser rule:{id}; o
-- UPPER do SQLite nao tira acento, entao nome com acento fica como estava (hoje nao ha)
UPDATE recurring_ignored SET group_key =
    COALESCE((SELECT 'rule:' || r.id FROM rule r
              WHERE 'payee:' || r.payee_id || ':' || UPPER(r.title) = recurring_ignored.group_key
              ORDER BY r.priority LIMIT 1),
             group_key)
WHERE group_key LIKE 'payee:%:%';

-- A regra antes e depois de cada lote do historico, como fotografia JSON (como
-- payee_change). Nulo antes = criada; nulo depois = excluida.
CREATE TABLE rule_change (
    id       INTEGER PRIMARY KEY AUTOINCREMENT,
    batch_id INTEGER NOT NULL REFERENCES change_batch (id),
    rule_id  INTEGER NOT NULL,
    before   TEXT,
    after    TEXT
);

CREATE INDEX idx_rule_change_rule_id ON rule_change (rule_id);
CREATE INDEX idx_rule_change_batch_id ON rule_change (batch_id);

CREATE TRIGGER rule_change_no_update BEFORE UPDATE ON rule_change
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
CREATE TRIGGER rule_change_no_delete BEFORE DELETE ON rule_change
BEGIN SELECT RAISE(ABORT, 'historico e so de inclusao'); END;
