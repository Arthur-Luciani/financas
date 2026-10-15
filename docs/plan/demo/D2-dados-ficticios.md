---
fase: D2
issue: 31
status: nao-iniciada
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
- [ ] `DemoLife` + `DemoCatalog` em TDD, com as propriedades jqwik
- [ ] catálogo de nomes revisado pelo usuário (no PR)
- [ ] `DemoGateway` com os dois retratos
- [ ] `ChangeCause.DEMO`
- [ ] `SeedDemoUseCase` + `DemoSeeder`
- [ ] `DemoGatewayTest`, `DemoFlowTest`, regra nova no ArchUnit
- [ ] `README.md` (roteiro) e `docs/dominio.md`
- [ ] handoff e tabela de status de `docs/plan/demo/README.md`

## Critério de pronto
- `mvn clean install` verde, com o `DemoFlowTest` e o `DemoIsolationProcessTest`.
- O atalho "Cofre · Demonstração" sobe a demo em poucos segundos (anotar o tempo da semeadura) já com os 7 meses;
  o roteiro do README funciona de ponta a ponta na janela InPrivate, inclusive "Sincronizar agora" e
  "Desfazer".
- O usuário olhou a demo e o catálogo de nomes e não reconheceu nada da vida real dele.
- CI verde; PR mergeado por squash.

## Handoff

**Feito**
- 

**Critério de pronto, verificado**
- 

**Decisões**
- 

**Pegadinhas**
- 

**Revisão (/code-review)**
- 

**Pendências descobertas**
- 
