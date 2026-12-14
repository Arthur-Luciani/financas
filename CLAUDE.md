# CLAUDE.md

Guia para o Claude Code (e humanos) trabalhando neste repositório. Leia inteiro no início de
cada sessão.

## O que é

**Cofre** (repositório e pacotes `financas`): app pessoal, de um usuário, para saber para onde
vai o dinheiro. Spring Boot + Angular num jar, SQLite. Roda instalado no PC como serviço do Windows
(ADR-0025, o primeiro app do padrão **Domus**): `Cofre-Setup-vX.Y.Z.exe` da Release, Java próprio
(`jlink`), porta **7320** só em `127.0.0.1`, dados em `C:\ProgramData\Domus\Cofre\dados`, ícone na
bandeja e o celular pelo `tailscale serve`. O desenvolvimento fica na 8081 com `~/.financas`. O domínio
é um livro em partida dobrada (ADR-0014), com as fontes (Pluggy) separadas do domínio; a reescrita lado
a lado (ADR-0015, fases R0 a R7) terminou no corte da v1.0.0.

O app antigo (v0, PDF do Santander) saiu do repositório na R7. O banco dele
(`~/.financas/financas.db`) fica guardado, e o cadastro já foi migrado (ADR-0022; o
`MigrateFromV0Runner` continua no jar). A lógica dele que serviu de referência está em
`docs/plan/reescrita/referencia-v1.md` (commit `dbd70bd`) e no histórico do Git.

## Onde está cada coisa

| O quê | Onde |
|---|---|
| O que falta fazer (bugs, melhorias, ideias, manutenção) | as issues do GitHub (ADR-0026, ADR-0028) |
| Mapa das docs (o que é vivo, o que é registro) | `docs/README.md` |
| Índice dos planos, com a issue de cada um | `docs/plan/README.md` |
| Como o trabalho anda: issues, rótulos, templates, trabalho grande, planos | `docs/plan/processo.md` |
| Plano de um trabalho grande: escopo, critério de pronto, handoff por etapa | `docs/plan/<nome>.md` (os antigos, em pastas) |
| Decisões de arquitetura (e o porquê), com o status de cada uma | `docs/adr/README.md` |
| O modelo novo | `docs/adr/0014-livro-em-partida-dobrada.md` |
| Estratégia de reescrita, testes e processo | `docs/adr/0015-reescrita-lado-a-lado-testes-e-processo.md`, `docs/adr/0026-issues-como-origem-do-trabalho.md`, `docs/adr/0028-processo-simples.md` |
| A reescrita (R0 a R7), encerrada na v1.0.0 | `docs/plan/reescrita/` |
| Estudo que levou ao modelo | `docs/estudos/redesign/` |
| Lógica do app antigo que foi portada | `docs/plan/reescrita/referencia-v1.md` |
| Prompt padrão das sessões | `docs/plan/prompt-de-sessao.md` |
| O Piloto: trabalho grande anda sozinho, uma etapa por sessão, pelo contrato do plano (ADR-0037 e ADR-0049: o estado em `estado/<N>.json` na branch `piloto`, os comandos `/piloto iniciar` e `/seguir` na issue, o painel do App; o contrato sai da skill `piloto-discovery`, que entende a área antes de decidir, ADR-0051, com o mapa e a prova do `piloto-simulator` e a área quente do `tools/area-quente.mjs`; etapa de tela sem `### Desenho`, o desenho no "Decidido" e os prints do `comprovar-pr`, #517; trabalho grande não anda à mão) | `docs/plan/processo.md` itens 4 e 7, `docs/operacao.md` "O Piloto", `docs/plan/fluxo-autonomo.md` |
| Comprovar PR visual com prints ou GIF da demonstração (qualquer ambiente) | `docs/plan/processo.md` item 8, `tools/comprovar-pr.mjs`, skill `.claude/skills/comprovar-pr/` |
| Jornadas ponta a ponta (Playwright e axe sobre a demonstração, tela contra API) | `docs/plan/processo.md` item 9, `tools/e2e/` |
| O front: o que já existe em `shared/` e no catálogo (`/componentes`), e as fronteiras (dependency-cruiser, ESLint, Stylelint, o lint ao editar) | `front/CLAUDE.md`, `docs/adr/0047-fronteiras-do-front.md` |
| Como o Cofre funciona (domínio e tabelas) | `docs/dominio.md`; a vitrine para gente, `README.md` (inglês) e `README.pt-BR.md` (os dois mudam juntos) |
| Montar, rodar e testar; a demonstração e o roteiro dela; o caminho até a release | `docs/desenvolvimento.md` |
| As rotas da API, uma linha cada (o contrato formal é o `contrato/openapi.json`) | `docs/api.md` |
| Onde o código decide por adivinhação (heurísticas), o que a pessoa vê e a decisão de cada uma | `docs/heuristicas.md` |
| O Cofre instalado: instalar, atualizar, bandeja, portas, pastas, logs, espaço, ensaio; o CI no PC (runner local) | `docs/operacao.md` |
| O Claude Code na nuvem: o hook que instala JDK, Node e Chromium, e como configurar o ambiente | `docs/operacao.md`, "O Claude Code na nuvem"; `tools/nuvem/preparar.sh` |
| Plano do Cofre instalado (I1 a I3) e o padrão Domus | `docs/plan/instalacao/`, `docs/adr/0025-servico-instalador-e-atualizacao.md` |
| Protótipo, diretrizes de tela e vocabulário | artifacts "Cofre — App", "Cofre — Fundamentos" e "Cofre — Celular" (as propostas do celular, #625) no Claude, `docs/adr/0027-navegacao-historia-e-vocabulario.md`; briefs das rodadas antigas em `docs/prototipos/` |

## Arquitetura

```
back/src/main/java/dev/financas/
  ledger/          Livro: contas (inclusive categorias), transações, lançamentos, âncoras
  classification/  favorecidos, regras, Classifier, resolução, revisão, sugestões
  sources/         conexões, registros de origem, conciliação, cliente do Pluggy
  insights/        Mês, Transações, Conta, Tendências, Recorrentes, A fazer
  history/         alterações, antes/depois, desfazer
  boot/            CofreApplication, configuração, banco, backup, SPA, health, acesso, migração do app antigo
    cada contexto: domain/ application/ infra/ web/, com sub-pacotes por agregado
back/src/main/resources/db/cofre/   migrações Flyway (V1…)
front/src/app/                      Angular 22; contrato da API em api/ (gerado do contrato/openapi.json, ADR-0032)
contrato/openapi.json               o contrato da API, gerado do back (teste OpenApiContratoTest)
deploy/                             motor de instalação do Domus (DomusDeploy.psm1, setup.ps1, Pester)
                                    e o manifesto do app (app.json, app.ico): o único lugar que cita o Cofre
installer/                          runtime jlink, pacote da versão, instalador (domus.iss) e bandeja (tray/)
```

Dependências entre contextos: `ledger` não depende de ninguém; `classification` → `ledger`;
`sources` → `ledger`; `insights` → `ledger`, `classification`; todos podem usar `history`;
`boot` monta tudo. O ArchUnit verifica.

## Regras (não negociáveis)

**Domínio**
- Toda classe do domínio com estado implementa `equals` e `hashCode`. Eventos de domínio nascem na entidade e são publicados pelo repositório que grava, dentro da transação (ADR-0045).
- `domain` é Java puro: sem Spring, JDBC, Jackson, sem `infra` nem `web`. Entidades imutáveis
  (mudanças devolvem nova instância), validações no construtor.
- **Toda transação soma zero.** Nenhum caso de uso grava transação desequilibrada; o domínio
  recusa.
- Dinheiro é `BigDecimal` (escala 2) no domínio e `TEXT` decimal no SQLite. Nunca `double`.
- Sinal pela classe da conta (ADR-0014, item 1): ativo e despesa crescem no positivo; passivo,
  receita e patrimônio, no negativo. Sem campo débito/crédito.
- A natureza da operação (gasto, receita, transferência…) é **derivada** das contas, nunca
  guardada.
- Fato (lançamento numa conta acompanhada, vindo da fonte) e decisão (contrapartida, nome,
  anotação, extraordinário) não se misturam: fato só muda por revisão vinda da fonte.
- Toda decisão passa por uma alteração do histórico; mudar decisão fora de uma alteração é erro.
- O domínio não conhece Pluggy, PDF, extrato nem nenhum vocabulário de fonte. A tradução fica em
  `sources`.

**Código e camadas**
- `web` só valida entrada, chama um caso de uso e serializa a saída.
- `application` define os ports (repositórios, relógio, cliente externo); `infra` implementa.
- No front, as fronteiras do ADR-0047 valem como o ArchUnit no back: tela não importa outra tela, o que duas telas
  usam vai para `shared/`, componente de `shared/ui/` entra no catálogo; regra que reprova não se suprime
  (`front/CLAUDE.md`).
- Datas: `LocalDate` para datas de negócio, `Instant` para registro; o `Clock` é injetado.
- Componente de record que a API devolve ou recebe e que pode ser nulo leva `@org.jspecify.annotations.Nullable`
  (ADR-0032): é dele que o contrato e os tipos do front tiram a nulidade. Mudou uma view → `contrato/openapi.json`
  e `schema.d.ts` regenerados no mesmo PR (veja Comandos).
  O `NullableDaApiTest` reprova o build se um record que um controller devolve ou recebe recebe `null` (literal, `?:`, `.orElse(null)` ou variável local que recebeu um deles num `new`) num componente sem `@Nullable`;
  não pega o `null` que chega por parâmetro, campo ou chamada, então a revisão continua olhando as views novas.
  Record de entrada (`@RequestBody`): todo componente não primitivo leva `@Nullable`, porque a desserialização entrega `null` no campo que falta; quem recusa o obrigatório é o controller ou o caso de uso (o mesmo teste confere).
- Mudança de schema = migração Flyway nova em `db/cofre`. Migração publicada não é editada.
- Constantes de domínio (classes de conta, contas de sistema, meios) definidas uma vez.
- Mensagens ao usuário em português do Brasil, com acentuação correta. Código, identificadores e
  comentários seguem o estilo do código ao redor.

**Testes** (ADR-0015, item 3)
- **Domínio em TDD**: o teste vem antes do código. Sem mocks no domínio.
- Invariantes com **jqwik** (soma zero, saldo = soma dos lançamentos, desfazer, idempotência).
- **Fluxos via HTTP** com Spring Boot test e **SQLite dedicado** (banco-modelo copiado por
  teste). Nunca H2. Casos de uso são cobertos pelos fluxos, sem mock de repositório.
- Tradutores do Pluggy com fixtures; nunca chamar o Pluggy de verdade nos testes.
- Regras de arquitetura no ArchUnit; não desligue uma regra para passar, corrija o código.

**Dados pessoais**
- Nada de dado real no repositório. Os dados reais ficam em `C:\ProgramData\Domus\Cofre\dados` (o
  Cofre instalado: banco, `pluggy.properties` e `atualizacao.properties`, o token do GitHub; só o serviço e os
  administradores leem; o `email.properties` dos pedidos do email, com a senha de app do Gmail e as chaves `ollama`, `modelo` e `ligarOllama`, fica ao lado, ADR-0042, ADR-0044 e ADR-0054; a tela Sistema grava os dois arquivos, e os segredos nunca voltam para o navegador); os de desenvolvimento, em `~/.financas/` (o original de antes da instalação
  está em `~/.financas/antes-da-instalacao/`). Credenciais do Pluggy fora do repositório
  (`PLUGGY_CLIENT_ID`/`PLUGGY_CLIENT_SECRET` ou o `pluggy.properties` ao lado do banco, com
  `clientId`, `clientSecret`, `itemId` e `since`, o início do histórico; ADR-0018 e ADR-0021), extratos e respostas gravadas em `amostras/`
  (no `.gitignore`). Fixtures do Pluggy e saídas gravadas do Tailscale são anonimizadas antes do
  commit (`pc.tailnet.ts.net`).
- Teste nenhum chama o Tailscale, o GitHub ou o Windows de verdade: o Pester troca o que fala com
  eles por `Mock`.
- Teste nenhum chama o Gmail: o `FlowTest` desliga o trabalhador dos pedidos do email (`cofre.email.enabled=false`), e os fluxos usam o
  `FakeMailbox`, que devolve emails montados no próprio teste.
- Teste nenhum chama o Ollama: o `FlowTest` aponta o endereço dele para uma porta fechada (`NO_OLLAMA`), e os fluxos usam o
  `FakeOllama` (um `HttpServer` do JDK). Contexto de teste novo fora do `FlowTest` repete essa propriedade.
- Teste nenhum chama a BrasilAPI: o `FlowTest` desliga o agendador do CNPJ e fecha a URL; a única exceção é o
  `BrasilApiConexaoTest` (`@Tag("externo")`), fora do `mvn install` e rodado pelo workflow `brasilapi.yml`.
- Teste nenhum lê as credenciais da máquina nem chama o Pluggy: o `FlowTest` desliga o agendador e
  as credenciais; as Fontes usam o `FakePluggy`. Contexto de teste novo fora do `FlowTest` repete as
  mesmas propriedades (veja o `UndoPropertyTest`).

**Processo** (ADR-0015, item 5, ADR-0026, ADR-0028, ADR-0034 e ADR-0037; detalhes em `docs/plan/processo.md`)
- **Todo trabalho começa numa issue**, com **exatamente um** rótulo de tipo: `bug`, `melhoria`,
  `ideia` ou `manutenção`. Sem rótulo de área, sem sub-issues. O PR fecha a issue (`Closes #N`) ou a
  cita (`Refs #N`).
- Issue é trabalho a fazer agora: conferir ou ensaiar é parte do "Pronto quando" de outra issue, e o
  que só valeria "quando o uso mostrar" não vira issue.
- Antes de implementar, ler a issue **com os comentários**; se houver algo "Em aberto", perguntar ao
  usuário antes de planejar.
- Trabalho grande: uma issue com as etapas num checklist, um PR por etapa (`Refs #N`, o último
  `Closes #N`). Plano em arquivo (`docs/plan/<nome>.md`, com handoff por etapa no PR da etapa) só
  quando precisa de várias sessões.
- No **Piloto** (ADR-0037), cada etapa do plano é um contrato (`Revisar`, `Parar se`, `Pronto quando`;
  formato no `processo.md`, item 4): a sessão segue o contrato e, no que ele não cobre, para e pergunta na
  issue. As etapas entram por PR na branch `entrega/<N>-<nome>` (merge automático pelos portões, salvo
  `Revisar: sim`); a `main` só recebe o PR final, e o merge nela é sempre do usuário.
- Uma branch por tarefa (`feat/`, `fix/`, `docs/`, `refactor/`, `test/`, `chore/`, `perf/`; a de entrega,
  `entrega/`), PR com
  squash merge, título em Conventional Commits em português.
- **CI verde antes do merge.** O repositório não tem proteção de branch: a regra é esta.
- Antes de mudanças transversais, liste tudo o que será afetado e só depois implemente.
- Correção pequena achada no caminho (cabe no PR, não pede decisão, não adianta outra etapa) **entra no
  próprio PR** (ADR-0034); o resto fora do escopo → **issue nova na hora**, não implementar. Na dúvida, é
  issue. No handoff ou no PR, cada pendência termina com o destino (`→ resolvida aqui`, `→ #N`,
  `→ resolvida (onde)` ou `→ descartada (por quê)`). O que ficar para depois do merge vira na hora um PR
  `docs:` à parte.
- Antes do PR, `node tools/verificar.mjs` (o hook do `.claude/settings.json` também roda antes de
  `git push` e de abrir PR; o CI repete). Regra de estrutura nova entra nele, com teste.
- Decisão de arquitetura nova ou mudada → ADR em `docs/adr/`.
- **Heurística nova** (código que adivinha em vez de usar um dado explícito) → ADR e uma linha em `docs/heuristicas.md`;
  a classe leva `Heurística: … (docs/heuristicas.md)` no Javadoc (ADR-0035; o verificador confere).
- `docs/dominio.md` descreve o que existe; só muda quando o código muda.

## Comandos

```powershell
cd back
mvn clean install                                  # front + back, todos os testes
mvn install -Dskip.installnodenpm -Dskip.npm       # só o back
mvn test -Dtest='dev.financas.ledger.**'           # testes de um contexto
mvn test-compile pitest:mutationCoverage -Dskip.installnodenpm -Dskip.npm   # teste de mutação do domínio (PIT, ~5 min); relatório em back/target/pit-reports/index.html
mvn test -Dtest=OpenApiContratoTest -Dcontrato.atualizar=true   # (em back/) reescreve contrato/openapi.json quando uma view da API mudou (ADR-0032)
cd ../front; npm run api:gerar                     # gera src/app/api/schema.d.ts do contrato/openapi.json; os dois vão no PR
npm test                                           # testes do front (Vitest)
npm run lint; npm run format:check                 # ESLint, Stylelint, fronteiras (ADR-0047) e Prettier do front (o mvn install também roda); npm run format reformata
cd ..; Invoke-Pester deploy/tests                  # motor (PowerShell 5.1; como administrador, com os de ACL)
node tools/verificar.mjs                           # docs e processo (ADR-0026): ADRs, links, conflitos, Mermaid
node --test tools/*.test.mjs                       # testes do verificador, do comprovar-pr e dos helpers das jornadas
node tools/comprovar-pr.mjs checar                 # prints/GIF da demo no PR (npm ci --prefix tools antes)
node tools/diagramas.mjs                           # gera os diagramas das docs: modelo, textos e roteiro da animação em tools/diagramas/ → .github/readme/
node tools/e2e/rodar.mjs                           # jornadas ponta a ponta (Playwright + axe) sobre a demo; --sem-build ou --jar usam um jar pronto
```

- JDK 25: o `java` do PATH desta máquina é o 23; o Maven usa o JDK certo via `JAVA_HOME`
  (`C:\Users\Dell\.jdks\temurin-25.0.2`).
- O Error Prone (#173) roda dentro do javac e, no JDK 25, pede os `--add-exports`/`--add-opens` do
  `back/.mvn/jvm.config`, que o Maven acha pela pasta do `pom.xml` (rodando em `back/` ou com
  `-f back/pom.xml`). Compilar pela IDE com o Error Prone pede os
  mesmos flags na VM do compilador. Retorno ignorável de propósito (builders mutáveis do domínio) vai em
  `back/errorprone/retorno-ignoravel.txt`, nunca em anotação no domínio.
- Na nuvem (claude.ai/code), o hook `SessionStart` prepara o JDK, o Node e o Chromium das versões do
  `pom.xml` (`docs/operacao.md`, "O Claude Code na nuvem"); se ele relatar falha, o que depende dela não
  roda na sessão.
- Node: o Maven baixa o dele (`nodeVersion` no `pom.xml`). Rodar o front direto (`npm start`, `npm test`
  em `front/`) pede Node 22.22.3 ou mais novo, que é o mínimo do Angular 22.
- O Cofre instalado: `http://localhost:7320` (serviço `cofre`, ícone na bandeja); instalar,
  atualizar, voltar versão, logs e ensaio paralelo em `docs/operacao.md`.
- Back de dev: `java -jar back\target\financas.jar` (com o `java` do `JAVA_HOME`), porta 8081,
  `~/.financas`, sem mexer no instalado. O front em dev (`npm start`) faz proxy de `/api` para a 8081.
- Montar o instalador: `installer\build-runtime.ps1`, `installer\package.ps1` e
  `installer\build.ps1 -PackageDir build\cofre-vX.Y.Z` (`build\instalador\Cofre-Setup-vX.Y.Z.exe`).
  O CI do PR guarda o `.exe` como artefato por 2 dias; a release o anexa.
- Teste de fluxo: estenda `dev.financas.boot.support.FlowTest` (banco-modelo copiado
  por classe, cliente HTTP em `client()`).
