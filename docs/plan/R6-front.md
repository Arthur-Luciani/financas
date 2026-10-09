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
- [ ] cliente da API e proxy
- [ ] Conta e patrimônio
- [ ] Mês, Transações, Tendências, Recorrentes
- [ ] Revisão, sidebar, sugestão de junção, "como veio do banco"
- [ ] Categorias (despesa e receita), Favorecidos, Regras
- [ ] Conexões
- [ ] Atividade
- [ ] remoções
- [ ] testes do front

## Critério de pronto
Todas as telas funcionando com o app novo e dados reais do Pluggy; `npm test` e CI verdes.

## Handoff
_(preencher ao terminar a fase)_
