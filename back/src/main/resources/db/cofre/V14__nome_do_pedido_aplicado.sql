-- #404 (ADR-0042, etapa 2): o instante em que o pedido achado deu o nome à transação (ou em que se viu que a pessoa já
-- tinha dado o dela). Nulo = ainda não aplicado. Desfazer o lote não zera: o trabalhador não põe o nome de volta.
ALTER TABLE order_search ADD COLUMN named_at TEXT;
