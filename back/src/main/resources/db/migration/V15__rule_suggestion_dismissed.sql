-- Sugestoes de regra que o usuario pediu para nao ver de novo (ADR-0012, item 7). So
-- acrescenta (ADR-0009). A assinatura identifica a sugestao: o tipo, o nome do extrato e a
-- categoria ("REPEATED:NORDEN:2", "SIMILAR:NORDENBLUMENAU:NORDEN:2"). E preferencia de
-- tela, nao decisao sobre transacoes: nao entra no historico.
CREATE TABLE rule_suggestion_dismissed (
    signature  TEXT PRIMARY KEY,
    created_at TEXT NOT NULL
);
