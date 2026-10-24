-- #259 (ADR-0033, item 3): quando cada regra e cada favorecido foram criados e mudados, só para mostrar e
-- conferir (quem decide o que uma mudança alcança é o estado da transação). Instantes ISO-8601 em UTC.
-- Os que já existem ficam sem data: foram criados antes delas; a primeira mudança grava só o updated_at.
ALTER TABLE rule ADD COLUMN created_at TEXT;
ALTER TABLE rule ADD COLUMN updated_at TEXT;
ALTER TABLE payee ADD COLUMN created_at TEXT;
ALTER TABLE payee ADD COLUMN updated_at TEXT;
