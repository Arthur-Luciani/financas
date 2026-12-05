-- O uso de cada regra (#558, etapa 3): quantas transações a seguem e a última, agregado no SQL a partir da regra,
-- pelas três colunas da resolução gravada que citam uma.
CREATE INDEX idx_transaction_resolution_account_rule_id ON transaction_resolution (account_rule_id);
CREATE INDEX idx_transaction_resolution_name_rule_id ON transaction_resolution (name_rule_id);
CREATE INDEX idx_transaction_resolution_extraordinary_rule_id ON transaction_resolution (extraordinary_rule_id);
