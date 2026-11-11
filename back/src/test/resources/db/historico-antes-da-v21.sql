-- O histórico como o banco instalado o tem antes da V21 (#513): duas alterações, a segunda desfaz a primeira.
INSERT INTO change_batch (at, cause, summary) VALUES ('2026-01-01T00:00:00Z', 'TRANSACTION', 'a');
INSERT INTO change_batch (at, cause, summary, undoes_batch_id) VALUES ('2026-01-02T00:00:00Z', 'UNDO', 'Desfazer: a', 1);
INSERT INTO aggregate_change (batch_id, aggregate_type, aggregate_id, before, after) VALUES (1, 'T', 7, NULL, '{"v":1}');
