-- Favorecidos que o usuario disse "nao e recorrente" na tela de Recorrentes (falso
-- positivo da deteccao). A deteccao em si nao e gravada: e recalculada a partir das
-- transacoes.
CREATE TABLE recurring_ignored (
    counterparty_key TEXT PRIMARY KEY,
    created_at       TEXT NOT NULL
);
