-- Migração repetível artificial (sem versão): só existe nos testes do backup antes de migrar.
CREATE VIEW IF NOT EXISTS backup_test_view AS SELECT 1 AS v;
