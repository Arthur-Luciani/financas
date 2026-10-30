-- #374: a regra criada pelo diálogo na revisão também marca a transação como revisada. `by_rule` (0 ou 1)
-- diz que a decisão foi uma regra, e não o "Sempre para" o favorecido: a lista do mês escreve "por uma regra".
-- Implica `remembered`. As marcas de antes ficam em 0.
ALTER TABLE review_mark ADD COLUMN by_rule INTEGER NOT NULL DEFAULT 0;
