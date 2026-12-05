-- As sugestões (#558, etapa 4) leem só as transações que a regra delas olha: as da mesma contraparte, pelo nome
-- informado no fato, e os grupos de mesmo valor absoluto com um par possível, pelo valor em centavos e pela data.
-- Índices parciais: só os lançamentos de fato.
CREATE INDEX idx_entry_fact_counterparty_name ON entry (counterparty_name) WHERE role = 'FACT';
CREATE INDEX idx_entry_fact_cents ON entry (CAST(round(abs(amount) * 100) AS INTEGER), posted_on) WHERE role = 'FACT';
