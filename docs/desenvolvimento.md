# Desenvolvimento

Como montar, rodar e testar o Cofre na sua máquina, e como o trabalho anda até a release. As regras de
código e de testes estão no [`CLAUDE.md`](../CLAUDE.md); o Cofre instalado (serviço, instalador,
bandeja, CI no PC), em [`operacao.md`](operacao.md).

## Estrutura

```
financas/
├── back/     # Spring Boot (Java 25), um pacote por contexto (ledger, classification, sources,
│             # insights, history, boot), cada um com domain / application / infra / web
├── front/    # Angular 22; o contrato da API em src/app/api/
├── deploy/   # motor de instalação do Domus (PowerShell) e o manifesto do app (app.json)
├── installer/  # runtime jlink, pacote da versão, instalador Inno Setup e a bandeja
├── docs/     # mapa em docs/README.md: dominio.md, operacao.md, adr/, plan/, estudos/, prototipos/
└── amostras/ # dados reais (no .gitignore, nunca commitar)
```

## Ambiente

- **JDK 25.** Se o `java` do PATH for outro, aponte o `JAVA_HOME` para o 25: o `mvn` usa o dele (os
  caminhos desta máquina estão no `CLAUDE.md`). Na nuvem (claude.ai/code), o hook `SessionStart` instala
  o JDK, o Node e o Chromium (`operacao.md`, "O Claude Code na nuvem").
- Maven. Node e npm são baixados pelo próprio build (`frontend-maven-plugin`).
- Credenciais do Pluggy fora do repositório: `PLUGGY_CLIENT_ID` e `PLUGGY_CLIENT_SECRET`, ou
  `~/.financas/pluggy.properties` com `clientId`, `clientSecret`, `itemId` e `since` (o início do
  histórico, `yyyy-MM-dd`). No Cofre instalado, o arquivo fica em `C:\ProgramData\Domus\Cofre\dados`.
  No Cofre instalado também se configura pela seção Configuração da tela Sistema (Pluggy, Gmail dos pedidos e modelo local;
  [`operacao.md`](operacao.md), "Os pedidos do email").

```powershell
cd back
mvn clean install                                   # builda front + back e roda os testes
mvn install -Dskip.installnodenpm -Dskip.npm        # só o back (mais rápido)
& "$env:JAVA_HOME\bin\java" --enable-native-access=ALL-UNNAMED -jar target\financas.jar   # http://localhost:8081
```

O back de desenvolvimento fica na **8081**, com o banco em `%USERPROFILE%\.financas\cofre.db`: não
divide porta nem banco com o Cofre instalado (7320), e o `mvn clean install` roda com ele no ar. Para
usar outro arquivo: `-Dcofre.data.db-path=...` ou `COFRE_DATA_DBPATH`.

Antes de cada migração do banco, o app faz um backup em `backups\` ao lado do banco (guarda os 5 mais
recentes, prefixo `cofre-`). Com o app ligado, copiar só o `cofre.db` não é backup: o que está no
`-wal` fica de fora.

## Migração do app antigo (feita)

O app antigo (v0, PDF do Santander) saiu na v1.0.0, e o cadastro dele já foi migrado (ADR-0022). O
código da migração ficou no jar: com o Cofre fechado, `java -jar financas.jar
--spring.main.web-application-type=none --cofre.pluggy.sync.enabled=false
--cofre.migration.v0-db=<financas.db>` faz o backup do `cofre.db`, migra numa alteração só (desfazível no
Histórico, em Sistema) e grava o relatório em `migracao-v0-<data>.txt`, ao lado do banco.

## Front em modo dev

```powershell
cd front
npm install
npm start          # http://localhost:4200, com proxy de /api para :8081
```

## Demonstração

Para mostrar o Cofre sem mostrar os seus dados (ADR-0024): o mesmo jar no perfil `demo`, na porta
**7321**, com um banco descartável fora de `~/.financas` e de `C:\ProgramData\Domus`, sem o Pluggy e sem
as credenciais. Com o Cofre instalado, abra o atalho **Cofre · Demonstração** do Menu Iniciar (ou o item
da bandeja); no desenvolvimento:

```powershell
.\deploy\demo.ps1 -Jar back\target\financas.jar     # http://localhost:7321, em janela InPrivate do Edge
cd front; npm run start:demo                         # o front em dev contra a demo (4201, proxy para a 7321)
```

A demo sobe já com sete meses de uma pessoa inventada (Marina, no "Banco Aurora"): seis meses fechados mais o
corrente, com salário, aluguel, contas, assinaturas, mercado, restaurantes, transporte, uma compra estornada, um
reembolso de amigo, extraordinários, regras, favorecidos e saídas em "A classificar" para a Revisão. Os nomes
(pessoa, banco, lojas, empresas) são todos inventados e os CPF e CNPJ têm o dígito verificador errado de
propósito. Tudo é calculado a partir de hoje (as datas acompanham o calendário) e passa pelo caminho de verdade:
a fonte de demonstração entrega o JSON no formato do Pluggy, a sincronização concilia, o cadastro entra numa alteração
"Dados da demonstração" e a classificação roda ao fim dele. Cada subida cria um banco novo; para recomeçar,
feche e abra de novo.

Um roteiro curto para mostrar (nesta ordem, porque o passo 8 só funciona antes do 7):

1. **Mês**: o gasto por categoria, o que entrou e "Sobrou"; troque de mês para ver os seis fechados.
2. **Revisão**: as saídas em "A classificar" do mês (algumas já com palpite "de nome parecido": Mercado Lua Nova, Padaria Pão Quente, Farmácia Bom Preço, Posto Horizonte); classifique uma "Só esta" e veja, na outra do mesmo favorecido, o palpite com o motivo; o "Ao escolher" diz quantas iguais saem junto (deste e de outros meses); classifique uma com "Sempre para" e veja-as passarem para "Revisadas", com o como; clique numa revisada, troque a categoria e veja o "Ao salvar" antes de salvar.
3. **A sidebar e "Como veio do banco"**: abra uma transação para ver o JSON, o meio e a contraparte.
4. **Regras** e **Favorecidos**: a prévia de uma regra antes de salvar.
5. **Recorrentes**: o aluguel, as assinaturas e a academia.
6. **Tendências**: a média dos seis meses fechados por categoria.
7. **Atividade**: a alteração "Dados da demonstração" e as edições. Desfazer a alteração devolve tudo a "A classificar"
   (não dá para refazer por enquanto, #131; recomece fechando e abrindo a demo).
8. **Fontes → Sincronizar agora**: chegam as compras de hoje e os pendentes de ontem e de hoje voltam
   efetivados, com a classificação que já tinham. Depois disso a alteração da demonstração não se desfaz mais (as
   categorias já têm lançamentos que a sincronização classificou), e sincronizar de novo não muda nada.

Ao mostrar a alguém, compartilhe **a janela** da demo, não a tela (o Cofre real pode estar aberto ao lado).

## Testes

- **Domínio** em TDD, sem Spring nem mocks; invariantes com **jqwik** (`@Property`): toda
  transação soma zero, saldo = soma dos lançamentos, desfazer volta ao estado anterior,
  reaplicar regras é idempotente.
- **Fluxos via HTTP**: estenda `boot.support.FlowTest`. Cada classe sobe o `CofreApplication` numa
  porta aleatória, com uma cópia do banco-modelo (migrado uma vez por execução a partir de
  `db/cofre`, em `TemplateDatabase`). SQLite de verdade, nunca H2. Depois de cada teste, o banco é
  varrido atrás de transação que não soma zero.
- **Fontes**: o tradutor do Pluggy com fixtures (`src/test/resources/pluggy`) e o `FakePluggy`; nenhum
  teste lê as credenciais da máquina nem chama o Pluggy.
- **Migração do app antigo**: o `src/test/resources/v0/financas-v0.db` (o schema das migrações do
  app antigo) com os dados fictícios do `financas-v0-dados.sql`.
- **Arquitetura**: `ArchitectureTest` (ArchUnit) com as regras do ADR-0015, item 4.
- **Front** (Vitest, `npm test` em `front/`): funções puras e componentes com lógica.
- `mvn install` roda os dois lados; `-DskipTests` pula os dois (`-Dskip.npm` pula a instalação e o
  build do front, mas não os testes dele).

```powershell
cd back
mvn test -Dskip.installnodenpm -Dskip.npm -Dtest='dev.financas.ledger.**'   # testes de um contexto
```

### Sensores do banco

Testes que apontam o acesso ao banco que não escala ([ADR-0052](adr/0052-sensores-do-acesso-ao-banco.md)). Roda o
de **leitura completa** (`FullReadSensorTest`, ArchUnit): nenhuma classe chama o método de um repositório (interface `…Repository`
em `..application..`) sem parâmetro que devolve uma coleção de entidades do domínio (as com `id()`), o `findAll` ou
qualquer outro nome; o agregado calculado no banco (`GROUP BY`) e o que não é do banco não entram, e a lista de
exceções é vazia (nenhuma leitura completa é legítima, #558). A chamada de dentro do próprio port ou das classes que o
implementam não conta. E o de **comando repetido**, sobre o observador JDBC que o `FlowTest`
liga (`SensorsConfig`): cada requisição HTTP e cada execução nos executores dos eventos é uma unidade de trabalho, e a
mesma leitura (`SELECT` ou `WITH`, pelo SQL normalizado) mais de uma vez na unidade, entre duas gravações da tabela
dela, é achado: releitura (os mesmos parâmetros, venha de onde vier) ou N+1 (outros parâmetros, saindo do mesmo ponto do
código do Cofre, a mesma pilha, como num laço; ADR-0052, emendas da #565). E o do **plano**, sobre o mesmo observador: cada comando que lê uma tabela
(`SELECT`, `WITH`, `UPDATE`, `DELETE`, `INSERT … SELECT`) ganha o `EXPLAIN QUERY PLAN` na conexão de verdade, uma vez
por SQL normalizado na execução, e a linha `SCAN <tabela>` numa tabela que cresce com o histórico é achado (a leitura
sem filtro ou o filtro sem índice; o apelido do SQL volta à tabela). As tabelas estão classificadas em
`DatabaseTables` (cresce com o histórico ou é cadastro, com o motivo), e a tabela nova sem classificação reprova o
build (`DatabaseTablesTest`, em qualquer modo). O que roda fora de uma unidade (o Flyway, a semente, as conferências do
próprio `FlowTest`) não é observado. E os de **escala**, comandos e linhas por rota (`ScaleSensor`): o `ScaleFlowTest`
sincroniza só um mês pelo `FakePluggy` (o mês modelo do `HistoryGenerator`, as transações efetivadas de setembro das
fixtures) e o `ScaleManyFlowTest`, o mesmo mês com os onze anteriores, num banco seu; as rotas quentes pedem o mesmo
mês nos dois (e as gravações quentes, a revisão de uma pendente, a correção da transação e o desfazer dela, gravam
nos dois; o `POST /api/rules` e a sincronização ficam fora, porque gravam mais com mais histórico por definição, e
o sensor de comando repetido os protege), e a classe que terminar por último compara. Cada rota tem um orçamento fixo de comandos
(`ScaleFlowTest.BUDGET`, o que ela executa): uma consulta a mais reprova mesmo sem crescer, e a rota sem orçamento
também; baixar o número é tirar uma consulta. A rota que executa mais comandos com muito histórico é achado de
comandos (o N+1), a que lê mais linhas, de linhas (a leitura sem limite), salvo as de `ScaleFlowTest.ROWS_MAY_GROW`, cada
uma com o motivo (uma página, a janela fixa de uma tela, um agregado por mês). A tabela das medidas de todas as
rotas (pouco × muito) vai para a seção do sensor. Rodando só uma das duas classes, a seção não aparece. Rota quente nova
entra na lista do `ScaleFlowTest`.

- Cada achado diz onde está e o que fazer, e vai para `back/target/sensores/resumo.md` (a contagem na primeira linha,
  uma seção por sensor). O CI põe o arquivo no relatório da execução e, com achados, um aviso com a contagem.
- A chave é uma por sensor, em `SensorMode` (`boot/support/sensors`): em aviso (`WARN`), o achado só vai para o
  relatório; em falha (`FAIL`), o teste que o achou reprova. Os quatro estão em falha, sem exceções: a leitura completa, o plano e
  a escala desde a #558, o comando repetido desde a [#565](https://github.com/Arthur-Luciani/financas/issues/565).
- Cada sensor tem um autoteste que reprova no modo falha com uma fixture que viola (`boot/support/sensors/fixture` e
  as unidades de fixture do `RepeatedStatementSensorTest`, do `QueryPlanSensorTest`, que também reprova se a versão do
  SQLite mudar o formato do plano, e do `ScaleSensorTest`, com um controlador de fixture sobre um banco de um mês e um
  de doze).

## Diagramas desenhados

Os diagramas desenhados (#454) são SVGs escritos à mão, no visual do Cofre, a maioria com animação em CSS (um loop
por arquivo, sem JavaScript; com `prefers-reduced-motion`, fica um quadro parado). O modelo de cada um fica em
`tools/diagramas/<nome>.svg`, com marcadores `%cor%` no lugar das cores. `node tools/diagramas.mjs` gera as versões
clara e escura em `.github/readme/`, e o Markdown escolhe pelo tema com `<picture>`. Edite o modelo, nunca o gerado: o
`tools/diagramas.test.mjs` reprova o CI quando os dois não batem, quando sobra SVG que nenhum modelo gera e quando uma
tag repete um atributo (o navegador para de desenhar ali).

**A animação sai de um roteiro.** O diagrama animado tem um `<nome>.roteiro.mjs` ao lado do modelo: a cena em passos
(o ponto anda deste ícone àquele, espera, isto acende, aquilo aparece), escrita com o motor de
`tools/diagramas/animacao.mjs`. O gerador calcula os tempos e põe o CSS no lugar de `/* animação: gerada pelo
roteiro */`, no `<style>` do modelo, e a duração do loop em `%duracao%`. Não se ajusta porcentagem à mão: mudou um
caminho ou uma espera, o resto da cena anda junto. A exceção é o `vida-de-uma-transacao`, com os tempos à mão no
modelo, porque anima escala (o Σ = 0, a barra do mês), e o motor só move e acende.

**O que aprendemos fazendo** (e vale para o próximo):

- **Mostrar, não contar.** O desenho mostra a coisa acontecendo; o texto dentro dele é o mínimo (ícones, valores,
  nomes de pacote e de branch). A explicação vai numa lista numerada curta no Markdown, e os números do desenho casam
  com ela.
- **O mecanismo, não um exemplo.** Um diagrama de como algo funciona desenha as regras (os estados, as garantias),
  não um caso do código.
- **Uma coisa de cada vez.** O que não está acontecendo não aparece (ou aparece apagado): só o desfecho em curso, só
  as linhas que estão sendo usadas.
- **Mesma velocidade para todos os pontos**, e eles passam por trás dos ícones: cada ponta entra no ícone só o
  bastante para o ponto sumir (no modelo, o que viaja vem antes dos ícones).
- **Ocupar a tela**: sem cantos vazios nem áreas que só servem a um caso.
- **Conferir no Chromium em tempo real**, nos dois temas. Pausar a animação e pular no tempo deixa quadros velhos no
  compositor do Chromium sem tela: um ponto que não está lá aparece na captura.

Texto que muda de língua: o diagrama que precisa de texto para se explicar tem os textos num `<nome>.textos.json` ao
lado do modelo, com as chaves `{{chave}}` em `pt-BR` e `en`, e saem `<nome>-pt-BR-claro.svg`, `<nome>-en-claro.svg` e
os escuros. As duas línguas têm as mesmas chaves (o gerador recusa). Os diagramas do README que não têm texto servem
às duas línguas; os das docs ficam em português.

| Diagrama | Onde | Desenha |
|---|---|---|
| `vida-de-uma-transacao` | os dois READMEs | ADR-0014, ADR-0016, ADR-0017 |
| `por-dentro-do-codigo` (pt-BR e en, parado) | os dois READMEs | ADR-0015, item 4 (o `ArchitectureTest`) |
| `o-cofre-e-o-mundo` | os dois READMEs, `operacao.md` | ADR-0025 e as fontes de fora |
| `o-piloto` (pt-BR e en) | os dois READMEs, `plan/fluxo-autonomo.md` | ADR-0037 |
| `eventos-de-dominio` | `dominio.md` (em português) | ADR-0045 |
| `da-release-ao-pc` | `operacao.md` (em português) | ADR-0025, item 8 |

Mudou o que um deles desenha (o ADR, o fluxo, um nome)? O modelo e o roteiro mudam no mesmo PR.

## Fluxo de trabalho

1. Todo trabalho começa numa issue, com um rótulo de tipo (`bug`, `melhoria`, `ideia`, `manutenção`;
   ADR-0026, ADR-0028, `docs/plan/processo.md`); trabalho grande é uma issue com as etapas num
   checklist, e um plano em `docs/plan/` só quando precisa de várias sessões. Uma branch por tarefa,
   com o prefixo do tipo: `feat/`, `fix/`, `docs/`, `refactor/`, `test/`, `chore/`, `perf/`; o PR
   fecha a issue (`Closes #N`).
2. PR para a `main`, com título em Conventional Commits, em português. O CI
   (`.github/workflows/ci.yml`) roda o `mvn -B install` (front e back, todos os testes) e confere o
   título.
3. O job `docs` do CI roda o verificador de docs e processo (`tools/verificar.mjs`, ADR-0026) e
   reprova o PR enquanto houver achado.
4. **CI verde antes do merge** (o repositório não tem proteção de branch; a regra é do `CLAUDE.md`).
   Merge só por squash; a branch é apagada no merge.
5. Releases pelo release-please (`.github/workflows/release.yml`): a cada merge na `main` ele atualiza
   um PR de release com a versão (SemVer, a partir dos títulos) e o `CHANGELOG.md`. Ao mergear esse
   PR, sai a tag `vX.Y.Z` e a GitHub Release com `financas-X.Y.Z.jar` e o SHA256. A versão no
   `pom.xml` e no `front/package.json` é do release-please: não mude à mão.
