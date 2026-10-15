---
fase: R4
status: concluida
pr: 9
depende: [R2]
---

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
- [x] Pluggy para uso pessoal verificado e anotado
- [x] fixtures reais anonimizadas
- [x] `Connection`, `SourceRecord`, mapa de contas
- [x] tradutor (conta corrente e transações)
- [x] conciliação (novo, revisão, pendente → efetivado, removido)
- [x] âncoras e saldo de abertura
- [x] sincronizar sob demanda, na subida e periódico
- [x] credenciais fora do repositório
- [x] API + histórico de fatos
- [x] testes listados

## Critério de pronto
Com as credenciais reais, uma sincronização traz a conta corrente do Santander, o saldo bate com
o do banco, e as transações aparecem pendentes de classificação (e a R3, se já mergeada, as
classifica). Todos os testes usam fixtures e o servidor falso; CI verde.

## Handoff

**Pluggy para uso pessoal (verificado em 2026-10-10, com as credenciais reais)**
- Caminho: **Meu Pluggy** (gratuito, até 5 conexões, sem uso comercial). No dashboard: habilitar o
  conector MeuPluggy (Customization → Connectors → Direct Connectors → Personal), conectar pela
  aplicação (Applications → a aplicação → Demo → Connect Account → **MeuPluggy**, não o banco) e
  copiar o id em Connected Items. O id da conexão no meu.pluggy.ai não serve (404 `ITEM_NOT_FOUND`), e
  a API não lista itens nesse plano (`LIST_ITEMS_FEATURE_NOT_ENABLED`): o id só sai do dashboard.
- O item: `UPDATED`, atualizado pelo Pluggy a cada 24 h (`nextAutoSyncAt`), consentimento até
  2027-10; não aceita atualização pedida. Contas: a corrente (`BANK`/`CHECKING_ACCOUNT`, "Banco
  Santander", com `bankData`) e um cartão (`CREDIT`, ignorado).
- Transações: **12 meses** (pedindo desde 2025-10-01, vieram a partir de 2025-10-09), 460, numa página
  só. Todas `POSTED`; **sem `providerId`, sem `balance` por transação, sem `reason`**. `operationType`:
  `CARTAO` 194, `PIX` 140, `RENDIMENTO_APLIC_FINANCEIRA` 107, `PORTABILIDADE_SALARIO` 17 (o salário),
  `CONVENIO_ARRECADACAO` 2. `paymentMethod` só `PIX` ou `OTHER`. Dois "PIX DEVOLVIDO", com o CNPJ da
  saída original.
- `GET /transactions` (por página) está descontinuado até 2026-12-31: usamos `GET /v2/transactions`
  (`dateFrom`, `after` → `{results, next}`; não aceita `pageSize`). O formato do `next` não deu para
  ver (tudo coube numa página): o cliente aceita a query string pronta e o valor codificado, as duas
  formas que a documentação descreve.
- Erros reais: credencial errada → 401 `CLIENT_KEYS_UNAUTHORIZED`; `apiKey` inválida → 403
  `API_KEY_MISSING_OR_INVALID`; item de outra aplicação → 404 `ITEM_NOT_FOUND`.

**Feito** (as decisões de arquitetura estão no [ADR-0018](../../adr/0018-fontes-pluggy-sob-demanda.md))
- `history`: `ChangeCause.SYNC` (não desfazível).
- `ledger` (transversal): `TransactionRepository.findByEntryId`; `SourceFactsUseCase` (`arrive`,
  `revise`, `remove`: os fatos que vêm da fonte, no lote aberto); `AnchorsUseCase.record` com o
  `sourceRecordId`.
- `db/cofre/V5__fontes.sql`: `source_connection`, `source_account` (o mapa), `source_record` (só de
  inclusão, com gatilhos; a mesma versão não entra duas vezes).
- `sources.domain` (TDD): `connection` (`Connection`, `AccountLink`, `ConnectionStatus`,
  `SourceItem`, `SourceKind`, `AccountNames`), `record` (`SourceRecord`, `RecordKind`), `snapshot`
  (`SourceTransaction`, `SourceAccount` com a âncora do retrato, `SourceBalance`, `AccountKind`,
  `SyncWindow`), `reconciliation` (`Reconciliation`, `LinkedFact`, `Outcome`, `ReconciliationPlan`).
- `sources.application`: `connection` (`ConnectionRepository`, `ConnectionsUseCase`), `record`
  (`SourceRecordRepository`, `LinkedFacts`, `SourceRecordsUseCase`), `sync` (`SourceGateway`,
  `SourceException`, `SyncConnectionUseCase`, `SyncApplier`, `SyncResult`).
- `sources.infra`: `JdbcConnectionRepository`, `JdbcSourceRecordRepository`; `pluggy`
  (`PluggyClient`, `PluggyTranslator`, `PluggyGateway`, `PluggyProperties`, `PluggySettings`,
  `PluggyCredentials`, `PluggyConfig`, `SyncScheduler`).
- `sources.web`: `ConnectionController`, `SourceRecordController`. `boot.web.ApiErrorHandler`: erro da
  fonte → 502 `SOURCE`. `cofre.yml`: `cofre.pluggy.*`.
- Testes novos (129): domínio (`ReconciliationTest` 19, `ConnectionTest` 11, `SnapshotTest` 10,
  `SourceRecordTest` 5, `AccountNamesTest` 4, um caso em `ChangeBatchTest`); propriedade
  `ReconciliationPropertyTest`; tradutor `PluggyTranslatorTest` (45 casos, sobre as fixtures);
  cliente `PluggyClientTest` (12) e `PluggyGatewayTest` (2), contra o `FakePluggy`; persistência
  `SourcesPersistenceTest`;
  fluxos `FirstSyncFlowTest`, `PendingPostedFlowTest`, `RemovedFlowTest`, `DivergenceFlowTest`,
  `ConnectionsFlowTest`, `NoCredentialsFlowTest`. Suporte: `FakePluggy` (servidor HTTP do JDK),
  `PluggyFixtures`, `SourcesFlowTest` (Pluggy falso e relógio parado em 10/10/2026), `Registros`.
- Fixtures em `src/test/resources/pluggy/`: item, item com erro de login, contas e 11 transações (uma
  de cada caso real, mais um pendente), no formato exato da API, com nomes, documentos, contas, ids e
  valores fictícios.

**Critério de pronto, verificado**
- Com as credenciais reais (jar, banco temporário, porta 8094, agendador ligado): a sincronização da
  subida trouxe a corrente do Santander ("Banco Santander", `CHECKING`), 458 transações (12 meses),
  o saldo de abertura e a âncora de 08/10 com o saldo do Pluggy, **batendo**. A classificação da R3
  pôs 106 rendimentos em Rendimentos e 39 entradas em Receitas, juntou os 2 Pix devolvidos com as
  saídas, e 309 ficaram pendentes (na revisão). O lote ficou no histórico como `SYNC`, não
  desfazível. "Sincronizar agora" em seguida: nada criado, nenhum lote, âncora batendo, ~0,4 s.
  Falta o usuário conferir que o saldo do Pluggy é o do app do Santander em 08/10.
- Fluxos via HTTP com SQLite dedicado e o Pluggy falso: a primeira sincronização cria a conta, a
  abertura e as pendentes, e a R3 classifica (`FirstSyncFlowTest`); pendente classificada → efetivada
  com outro id, outro dia e centavos a mais mantém a classificação (`PendingPostedFlowTest`); âncora
  que não bate aparece como divergência (`DivergenceFlowTest`); removido sai do saldo e volta
  (`RemovedFlowTest`); erro de login, item inexistente (502), verificação periódica que só lê com
  novidade, sem credencial (409) (`ConnectionsFlowTest`, `NoCredentialsFlowTest`).
- Nenhum teste lê as credenciais da máquina nem chama o Pluggy: o `FlowTest` desliga o agendador e as
  credenciais e aponta a URL para um endereço fechado (o `NoCredentialsFlowTest` prova); o
  `UndoPropertyTest` sobe com os mesmos argumentos.
- jqwik: `ReconciliationPropertyTest` (500 sequências cada): o mesmo retrato duas vezes não muda nada
  e dá o mesmo Livro; nenhum fato some; cada id da fonte vincula um fato só. Conferido no vermelho
  (remover de novo o já removido derrubou a propriedade).
- Varredura de soma zero do `FlowTest` depois de cada fluxo; ArchUnit verde com classes reais de
  `sources` nas quatro camadas.
- `mvn clean install` local: 626 testes do back e 52 do front, verdes.
- CI: ver o PR desta fase.

**Contrato da API** (acrescenta ao da R2 e da R3)

| Método e caminho | Corpo / parâmetros | Resposta |
|---|---|---|
| `GET /api/connections` | | `[Connection]` |
| `POST /api/connections` | `{itemId}` (idempotente) | `{connection: Connection}` |
| `POST /api/connections/{id}/sync` | | `{connection, read, created, revised, removed, anchors: [{accountId, date, balance, computed, difference, matches}], removedFromJoined: [entryId], batchId}` |
| `GET /api/entries/{id}/source-records` | | `[{id, connectionId, kind, externalId, providerId, receivedAt, payload}]` (`payload` = o JSON da fonte) |

- `Connection`: `{id, source (PLUGGY), itemId, status (NEW, OK, UPDATING, LOGIN_ERROR, OUTDATED),
  statusLabel, statusDetail, lastSyncAt, sourceUpdatedAt, credentials (CONFIGURED/MISSING), accounts:
  [{externalId, kind (CHECKING, SAVINGS, CREDIT_CARD, OTHER), name, accountId (nulo = ignorada)}]}`.
- Erros novos: `SOURCE` (502: o Pluggy falhou ou recusou; mensagem para o usuário, sem credencial);
  sem credencial ou com sincronização em andamento → 409 `CONFLICT`.
- `POST .../sync` é o "Sincronizar agora": lê as transações mesmo sem novidade. A subida e a
  verificação de 1 h só leem quando o Pluggy atualizou.

**Decisões** (do usuário: sincronizar na subida, no botão e a cada 1 h com verificação leve; só a
conta corrente)
- O que a fonte cria, revisa e remove entra num lote `SYNC` (para a R3 classificar ao fim do lote); o
  lote não se desfaz.
- A fonte não muda a data da operação; só a data do lançamento.
- Remoção por janela (30 dias, ou desde a véspera do pendente aberto mais antigo); pendente →
  efetivado com outro id casado por valor (1% ou R$ 1), data (5 dias) e contraparte, porque o Meu
  Pluggy não manda `providerId`.
- Enquanto o Pluggy atualiza o item, nada é lido: a verificação periódica espera, e o "Sincronizar
  agora" responde 409 (ler pela metade removeria o que só não chegou ainda).
- A transação que o Cofre não entende (valor com mais de duas casas, sem data) fica de fora, com o
  registro guardado e um aviso no log; as outras seguem.
- Âncora no fim do dia anterior ao retrato (o saldo de "hoje" ainda muda).
- Tradução (só em `sources.infra.pluggy`): contraparte = `receiver` na saída e `payer` na entrada;
  sem ela, o `merchant`; o nome que falta sai da descrição (depois de dois ou mais espaços, sem a data
  da compra "07/09"); documento só com dígitos; "PIX DEVOLVIDO"/`ESTORNO` → `REVERSAL`;
  `PORTABILIDADE_SALARIO` → `TED`; `CARTAO` → `DEBIT`; `CONVENIO_ARRECADACAO` → `BOLETO`;
  `RENDIMENTO_APLIC_FINANCEIRA` → `YIELD`; o desconhecido vai pelo `paymentMethod`, senão `OTHER`; a
  data é o dia em São Paulo (o Pluggy manda UTC: um Pix às 23h27 vem como 02h27 do dia seguinte); a
  descrição tem os espaços colapsados; valor zero não vira lançamento (o registro fica).
- A data vem do campo `date` do Pluggy, não da descrição (decisão do usuário depois da revisão): a
  compra no débito traz a data da compra na descrição ("07/09 MERCADO"), às vezes dias antes do
  lançamento, mas ela não é usada como data da operação. Para débito e Pix, a data da operação e a do
  lançamento continuam iguais (ADR-0014, item 11).
- O nome da conta criada é o do banco (o Meu Pluggy não manda a instituição: fica "Banco Santander").
- O `itemId` do arquivo de credenciais é conectado sozinho na subida (ainda não há tela).

**Pegadinhas**
- Existe um `~/.financas/pluggy.properties` de verdade nesta máquina: contexto de teste que não passe
  pelo `FlowTest` precisa das mesmas propriedades (`FlowTest.NO_*`), senão o agendador chama o
  Pluggy real.
- A âncora mais antiga manda na abertura: remover ou acrescentar lançamento antes dela muda a
  abertura, não o saldo conferido (o `RemovedFlowTest` errou nisso na primeira versão).
- O Pluggy filtra o `dateFrom` pelo instante em UTC; a remoção ignora o primeiro dia da janela.
- O `SyncApplier` é um bean à parte para o `@Transactional`: a leitura HTTP fica fora da transação.
- O `FakePluggy` é estático no `SourcesFlowTest` e compartilhado pelas classes: quem o altera restaura
  com `PLUGGY.reset()` (a base já faz no `@BeforeAll`/`@AfterAll`).
- Os fluxos das Fontes usam o relógio parado em 10/10/2026 (`@Primary Clock`): as fixtures têm datas
  fixas e a janela depende de "hoje".
- O shell desta máquina tropeça em aspas dentro de heredoc com Python: escreva o script num arquivo.

**Pendências descobertas**
- R6: tela das conexões (estado, "Sincronizar agora", credencial ausente), aba "como veio do banco"
  na sidebar (`/api/entries/{id}/source-records`), aviso do `removedFromJoined`. → resolvida (R6: `connection/connections.ts` e a aba no `transaction-drawer`).
- Desfazer: depois que a fonte revisa um fato (o pendente efetivado), a decisão anterior naquela
  transação não se desfaz mais (conflito por estado com um lote `SYNC`). Avaliar comparar só as
  decisões no conflito. → [#34](https://github.com/Arthur-Luciani/financas/issues/34).
- Quando aparecer um pendente de verdade: conferir se o saldo do Pluggy inclui os pendentes (a âncora
  hoje desconta só os efetivados do dia). → [#40](https://github.com/Arthur-Luciani/financas/issues/40).
- Lançamento à mão antes da primeira âncora não recalcula a abertura (só a âncora e a sincronização). → [#35](https://github.com/Arthur-Luciani/financas/issues/35).
- R7: conciliar agosto/2026 do PDF com o que o Pluggy trouxe (ADR-0014, item 9). → resolvida (R7 e ADR-0022: nenhuma decisão do PDF migra).

**Revisão (/code-review)**
- Corrigido, cada um com teste que reproduzia o problema: o pendente aberto mais antigo ficava fora
  da faixa de remoção (a janela começava no dia dele e a faixa no seguinte), e nunca era removido
  nem casado com o efetivado (`SnapshotTest`); "Sincronizar agora" com o Pluggy atualizando lia dados
  pela metade e removia o que faltava (agora 409; `ConnectionsFlowTest`); uma conta ignorada no mapa
  que a fonte passasse a informar como corrente derrubava a sincronização com
  `NullPointerException` (`Connection.follows`; `ConnectionTest`, `ConnectionsFlowTest`); uma
  transação estranha (valor com mais de duas casas, sem data) derrubava a sincronização inteira
  (`PluggyGatewayTest`); o `+` de um cursor em base64 virava espaço (`PluggyClientTest`); "DEVOLUÇÃO"
  com acento não era reconhecida como devolução (`PluggyTranslatorTest`); código morto (o ramo
  impossível do digest, `SourceRecord.sameVersionAs`; o `Connection.unlinked` passou a ser usado).
- Não corrigido:
  - Conta do Livro encerrada com a conexão ativa: um lançamento da fonte depois do encerramento é
    recusado pelo Livro e a sincronização dessa conexão falha (com a mensagem do Livro) até a conta ser
    reaberta. Encerrar conta acompanhada com conexão ativa ainda não tem fluxo; fica para a tela das
    conexões (R6).
  - Releituras: `LinkedFacts` é calculado duas vezes por conta e a âncora relê as transações da conta.
    Com os dados reais (458 transações), a sincronização forçada leva ~0,4 s; medir na R5 se crescer.
  - O formatador de `Instant` de largura fixa repetido em `sources.infra` (já existe no `history` e no
    `boot`): as Fontes não podem depender do `boot` nem do `history.infra`. Unificar quando houver um
    lugar comum permitido pelo ArchUnit.
