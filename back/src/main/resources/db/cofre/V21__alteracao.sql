-- "Lote" vira "alteração" (#513): o histórico passa a se chamar change_set. O conteúdo não muda.
DROP TRIGGER change_batch_no_update;
DROP TRIGGER change_batch_no_delete;
DROP TRIGGER aggregate_change_no_update;
DROP TRIGGER aggregate_change_no_delete;
DROP INDEX idx_change_batch_undoes;
DROP INDEX idx_aggregate_change_batch_id;

ALTER TABLE change_batch RENAME TO change_set;
ALTER TABLE change_set RENAME COLUMN undoes_batch_id TO undoes_change_set_id;
ALTER TABLE aggregate_change RENAME COLUMN batch_id TO change_set_id;

CREATE INDEX idx_change_set_undoes ON change_set (undoes_change_set_id);
CREATE INDEX idx_aggregate_change_change_set_id ON aggregate_change (change_set_id);

CREATE TRIGGER change_set_no_update BEFORE UPDATE ON change_set
BEGIN SELECT RAISE(ABORT, 'O histórico é só de inclusão'); END;
CREATE TRIGGER change_set_no_delete BEFORE DELETE ON change_set
BEGIN SELECT RAISE(ABORT, 'O histórico é só de inclusão'); END;
CREATE TRIGGER aggregate_change_no_update BEFORE UPDATE ON aggregate_change
BEGIN SELECT RAISE(ABORT, 'O histórico é só de inclusão'); END;
CREATE TRIGGER aggregate_change_no_delete BEFORE DELETE ON aggregate_change
BEGIN SELECT RAISE(ABORT, 'O histórico é só de inclusão'); END;
