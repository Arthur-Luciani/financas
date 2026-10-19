---
status: substituido-em-parte
substituido-por: [27]
---

# ADR-0004: "Cofre" e a arquitetura da informação de app de gastos

## Status
Aceito (2026-09-29). Substitui a navegação "Importar → Revisar → Mês" do primeiro protótipo.

**Depois do corte (v1.0.0, 2026-10-12):** A casca continua; o "a importar" do "A fazer" saiu com o PDF, e os meses vêm da cobertura (ADR-0019, ADR-0020). Com mais de 3 meses a revisar, o "A fazer" mostra só os 3 mais recentes e um "ver todos" que abre os outros no lugar (#37).

**Depois da navegação nova (2026-10-19):** Substituído em parte pelo [ADR-0027](0027-navegacao-historia-e-vocabulario.md). O início deixa de ser o Mês (item 2) e passa a ser o Início, com o ciclo da última sincronização, e o menu se organiza por tipos de tela (Visões, Cadastros e a engrenagem do Sistema). A casca, o "A fazer", a revisão imersiva e o Mês como retrato continuam.

## Contexto
A primeira versão foi organizada em volta do fluxo de fechamento do mês: a barra lateral
eram os passos, e o app abria em Importar. Funcionava, mas tinha "cara de pipeline". Numa
segunda rodada no Claude Design (projeto "Financas", arquivo `Cofre v3`), o usuário
escolheu o nome **Cofre** e o tema "papel timbrado": creme, tinta, couro vinho, latão e
fios duplos de livro-caixa, com Libre Caslon Text nos números.

## Decisões
1. **Nome Cofre só na interface.** Repositório, pacotes (`dev.financas`) e banco
   continuam `financas`.
2. **O início é o Mês** (o último mês importado). Importar e revisar deixam de ser
   páginas do menu e viram **tarefas**:
   - bloco **"A fazer"** na barra lateral, **um item por mês**: "Revisar agosto [14]",
     "Revisar setembro [3]", "Importar julho", "Importar outubro". Some quando zera
     ("Nada pendente ✓");
   - no Mês, cards de tarefa do próprio mês ("14 para revisar em agosto") e do próximo mês
     a importar ("Setembro fechou").
3. **Importar é um modal**, aberto de qualquer lugar (barra lateral, cards, `/importar`).
4. **A revisão é por mês e em tela cheia** (`/revisar/:mês`), sem a barra lateral, com
   "← Voltar para agosto (Esc)". A mecânica não mudou (ADR-0002/0003); no segundo passo,
   `0` (ou `Enter`) = "Só a categoria".
5. **Visão geral única** (`GET /api/overview`): meses importados e buracos, meses fechados
   a importar (o extrato só sai com o mês fechado), pendentes por mês e número de regras.
   A casca e o Mês se atualizam por ela depois de cada import, revisão ou correção.
6. **O Mês mostra o retrato, não a lista:** o gasto do dia a dia com uma barra empilhada
   por categoria, as entradas com os rendimentos somados numa linha, o saldo do mês
   (entradas − gasto total) e as categorias com as subcategorias.

## Consequências
- Etapa 2: tela Transações (busca e filtros no front, porque o volume de um mês é
  pequeno), **gaveta lateral de correção** compartilhada entre o Mês e as Transações e
  **toasts**. A gaveta mostra quantas transações o "sempre para este favorecido" alcança
  (`GET /api/transactions/{id}/rule-scope`, com a mesma regra que a correção usa).
  Entradas e estornos categorizados pelo sistema só mostram a explicação.
- Recorrentes e anotações aparecem como "em breve", reservando o lugar no desenho.
