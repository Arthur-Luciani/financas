-- As Fontes (R4; ADR-0014, item 8): as conexões com o Pluggy, o mapa das contas da fonte para as
-- contas do Livro e os registros de origem (o dado bruto como chegou). As credenciais nunca ficam no
-- banco: só o id do item, que não é segredo.

-- Uma fonte configurada: o item do Pluggy e o estado que ele informou na última leitura.
CREATE TABLE source_connection (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    source            TEXT    NOT NULL CHECK (source IN ('PLUGGY')),
    external_id       TEXT    NOT NULL,
    status            TEXT    NOT NULL CHECK (status IN ('NEW', 'OK', 'UPDATING', 'LOGIN_ERROR', 'OUTDATED')),
    status_detail     TEXT,
    -- a última sincronização que terminou (Instant ISO); nula se nunca
    last_sync_at      TEXT,
    -- a última atualização da fonte que o Cofre já leu; só avança
    source_updated_at TEXT,
    UNIQUE (source, external_id)
);

-- O mapa: cada conta da fonte, ligada a uma conta do Livro ou ignorada (account_id nulo, um tipo que
-- o Cofre ainda não acompanha). Um vínculo não muda depois de criado.
CREATE TABLE source_account (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    connection_id INTEGER NOT NULL REFERENCES source_connection (id),
    external_id   TEXT    NOT NULL,
    kind          TEXT    NOT NULL CHECK (kind IN ('CHECKING', 'SAVINGS', 'CREDIT_CARD', 'OTHER')),
    name          TEXT,
    account_id    INTEGER REFERENCES account (id),
    UNIQUE (connection_id, external_id)
);

-- Registro de origem: o JSON como chegou, imutável. A versão nova de uma transação é um registro
-- novo; o mesmo conteúdo (digest) outra vez não entra. O de transação aponta para o lançamento de
-- fato que gerou ou revisou; o de conta é a origem da âncora (balance_assertion.source_record_id).
CREATE TABLE source_record (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    connection_id INTEGER NOT NULL REFERENCES source_connection (id),
    kind          TEXT    NOT NULL CHECK (kind IN ('ACCOUNT', 'TRANSACTION')),
    external_id   TEXT    NOT NULL,
    provider_id   TEXT,
    payload       TEXT    NOT NULL,
    digest        TEXT    NOT NULL,
    received_at   TEXT    NOT NULL,
    entry_id      INTEGER REFERENCES entry (id),
    CHECK (entry_id IS NULL OR kind = 'TRANSACTION'),
    UNIQUE (connection_id, kind, external_id, digest)
);

CREATE INDEX idx_source_record_entry_id ON source_record (entry_id);

-- Só de inclusão, como o histórico: o dado da fonte nunca muda.
CREATE TRIGGER source_record_no_update BEFORE UPDATE ON source_record
BEGIN
    SELECT RAISE(ABORT, 'source_record é só de inclusão');
END;

CREATE TRIGGER source_record_no_delete BEFORE DELETE ON source_record
BEGIN
    SELECT RAISE(ABORT, 'source_record é só de inclusão');
END;
