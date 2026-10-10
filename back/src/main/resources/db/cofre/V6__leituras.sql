-- R5: leituras (ADR-0019). Os grupos que o usuário disse que não são recorrentes (ADR-0007, item 6):
-- preferência da tela, como as sugestões dispensadas da R3, fora do histórico.
CREATE TABLE recurring_dismissed (
    group_key    TEXT PRIMARY KEY,
    dismissed_at TEXT NOT NULL
);
