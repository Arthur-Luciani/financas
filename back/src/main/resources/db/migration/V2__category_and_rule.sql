-- Categorias. "position" define a ordem na tela e os atalhos de teclado da revisao
-- (1..9, 0, -). "code" identifica as categorias que o sistema usa sozinho.
-- counts_as_spending = 0: nao entra no total de gastos (salario, rendimento, estorno...).
CREATE TABLE category (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    name               TEXT    NOT NULL UNIQUE,
    position           INTEGER NOT NULL,
    counts_as_spending INTEGER NOT NULL,
    code               TEXT UNIQUE
);

INSERT INTO category (name, position, counts_as_spending, code) VALUES
    ('Mercado', 1, 1, NULL),
    ('Restaurantes e lanches', 2, 1, NULL),
    ('Transporte', 3, 1, NULL),
    ('Moradia e contas', 4, 1, NULL),
    ('Lazer', 5, 1, NULL),
    ('Hobbies/Música', 6, 1, NULL),
    ('Compras', 7, 1, NULL),
    ('Saúde', 8, 1, NULL),
    ('Pessoas', 9, 1, NULL),
    ('Outros', 10, 1, NULL),
    ('Não é gasto', 11, 0, 'NOT_SPENDING');

-- Regra aprendida: favorecido normalizado -> categoria.
CREATE TABLE categorization_rule (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    counterparty_key TEXT    NOT NULL UNIQUE,
    category_id      INTEGER NOT NULL REFERENCES category (id),
    created_at       TEXT    NOT NULL,
    updated_at       TEXT    NOT NULL
);

-- category_source: AUTO (sistema: entradas, estorno pareado), RULE (regra aprendida),
-- MANUAL (escolhida pelo usuario). Nulo enquanto a transacao esta pendente.
ALTER TABLE bank_transaction ADD COLUMN category_id INTEGER REFERENCES category (id);
ALTER TABLE bank_transaction ADD COLUMN category_source TEXT;
ALTER TABLE bank_transaction ADD COLUMN extraordinary INTEGER NOT NULL DEFAULT 0;

CREATE INDEX idx_bank_transaction_category_id ON bank_transaction (category_id);
