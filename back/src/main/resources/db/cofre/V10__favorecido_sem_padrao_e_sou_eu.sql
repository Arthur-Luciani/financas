-- #294 (ADR-0036): a categoria padrão e o "sou eu" viraram regras na V9; as colunas default_account_id e self
-- do favorecido ficam sem uso e saem. DROP COLUMN não serve (a coluna tem chave estrangeira), então a tabela
-- é recriada: a primeira recriação do projeto.
--
-- O perigo: payee_identifier referencia payee com ON DELETE CASCADE e rule.payee_id também aponta para ela.
-- Com foreign_keys ligado (DataSourceConfig), apagar a velha apagaria os identificadores em cascata. O
-- PRAGMA foreign_keys é ignorado dentro de transação, por isso o script roda fora da transação do Flyway
-- (V10__favorecido_sem_padrao_e_sou_eu.sql.conf), desliga as chaves, faz a troca numa transação própria
-- (SAVEPOINT/RELEASE, porque o Flyway lê BEGIN como início de bloco) e religa. O teste confere o foreign_key_check.
-- Se um passo falhar, o Flyway aborta a migração e o Cofre não sobe (as chaves não ficam desligadas num app em
-- uso); o backup de antes de migrar (BackupBeforeMigrate) guarda o banco de antes.
PRAGMA foreign_keys = OFF;

SAVEPOINT recriar_payee;

CREATE TABLE payee_novo (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    nickname   TEXT,
    created_at TEXT,
    updated_at TEXT
);

INSERT INTO payee_novo (id, nickname, created_at, updated_at)
SELECT id, nickname, created_at, updated_at FROM payee;

-- o próximo id segue de onde a tabela velha parou (favorecido apagado não devolve o id)
DELETE FROM sqlite_sequence WHERE name = 'payee_novo';
INSERT INTO sqlite_sequence (name, seq) SELECT 'payee_novo', seq FROM sqlite_sequence WHERE name = 'payee';

DROP TABLE payee;
ALTER TABLE payee_novo RENAME TO payee;

RELEASE recriar_payee;

PRAGMA foreign_keys = ON;
