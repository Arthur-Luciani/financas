---
status: aceito
---

# ADR-0053: O que a transação do banco já leu não se relê nela

## Status
Aceito (2026-12-08). Origem: [#565](https://github.com/Arthur-Luciani/financas/issues/565), na parada da etapa 5
(`/seguir A`). Complementa o [ADR-0052](0052-sensores-do-acesso-ao-banco.md) (o sensor de comando repetido) e precisa
o "relido do banco" do [ADR-0016](0016-historico-generico-por-fotografia.md).

## Contexto
Depois das etapas 1 a 4 da #565, o sensor de comando repetido ainda aponta 425 achados em 47 rotas e eventos. Quase
todos são **a mesma leitura feita por camadas diferentes da mesma requisição**: o caso de uso lê a transação, o
`RecordingTransactionRepository` relê o "antes" do banco (ADR-0016), o `saveAll` relê o "depois", e o fechamento da
alteração monta outro classificador relendo as contas de sistema, os favorecidos, as regras candidatas, as contas e as
empresas. Toda carga de transações repete a consulta dos lançamentos.

Passar cada leitura adiante à mão, rota por rota, muda a assinatura de dezenas de casos de uso, do `Classifier` e dos
repositórios `Recording*`, e ainda esbarra no antes e no depois do histórico, que por decisão vêm do banco: com o mesmo
SQL, a segunda leitura é achado por definição. O jOOQ, de onde vem o sensor, parte de que *"within a transaction, it is
generally unnecessary to ever repeat a statement more than once"*: a unidade natural para não repetir é a transação.

## Decisão

### 1. Uma peça só, presa à transação do banco
O port `TransactionReads` (em `history.application`, que todo contexto pode usar) guarda o que a transação do banco
já leu, por tipo e por chave: `read(tipo, chave, leitura)` devolve o que a primeira leitura trouxe, e
`wrote(tipo)` esquece tudo o que se leu daquele tipo. A implementação (`SpringTransactionReads`, em `history.infra`)
prende o mapa à transação do Spring como um recurso, como a conexão, e o solta quando ela termina, confirmada ou
desfeita; uma transação nova dentro de outra (`REQUIRES_NEW`) começa vazia e devolve o mapa da de fora ao terminar, e uma
gravação na de dentro esquece o tipo também na de fora.

### 2. Não é cache
Fora de uma transação de verdade, toda leitura vai ao banco; depois que ela termina, nada fica. Duas requisições nunca
dividem uma leitura (o "Decidido" da etapa 5 proíbe cache global entre requisições), e não há prazo nem tamanho a
ajustar.

### 3. Quem lê por ela é o repositório do tipo, e ele esquece em toda gravação
Só o repositório Jdbc que **grava** um tipo lê esse tipo pela peça, e chama `wrote` em toda gravação dele (inclusive
apagar), antes de ela ir ao banco. Escrita por fora do repositório (SQL de outro repositório na mesma tabela, cascata
do banco) não pode existir para um tipo lido pela peça; quem adota a peça confere isso e registra no Javadoc. Só se
guarda o que é imutável: as entidades do domínio (CLAUDE.md) e listas imutáveis delas.

**Nota (#565, etapa 6):** o tipo lido por chave pode ser esquecido só nas chaves gravadas (`wrote(tipo, chaves)`),
quando a gravação sabe quais muda: as transações pelo id são esquecidas só nas gravadas e nas apagadas, e o que depende
de outras (as consultas, as somas) fica num tipo à parte, esquecido inteiro em toda gravação. As regras candidatas
(`JdbcCandidateRuleRepository`) são lidas pela peça no tipo `rule`, que o `JdbcRuleRepository`, o único que grava a
tabela, esquece em toda gravação. De quem passa por todas, só o lote de agora fica para as
leituras pelo id (`findBatch`, `findPendingBatch`: o "antes" do histórico e a gravação do lote saem dele), e o lote
seguinte esquece o anterior; o `findAll` não fica. Guardar todos faria a transação segurar o livro inteiro.

### 4. O antes e o depois do ADR-0016 continuam vindo do banco
O "antes" de um agregado é o que o banco tinha na **primeira leitura dele na transação**; o "depois", o que o banco
devolveu depois da gravação, que esquece o tipo e por isso relê. Uma leitura servida pela peça é a do banco naquela
transação: o SQLite a isola (serializável), outra transação não muda o que ela vê, e a gravação dela mesma passa pelo
`wrote`. A fotografia é a mesma.

### 5. A adoção anda por área
A peça entra com as contas de sistema (`JdbcAccountRepository.findSystem` e `findSystemAccounts`), e as etapas
seguintes da #565 a levam às transações e à classificação, aos favorecidos, regras e contas, e às leituras e eventos,
cada uma com o teste de que a leitura não se repete.

O sensor de comando repetido segue a mesma regra desde a etapa 6 da #565 (emenda ao ADR-0052, item 1): a leitura
depois de uma gravação da tabela dela não repete a de antes.

**Nota (#565, etapa 7):** a peça evita reler a **mesma chave**; chaves diferentes do mesmo tipo lidas por camadas
diferentes da requisição (o caso de uso e o classificador) continuam sendo leituras separadas, e o sensor não as conta
como N+1 (emenda ao ADR-0052, item 1: o N+1 é por ponto do código). O laço que lê uma chave por volta se corrige no
código: junta as chaves antes (as contas das regras de quem junta favorecidos, as das partes de uma divisão) ou lê de
uma vez o que os trechos seguintes vão conferir (`TrackedAggregate.prepare`, no desfazer). E o que a tela mostra depois
de uma edição se lê na mesma transação dela, para a peça valer (`EditPayeesUseCase.shown`).

**Nota (#565, etapa 8):** a cascata do banco (item 3) tem um caminho só, explícito: o tipo
`TransactionReads.GONE_WITH_TRANSACTION`, pela chave do id da transação, é o das linhas que somem com a transação do livro
apagada (a resolução, `JdbcResolutionRepository`), e o `JdbcTransactionRepository` o esquece nos ids que apaga, no mesmo
`saveAll`. A marca da revisão (`JdbcReviewMarkRepository`, tipo `review_mark`) não tem cascata e é gravada só pelo
repositório dela. As rotas que só leem (a lista de favorecidos, a de regras, a Revisar, as sugestões e as prévias) abrem
uma transação só de leitura no caso de uso, para a peça valer nelas (Consequências).

## Alternativas consideradas

- **Passar o que foi lido adiante à mão, caso de uso por caso de uso** (opção B da parada): muda dezenas de
  assinaturas, espalha a mesma preocupação por toda a `application` e ainda pede mudar o ADR-0016 (o "depois" tirado
  do objeto gravado, sem reler).
- **Deixar o comando repetido em aviso e reprovar só o N+1** (opção C): desiste da meta da #565 e do ADR-0052 para o
  sensor que mais aponta.
- **Cache de segundo nível entre requisições** (o do Hibernate, o `@Cacheable` do Spring): traz invalidação entre
  requisições, prazo e tamanho, e esconde do sensor a leitura que de fato se repete; o "Decidido" da etapa 5 o proíbe.

## Consequências

- O sensor de comando repetido passa a medir o que a transação lê de novo, e não o que cada camada lê: a correção de um
  achado deixa de mexer na assinatura do caso de uso.
- Um repositório que adota a peça tem uma regra a mais (o `wrote` em toda gravação), que o teste do repositório cobre.
- Rota que lê sem transação não ganha nada: quando o achado for dela, a correção é abrir uma transação só de leitura no
  caso de uso, ou ler uma vez e passar adiante.
