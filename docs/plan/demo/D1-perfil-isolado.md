# D1 — Perfil `demo` isolado

## Objetivo
Um Cofre que sobe na 8082 com o perfil `demo`, num banco descartável fora de `~/.financas`, e que
**não tem como** abrir o banco real, ler as credenciais do Pluggy, falar com o Pluggy, fazer backup
dos dados reais nem migrar o app antigo. Ainda sem dados fictícios (D2): a demo sobe vazia, com a
faixa "Demonstração". A prova é um teste, não uma promessa.

Decisões no [ADR-0024](../../adr/0024-modo-demonstracao.md), itens 1, 2, 4 e 5. O levantamento dos
pontos que tocam dados reais está no [README](README.md), seção 1.

## Escopo

**Configuração**
- `back/src/main/resources/cofre-demo.yml` (carregado pelo perfil `demo`, porque o
  `spring.config.name` é `cofre`): `server.port: 8082`, `server.address: 127.0.0.1`,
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
  `~/.financas` ou contiver um `cofre.db`.
- Limpeza: ao subir, apaga do diretório da demo só os arquivos `cofre-demo-*.db`, `-wal`, `-shm` e a
  pasta `backups/` de dentro dele (nunca recursivo fora disso). Um banco novo por subida evita brigar
  com o arquivo travado de uma demo anterior no Windows.
- Guarda na abertura do banco: no perfil `demo`, o caminho que chega ao `DataSourceConfig` tem de
  estar dentro de `cofre.demo.dir` e fora de `~/.financas` (senão, falha a subida). Segunda camada,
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
- `demo-cofre.bat` na raiz: `setlocal`, `set PLUGGY_CLIENT_ID=`, `set PLUGGY_CLIENT_SECRET=`,
  `set COFRE_DATA_DBPATH=`; confere o JDK, o jar e a porta 8082; sobe o jar com
  `--spring.profiles.active=demo`; espera o `/api/health`; abre
  `msedge --inprivate http://localhost:8082/` (se o Edge não existir, o navegador padrão, com o aviso
  de abrir numa janela anônima). UTF-8 com `chcp 65001`, como os outros `.bat`.
- `front/proxy.demo.conf.json` (`/api` → 8082) e `npm run start:demo`, para mexer no front contra a
  demo.

**Testes**
- `DemoIsolationProcessTest` (o principal): sobe o `CofreApplication` num **processo filho** (o
  `java` do `java.home`, o `java.class.path` do próprio teste) com `--spring.profiles.active=demo`, uma
  porta livre e:
  - `-Duser.home=<home falso>` com sentinelas: `.financas/cofre.db`, `.financas/financas.db` e
    `.financas/pluggy.properties` (credenciais-sentinela e um `itemId`);
  - variáveis de ambiente `PLUGGY_CLIENT_ID`/`PLUGGY_CLIENT_SECRET` (sentinelas),
    `COFRE_DATA_DBPATH` apontando para o `cofre.db` sentinela e `COFRE_PLUGGY_BASEURL` apontando para
    uma **armadilha HTTP** (um `HttpServer` do JDK que só registra os pedidos);
  - `cofre.demo.dir` num diretório temporário.

  Espera o `/api/health` com `demo: true`, chama `GET /api/connections` e
  `POST /api/connections/{id}/sync` se houver conexão, encerra o processo e confere: os sentinelas
  com o mesmo conteúdo (hash) e a mesma data de modificação; nenhum arquivo novo no home falso
  (a árvore antes e depois); a armadilha sem nenhum pedido; o banco da demo dentro do diretório
  temporário.
- `DemoProfileTest` (no mesmo JVM, mais rápido): o contexto do perfil `demo` não tem `PluggySettings`,
  `PluggyGateway`, `PluggyClient`, `SyncScheduler` nem `MigrateFromV0Runner`; o `SourceGateway` é o
  `DemoGateway`; o `cofre.data.db-path` efetivo está no diretório da demo mesmo com
  `cofre.data.db-path` passado nas propriedades do teste.
- `DemoEnvironmentTest` (unidade): a recusa com `cofre.migration.v0-db`, com o diretório no `user.home`
  ou dentro de `~/.financas`; a limpeza só dos arquivos da demo (um arquivo estranho no diretório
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
- `README.md`: seção "Demonstração" (como subir, o que é isolado, como mostrar com segurança:
  janela InPrivate, compartilhar a janela, não a tela; não mostrar o console do Cofre real).
- `docs/dominio.md`: uma linha sobre o perfil `demo` em "Aplicação" (porque o código muda).
- `docs/plan/README.md`: uma linha apontando para `docs/plan/demo/`.
- ADR-0024 → "Aceito", com o que a sessão mudar.

## Fora do escopo
Dados fictícios e semeadura (D2); rede local e celular (D3); botão "Recomeçar"; hospedar; mexer no
`server.address` do Cofre real (`fix` à parte).

## Checklist
- [ ] `cofre-demo.yml` + `DemoEnvironment` (propriedades forçadas, recusas, limpeza)
- [ ] guarda do caminho no `DataSourceConfig` no perfil `demo`
- [ ] `cofre.pluggy.enabled` no `PluggyConfig` e no `SyncScheduler`
- [ ] `DemoGateway` mínimo
- [ ] `demo` no `/api/health`; faixa, título e cor no front
- [ ] `demo-cofre.bat` (limpa as variáveis, InPrivate) + `proxy.demo.conf.json`
- [ ] `DemoIsolationProcessTest`, `DemoProfileTest`, `DemoEnvironmentTest`, Vitest
- [ ] regras novas no ArchUnit (conferidas no vermelho com uma classe plantada)
- [ ] README, `docs/dominio.md`, linha no `docs/plan/README.md`, ADR-0024 aceito
- [ ] handoff e tabela de status de `docs/plan/demo/README.md`

## Critério de pronto
- `mvn clean install` verde, com o `DemoIsolationProcessTest` provando que nada fora do diretório da
  demo é tocado e que nenhum pedido sai para o "Pluggy".
- Com o Cofre real aberto na 8081, o `demo-cofre.bat` sobe a demo na 8082, abre a janela InPrivate e
  mostra o Cofre vazio com a faixa "Demonstração"; o Cofre real segue funcionando, e o
  `~/.financas/` não ganhou nem mudou nenhum arquivo (conferir pela data de modificação, sem abrir
  os bancos).
- Fechar e abrir a demo de novo: banco novo, o anterior apagado.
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
