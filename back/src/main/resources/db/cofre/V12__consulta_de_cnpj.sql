-- #95 (ADR-0041): a resposta do cadastro de empresas (BrasilAPI) por CNPJ. Fato externo, sem lote e sem histórico:
-- `found` = 0 guarda "o CNPJ não existe" para não consultar de novo. O CNPJ não muda, então a resposta não expira.
CREATE TABLE company (
    cnpj         TEXT PRIMARY KEY,
    found        INTEGER NOT NULL,
    trade_name   TEXT,
    legal_name   TEXT,
    cnae         TEXT,
    consulted_at TEXT NOT NULL
);
