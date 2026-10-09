-- A Classificação (R3; ADR-0012, ADR-0014, ADR-0017): favorecidos, regras, a resolução gravada de
-- cada transação e o que o usuário dispensou.

-- As categorias de receita do automático (SystemAccount INCOME e YIELD; ADR-0014, item 12): as
-- entradas sem regra vão para Receitas, e os rendimentos da conta para Rendimentos. Posição = ordem
-- do enum.
INSERT INTO account (name, klass, type, position, system_code) VALUES
    ('Receitas', 'INCOME', 'CATEGORY', 3, 'INCOME'),
    ('Rendimentos', 'INCOME', 'CATEGORY', 4, 'YIELD');
