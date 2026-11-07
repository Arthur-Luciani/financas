-- De onde vem o nome do favorecido na resolução gravada (ADR-0046, item 2): o apelido, o nome do CNPJ ou o que a
-- fonte informou. A tabela é derivada: o ResolutionsOnStartup refaz tudo na subida, e a coluna fica nula até lá.
ALTER TABLE transaction_resolution
    ADD COLUMN payee_name_source TEXT CHECK (payee_name_source IN ('NICKNAME', 'COMPANY', 'REPORTED'));
