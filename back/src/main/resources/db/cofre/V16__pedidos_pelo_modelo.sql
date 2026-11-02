-- #422 (ADR-0044): os pedidos do email passam a ser lidos por um modelo local; saem os tradutores por loja. Fica só o
-- que o modelo devolve (a data e os itens), o leitor (o nome do modelo) e o Message-ID. Os resultados "nada" e
-- "ambíguo" são apagados para o modelo buscar esses gastos de novo; os "achou", o `named_at` e o histórico ORDERS ficam.
DELETE FROM order_search WHERE result IN ('NOTHING', 'AMBIGUOUS');

DROP TABLE order_email;

ALTER TABLE order_search DROP COLUMN store;
ALTER TABLE order_search DROP COLUMN order_number;
ALTER TABLE order_search DROP COLUMN total;
ALTER TABLE order_search DROP COLUMN installment;
ALTER TABLE order_search DROP COLUMN layout;
ALTER TABLE order_search RENAME COLUMN translator TO reader;
