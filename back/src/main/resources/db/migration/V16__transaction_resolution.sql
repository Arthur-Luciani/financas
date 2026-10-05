-- O que o cadastro resolve para cada transacao, gravado junto dela (ADR-0012, item 9). So
-- acrescenta (ADR-0009). A tela e as consultas leem daqui em vez de recalcular; o app
-- refaz estas colunas ao fim de cada lote do historico e as preenche na primeira subida
-- (a resolucao depende das regras, que o SQL nao avalia). Sem FK: regra e favorecido podem
-- sair, e a resolucao seguinte acompanha.
ALTER TABLE bank_transaction ADD COLUMN payee_id INTEGER;              -- favorecido cadastrado
ALTER TABLE bank_transaction ADD COLUMN payee_name TEXT;               -- apelido ou nome do extrato
ALTER TABLE bank_transaction ADD COLUMN name TEXT;                     -- o nome mostrado
ALTER TABLE bank_transaction ADD COLUMN name_source TEXT;              -- MANUAL | RULE | NICKNAME | ORIGINAL
ALTER TABLE bank_transaction ADD COLUMN name_rule_id INTEGER;          -- regra que da o nome
ALTER TABLE bank_transaction ADD COLUMN category_rule_id INTEGER;      -- regra que da a categoria
ALTER TABLE bank_transaction ADD COLUMN extraordinary_rule_id INTEGER; -- regra que marca extraordinario

CREATE INDEX idx_bank_transaction_payee_id ON bank_transaction (payee_id);
