---
fase: D1
issue: 30
pr: 121
status: concluida
depende: [I2]
---

# D1 — Perfil `demo` isolado

## Objetivo
Um Cofre que sobe na 7321 com o perfil `demo`, num banco descartável fora de `~/.financas` e de
`C:\ProgramData\Domus` (onde ficam os dados do Cofre instalado), e que
**não tem como** abrir o banco real, ler as credenciais do Pluggy, falar com o Pluggy, fazer backup
dos dados reais nem migrar o app antigo. Ainda sem dados fictícios (D2): a demo sobe vazia, com a
faixa "Demonstração". A prova é um teste, não uma promessa.

Decisões no [ADR-0024](../../adr/0024-modo-demonstracao.md), itens 1, 2, 4 e 5. O levantamento dos
pontos que tocam dados reais está no [README](README.md), seção 1.

Pré-requisito: a I2 do [plano de instalação](../instalacao/README.md) (o Cofre instalado, o
instalador e o `app.json`), porque a demo é aberta por um atalho que o instalador cria.

## Escopo

**Configuração**
- `back/src/main/resources/cofre-demo.yml` (carregado pelo perfil `demo`, porque o
  `spring.config.name` é `cofre`): `server.port: 7321`, `server.address: 127.0.0.1`,
  `cofre.demo.dir: ${java.io.tmpdir}/cofre-demo`, `cofre.pluggy.enabled: false`,
  `cofre.pluggy.sync.enabled: false`, `cofre.pluggy.client-id`/`client-secret` vazios,
  `cofre.pluggy.credentials-file` dentro do diretório da demo (que não existe),
  `cofre.pluggy.base-url: http://127.0.0.1:9` (fechado), `spring.application.name: cofre-demo`.
- `boot.infra.demo.DemoEnvironment` (`EnvironmentPostProcessor`, registrado em
  `META-INF/spring/org.springframework.boot.env.EnvironmentPostProcessor.imports`): só com o perfil
  `demo` ativo, põe uma `PropertySource` **à frente de todas** (acima das variáveis de ambiente e da
  linha de comando) com as propriedades de segurança acima e `cofre.data.db-path` =
  `<cofre.demo.dir>/cofre-demo-<instante>.db`. Recusa subir (mensagem em português) se
  `cofre.migration.v0-db` estiver definida, ou se `cofre.demo.dir` for o `user.home`, estiver dentro de
  uma **pasta protegida** ou contiver um `cofre.db`. As pastas protegidas são `~/.financas` e
  `%ProgramData%\Domus` (lida da variável `ProgramData`; `cofre.demo.protected-dirs` acrescenta
  outras), para cobrir o Cofre instalado e qualquer app do Domus.
- Limpeza: ao subir, apaga do diretório da demo só os arquivos `cofre-demo-*.db`, `-wal`, `-shm` e a
  pasta `backups/` de dentro dele (nunca recursivo fora disso). Um banco novo por subida evita brigar
  com o arquivo travado de uma demo anterior no Windows.
- Guarda na abertura do banco: no perfil `demo`, o caminho que chega ao `DataSourceConfig` tem de
  estar dentro de `cofre.demo.dir` e fora das pastas protegidas (senão, falha a subida). Segunda camada,
  caso o `DemoEnvironment` seja contornado.

**Fontes sem Pluggy**
- `sources.infra.pluggy.PluggyConfig` e `SyncScheduler` com `@ConditionalOnProperty(prefix =
  "cofre.pluggy", name = "enabled", havingValue = "true", matchIfMissing = true)`. As Fontes não
  conhecem o perfil, só a propriedade. `cofre.pluggy.enabled` documentada no `cofre.yml`.
- Sem o `PluggyGateway`, o `SyncConnectionUseCase` e o `ConnectionsUseCase` precisam de um
  `SourceGateway`: nesta fase, um `boot.infra.demo.DemoGateway` mínimo (`@Profile("demo")`), sem
  conexão nenhuma (`configured()` = `true`, item "demo" vazio). A D2 o enche.

**Aplicação e front**
- `SystemStatus.demo()` (o `SpringSystemStatus` lê o perfil ativo) e `demo` no `GET /api/health`
  (`{status, version, db, demo}`).
- Front: um `AppMode` (lê `/api/health` na subida) e, com `demo: true`, a faixa fixa
  "Demonstração: dados fictícios" no topo da casca (`app.html`), o título da aba "Cofre ·
  Demonstração" e outra cor no cadeado do logo. No Cofre real, nada muda.
- **`deploy/demo.ps1`** (no lugar do `demo-cofre.bat`): roda **como o usuário**, nunca como o
  serviço; tira `PLUGGY_CLIENT_ID`, `PLUGGY_CLIENT_SECRET` e `COFRE_DATA_DBPATH` do ambiente do processo
  filho; usa o `java.exe` do runtime da versão no ar (lida do registro do Domus,
  `ProgramData\Domus\apps\cofre.json`) ou, com `-Jar <caminho>`, o jar de `back/target` e o `java`
  do PATH (desenvolvimento); confere que a 7321 está livre (senão, diz quem a usa); sobe com
  `--spring.profiles.active=demo` numa janela minimizada; espera o `/api/health` com `demo: true`;
  abre `msedge --inprivate http://localhost:7321/` (sem o Edge, o navegador padrão, com o aviso de abrir
  numa janela anônima). Fechar a janela da demo encerra o processo.
- **Atalho do instalador**: o `deploy/app.json` do Cofre ganha um atalho extra "Cofre · Demonstração"
  (Menu Iniciar e item na bandeja) que roda o `demo.ps1` do pacote. O motor do Domus só sabe criar
  atalhos do manifesto; não sabe o que é uma demo. A porta 7321 entra no manifesto como `portasExtras`
  (o instalador confere que está livre e não a publica no `tailscale serve`).
- `front/proxy.demo.conf.json` (`/api` → 7321) e `npm run start:demo`, para mexer no front contra a
  demo.

**Testes**
- `DemoIsolationProcessTest` (o principal): sobe o `CofreApplication` num **processo filho** (o
  `java` do `java.home`, o `java.class.path` do próprio teste) com `--spring.profiles.active=demo`, uma
  porta livre e:
  - `-Duser.home=<home falso>` com sentinelas: `.financas/cofre.db`, `.financas/financas.db` e
    `.financas/pluggy.properties` (credenciais-sentinela e um `itemId`);
  - a variável `ProgramData` apontando para um **`ProgramData` falso** com as sentinelas do Cofre
    instalado: `Domus/Cofre/dados/cofre.db`, `Domus/Cofre/dados/pluggy.properties`,
    `Domus/Cofre/dados/atualizacao.properties` (um token-sentinela) e `Domus/apps/cofre.json`;
  - variáveis de ambiente `PLUGGY_CLIENT_ID`/`PLUGGY_CLIENT_SECRET` (sentinelas),
    `COFRE_DATA_DBPATH` apontando para o `cofre.db` sentinela e `COFRE_PLUGGY_BASEURL` apontando para
    uma **armadilha HTTP** (um `HttpServer` do JDK que só registra os pedidos);
  - `cofre.demo.dir` num diretório temporário.

  Espera o `/api/health` com `demo: true`, chama `GET /api/connections` e
  `POST /api/connections/{id}/sync` se houver conexão, encerra o processo e confere: os sentinelas
  com o mesmo conteúdo (hash) e a mesma data de modificação; nenhum arquivo novo no home falso nem no
  `ProgramData` falso (as árvores antes e depois); a armadilha sem nenhum pedido; o banco da demo dentro do diretório
  temporário.
- `DemoProfileTest` (no mesmo JVM, mais rápido): o contexto do perfil `demo` não tem `PluggySettings`,
  `PluggyGateway`, `PluggyClient`, `SyncScheduler` nem `MigrateFromV0Runner`; o `SourceGateway` é o
  `DemoGateway`; o `cofre.data.db-path` efetivo está no diretório da demo mesmo com
  `cofre.data.db-path` passado nas propriedades do teste.
- `DemoEnvironmentTest` (unidade): a recusa com `cofre.migration.v0-db`, com o diretório no `user.home`,
  dentro de `~/.financas` ou dentro de `%ProgramData%\Domus`; a limpeza só dos arquivos da demo (um arquivo estranho no diretório
  fica).
- Fluxo do health: `demo` falso no `FlowTest` de sempre (o Cofre real não muda).
- Front (Vitest): a faixa e o título aparecem só com `demo: true`.
- ArchUnit (`ArchitectureTest`):
  - só `CofreDataProperties`, `PluggyProperties` e `boot.infra.demo..` chamam `System.getProperty` e
    `System.getenv` (os pontos que leem a máquina ficam enumerados; um novo precisa passar por aqui);
  - nada em `..demo..` depende de `PluggySettings`, `PluggyClient`, `PluggyGateway`, `..migration..`
    nem `DatabaseBackup`.
- O `FlowTest` passa a pôr também `cofre.pluggy.enabled=true` (explícito) e os testes das Fontes
  continuam com o `FakePluggy`.

**Docs**
- `README.md` e `docs/operacao.md`: seção "Demonstração" (o atalho, o `demo.ps1 -Jar` no
  desenvolvimento, o que é isolado, como mostrar com segurança: janela InPrivate, compartilhar a janela,
  não a tela).
- `docs/dominio.md`: uma linha sobre o perfil `demo` em "Aplicação" (porque o código muda).
- `docs/plan/README.md`: a linha do plano já existe (reorganização das docs, #45); atualizar o status.
- ADR-0024 → "Aceito", com o que a sessão mudar.

## Fora do escopo
Dados fictícios e semeadura (D2); rede local e celular (D3); botão "Recomeçar"; hospedar; o
`server.address` do Cofre real (feito na I1 do plano de instalação).

## Checklist
- [x] `cofre-demo.yml` + `DemoEnvironment` (propriedades forçadas, recusas, limpeza)
- [x] guarda do caminho no `DataSourceConfig` no perfil `demo`
- [x] `cofre.pluggy.enabled` no `PluggyConfig` e no `SyncScheduler`
- [x] `DemoGateway` mínimo
- [x] `demo` no `/api/health`; faixa, título e cor no front
- [x] `deploy/demo.ps1` (limpa as variáveis, runtime instalado ou `-Jar`, InPrivate) + atalho no `app.json` + `proxy.demo.conf.json`
- [x] `DemoIsolationProcessTest`, `DemoProfileTest`, `DemoEnvironmentTest`, Vitest
- [x] regras novas no ArchUnit (conferidas no vermelho com uma classe plantada)
- [x] README, `docs/dominio.md`, status do plano no `docs/plan/README.md`, ADR-0024 aceito
- [x] handoff e tabela de status de `docs/plan/demo/README.md`

## Critério de pronto
- `mvn clean install` verde, com o `DemoIsolationProcessTest` provando que nada fora do diretório da
  demo é tocado e que nenhum pedido sai para o "Pluggy".
- Com o Cofre instalado no ar (7320), o atalho "Cofre · Demonstração" sobe a demo na 7321, abre a
  janela InPrivate e mostra o Cofre vazio com a faixa "Demonstração"; o Cofre real segue funcionando, e
  nem `C:\ProgramData\Domus\` nem `~/.financas/` ganharam ou mudaram algum arquivo (conferir pela data de modificação, sem abrir
  os bancos).
- Fechar e abrir a demo de novo: banco novo, o anterior apagado.
- CI verde; PR mergeado por squash.

## Handoff

**Feito**
- Back: `DemoEnvironment` (`EnvironmentPostProcessor` no `spring.factories`, à frente de tudo), `DemoFolders`,
  `DemoDatabaseGuard` (chamada pelo `DataSourceConfig` no perfil `demo`), `DemoGateway` mínimo,
  `cofre-demo.yml` (7321, `127.0.0.1`, `cofre.demo.dir`), `cofre.pluggy.enabled` em `PluggyConfig` e
  `SyncScheduler`, `SystemStatus.demo()` e `demo` no `GET /api/health`.
- Front: `AppMode` (lê o health), faixa "Demonstração: dados fictícios", título da aba e cadeado em outra cor;
  `proxy.demo.conf.json` e `npm run start:demo` (porta 4201).
- Deploy: `deploy/demo.ps1`; `portasExtras` e `atalhosExtras` no manifesto e no motor (validação, `atalhos` no
  registro, `AppShortcutName`/`AppShortcutScript` nos defines); atalho do Menu Iniciar no `domus.iss`; itens
  extras na bandeja (`DomusTray.cs`); `app.json` do Cofre com a 7321 e o atalho "Demonstração".
- Testes: `DemoEnvironmentTest` (11), `DemoDatabaseGuardTest` (4), `DemoProfileTest` (4),
  `DemoIsolationProcessTest`, `demo` no `HealthFlowTest`, 2 regras no ArchUnit, 3 specs de front, 6 de Pester.
- Docs: README, `docs/operacao.md` (seção Demonstração), `docs/dominio.md`, ADR-0024 aceito.

**Critério de pronto, verificado**
- `mvn clean install`: 888 testes, 0 falhas (inclui o `DemoIsolationProcessTest`). Mutação: sem as
  propriedades forçadas, o teste de processo fica vermelho. As duas regras do ArchUnit ficaram vermelhas com
  classes plantadas (removidas).
- `npm test` 256 verdes; `Invoke-Pester deploy/tests` 152 verdes; `node tools/verificar.mjs` limpo; a bandeja
  compila com o `csc`.
- Manual: `deploy\demo.ps1 -Jar back\target\financas.jar` com o serviço `cofre` no ar: a demo respondeu na
  7321 com `{"demo":true}`, criou só `%TEMP%\cofre-demo\cofre-demo-<instante>.db`, e nenhum arquivo de
  `C:\ProgramData\Domus` nem de `~/.financas` mudou de data.
- **Não verificado nesta máquina:** o atalho do instalador e o item da bandeja (precisam de um `.exe`
  montado e instalado; o Inno não foi compilado aqui, só o CI o faz), a janela InPrivate do Edge e "fechar e
  abrir de novo = banco novo" pelo atalho. Ensaiar com o `.exe` do artefato do CI.

**Decisões**
- Registro do post-processor em `spring.factories` (o plano dizia `.imports`; o Boot 4 e o repositório usam o
  `spring.factories`).
- Também forçados na demo: atualização pelo app e backup diário desligados; token e estado em pastas da demo.
- Recusa também se uma pasta protegida estiver dentro da pasta da demo (o `user.home` inteiro, o `ProgramData`).
- O instalador não confere a 7321 livre (uma demo aberta travaria a atualização); o `demo.ps1` confere ao abrir.
  `portasExtras` só é validada (faixa, sem repetir as outras portas).
- A regra de ArchUnit de leitura da máquina inclui o `SchtasksUpdateLauncher` (só `native.encoding`).
- Detalhes no ADR-0024, "Ajustes da D1".

**Pegadinhas**
- O `DataSourceConfig.dataSource` ganhou o parâmetro `Environment`; testes que o chamam à mão passam um `MockEnvironment`.
- Contexto de teste fora do `FlowTest` que use as Fontes precisa de `cofre.pluggy.enabled=true` (o padrão já é `true`).
- Em ensaio paralelo do instalador, o atalho "Cofre · Demonstração" teria o mesmo nome do real e leria o
  registro do Cofre real; sem tratamento por ora.
- No `surefire`, o classpath do filho do teste vem de `surefire.test.class.path`.

**Revisão (/code-review)**
- 9 achados. Corrigidos: a lista `atalhos` de um item só virava objeto no registro e a bandeja não mostraria o
  item (agora `, @(...)`, com teste que confere o JSON); o título da aba da demo era sobrescrito pela
  `TitleStrategy` na primeira navegação (agora ela sabe do `AppMode`); `Wait-DemoHealth` só tratava
  `WebException`; `-DemoDir` com barra final quebrava a linha de comando.
- Descartados: duas demos na mesma `cofre.demo.dir` (a limpeza não apaga arquivo preso e a demo é de um uso só);
  acúmulo de bancos com arquivo preso (a próxima subida limpa); perfil ativado por `spring.profiles.include`
  tardio (a demo só é aberta por `--spring.profiles.active`, e a guarda do banco vale de qualquer jeito);
  nome do atalho com `·` no Inno (o `.iss` tem BOM); `DemoGateway` com `configured()` verdadeiro (a D2 o enche;
  na D1 a tela de Fontes não tem conexão).

**Pendências descobertas**
- Ensaio do atalho do Menu Iniciar e do item da bandeja da demo num instalador real → [#120](https://github.com/Arthur-Luciani/financas/issues/120)
