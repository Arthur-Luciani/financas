-- O Livro em partida dobrada (ADR-0014; R2). Contas (inclusive categorias), transações,
-- lançamentos e âncoras de saldo. A soma zero de cada transação é regra do domínio: o banco não a
-- verifica (um teste de fluxo varre o banco depois de cada teste).
--
-- Dinheiro em TEXT decimal com duas casas ("-87.40"), nunca REAL. Datas em TEXT ISO
-- ("2026-08-31"). Enums pelo nome. AUTOINCREMENT em tudo: id apagado nunca é reusado, e o
-- desfazer do histórico pode recriar uma linha com o id que ela tinha.

-- Uma conta de qualquer classe (ADR-0014, item 2). Classe, tipo e código de sistema não mudam
-- depois de criada a conta: os lançamentos remontam o AccountRef pelo join.
CREATE TABLE account (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    -- Nome único é regra do domínio (ChartOfAccounts, sem caixa por Locale.ROOT). O NOCASE do
    -- SQLite só compara ASCII ("Ação" × "AÇÃO" passaria): é rede, não regra.
    name        TEXT    NOT NULL COLLATE NOCASE UNIQUE,
    klass       TEXT    NOT NULL CHECK (klass IN ('ASSET', 'LIABILITY', 'EXPENSE', 'INCOME', 'EQUITY')),
    type        TEXT    NOT NULL,
    parent_id   INTEGER REFERENCES account (id),
    position    INTEGER NOT NULL CHECK (position >= 0),
    archived    INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0, 1)),
    system_code TEXT    UNIQUE,
    opened_on   TEXT,
    closed_on   TEXT,
    -- O que é do tipo (instituição e identificação da conta bancária), em JSON; nulo nas demais.
    details     TEXT
);

CREATE INDEX idx_account_parent_id ON account (parent_id);

-- As contas de que o próprio Livro precisa (SystemAccount): nome, tipo e classe fixos, posição =
-- ordem do enum.
INSERT INTO account (name, klass, type, position, system_code) VALUES
    ('A classificar', 'EQUITY', 'SYSTEM', 0, 'SUSPENSE'),
    ('Saldo inicial', 'EQUITY', 'SYSTEM', 1, 'OPENING_BALANCE'),
    ('Contas próprias não acompanhadas', 'ASSET', 'OWN_UNTRACKED', 2, 'OWN_UNTRACKED');

-- A transação: data da operação e as decisões. "transaction" é palavra reservada do SQL.
CREATE TABLE ledger_transaction (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    date               TEXT    NOT NULL,
    title              TEXT,
    note               TEXT,
    extraordinary      INTEGER NOT NULL DEFAULT 0 CHECK (extraordinary IN (0, 1)),
    source             TEXT    CHECK (source IN ('AUTO', 'RULE', 'MANUAL')),
    -- A conta de que esta transação é o saldo de abertura (OpeningBalance). Não dá para deduzir
    -- pela conta "Saldo inicial": o usuário também pode classificar algo nela.
    opening_balance_of INTEGER UNIQUE REFERENCES account (id)
);

CREATE INDEX idx_ledger_transaction_date ON ledger_transaction (date);

-- Um lançamento. O de fato (FACT) mantém o id para sempre: gravar a transação atualiza pelo id, e
-- juntar ou separar só muda o transaction_id. A contraparte é como a fonte informou.
CREATE TABLE entry (
    id                          INTEGER PRIMARY KEY AUTOINCREMENT,
    transaction_id              INTEGER NOT NULL REFERENCES ledger_transaction (id),
    account_id                  INTEGER NOT NULL REFERENCES account (id),
    amount                      TEXT    NOT NULL,
    posted_on                   TEXT    NOT NULL,
    status                      TEXT    NOT NULL CHECK (status IN ('PENDING', 'POSTED', 'REMOVED')),
    role                        TEXT    NOT NULL CHECK (role IN ('FACT', 'COUNTER')),
    channel                     TEXT,
    description                 TEXT,
    counterparty_name           TEXT,
    counterparty_document       TEXT,
    counterparty_person_type    TEXT CHECK (counterparty_person_type IN ('INDIVIDUAL', 'COMPANY')),
    counterparty_bank           TEXT,
    counterparty_branch         TEXT,
    counterparty_account_number TEXT
);

CREATE INDEX idx_entry_transaction_id ON entry (transaction_id);
CREATE INDEX idx_entry_account_posted_on ON entry (account_id, posted_on);

-- Âncora de saldo: "no fim deste dia, o saldo desta conta era este", no sinal do livro. Uma por
-- conta e dia: a mais nova substitui.
CREATE TABLE balance_assertion (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    account_id       INTEGER NOT NULL REFERENCES account (id),
    date             TEXT    NOT NULL,
    balance          TEXT    NOT NULL,
    source_record_id INTEGER,
    UNIQUE (account_id, date)
);
