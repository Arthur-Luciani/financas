-- Desfazer lotes (ADR-0010, entrega 3). So acrescenta (ADR-0009).
--
-- Desfazer grava um lote novo (cause = UNDO) com o inverso do lote desfeito; esta coluna
-- liga os dois. Um lote foi desfeito quando algum lote aponta para ele. Desfazer o
-- desfazer e refazer. Acrescentar coluna nao e UPDATE: os gatilhos de "so inclusao" (V11)
-- continuam valendo para as linhas.
ALTER TABLE change_batch ADD COLUMN undoes_batch_id INTEGER REFERENCES change_batch (id);

CREATE INDEX idx_change_batch_undoes ON change_batch (undoes_batch_id);
