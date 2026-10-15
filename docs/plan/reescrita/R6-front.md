---
fase: R6
status: concluida
pr: 12
depende: [R5]
---

# R6 — Front

## Objetivo
O front Angular passa a falar com o app novo. O visual e os componentes ficam (ADR-0011); mudam o
contrato da API, os conceitos novos (várias contas, transferência, pendente, receitas com
categoria, conexão) e o que sai (importar PDF, Extratos, anotações coladas).

## Escopo
- **Cliente da API** novo (tipos do contrato das R2–R5); um só lugar com `HttpClient`.
  *(R2)* Contrato no handoff da R2: valores no sinal do livro, como número JSON (os saldos trazem
  também `normalBalance`); toda escrita devolve `batchId` para o "Desfazer"; erros `{code,
  message}`; a lista de contas é plana por posição e o nome da conta do lançamento sai dela.
- Proxy de dev para a 8082; o build do jar continua empacotando o front (o app novo serve a SPA
  em `static/`, como o atual).
- **Conta**: várias contas, patrimônio, última sincronização e divergência no lugar de "próximo
  mês a importar".
- **Mês, Transações, Tendências, Recorrentes**: novos campos (natureza, pendente de status,
  receitas por categoria).
- **Revisão e sidebar**: classificar escolhendo categoria (conta de despesa/receita); sugestão de
  junção ("é o mesmo dinheiro indo para a sua poupança?"); aba "como veio do banco" com o registro
  de origem no lugar do "Extrato original".
- **Categorias**: despesas e receitas (abas ou seções), hierarquia, arquivar.
- **Favorecidos e Regras**: identificadores (documento), conta padrão, condições novas (meio,
  conta, documento).
- **Conexões** (tela nova, em Ajustes): estado do Pluggy, sincronizar agora, contas mapeadas.
- **Atividade**: histórico com juntar/separar e sincronizações.
- Remover: modal de importar, tela Extratos, anotações coladas no import.
- Esconder valores, movimento e tokens continuam valendo para tudo que é novo.

**Testes**
- Vitest nas funções puras (regras da sidebar, formatação, natureza → rótulo) e nos componentes
  com lógica; os testes atuais adaptados.
- Conferência manual tela a tela com o app novo e dados reais, registrada no handoff.

## Fora do escopo
Redesenho visual; telas de cartão, orçamento ou investimentos.

## Checklist
- [x] cliente da API e proxy
- [x] Conta e patrimônio
- [x] Mês, Transações, Tendências, Recorrentes
- [x] Revisão, sidebar, sugestão de junção, "como veio do banco"
- [x] Categorias (despesa e receita), Favorecidos, Regras
- [x] Conexões
- [x] Atividade
- [x] remoções
- [x] testes do front

## Critério de pronto
Todas as telas funcionando com o app novo e dados reais do Pluggy; `npm test` e CI verdes.

## Handoff

**Feito** (as decisões de arquitetura estão no [ADR-0020](../../adr/0020-front-no-app-novo.md))
- Back (transversal): `boot.web.spa` (`SpaForwardController`, `SpaNoCacheFilter`, portados do v0) e
  `SpaFlowTest` (com um `index.html` de teste em `src/test/resources/static`). `front/proxy.conf.json`
  na 8082; `subir-cofre-dev.bat` abre `/`.
- `front/src/app/api/`: `types.ts` (contrato das R2 a R5), `LedgerApi`, `ClassificationApi`,
  `SourcesApi`, `InsightsApi`, `HistoryApi`, `errors.ts` (`apiMessage`) e `testing.ts` (dados de teste).
- Funções puras novas, cada uma com spec escrito antes: `ledger/accounts.ts` (sinal da classe, árvore,
  rótulo, opções de classificar, grupos do seletor, contas acompanhadas), `ledger/transactions.ts`
  (fato × contrapartida, categoria, juntada, abertura, pendente de status, valor, natureza e meio como
  rótulo, soma em centavos), `overview/todo.ts`, `connection/connections.ts`, `history/history.ts`,
  `review/join.ts`, `transaction/source-record.ts`; `correction.ts` reescrito sobre a `Correction`
  (os casos do v0 portados), `rule-form.ts` com meio, conta, documento e contrapartida, `trends.ts` só
  com rótulos (o `Comparison` vem do back), `format.ts` com `formatSignedBrl` e `formatDateTime`.
- Stores e serviços: `AccountStore` (no lugar do `CategoryStore`), `OverviewStore` (visão geral +
  conexões + "A fazer"), `SyncService`, `UndoService` sobre o histórico novo.
- Telas: casca (A fazer, Sincronizar agora, Conexões no menu), Conta (patrimônio, contas, conferência,
  conexão, curva e livro com cobertura), Mês, Transações (busca no back, filtros por natureza),
  Tendências, Recorrentes, Revisão (+ sugestões de junção, receitas e contas suas como opção),
  sidebar (categoria = contrapartida, anotação, regra, abas Transação / Como veio do banco /
  Histórico, separar a juntada), Categorias (Despesas | Receitas), Favorecidos (identificadores,
  conta padrão), Regras, Conexões (nova), Atividade.
- Removidos: `statement/` (modal de importar, Extratos, anotações coladas), `transaction-api.ts`,
  `transaction-view.ts`, `category-store.ts` e os clientes HTTP antigos de cada tela.
- Testes do front: 52 → 102 (14 arquivos), os de componente da sidebar e da tela Regras adaptados.

**Critério de pronto, verificado**
- Todas as telas com o app novo e dados reais do Pluggy: jar com banco temporário (scratchpad, porta
  8095) e as credenciais da máquina; a subida trouxe as 458 transações, patrimônio R$ 14.000,00 com a
  âncora de 08/10 batendo. A extensão do Chrome não estava conectada nesta sessão: a conferência foi
  feita com o Chrome headless pelo protocolo DevTools (script Node, sem dependências), com captura de
  tela de cada uma. As 13 rotas abriram sem erro de console nem resposta HTTP com erro. Fluxos
  conferidos com escrita: revisar criando a categoria "Mercado" pelo `N`, desfazer pelo `Z` e
  reclassificar pelo atalho `1`; sidebar com as três abas (o JSON do Pluggy legível, valores escondidos
  com o olho fechado), "Criar regra" pelo favorecido com anotação, desfazer; categoria de receita
  "Salário" criada e o salário (TED) classificado nela pela sidebar (o seletor abre com as receitas
  primeiro); um Pix para "Contas próprias não acompanhadas" vira transferência (filtro Transferências,
  fora do gasto); Mês com as entradas por categoria e o "Sobrou"; Favorecidos (apelido); Regras (editor
  com meio, conta e documento); Conexões ("Sincronizar agora": "Nenhuma mudança"); Tendências de 12
  meses (setembro contra a média de 10 meses, outubro/2025 parcial fora); Atividade com os lotes e
  "Refazer". Com o olho fechado, nenhum valor visível no Mês.
- **Falta a sua conferência** no `cofre.db` real (`subir-cofre-dev.bat`, porta 8082).
- `npm test`: 103 testes verdes (102 antes da revisão). `mvn clean install` local: 726 testes do back (com o `SpaFlowTest`) e 102
  do front, verdes. CI: ver o PR desta fase.

**Decisões** (do usuário: front adaptado no lugar, o v0 fica sem tela até a R7, com o jar anterior em
`~/.financas/financas-v0.jar`; uma PR só no fim; conferência num banco temporário)
- O seletor de categoria é também o de transferência: despesas, receitas e as suas contas, com o grupo
  principal pela direção do dinheiro; a conta da própria transação não aparece.
- A anotação passou a ser editada na sidebar; numa regra ela vai num lote à parte (o escopo de cadastro
  não aceita anotação).
- A verificação de favorecido genérico saiu do front: a prévia do back recusa e a sidebar mostra a
  mensagem.
- A linha "Aprendendo com suas correções · N regras" do rodapé saiu (o `/api/overview` não conta as
  regras); no lugar, a última sincronização.

**Pegadinhas**
- O build de testes do Angular compila todos os specs, mesmo com `--include`: um spec quebrado em
  outra pasta derruba o teste que você quer rodar.
- O `payload` do registro de origem chega como objeto JSON, não como texto (o primeiro corte da aba
  mostrou `[object Object]`).
- Disparar teclas no `document` (num teste ou no Chrome headless) quebra os atalhos: o alvo do evento
  precisa ser um elemento (o handler usa `closest`).
- A sincronização da subida termina alguns segundos depois do `/api/health` responder: logo na subida,
  o `/api/connections` ainda vem vazio.
- O favorecido sem apelido aparece pelo nome normalizado (`MP CSOSPITALITAA`), como a R3 já avisava.
- Python passado pelo shell (heredoc) converte a barra-n de dentro das strings numa quebra de linha:
  escreva o script num arquivo ou use o Edit.

**Pendências descobertas**
- O seletor de meses mostra só os 6 últimos; com 12 meses do Pluggy, os anteriores só pelas Tendências
  (clicar na coluna) ou pela URL. → [#36](https://github.com/Arthur-Luciani/financas/issues/36).
- O "A fazer" lista 13 meses a revisar com os dados reais (309 pendentes): a barra lateral fica longa;
  agrupar ("Revisar 13 meses") ou mostrar só os 3 mais recentes. → [#37](https://github.com/Arthur-Luciani/financas/issues/37).
- As linhas do Mês (`MonthLine`) não trazem anotação nem meio, e o item dos Recorrentes não traz a
  categoria: o v0 mostrava os três. Acrescentar no back se fizer falta. → [#38](https://github.com/Arthur-Luciani/financas/issues/38).
- A conta padrão do favorecido lista também a própria conta acompanhada (Banco Santander): escolhê-la
  faria a transferência para ela mesma. Filtrar no front ou recusar no back. → [#33](https://github.com/Arthur-Luciani/financas/issues/33).
- Recorrentes continua vazio sem regras (pendência da R5). → [#39](https://github.com/Arthur-Luciani/financas/issues/39).

**Revisão (/code-review)**
- Corrigido: na sidebar, a anotação que falha depois da correção de uma regra deixava a tela como se
  nada tivesse sido salvo (agora o aviso diz e oferece o desfazer da correção); respostas da
  transação anterior (sugestão de regra, registros de origem) podiam cair na transação aberta
  depois (agora tudo o que a transação pede é cancelado ao trocar); o histórico com erro ficava
  carregando para sempre; "Sincronizar agora" parava na primeira conexão com erro (agora cada uma
  segue e o aviso diz qual falhou); Favorecidos criava o cadastro e, se o passo seguinte falhasse,
  tentava criar de novo (agora recarrega a lista no erro); a primeira carga das contas que falhava
  nunca era repetida; a Revisão travava se recarregar a fila falhasse, aceitava resposta velha fora
  de ordem e não contava como revisado o que saía da fila por junção ou por regra da sidebar; o
  "A fazer" e a Conta perdiam o sinal de saldo negativo na divergência (com teste); o seletor tinha
  um `normalize` próprio (agora usa o da sidebar).
- Não corrigido: nada da lista ficou de fora.

