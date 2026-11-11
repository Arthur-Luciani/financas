---
status: aceito
---

# ADR-0050: "Alteração" na tela e "change set" no código, na API e no banco

## Status
Aceito (2026-11-11). Complementa o [ADR-0027](0027-navegacao-historia-e-vocabulario.md) (o vocabulário da
interface) e dá nome ao conceito do [ADR-0016](0016-historico-generico-por-fotografia.md). Origem: #513.

## Contexto
O histórico chamava de **lote** o que uma ação mudou, com o antes e o depois de cada agregado, que se desfaz
inteiro. "Lote" sugere um agrupamento de transações (lote de pagamentos, de importação), e o conceito é outro:
classificar uma transação é um lote com uma transação, renomear uma categoria é um lote sem transação nenhuma, a
sincronização é um lote com tudo o que chegou. O critério é a ação, não as transações. O termo vazava para a
pessoa ("N lotes", o aviso do Desfazer) e confundia a conversa de modelo.

## Decisões

### 1. Dois nomes, um conceito
- **Alteração**, em português: tela, mensagens, comentários e docs vivas.
- **Change set** (`ChangeSet`, `changeSetId`, `change_set`), em inglês: código, API e banco. É o termo da
  literatura para a unidade de trabalho que se reverte inteira.

### 2. A troca vai até o banco
A migração V21 renomeia `change_batch` para `change_set`, `undoes_batch_id` para `undoes_change_set_id` e
`aggregate_change.batch_id` para `change_set_id`, e recria os gatilhos de só inclusão e os índices com os nomes
novos. O conteúdo (`cause`, fotografias) não muda. A API devolve `changeSetId` e `GET /api/history` devolve
`changeSets`.

### 3. O que fica como registro
ADRs antigos, planos antigos, o CHANGELOG e as migrações já publicadas (V3) continuam dizendo "lote" e `batch`.

## Alternativas consideradas
- **Trocar só a tela:** deixa o código e o banco com um nome que o dono do projeto não usa mais, e a confusão
  volta na primeira leitura do código.
- **"Mudança" ou "operação":** "mudança" já é o `AggregateChange` (a linha dentro da alteração), e "operação"
  é genérico demais.

## Consequências
- Quem lê o código, a API ou o banco encontra o mesmo conceito que a tela mostra.
- Os bancos instalados passam pela V21 na primeira subida (renomear é metadado no SQLite).
