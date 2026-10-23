---
status: substituido-em-parte
substituido-por: [32]
---

# ADR-0020: O front passa a ser do app novo

## Status
Aceito (2026-10-10). Implementado na R6. Muda o ADR-0011 (item 4, a tela Conta; e o "A fazer" da
casca) e completa o ADR-0015 (item 1, o front é adaptado na R6).

**Depois do contrato gerado (2026-10-23):** O item 3 mudou: o `types.ts` deixou de ser escrito à mão e passou a dar nomes aos tipos que o front gera do OpenAPI do back ([ADR-0032](0032-contrato-gerado-do-openapi.md)). Os clientes por contexto continuam sendo o único lugar com `HttpClient`.

**Depois do corte (v1.0.0, 2026-10-12):** O item 1 valeu até a R7: o jar sobe o Cofre na 8081 e o `subir-cofre-dev.bat` saiu (ADR-0022).

## Contexto
Até a R5, o front Angular falava com o app atual (v0, porta 8081): categorias como entidade, a
transação com o tipo do Santander, o "Não é gasto", o import do PDF, a tela Extratos e as anotações
coladas. O app novo (porta 8082) tem outro contrato (R2 a R5): contas em cinco classes, transações
em partida dobrada no sinal do livro, natureza derivada, cobertura no lugar de meses importados,
conexões com o Pluggy e o histórico genérico.

O front é um só e vai no mesmo jar dos dois apps (`static/`), e o `subir-financas.bat` (v0) roda o
jar que todo `mvn install` gera. Adaptar o front ao app novo deixa o v0 sem tela.

## Decisões

### 1. O front é só do app novo a partir da R6
Escolha do usuário, contra manter duas cópias do front até a R7.
- Depois da R6, o jar continua subindo o v0 pelo `subir-financas.bat`, mas sem tela que funcione;
  o uso passa a ser o app novo na 8082 (`subir-cofre-dev.bat`, que agora abre `/`). O jar do v0 de
  antes da R6 ficou guardado em `~/.financas/financas-v0.jar` (e a release 0.1.0 o tem).
- A R7 continua sendo quem troca a classe de entrada do jar e o `.bat` para o app novo.

### 2. O app novo serve a SPA
O `boot.web.spa` porta o fallback (`SpaForwardController`: rotas do Angular com até três segmentos
sem ponto, fora de `/api`, caem no `index.html`) e o `no-cache` do `index.html` (`SpaNoCacheFilter`).
Rota inexistente em `/api` continua 404 `NOT_FOUND` no formato da API.

### 3. O contrato num lugar só: `front/src/app/api/`
- `types.ts` tem os tipos do contrato das R2 a R5; um cliente por contexto (`LedgerApi`,
  `ClassificationApi`, `SourcesApi`, `InsightsApi`, `HistoryApi`) é o único lugar com `HttpClient`.
- As leituras só trazem ids de conta: o `AccountStore` (lista plana de
  `GET /api/accounts?includeArchived=true`) dá a árvore, o rótulo "Mãe › Filha" e as opções de
  classificar. O `CategoryStore` deixou de existir.
- Funções puras em `ledger/` leem a transação (fato × contrapartida, categoria atual, juntada,
  pendente de status, natureza e meio como rótulo) e convertem o sinal do livro para o da classe
  (`inClassSign`). Soma em reais no front passa pelos centavos (`centsSum`).

### 4. Classificar é escolher a contrapartida
- O seletor de categoria mostra despesas, receitas e as suas contas (transferência), com o grupo
  principal pela direção do dinheiro: na saída, despesas primeiro (com os atalhos 1–9, 0, -); na
  entrada, receitas. A conta da própria transação não aparece.
- A sidebar monta a `Correction` da R3: "Só esta" → `ONLY_THIS`; "Regra" só com o favorecido →
  `PAYEE` (apelido e conta padrão); com outra condição → `RULE` (edita a regra seguida, senão cria),
  com nome, conta e extraordinário sempre explícitos. As condições da regra seguida que a sidebar
  não mostra (conta, documento) vão de volta como estavam.
- A anotação é editada na sidebar (as anotações coladas no import saíram). Em "Só esta" ela vai na
  correção; numa regra, vai à parte depois (`PATCH /api/transactions/{id}`, um lote a mais), porque
  a anotação é só da transação e o escopo de cadastro não a aceita.
- Transação juntada e saldo de abertura não se classificam na sidebar (nome e anotação, sim); a
  juntada se separa dali.

### 5. A casca e a Conta sobre o Livro
- "A fazer" = meses a revisar, contas sem dados novos ou nunca conferidas, saldos que não batem e
  conexões com erro, desatualizadas ou sem credencial, nesta ordem. O rodapé troca "Importar
  extrato" por "Sincronizar agora" e a última sincronização.
- A Conta mostra o patrimônio (ativos − passivos), as contas, e para a conta escolhida o saldo
  efetivado e com pendentes, a última âncora (conferido ou a diferença), o estado da conexão, a
  curva e o livro mês a mês com a cobertura (✓ coberto, ½ parcial, "sem dados"). Valores no sinal
  da classe; a âncora, que vem no sinal do livro, é convertida.
- Conexões é uma tela nova em Ajustes: estado, credencial ausente, última sincronização, as contas
  do banco e para onde vão no Livro, "Sincronizar agora" e conectar um item pelo id.

### 6. O que saiu
O modal de importar, a tela Extratos e as anotações coladas; o tipo da transação do Santander (vira
meio, `Channel`); o "Não é gasto" (vira natureza: transferência, estorno, ajuste).

## Consequências
- O v0 fica sem tela até a R7; quem precisar dele usa o jar guardado.
- Tela nova fala com a API por `api/` e lê nome de conta pelo `AccountStore`; o tipo do contrato
  muda num lugar só.
- Duas operações da sidebar (regra e anotação) podem gerar dois lotes; o aviso desfaz o da regra.
- A conferência de tela foi feita com o Chrome headless (protocolo DevTools) e dados reais num banco
  temporário; o usuário confere no `cofre.db` real.
