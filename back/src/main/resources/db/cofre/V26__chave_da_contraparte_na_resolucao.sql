-- A identidade da contraparte sem cadastro na resolução gravada (#574, etapa 1; ADR-0055): a chave do nome que a fonte
-- informa (CounterpartyNames.key, a mesma do Classifier.identityOf). Fica gravada porque a chave tira acento em Java
-- (NFD), o que o SQLite não faz. A tabela é derivada: o ResolutionsOnStartup refaz tudo na subida, e a coluna fica
-- nula até lá. O índice serve à lista de Favorecidos por página e ao "Juntar?" por intervalo de chave.
ALTER TABLE transaction_resolution ADD COLUMN counterparty_key TEXT;
CREATE INDEX idx_transaction_resolution_counterparty_key ON transaction_resolution (counterparty_key);
