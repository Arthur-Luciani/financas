---
status: aceito
---

# ADR-0003: Subcategorias, gerenciamento de categorias e "mensalidade" como recorrência

## Status
Aceito (2026-09-29).

**Depois do corte (v1.0.0, 2026-10-12):** Continua valendo no Livro: as subcategorias são contas filhas (ADR-0014, item 2), com os mesmos dois níveis e o arquivamento.

## Contexto
O usuário quer criar categorias próprias e detalhar algumas (Lazer → cinema, shows,
futebol). Um gasto como "mensalidade do futebol" parece ter duas naturezas ao mesmo tempo
("mensalidade" e "futebol"), e o total não pode parecer duplicado.

Pesquisa de mercado (Monarch, Lunch Money, Firefly III, YNAB, Mobills, Organizze): todos
dão **uma única categoria por transação** dentro de uma hierarquia (grupo/categoria ou
categoria/subcategoria), e os totais somam só por ela. Cortes transversais usam **tags**,
que nunca entram no total.

## Decisões
1. **Dois níveis:** categoria de topo → subcategoria (`category.parent_id`). A transação
   aponta para uma só: a subcategoria ou a própria categoria de topo ("geral"). A
   subcategoria é **opcional** (estilo Mobills/Organizze), para não aumentar o trabalho.
2. **O total da categoria é a soma das partes** (subcategorias + "geral"). O resumo do
   mês devolve as partes dentro de cada categoria de topo; nada é contado duas vezes.
3. **A subcategoria herda o "conta como gasto" da mãe.**
4. **Arquivar em vez de apagar.** Transações e regras apontam para a categoria. Arquivada,
   ela some das opções (revisão, correção) e as regras dela ficam suspensas (a transação
   vai para a revisão), mas o histórico e o Mês continuam mostrando o que já foi
   categorizado. Arquivar a mãe arquiva as filhas; restaurar uma filha exige a mãe ativa.
   "Não é gasto" é do sistema e não pode ser arquivada.
5. **Nomes únicos no app todo**, sem diferenciar caixa (inclusive arquivadas). Evita
   ambiguidade e dispensa reconstruir a tabela no SQLite para trocar a constraint.
6. **Ordem = atalhos.** A `position` ordena irmãs; no topo, define os atalhos `1`–`9`, `0`,
   `-` da revisão. Na revisão, uma categoria com subcategorias abre um segundo passo
   (`1`–`9` = subcategoria, `Enter` = só a categoria, `Esc` = voltar), e `N` cria uma
   categoria/subcategoria sem sair da fila.
7. **"Mensalidade" não é categoria nem tag manual:** é comportamento (mesmo favorecido,
   todo mês). Vai virar uma detecção automática de recorrentes, numa visão à parte que não
   soma no total. Tags manuais ficam para quando surgir um corte que não dê para detectar.

## Consequências
- A regra aprendida guarda a subcategoria. Depois da primeira vez, "Lazer › Futebol" chega
  sem clique.
- Uma categoria de topo que ganha subcategorias continua valendo como "geral"; nada
  precisa ser recategorizado.
