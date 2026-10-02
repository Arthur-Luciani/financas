-- Fatos guardados (ADR-0010, entrega 1). So acrescenta (ADR-0009): o jar anterior
-- continua funcionando com este banco.

-- O arquivo do extrato como foi enviado, dentro do banco para entrar no backup. Permite
-- reler o mes quando o leitor for corrigido. Meses importados antes desta versao nao tem
-- arquivo ate o PDF ser reenviado.
CREATE TABLE statement_file (
    statement_id INTEGER PRIMARY KEY REFERENCES statement (id),
    content      BLOB    NOT NULL,
    size         INTEGER NOT NULL,
    stored_at    TEXT    NOT NULL
);

-- O texto original das linhas daquela movimentacao, como saiu do PDF. Nulo nos meses
-- importados antes desta versao (reenviar o PDF completa).
ALTER TABLE bank_transaction ADD COLUMN raw_text TEXT;
