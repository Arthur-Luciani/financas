-- #293 (ADR-0036, itens 2, 3 e 7): a categoria padrão do favorecido e o "sou eu" viram regras.
--   categoria padrão   -> "favorecido é X -> conta Y" (uma condição);
--   "sou eu"           -> "favorecido é X, saída -> conta Y" e "favorecido é X, entrada -> conta Y", com
--                         "Contas próprias não acompanhadas" quando ele não tem conta.
-- As regras entram com a prioridade abaixo de todas as que já existem (ordem dos favorecidos; a saída antes
-- da entrada), para o desempate manual repetir o "sempre abaixo das regras" de antes, e levam as datas do
-- favorecido. Nada é reclassificado: o que o "sou eu" antigo já levou ao passado fica onde está. As colunas
-- default_account_id e self continuam no payee (a #294 recria a tabela).
WITH base(n) AS (
    SELECT COALESCE(MAX(priority), 0) FROM rule
),
own(id) AS (
    SELECT id FROM account WHERE system_code = 'OWN_UNTRACKED'
),
novas AS (
    SELECT p.id AS payee_id, 0 AS ordem, NULL AS direction, p.default_account_id AS account_id,
           p.created_at, p.updated_at
      FROM payee p
     WHERE p.self = 0 AND p.default_account_id IS NOT NULL
    UNION ALL
    SELECT p.id, 1, 'OUT', COALESCE(p.default_account_id, (SELECT id FROM own)), p.created_at, p.updated_at
      FROM payee p
     WHERE p.self = 1
    UNION ALL
    SELECT p.id, 2, 'IN', COALESCE(p.default_account_id, (SELECT id FROM own)), p.created_at, p.updated_at
      FROM payee p
     WHERE p.self = 1
)
INSERT INTO rule (priority, enabled, payee_id, direction, counter_account_id, extraordinary, created_at, updated_at)
SELECT base.n + ROW_NUMBER() OVER (ORDER BY novas.payee_id, novas.ordem), 1, novas.payee_id, novas.direction,
       novas.account_id, 0, novas.created_at, novas.updated_at
  FROM novas, base;
