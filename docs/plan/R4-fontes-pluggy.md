# R4 — Fontes: Pluggy

## Objetivo
Trazer os dados reais pelo Pluggy (Open Finance) para o Livro, com o contexto de Fontes separado
do domínio (ADR-0014, item 8): registros de origem guardados, conciliação, âncoras de saldo e
saldo de abertura.

## Escopo

**Primeiro de tudo (antes de codar)**
- Verificar como usar o Pluggy para uso pessoal: conta de desenvolvedor, credenciais
  (`clientId`/`clientSecret`), conector do Santander via Open Finance, consentimento, limites do
  plano, quanto histórico vem na primeira sincronização. Registrar no handoff; se algo bloquear,
  parar e perguntar.
- Gravar respostas reais (contas e transações) e **anonimizar** para virar fixtures.

**Contexto `sources`**
- `Connection`: fonte (`PLUGGY`), id externo (item), estado (ok, erro de login, desatualizada),
  última sincronização, **mapa** de contas da fonte → contas do Livro (criar a conta do Livro na
  primeira sincronização, com nome sugerido e o tipo traduzido).
- `SourceRecord`: conexão, id externo (`id` do Pluggy e `providerId`), payload JSON bruto,
  recebido em, vínculo com o lançamento de fato. Imutável; versão nova = registro novo.
- **Tradutor do Pluggy** (`sources.infra.pluggy`): conta (`BANK`/`CHECKING_ACCOUNT` → corrente;
  `CREDIT` fica de fora nesta fase), transação → lançamento de fato: valor com o sinal da conta,
  data, status (`PENDING`/`POSTED`), meio (de `operationType`/`paymentData.paymentMethod`),
  descrição, contraparte informada (`paymentData.payer/receiver`: nome, documento, conta;
  `merchant`), mensagem do Pix (`paymentData.reason`) como anotação sugerida.
- **Conciliação**: para cada registro, lançamento novo (transação com contrapartida em
  "A classificar"), revisão de fato de um existente (mesmo `providerId`; ou pendente → efetivado
  com id novo, casado por conta + valor próximo + data próxima + contraparte), ou remoção (marcar
  `REMOVED`, idempotente, pode voltar).
- **Âncoras**: saldo da conta a cada sincronização (e `balance` por transação, quando vier);
  **saldo de abertura** na primeira sincronização (ADR-0014, item 8). *(R1)* Âncora no sinal do
  livro (o tradutor converte o saldo do cartão); `OpeningBalance.forAnchor` recebe as transações
  sem a abertura atual (a R2 grava qual é).
- *(R1)* Revisão de fato: `reviseFact(entryId, fato, suspense)` recebe o fato inteiro como a fonte o
  vê e nunca é recusado (sem contrapartida ou com várias, a diferença vai para "A classificar").
  Não muda a **data da operação** da transação: decidir se a fonte pode mudá-la.
- *(R1)* Junção com um dos fatos `REMOVED` deixa o dinheiro "sumido" entre as contas: a conciliação
  aponta o caso. "Sou eu" com conta acompanhada + o outro lado chegando: ver a R3.
- *(R3, ADR-0017)* Traduzir devolução e estorno para `Channel.REVERSAL`: só com essa marca a
  classificação junta sozinha o estorno com a saída que ele anula. A sincronização só cria pendentes:
  a classificação (automático, regras, estorno, resolução gravada) roda ao fim do lote pelo
  `BatchClosing`, sem a R4 depender dela. A migração da R3 é a `V4`: a da R4 vem depois.
- **Sincronizar**: sob demanda (botão/endpoint) e na subida do app; agendamento simples (ex.: a
  cada N horas com o app ligado). Webhook fica para quando houver URL pública (servidor caseiro).
- Credenciais fora do repositório (`~/.financas/` ou variável de ambiente), nunca no banco em
  texto puro nem em log.
- Histórico: sincronização é um lote; lançamento novo não é decisão a desfazer; revisão de fato
  entra no histórico de fatos (ADR-0010).
- *(R2)* O histórico separa fatos de decisões pela **causa** do lote (ADR-0016): criar a causa da
  sincronização como não desfazível (como `ANCHOR`) e decidir se a criação de transações pela fonte
  entra no lote (no v0 o import não entrava; hoje o `RecordingTransactionRepository` anota toda
  gravação). Âncora pelo `AnchorsUseCase.record` (uma por conta e dia; recalcula a abertura pela
  mais antiga). A abertura só é recalculada ao gravar âncora: lançamentos que chegam antes da
  primeira âncora pedem recalcular. Revisão de fato grava com `saveAll`; um fato nunca some da
  transação.

**API (`sources.web`)**: conexões (listar, estado, sincronizar agora), registros de origem de um
lançamento (para a aba "como veio do banco" da sidebar).

**Testes**
- Tradutor com fixtures anonimizadas: cada `operationType`, entrada × saída, pendente, contraparte
  com e sem documento, merchant.
- Cliente HTTP do Pluggy contra um **servidor falso** (servidor HTTP do JDK servindo as fixtures):
  autenticação, paginação, erro de credencial, item com erro.
- Conciliação em TDD: novo, revisão, pendente → efetivado com outro id, removido que reaparece,
  registro repetido (idempotência).
- Fluxos via HTTP: primeira sincronização cria a conta, o saldo de abertura e as transações
  pendentes de classificação; segunda sincronização com um pendente efetivado mantém a
  classificação; âncora que não bate aparece como divergência.
- jqwik: aplicar a mesma sequência de registros duas vezes dá o mesmo Livro (idempotência).

## Fora do escopo
Cartão de crédito, faturas e parcelas; investimentos; webhook; leitor do PDF (ADR-0015, item 2);
leituras (R5) e front (R6).

## Checklist
- [ ] Pluggy para uso pessoal verificado e anotado
- [ ] fixtures reais anonimizadas
- [ ] `Connection`, `SourceRecord`, mapa de contas
- [ ] tradutor (conta corrente e transações)
- [ ] conciliação (novo, revisão, pendente → efetivado, removido)
- [ ] âncoras e saldo de abertura
- [ ] sincronizar sob demanda, na subida e periódico
- [ ] credenciais fora do repositório
- [ ] API + histórico de fatos
- [ ] testes listados

## Critério de pronto
Com as credenciais reais, uma sincronização traz a conta corrente do Santander, o saldo bate com
o do banco, e as transações aparecem pendentes de classificação (e a R3, se já mergeada, as
classifica). Todos os testes usam fixtures e o servidor falso; CI verde.

## Handoff
_(preencher ao terminar a fase)_
