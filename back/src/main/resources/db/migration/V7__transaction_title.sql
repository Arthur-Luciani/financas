-- Nome dado pelo usuario a transacao ("Churrasco"), no lugar do favorecido do extrato.
-- Nulo = sem nome proprio (a tela mostra o favorecido). Ver ADR-0008.
ALTER TABLE bank_transaction ADD COLUMN title TEXT;
