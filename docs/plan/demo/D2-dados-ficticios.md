---
fase: D2
issue: 31
status: em-andamento
pr: 132
depende: [D1]
---

# D2 — Dados fictícios e sincronização de demonstração

## Objetivo
A demo sobe já com um Cofre crível: 6 meses fechados mais o mês corrente de uma pessoa fictícia,
classificados em boa parte, com pendências em "A classificar" para mostrar a Revisão, recorrentes,
extraordinários, um estorno, um reembolso, regras e favorecidos, e um "Sincronizar agora" que traz
novidades. Tudo determinístico (semente fixa), com datas relativas a hoje, e passando pelo caminho de
verdade (fonte → conciliação → Livro → classificação ao fim do lote → histórico), nunca por SQL.

Decisões no [ADR-0024](../../adr/0024-modo-demonstracao.md), item 3. Opções comparadas no
[README](README.md), seção 2.1 (opção F).

## Escopo

**Gerador** (`boot.domain.demo`, Java puro, **TDD**)
- `DemoLife.generate(long seed, LocalDate today)` → a vida fictícia: as contas da fonte, os fatos
  (data, valor no sinal do livro, status, meio, descrição, contraparte com nome e documento, mensagem
  do Pix), os saldos de cada retrato e o cadastro (categorias de despesa e de receita em dois níveis,
  favorecidos com os nomes que a fonte usa, conta padrão e "sou eu", regras).
- `DemoCatalog`: o catálogo de nomes **inventados** (pessoa, banco, lojas, empresas, pessoas do Pix),
  num lugar só, sem marca real. O banco é fictício. Exemplos de tom (a lista final é revisada pelo
  usuário no PR): "Banco Aurora", "Mercado Girassol", "Padaria Trigo Bom", "Farmácia Vida Plena",
  "Academia Movimento", "Imobiliária Casa Nova", "Tela+ Streaming", "Vai Já Mobilidade".
- A vida (valores plausíveis, sem semelhança com os do usuário):
  - entradas: salário mensal (dia útil fixo, regra), rendimento da conta (meio `YIELD`), um Pix de
    reembolso de um amigo (metade de um jantar);
  - fixos: aluguel por boleto, luz e água (valor variável), internet, celular, duas assinaturas,
    academia, fatura do cartão (o cartão aparece na fonte e fica ignorado no mapa, como no uso real);
  - variáveis: mercado semanal, padaria, restaurantes e delivery, transporte por app, farmácia,
    combustível, lazer;
  - transferências para a própria poupança (favorecido "sou eu"; a poupança fica ignorada no mapa);
  - uma compra estornada (`PIX DEVOLVIDO`, para o estorno pareado);
  - 2 ou 3 extraordinários no período (passagem, conserto, presente);
  - "A classificar": Pix para pessoas sem favorecido e uma ou duas lojas novas; ~10 a 15 no mês
    corrente e 2 a 4 no anterior;
  - pendentes (`PENDING`) nos dois últimos dias.
- CPF e CNPJ com o **dígito verificador errado** de propósito.
- Propriedades (jqwik): para qualquer semente e qualquer `today`, mesma entrada → mesma saída; nenhum
  valor zero; nenhum fato depois de hoje nem antes do início; o saldo de cada retrato = abertura +
  efetivados até a véspera do retrato (a âncora bate, sem divergência na tela Conta); nomes de
  favorecidos não se repetem entre favorecidos; todo documento falha no dígito verificador.

**Fonte de demonstração** (`boot.infra.demo.DemoGateway`, implementa
`sources.application.sync.SourceGateway`)
- Escreve o item, as contas e as transações no formato JSON do Pluggy e as traduz com o
  `sources.infra.pluggy.PluggyTranslator` (instanciado, não bean): o "Como veio do banco" mostra um
  JSON crível, e o tradutor real é exercitado. `zone()` = `PluggyTranslator.ZONE`; `historyStart()` =
  o primeiro dia do 6º mês antes do corrente.
- Dois retratos: o da subida vai até ontem, com os pendentes; o "Sincronizar agora" avança para o
  segundo (o `updatedAt` do item anda): chegam as transações de hoje e os pendentes voltam
  efetivados **com outro id** (a conciliação casa pelo "pendente que sumiu", ADR-0018, item 3). Depois
  disso, sincronizar de novo não muda nada (idempotente). Item desconhecido → `SourceException`
  ("Esta conexão não existe na demonstração").

**Semeadura** (`boot.application.demo.SeedDemoUseCase` + `boot.infra.demo.DemoSeeder`, um
`ApplicationRunner` com `@Profile("demo")`)
- Só roda num banco recém-criado no diretório da demo (sem transação nenhuma); senão, não faz nada.
- Ordem: cria a conexão "demo" (`ConnectionsUseCase.create`) e sincroniza
  (`SyncConnectionUseCase.sync(id, true)`, lote `SYNC`: tudo chega em "A classificar"); depois, num
  lote só com a causa nova **`ChangeCause.DEMO`** ("Dados da demonstração", desfazível), cria as
  categorias (`CreateAccountUseCase`), os favorecidos (`EditPayeesUseCase`) e as regras
  (`EditRulesUseCase`, conferidas com `check` antes, como na migração); o fim do lote reclassifica
  tudo. Por fim, algumas decisões em lotes próprios, para a Atividade e a linha do tempo terem o que
  mostrar: uma classificação manual num mês antigo (`ReviewUseCase`), um extraordinário marcado à mão
  e uma anotação (`EditTransactionUseCase`).
- Os mesmos casos de uso de sempre: nenhum repositório, nenhum `JdbcClient` (regra no ArchUnit).

**Testes**
- `DemoLifeTest` e `DemoLifePropertyTest` (domínio, sem Spring).
- `DemoGatewayTest`: o JSON traduzido pelo `PluggyTranslator` dá os mesmos fatos que o gerador; o
  segundo retrato troca os ids dos pendentes.
- `DemoFlowTest` (perfil `demo`, `Clock` fixo por `@TestConfiguration`, `cofre.demo.dir` num
  `@TempDir`, via HTTP; a varredura de soma zero do `FlowTest` vale aqui também):
  - o Mês corrente e os 6 anteriores com gasto por categoria, entradas e "Sobrou"; a cobertura dos 6
    meses fechados completa (as Tendências calculam média);
  - "A classificar" no mês corrente e no anterior dentro das faixas, e zero nos mais antigos;
  - os Recorrentes com o aluguel, as assinaturas e a academia; o estorno pareado; o reembolso
    abatendo; os extraordinários fora do "dia a dia";
  - a tela Conta conferida (nenhum saldo divergente); o "A fazer" com a revisão;
  - "Sincronizar agora": chegam as de hoje, os pendentes viram efetivados mantendo a classificação;
    uma segunda vez não muda nada;
  - a Atividade com o lote `DEMO`; desfazê-lo devolve as transações a "A classificar", e refazer volta;
  - determinismo: duas subidas no mesmo dia dão o mesmo resumo (contagens e somas por mês).
- ArchUnit: `..demo..` não depende de classes `*Repository`, do `JdbcClient` nem do `JdbcTemplate`.
- O `DemoIsolationProcessTest` da D1 continua verde (agora com dados).

**Docs**
- `README.md` (seção "Demonstração": o que a demo tem, e um roteiro curto do que mostrar: Mês,
  Revisão com os atalhos, a sidebar e "Como veio do banco", Regras com a prévia, Recorrentes,
  Tendências, "Sincronizar agora", Desfazer na Atividade).
- `docs/dominio.md`: a causa `DEMO` na tabela do Histórico e a linha do perfil `demo`.

## Fora do escopo
Rede local e celular (D3); botão "Recomeçar"; `cofre.demo.today` para congelar o dia; cartão de
crédito acompanhado (o Cofre ainda não acompanha cartão: na demo ele aparece ignorado no mapa);
prints novos para o README.

## Checklist
- [x] `DemoLife` + `DemoCatalog` em TDD, com as propriedades jqwik
- [ ] catálogo de nomes revisado pelo usuário (no PR)
- [x] `DemoGateway` com os dois retratos
- [x] `ChangeCause.DEMO`
- [x] `SeedDemoUseCase` + `DemoSeeder`
- [x] `DemoGatewayTest`, `DemoFlowTest`, regra nova no ArchUnit
- [x] `README.md` (roteiro) e `docs/dominio.md`
- [x] handoff e tabela de status de `docs/plan/demo/README.md`

## Critério de pronto
- `mvn clean install` verde, com o `DemoFlowTest` e o `DemoIsolationProcessTest`.
- O atalho "Cofre · Demonstração" sobe a demo em poucos segundos (anotar o tempo da semeadura) já com os 7 meses;
  o roteiro do README funciona de ponta a ponta na janela InPrivate, inclusive "Sincronizar agora" e
  "Desfazer".
- O usuário olhou a demo e o catálogo de nomes e não reconheceu nada da vida real dele.
- CI verde; PR mergeado por squash.

## Handoff

**Feito**
- Domínio (`boot.domain.demo`, TDD): `DemoLife.generate(seed, today)` (contas, fatos, saldos dos dois retratos e o
  cadastro), `DemoCatalog` (nomes inventados, num lugar só), `DemoDocuments` (CPF/CNPJ com o dígito verificador
  errado). `DemoLifeTest` (9) e `DemoLifePropertyTest` (7 propriedades jqwik).
- `DemoGateway` (`boot.infra.demo`) de verdade: JSON no formato do Pluggy traduzido pelo `PluggyTranslator`, dois
  retratos, `advance()`, item desconhecido recusado. `DemoGatewayTest` (11).
- Semeadura: `SeedDemoUseCase` + `DemoCadastro` (`boot.application.demo`, lote `ChangeCause.DEMO`) e `DemoSeeder`
  (`ApplicationRunner` do perfil `demo`); a porta `DemoSource` mantém `application` sem conhecer `infra`.
- `ChangeCause.DEMO` ("Dados da demonstração") no back e no front (tipo, rótulo, spec).
- Testes de fluxo: `DemoFlowTest` (8), `DemoUndoFlowTest` (1) sobre `DemoFlowBase`; ArchUnit: regra nova
  `demoSeedsOnlyThroughUseCases` e ajuste da `demoNeverTouchesRealDataOrPluggy`.
- Docs: `README.md` (o que a demo tem e o roteiro), `docs/operacao.md`, `docs/dominio.md`.

**Critério de pronto, verificado**
- `mvn clean install`: 927 testes, 0 falhas (inclui `DemoFlowTest`, `DemoUndoFlowTest`, `DemoIsolationProcessTest`).
  `npm test` 256 verdes; `node tools/verificar.mjs` limpo; `node --test tools/*.test.mjs` 51 verdes. Mutação: um
  `ConnectionRepository` plantado no `DemoSeeder` deixou a regra nova vermelha (revertido).
- Manual (`java -jar back	argetinancas.jar --spring.profiles.active=demo`): a demo subiu em 4,3 s, **semeada em
  1,6 s** (291 lançamentos, 30 categorias), 15 itens em "A classificar" no mês corrente e `demo: true` no health;
  "Sincronizar agora" funcionou com o relógio real e a segunda vez não mudou nada.
- **Não verificado:** o atalho do Menu Iniciar e a janela InPrivate (precisam do `.exe` do CI, #120) e a leitura da
  demo pelo usuário.
- **Falta (é do usuário, no PR):** revisar o catálogo de nomes (`DemoCatalog`) e olhar a demo: "não reconheci
  nada da minha vida".

**Decisões**
- O `PluggyTranslator` é a única classe do pacote `..pluggy..` que a demo pode usar (só traduz JSON): a regra do
  ArchUnit da D1 passou a excluí-lo pelo nome qualificado.
- As decisões à mão (extraordinário com anotação e um nome) caem em saídas do mês anterior que o cadastro deixou
  em "A classificar", e **não** há revisão manual (`REVIEW`): classificar uma saída numa categoria do lote `DEMO`
  impediria desfazê-lo ("a categoria já tem lançamentos").
- Mês anterior com 2 a 4 em "A classificar" e o corrente com 10 a 15, por construção do gerador, qualquer que seja
  o dia de hoje; no dia 1 as do mês corrente caem em hoje e entram como pendentes.
- Os fatos de hoje sem pendência (`NEW`) chegam só no "Sincronizar agora"; o retrato 2 devolve os pendentes
  efetivados com outro id e a conciliação os casa pelo "pendente que sumiu".
- `ITEM_ID` fica em `DemoSource`, uma constante só.

**Pegadinhas**
- O lote `DEMO` só se desfaz **antes** do "Sincronizar agora": a sincronização classifica as compras novas nas
  categorias dele. Por isso o desfazer tem a classe de teste própria (`DemoUndoFlowTest`) e o roteiro do README
  põe o desfazer antes de sincronizar.
- **Refazer o lote `DEMO` não funciona** (nem o da migração): 409 "A conta N não existe mais". → #131
- O Início mostra, na primeira vista, "chegaram 291 · classifiquei 17 · ficaram para você 274 · faltam 19": o ciclo
  conta o lote `SYNC` e o cadastro entra depois, no lote `DEMO`. É o preço de o lote `DEMO` ser desfazível.
- Semente fixa, mas o consumo do sorteio depende do dia de hoje: a vida é a mesma só dentro do mesmo dia (as
  datas acompanham o calendário de qualquer forma).
- Contexto de teste novo com o perfil `demo` precisa de `cofre.demo.dir` por propriedade de `@SpringBootTest` (o
  `@DynamicPropertySource` chega tarde para o `DemoEnvironment`).

**Revisão (/code-review)**
- 10 achados. Corrigidos: constante `ITEM_ID` duplicada entre semeador e gateway; método `anchorBalance` sem uso no
  código principal (saiu do `DemoLife`; a propriedade o calcula); a exceção da regra do ArchUnit era por nome simples.
- Descartados: semeadura não atômica e meio semeada após falha (o banco é novo a cada subida, a falha derruba a
  subida); `decisions` ignora sem fila de 2 (o gerador garante de 2 a 4); demo de pé além da meia-noite (a demo é de
  um uso só e se recomeça fechando e abrindo); `advance()` com dois campos `volatile` (sem agendador, só o "Sincronizar
  agora" lê); `random` consumido de acordo com o dia (a promessa é "mesmo dia"); dia 1 com pendentes (comportamento
  assumido e documentado); JSON refeito a cada leitura (1,6 s no total, sem efeito sentido).

**Pendências descobertas**
- Refazer o lote `DEMO` e o `MIGRATION` dá 409 → [#131](https://github.com/Arthur-Luciani/financas/issues/131)
- Início da demo com "ficaram para você 274" → descartada (consequência de gravar o cadastro depois da sincronização,
  que é o que torna o lote `DEMO` desfazível)
- Ensaio do atalho e da janela InPrivate com o `.exe` do CI → [#120](https://github.com/Arthur-Luciani/financas/issues/120)
