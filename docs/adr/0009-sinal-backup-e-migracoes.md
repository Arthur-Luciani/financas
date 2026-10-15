---
status: substituido-em-parte
substituido-por: [14]
---

# ADR-0009: Valor com sinal, backup antes de migrar e migrações em duas fases

## Status
Aceito (2026-10-02).

**Depois do corte (v1.0.0, 2026-10-12):** O sinal foi generalizado pelo ADR-0014 (item 1, sinal pela classe da conta); o backup antes de migrar continua, no `cofre.db`.

## Contexto
Revisando a modelagem com o usuário, surgiram duas dúvidas:

1. **Guardar valores positivos e negativos é correto, ou débito/crédito deveria ser um
   campo separado?**
2. **Se uma release tiver problema, dá para voltar alguns passos?**

O mercado usa as duas convenções de valor:

- **com sinal:** OFX (`TRNAMT`, negativo = saída), Plaid (invertido: positivo = saída),
  Actual Budget, Beancount, GnuCash e Square Books;
- **sem sinal + indicador:** ISO 20022 camt.053 (`CdtDbtInd`), Open Finance Brasil
  (`creditDebitType`; o valor nem aceita "−") e TigerBeetle (a direção é qual conta é
  debitada e qual é creditada).

O indicador separado existe para **formatos de troca**, em que quem lê não sabe de que
ponto de vista o sinal foi escrito (o Plaid mostra como isso confunde), e para a
**partida dobrada**, em que cada perna tem um lado.

Quanto a voltar uma release: o código volta pelo Git, mas o banco não. O Flyway só anda
para frente (sem "undo" na edição gratuita), e a V8 e a V9 mudaram dados (apagaram
`categorization_rule` e recriaram `recurring_ignored`). Até aqui, os backups antes das
migrações foram feitos à mão.

## Decisões
1. **O valor continua com sinal, do ponto de vista da conta: negativo = saída.** Dentro de
   um sistema de uma conta e de um ponto de vista, o sinal é a forma mais simples (somar dá
   o saldo) e não deixa existir "DÉBITO com valor negativo". Um campo débito/crédito seria
   uma segunda fonte de verdade para a mesma informação. Formatos com indicador (Open
   Finance, camt) são convertidos na entrada, no adapter de leitura.
2. **O tipo e o sinal precisam concordar** (`TransactionKind.accepts`): Pix enviado, TED
   enviada e boleto só saem; Pix recebido ou devolvido, TED recebida e rendimento só
   entram; débito no cartão (pode ser estorno) e "outro" aceitam os dois. A transação
   recusa o valor incoerente, o que pega erro de leitura do extrato antes de gravar. Fica no
   domínio e não num `CHECK` do SQLite, porque acrescentar `CHECK` exige recriar a tabela.
3. **Backup automático antes de migrar** (`BackupBeforeMigrateConfig`). Quando há migração
   pendente num banco que já tem dados, o app copia o banco para
   `~/.financas/backups/financas-<data-hora>-antes-V<n>.db` antes de migrar e guarda as 5
   cópias mais recentes. A cópia usa `VACUUM INTO`, que é consistente mesmo com conexão
   aberta (copiar o arquivo direto pode pegar o WAL pela metade).
4. **Migrações em duas fases (expandir, depois contrair).** Uma release nunca apaga ou
   recria uma tabela/coluna que a release anterior usa. Primeiro a release nova passa a
   usar a estrutura nova (a antiga fica, renomeada com `_old` se preciso); a remoção vem
   numa release seguinte, quando a anterior já não precisa voltar. Assim, voltar o jar uma
   versão continua funcionando com o banco.

## Como voltar uma release
1. Parar o app.
2. **Apagar `~/.financas/financas.db-wal` e `~/.financas/financas.db-shm`.** O banco roda
   em modo WAL: gravações recentes ficam no `-wal` até irem para o `.db`. Um `-wal` que
   sobra pode ser aplicado por cima do arquivo restaurado.
3. Copiar o backup `~/.financas/backups/financas-…-antes-V<n>.db` por cima de
   `~/.financas/financas.db` (o que foi feito depois do backup se perde).
4. Subir o jar da versão anterior.

Pelo mesmo motivo, **copiar só o `financas.db` com o app ligado não é backup**: perde o que
ainda está no `-wal`. Os backups automáticos usam `VACUUM INTO`, que inclui o `-wal`; para
uma cópia à mão, parar o app antes (ou usar a API de backup do SQLite). Os backups manuais
feitos antes das V8 e V9 (`financas.antes-v8.db`, `financas.antes-v9.db`) foram copiados
com o app ligado e podem não ter as últimas gravações daquele momento.

Com a decisão 4, para voltar só o código (sem perder dados), basta o passo 4.

## Consequências
- A partida dobrada explícita (transação com pernas, como GnuCash e Beancount) fica para
  quando aparecer "dividir transação" ou mais de uma conta. Até lá, o Cofre é uma partida
  dobrada com uma perna implícita: sai da conta corrente e vai para a categoria.
- O que este ADR não resolve: as decisões (categoria, nome, extraordinário) ainda são
  sobrescritas sem histórico, e o extrato original não é guardado. Isso é a separação entre
  fatos e decisões, assunto do próximo ADR.

## Referências
- ISO 20022 camt.053, `CdtDbtInd`; Open Finance Brasil, API de Contas (`creditDebitType`).
- OFX, `TRNAMT`; Plaid, Transactions; Actual Budget, API.
- Square, *Books, an immutable double-entry accounting database service*.
- Martin Fowler, *Patterns for Accounting* (substituição, estorno e diferença).
- Pat Helland, *Immutability Changes Everything* (CIDR 2015).
