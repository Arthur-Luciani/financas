# Cofre

Controle pessoal de gastos: saber para onde vai o dinheiro. O Cofre lê as contas e os lançamentos do
banco pelo Open Finance (Pluggy), guarda tudo num **livro em partida dobrada** e classifica cada
lançamento numa categoria, aprendendo com as suas correções (regras e favorecidos). Roda no PC como um
serviço do Windows, instalado por um `.exe` (ADR-0025): um jar com o back (Spring Boot) e o front
(Angular), um Java próprio e o banco SQLite em `C:\ProgramData\Domus\Cofre\dados`. No celular, abre
pelo Tailscale.

As decisões de arquitetura estão em `docs/adr/` (o modelo atual começa no ADR-0014); o mapa do domínio
e das tabelas, em `docs/dominio.md`; o plano da reescrita, em `docs/plan/`. O protótipo das telas está
no Claude Design (projeto "Financas", arquivo `Cofre v3`). O nome **Cofre** é o do app; repositório e
pacotes continuam `financas`.

## Estrutura

```
financas/
├── back/     # Spring Boot (Java 25), um pacote por contexto (ledger, classification, sources,
│             # insights, history, boot), cada um com domain / application / infra / web
├── front/    # Angular 21; o contrato da API em src/app/api/
├── deploy/   # motor de instalação do Domus (PowerShell) e o manifesto do app (app.json)
├── installer/  # runtime jlink, pacote da versão, instalador Inno Setup e a bandeja
├── docs/     # mapa em docs/README.md: dominio.md, operacao.md, adr/, plan/, estudos/, prototipos/
└── amostras/ # dados reais (no .gitignore, nunca commitar)
```

## O que faz

- **Sincronização com o Pluggy** (ADR-0018, ADR-0021): na subida, no "Sincronizar agora" e a cada
  hora com o app ligado. Pendentes e efetivados, revisões e remoções vindas do banco; a classificação
  feita no pendente sobrevive quando ele é efetivado. O saldo informado vira âncora e confere o saldo
  calculado; a primeira âncora calcula o saldo de abertura. O início do histórico é configurável. Se o
  Pluggy ficar mais de 36 h sem atualizar, o "A fazer" e a seção Conexão avisam e levam ao Meu Pluggy.
- **Livro em partida dobrada** (ADR-0014): cada transação tem o lançamento de fato na conta e a
  contrapartida (categoria de despesa ou de receita, outra conta sua, saldo inicial), e soma zero. A
  natureza (gasto, receita, reembolso, transferência, estorno, ajuste) sai das contas. Juntar
  transações (transferência entre contas suas, estorno) e dividir.
- **Classificação** (ADR-0017): automático (rendimento e entradas, estorno pareado pela fonte),
  **regras** (favorecido, nome, descrição, meio, direção, valor, dia, conta, documento → nome,
  categoria, extraordinário), **favorecidos** (nomes, documento, conta, apelido; a conta dele é uma regra)
  e a **revisão** do mês, com a lista ao lado do cartão em dois blocos ("A revisar" e "Revisadas", com o como de cada uma, que se muda ali mesmo), com o palpite do Cofre e o motivo (`↵`, alternativas `1` e `2`), o efeito da escolha antes do clique ("Ao escolher"), a busca de categoria e atalhos (`/` buscar, `L` lembrar a
  categoria, `E` fora da rotina, `T` nome, `R` regra, `S` pular, `Z` desfazer). Prévia do que uma regra muda e sugestões (regra pela correção
  repetida ou pelo favorecido que pede regra, só com 3 escolhas à mão que concordam; junção).
- **Telas**: Início (`/inicio`; `/conta` leva a ele: só a conta, com o
  patrimônio, o saldo efetivado e com pendentes, a conferência, a curva e o livro mês a mês com a
  cobertura; ADR-0029), Mês (gasto por categoria, entradas, "Sobrou", dia a dia × com extraordinários),
  Transações, Tendências, Recorrentes, Revisão, a sidebar de correção (com "Como veio do banco" e o
  histórico da transação), os Cadastros (Categorias e **O que o Cofre aprendeu**, `/aprendido`: cada
  favorecido com o nome, a conta da regra dele, como aparece no banco e as regras dele; as sem favorecido
  em "Regras gerais"; a lista inteira, na ordem em que valem, em `/aprendido/regras`; `/favorecidos` e
  `/regras` levam a ela) e o **Sistema** (`/sistema`, pela engrenagem no pé da barra lateral: Conexão
  com o banco, Abrir no celular, Versão e Histórico; as rotas antigas `/conexoes`, `/celular`, `/sobre`
  e `/atividade` levam à seção; ADR-0027).
- **Histórico** (ADR-0016): toda decisão é um lote com o antes e o depois, e se desfaz (desfazer o
  desfazer é refazer). O que vem do banco fica registrado, mas não se desfaz.
- **Esconder valores**: o olho ao lado do logo troca todo valor em reais por "••••".

## API

Valores no sinal do livro, como número JSON; toda escrita devolve o `batchId` (para o "Desfazer");
erros no formato `{code, message}`.

| Método | Rota | O que faz |
|---|---|---|
| `GET` `POST` | `/api/accounts` | Contas e categorias (`klass`, `includeArchived`); cria |
| `PATCH` | `/api/accounts/{id}` | Renomeia, arquiva, restaura |
| `POST` | `/api/accounts/{id}/move` · `/close` | Reordena · encerra |
| `GET` | `/api/accounts/{id}/balance` | Saldo numa data (efetivado ou com pendentes) |
| `GET` `POST` | `/api/accounts/{id}/anchors` | Âncoras, conferência e cobertura · grava uma âncora |
| `GET` `POST` | `/api/transactions` | Transações de um período ou conta · lança à mão |
| `GET` `PATCH` | `/api/transactions/{id}` | Uma transação · nome, anotação, extraordinário |
| `POST` | `/api/transactions/{id}/classify` · `/split` · `/join` · `/separate` | Classificar, dividir, juntar, separar |
| `GET` | `/api/transactions/{id}/history` | A linha do tempo da transação |
| `GET` | `/api/transactions/search` | A busca da tela Transações |
| `GET` | `/api/transactions/{id}/resolution` | Favorecido, nome e regras que valem para ela |
| `POST` | `/api/transactions/{id}/correction` · `/preview` | A correção da sidebar (escopo só esta, favorecido, regra; "aplicar também" em `adopt`) e a prévia, com as já classificadas à parte |
| `GET` · `POST` | `/api/review` · `/api/review/{id}` | O mês na revisão (pendentes e revisadas) · classificar na revisão |
| `POST` | `/api/review/{id}/edit` · `/api/review/{id}/edit/preview` | Mudar uma revisada na própria revisão · o que a mudança faz |
| `GET` `POST` | `/api/payees` | Favorecidos (com movimento e sugestões de juntar) · cadastra |
| `PUT` | `/api/payees/{id}` | Apelido e a conta do favorecido (a regra dele) |
| `POST` | `/api/payees/{id}/merge` · `/separate` | Junta · separa um identificador |
| `GET` `POST` | `/api/rules` | Regras em ordem, em prosa, com quantas seguem · cria no topo |
| `PUT` `DELETE` | `/api/rules/{id}` | Edita no lugar · exclui |
| `PUT` | `/api/rules/order` | Nova ordem |
| `POST` | `/api/rules/preview` | Prévia de criar, editar ou excluir |
| `GET` · `POST` | `/api/rules/suggestions` · `/dismiss` | Sugestões de regra · "Não sugerir" |
| `GET` · `POST` | `/api/join-suggestions` · `/dismiss` | Sugestões de junção · "Não é a mesma coisa" |
| `GET` `POST` | `/api/connections` | Conexões com o Pluggy · conecta um item |
| `POST` | `/api/connections/{id}/sync` | Sincronizar agora |
| `GET` | `/api/entries/{id}/source-records` | Como veio do banco (o JSON de cada versão) |
| `GET` | `/api/month/{period}` | O Mês |
| `GET` | `/api/trends` | Tendências |
| `GET` · `POST` | `/api/recurring` · `/dismiss` `/restore` | Recorrentes · "Não é recorrente" |
| `GET` | `/api/net-worth` · `/api/accounts/{id}/activity` | Patrimônio · a conta do Início |
| `GET` | `/api/overview` | O "A fazer" e os meses com a cobertura |
| `GET` · `POST` | `/api/history` · `/api/history/{id}/undo` | Histórico (Sistema; `limit`, `offset` e `upTo`, devolve `{total, newest, batches}`) · desfazer (409 com os lotes a desfazer antes) |
| `GET` | `/api/health` | `{status, version, db, memoryMb}` |
| `GET` | `/api/sistema/acesso` | O endereço do Cofre no Tailscale (`tailnetUrl`, ou `null`), para a seção Abrir no celular do Sistema (`/sistema#celular`) |
| `GET` | `/api/sistema/atualizacao` | Versão no ar, a nova (`available`) com as notas, como foi a consulta ao GitHub (`check`) e quando (`checkedAt`), e o estado de uma atualização pedida (`state`, `reason`, `last`) |
| `POST` | `/api/sistema/atualizacao/verificar` | Sem corpo: consulta o GitHub sem esperar o cache de 6 h (no máximo uma vez por minuto) e devolve o mesmo do `GET` |
| `POST` | `/api/sistema/atualizacao` | `{version}`: atualiza para a versão nova que o app mostrou (202; 409 sem a tarefa, com uma em andamento ou com outra versão) |

## Instalar e usar

Baixe o `Cofre-Setup-vX.Y.Z.exe` da última GitHub Release e abra (pede administrador). O mesmo `.exe`
instala e atualiza: o Cofre vira um serviço do Windows na porta **7320** (só neste PC), sobe com o
Windows, mesmo sem login, e ganha um ícone perto do relógio (abrir, abrir no celular, parar/iniciar).
Na primeira instalação, os dados de `~/.financas` são copiados, conferidos e guardados em
`~/.financas/antes-da-instalacao/`. O instalador também liga o Tailscale, para o celular abrir o Cofre
em `https://<pc>.<tailnet>.ts.net:7320`.

Tudo sobre o Cofre instalado (atualizar, voltar versão, bandeja, portas, pastas, logs, espaço em
disco, ensaio paralelo, desinstalar) está em [`docs/operacao.md`](docs/operacao.md).

## Desenvolvimento

- **JDK 25.** O `java` do PATH nesta máquina é o 23; o `mvn` usa o JDK certo via `JAVA_HOME`
  (`C:\Users\Dell\.jdks\temurin-25.0.2`).
- Maven. Node e npm são baixados pelo próprio build (`frontend-maven-plugin`).
- Credenciais do Pluggy fora do repositório: `PLUGGY_CLIENT_ID` e `PLUGGY_CLIENT_SECRET`, ou
  `~/.financas/pluggy.properties` com `clientId`, `clientSecret`, `itemId` e `since` (o início do
  histórico, `yyyy-MM-dd`). No Cofre instalado, o arquivo fica em `C:\ProgramData\Domus\Cofre\dados`.
  No Cofre instalado também se configura pela seção Configuração da tela Sistema (Pluggy, Gmail dos pedidos e modelo local;
  `docs/operacao.md`, "Os pedidos do email").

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

### Migração do app antigo (feita)

O app antigo (v0, PDF do Santander) saiu na v1.0.0, e o cadastro dele já foi migrado (ADR-0022). O
código da migração ficou no jar: com o Cofre fechado, `java -jar financas.jar
--spring.main.web-application-type=none --cofre.pluggy.sync.enabled=false
--cofre.migration.v0-db=<financas.db>` faz o backup do `cofre.db`, migra num lote só (desfazível no
Histórico, em Sistema) e grava o relatório em `migracao-v0-<data>.txt`, ao lado do banco.

### Front em modo dev

```powershell
cd front
npm install
npm start          # http://localhost:4200, com proxy de /api para :8081
```

### Demonstração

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
a fonte de demonstração entrega o JSON no formato do Pluggy, a sincronização concilia, o cadastro entra num lote
"Dados da demonstração" e a classificação roda ao fim dele. Cada subida cria um banco novo; para recomeçar,
feche e abra de novo.

Um roteiro curto para mostrar (nesta ordem, porque o passo 8 só funciona antes do 7):

1. **Mês**: o gasto por categoria, o que entrou e "Sobrou"; troque de mês para ver os seis fechados.
2. **Revisão**: as saídas em "A classificar" do mês (algumas já com palpite "de nome parecido": Mercado Lua Nova, Padaria Pão Quente, Farmácia Bom Preço, Posto Horizonte); classifique uma "Só esta" e veja, na outra do mesmo favorecido, o palpite com o motivo; o "Ao escolher" diz quantas iguais saem junto (deste e de outros meses); classifique uma com "Sempre para" e veja-as passarem para "Revisadas", com o como; clique numa revisada, troque a categoria e veja o "Ao salvar" antes de salvar.
3. **A sidebar e "Como veio do banco"**: abra uma transação para ver o JSON, o meio e a contraparte.
4. **Regras** e **Favorecidos**: a prévia de uma regra antes de salvar.
5. **Recorrentes**: o aluguel, as assinaturas e a academia.
6. **Tendências**: a média dos seis meses fechados por categoria.
7. **Atividade**: o lote "Dados da demonstração" e as edições. Desfazer o lote devolve tudo a "A classificar"
   (não dá para refazer por enquanto, #131; recomece fechando e abrindo a demo).
8. **Fontes → Sincronizar agora**: chegam as compras de hoje e os pendentes de ontem e de hoje voltam
   efetivados, com a classificação que já tinham. Depois disso o lote da demonstração não se desfaz mais (as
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
