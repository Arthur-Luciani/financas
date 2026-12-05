-- A busca sem período pelo favorecido (#558, etapa 2) acha as transações dele pela resolução gravada.
CREATE INDEX idx_transaction_resolution_payee_id ON transaction_resolution (payee_id);
