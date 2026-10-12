-- Dados fictícios do app antigo (v0) para os testes da migração (R7). Rodam sobre o
-- financas-v0.db, que tem só o schema criado pelas migrações V1 a V16 do app antigo (e as categorias
-- que a V2 semeia, ids 1 a 11; a 11 é "Não é gasto").
--
-- As transações são de setembro de 2026 e casam com as fixtures do Pluggy (src/test/resources/pluggy)
-- com as diferenças de data que o PDF e o Pluggy têm de verdade. Um comando por linha (o teste separa
-- por ";" no fim da linha).

-- Categorias: Hobbies renomeada, Lazer antes de Moradia, subcategorias fora da ordem do id, uma mãe
-- arquivada com a filha, uma filha arquivada sob mãe ativa e uma filha de "Não é gasto".
UPDATE category SET name = 'Hobbies' WHERE id = 6;
UPDATE category SET position = 4 WHERE id = 5;
UPDATE category SET position = 5 WHERE id = 4;
INSERT INTO category (id, name, position, counts_as_spending, code, parent_id, archived) VALUES (12, 'Combustível', 2, 1, NULL, 3, 0);
INSERT INTO category (id, name, position, counts_as_spending, code, parent_id, archived) VALUES (13, 'Aplicativos', 1, 1, NULL, 3, 0);
INSERT INTO category (id, name, position, counts_as_spending, code, parent_id, archived) VALUES (14, 'Futebol', 1, 1, NULL, 6, 0);
INSERT INTO category (id, name, position, counts_as_spending, code, parent_id, archived) VALUES (15, 'Antigos', 12, 1, NULL, NULL, 1);
INSERT INTO category (id, name, position, counts_as_spending, code, parent_id, archived) VALUES (16, 'Coisas antigas', 1, 1, NULL, 15, 1);
INSERT INTO category (id, name, position, counts_as_spending, code, parent_id, archived) VALUES (17, 'Cinema', 1, 1, NULL, 5, 1);
INSERT INTO category (id, name, position, counts_as_spending, code, parent_id, archived) VALUES (18, 'Transferências', 1, 0, NULL, 11, 0);

-- Favorecidos (os nomes como o PDF trazia).
INSERT INTO payee (id, nickname, default_category_id, is_self, created_at, updated_at) VALUES (1, 'Mercado do bairro', 1, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO payee (id, nickname, default_category_id, is_self, created_at, updated_at) VALUES (2, NULL, 13, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO payee (id, nickname, default_category_id, is_self, created_at, updated_at) VALUES (3, NULL, NULL, 1, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO payee (id, nickname, default_category_id, is_self, created_at, updated_at) VALUES (4, NULL, 11, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO payee (id, nickname, default_category_id, is_self, created_at, updated_at) VALUES (5, 'Padaria', 2, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO payee (id, nickname, default_category_id, is_self, created_at, updated_at) VALUES (6, NULL, 9, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO payee (id, nickname, default_category_id, is_self, created_at, updated_at) VALUES (7, NULL, 2, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO payee (id, nickname, default_category_id, is_self, created_at, updated_at) VALUES (8, NULL, 18, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO payee_alias (counterparty_key, payee_id) VALUES ('MERCADO BOM PRECO', 1);
INSERT INTO payee_alias (counterparty_key, payee_id) VALUES ('TRANSP EXEMPLO', 2);
INSERT INTO payee_alias (counterparty_key, payee_id) VALUES ('JOAO S EXEMPLO', 3);
INSERT INTO payee_alias (counterparty_key, payee_id) VALUES ('EMPRESA EXEMPLO', 4);
INSERT INTO payee_alias (counterparty_key, payee_id) VALUES ('PADARIA PAO DOURADO', 5);
INSERT INTO payee_alias (counterparty_key, payee_id) VALUES ('MARIA SOUZA EXEMPLO', 6);
INSERT INTO payee_alias (counterparty_key, payee_id) VALUES ('LANCH EXEMPLO', 7);
INSERT INTO payee_alias (counterparty_key, payee_id) VALUES ('LANCHONETE EX', 7);
INSERT INTO payee_alias (counterparty_key, payee_id) VALUES ('FULANO POUPANCA', 8);

-- Regras, em ordem de prioridade.
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (1, 0, 1, NULL, 'CONTAINS', 'FAZENDA', NULL, NULL, 'BILL_PAYMENT', NULL, NULL, NULL, NULL, NULL, NULL, 4, 1, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (2, 1, 1, 7, NULL, NULL, NULL, NULL, NULL, 'OUT', '20.00', '20.00', NULL, NULL, 'Lanche da tarde', 2, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (3, 2, 1, NULL, NULL, NULL, NULL, NULL, 'PIX_SENT,PIX_RECEIVED', NULL, NULL, NULL, 1, 10, 'Pix do começo do mês', NULL, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (4, 3, 1, 4, NULL, NULL, NULL, NULL, NULL, 'IN', NULL, NULL, NULL, NULL, NULL, 11, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (5, 4, 1, NULL, 'STARTS_WITH', 'TARIFA', NULL, NULL, NULL, 'OUT', NULL, NULL, NULL, NULL, NULL, 11, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (6, 5, 0, NULL, NULL, NULL, 'CONTAINS', 'UBER', NULL, NULL, NULL, NULL, NULL, NULL, 'Uber', 3, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (7, 6, 1, NULL, 'CONTAINS', 'XYZ', NULL, NULL, NULL, 'OUT', NULL, NULL, NULL, NULL, 'Xyz', 11, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (8, 7, 1, 5, NULL, NULL, NULL, NULL, NULL, 'OUT', NULL, NULL, NULL, NULL, NULL, 2, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (9, 8, 1, NULL, 'IS', 'LOJA VELHA', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 16, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');
INSERT INTO rule (id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary, created_at, updated_at) VALUES (10, 9, 1, NULL, 'IS', 'PIX MARKETPLACE', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 7, 0, '2026-09-01T10:00:00Z', '2026-09-01T10:00:00Z');

-- "Não é recorrente" e uma sugestão dispensada (esta não migra).
INSERT INTO recurring_ignored (group_key, created_at) VALUES ('payee:2', '2026-09-20T10:00:00Z');
INSERT INTO recurring_ignored (group_key, created_at) VALUES ('rule:2', '2026-09-20T10:00:00Z');
INSERT INTO recurring_ignored (group_key, created_at) VALUES ('key:NETFLIX COM', '2026-09-20T10:00:00Z');
INSERT INTO recurring_ignored (group_key, created_at) VALUES ('payee:5', '2026-09-20T10:00:00Z');
INSERT INTO recurring_ignored (group_key, created_at) VALUES ('payee:99', '2026-09-20T10:00:00Z');
INSERT INTO rule_suggestion_dismissed (signature, created_at) VALUES ('REPEATED:MERCADO BOM PRECO:1', '2026-09-20T10:00:00Z');

-- O extrato de setembro e as transações, com as decisões do app antigo (nenhuma migra).
INSERT INTO statement (id, account, period, opening_balance, closing_balance, file_hash, imported_at) VALUES (1, 'santander:0001/00.123456-7', '2026-09', '1000.00', '5000.00', 'hash', '2026-10-01T10:00:00Z');
INSERT INTO bank_transaction (id, statement_id, line_number, posted_on, purchased_on, kind, description, counterparty, amount, created_at, category_id, category_source, extraordinary, note, title, payee_id) VALUES (1, 1, 0, '2026-09-02', NULL, 'INVESTMENT_YIELD', 'REMUNERACAO APLICACAO AUTOMATICA', NULL, '0.05', '2026-10-01T10:00:00Z', 11, 'AUTO', 0, NULL, NULL, NULL);
INSERT INTO bank_transaction (id, statement_id, line_number, posted_on, purchased_on, kind, description, counterparty, amount, created_at, category_id, category_source, extraordinary, note, title, payee_id) VALUES (2, 1, 1, '2026-09-05', NULL, 'TRANSFER_RECEIVED', 'TED RECEBIDA', 'EMPRESA EXEMPLO', '4100.00', '2026-10-01T10:00:00Z', 11, 'AUTO', 0, NULL, NULL, 4);
INSERT INTO bank_transaction (id, statement_id, line_number, posted_on, purchased_on, kind, description, counterparty, amount, created_at, category_id, category_source, extraordinary, note, title, payee_id) VALUES (3, 1, 2, '2026-09-09', '2026-09-07', 'DEBIT_CARD', 'COMPRA CARTAO DEB', 'MERCADO BOM PRECO', '-87.40', '2026-10-01T10:00:00Z', 1, 'RULE', 0, NULL, NULL, 1);
INSERT INTO bank_transaction (id, statement_id, line_number, posted_on, purchased_on, kind, description, counterparty, amount, created_at, category_id, category_source, extraordinary, note, title, payee_id) VALUES (4, 1, 3, '2026-09-10', '2026-09-10', 'DEBIT_CARD', 'COMPRA CARTAO DEB', 'PADARIA PAO DOURADO', '-36.10', '2026-10-01T10:00:00Z', 2, 'RULE', 0, NULL, NULL, 5);
INSERT INTO bank_transaction (id, statement_id, line_number, posted_on, purchased_on, kind, description, counterparty, amount, created_at, category_id, category_source, extraordinary, note, title, payee_id) VALUES (5, 1, 4, '2026-09-12', NULL, 'PIX_SENT', 'PIX ENVIADO', 'JOAO S EXEMPLO', '-55.00', '2026-10-01T10:00:00Z', 11, 'RULE', 0, NULL, NULL, 3);
INSERT INTO bank_transaction (id, statement_id, line_number, posted_on, purchased_on, kind, description, counterparty, amount, created_at, category_id, category_source, extraordinary, note, title, payee_id) VALUES (6, 1, 5, '2026-09-17', NULL, 'PIX_SENT', 'PIX ENVIADO', 'TRANSP EXEMPLO', '-30.97', '2026-10-01T10:00:00Z', 3, 'MANUAL', 1, 'aeroporto', 'Corrida', 2);
INSERT INTO bank_transaction (id, statement_id, line_number, posted_on, purchased_on, kind, description, counterparty, amount, created_at, category_id, category_source, extraordinary, note, title, payee_id) VALUES (7, 1, 6, '2026-09-25', NULL, 'BILL_PAYMENT', 'PAGAMENTO DE CONTA', 'SEC FAZENDA', '-149.37', '2026-10-01T10:00:00Z', 4, 'MANUAL', 0, NULL, NULL, NULL);
INSERT INTO bank_transaction (id, statement_id, line_number, posted_on, purchased_on, kind, description, counterparty, amount, created_at, category_id, category_source, extraordinary, note, title, payee_id) VALUES (8, 1, 7, '2026-09-30', NULL, 'PIX_RECEIVED', 'PIX RECEBIDO', 'MARIA SOUZA EXEMPLO', '38.00', '2026-10-01T10:00:00Z', 9, 'RULE', 0, NULL, NULL, 6);
INSERT INTO bank_transaction (id, statement_id, line_number, posted_on, purchased_on, kind, description, counterparty, amount, created_at, category_id, category_source, extraordinary, note, title, payee_id) VALUES (9, 1, 8, '2026-10-08', NULL, 'PIX_SENT', 'PIX ENVIADO', 'LANCH EXEMPLO', '-20.00', '2026-10-01T10:00:00Z', 2, 'RULE', 0, NULL, NULL, 7);
