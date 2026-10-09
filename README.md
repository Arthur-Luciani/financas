# Cofre

Controle pessoal de gastos a partir do extrato do banco. Uma vez por mês você importa o
PDF do extrato; o sistema confere os saldos, guarda as transações e, nas próximas etapas,
categoriza sozinho, aprendendo com as suas correções.

As decisões de arquitetura estão em `docs/adr/`; leia antes de mexer na estrutura.
O protótipo das telas está no Claude Design (projeto "Financas", arquivo `Cofre v3`).
O nome **Cofre** é só da interface: repositório, pacotes e banco continuam `financas`.

## Estrutura

```
financas/
├── back/    # Spring Boot (Java 25): domain / application / infra / presentation.web,
│            # cada camada com sub-pacotes por agregado (statement, transaction, ...)
├── front/   # Angular 21: app/overview, app/statement, app/transaction, app/review,
│            # app/category, app/shared; src/styles/ (tokens e classes globais) e
│            # app/shared/ui/ (componentes de tela), com catálogo em /componentes
├── docs/adr/
└── amostras/  # extratos reais (NO .gitignore, nunca commitar)
```

## Estado atual

- Importação do PDF mensal do Santander ("Extrato Consolidado Inteligente") com
  conferência de saldos, inclusive do saldo de cada dia. Extrato que não confere não é
  gravado.
- Reimportar o mesmo mês não duplica nada. Há aviso quando falta um mês entre os
  extratos importados ou quando os saldos de meses vizinhos não encadeiam.
- **Categorização automática** no import (e na subida do app, para o que já estava
  importado): entradas (salário, Pix/TED recebido, rendimento) e estorno pareado com o
  Pix original vão para "Não é gasto"; favorecido com regra aprendida vai para a
  categoria da regra.
- **Casca de app (ADR-0004):** abre na Conta (o Mês abre no último mês importado); "A fazer" na barra lateral
  com um item por mês a revisar ou a importar; importar em modal; revisão por mês em tela
  cheia (`/revisar/2026-08`).
- **Revisar:** fila com um item por vez, atalhos `1`–`9` `0` `-` (categoria), `L`
  (lembrar), `E` (extraordinário) e `Z` (desfazer). Com "lembrar", a regra é criada e as
  pendentes do mesmo favorecido saem juntas. Pix para pessoa e PIX Marketplace vêm com
  "lembrar" desmarcado (ADR-0002).
- **Mês:** gasto do dia a dia com barra por categoria, entradas (rendimentos somados) e
  saldo do mês; categorias com subcategorias e "dia a dia" x "com extraordinários".
- **Transações:** todas do mês, com busca por favorecido ou valor, filtro por categoria
  (e subcategoria) e por tipo (gastos, sem categoria, extraordinários, entradas, não é
  gasto); rendimentos somados numa linha.
- **Sidebar de correção** (Mês e Transações, `docs/prototipo-3/`): nome num campo
  visível, valor, e abas Transação · Extrato original · Histórico. A categoria é um campo
  que abre uma lista com busca, subcategorias recuadas embaixo da mãe ("Geral" explícito),
  atalhos `/` e 1–9, e criar categoria ou subcategoria ali mesmo. A regra é "Só esta" ou
  "Regra": o favorecido fica fixo e dá para acrescentar Valor (igual, entre, até, a partir
  de) e Descrição; sem condição vira o padrão do favorecido. O ENTÃO espelha nome e
  categoria, com quantas transações muda; se a transação já segue uma regra, a sidebar
  edita essa mesma. Entradas e estornos só aceitam nome. Cabe na altura da tela, sem
  rolar; o "extraordinário" tem a dica no canto da caixa. Aviso com "Desfazer" ao salvar.
- **Movimento:** a sidebar desliza da direita, a janela de importar e a lista de categorias
  aparecem suaves, o aviso sobe, o que abre embaixo de uma linha desce, as barras do Mês
  crescem ao carregar e a próxima transação da revisão entra pela direita. A troca de tela
  cruza suave. Tudo curto (120–320 ms, `src/styles/motion.css`) e desligado para quem
  pede menos movimento no sistema. Enquanto carrega, cada tela mostra a forma do que vem
  (esqueleto), e a aba do navegador diz em que tela você está ("Transações · Cofre").
- **Esconder valores:** o olho ao lado do logo (e no topo da revisão) troca todo valor
  em reais por "••••": telas, sidebar, avisos, histórico e extrato original. Percentuais e
  barras continuam; campos de valor em edição ficam desfocados até receber o foco. A
  escolha fica guardada no navegador.
- **Categorias** (tela própria e atalho `N` na revisão): criar, renomear, reordenar (a
  ordem define os atalhos), arquivar/restaurar e **subcategorias** (Lazer › Futebol). A
  subcategoria é opcional, e o total da categoria é a soma das partes, sem duplicar
  (ADR-0003).
- **Formato pelo conteúdo (ADR-0005):** o arquivo é identificado pelos bytes (PDF, OFX)
  e pelas marcas do extrato, nunca pela extensão; a conta inclui o banco
  (`santander:0938/...`).
- **Histórico (ADR-0010):** cada ação (revisão, correção, Favorecidos, import, anotação)
  fica registrada com o antes e o depois. A aba Histórico da sidebar mostra a linha do
  tempo da transação; a tela Atividade lista as ações, do mais novo para o mais velho, com
  **Desfazer** em qualquer uma que não tenha sido mexida depois (senão o aviso diz qual
  desfazer antes). Desfazer um desfazer é refazer. O aviso depois de salvar na sidebar, na
  revisão (`Z`) e em Favorecidos também oferece "Desfazer".
- **Extrato guardado (ADR-0010):** o PDF fica dentro do banco e cada transação guarda o
  texto original das suas linhas (a aba Extrato original da sidebar mostra). Para um mês importado antes
  disso, reenvie o mesmo PDF: o app guarda o arquivo e completa o texto, sem duplicar.
- **Reler extrato (ADR-0010):** na tela Extratos (Ajustes), "Reler" lê de novo o PDF
  guardado com o leitor atual e mostra a diferença antes (linhas corrigidas, novas e que
  saem). Aplicar mantém as categorias, nomes e anotações das linhas que continuam, e é
  uma ação do histórico: dá para desfazer.
- **Anotações rápidas (ADR-0006):** no import, cole as notas do mês ("390 aula de
  bateria"); o app associa pelo valor (e data, se houver). Valor repetido: você escolhe
  entre as candidatas. A anotação aparece na revisão, nas Transações, no Mês e na sidebar
  (só para leitura).
- **Nome da transação (ADR-0008):** dá para dar um nome a qualquer transação
  ("Churrasco", "Salário"), no campo de nome da sidebar ou com `T` na revisão; o favorecido do
  extrato continua aparecendo, menor, ao lado. "Só esta" dá nome só a ela; "Regra" sem
  condição (ou "lembrar" na revisão) faz dele o **apelido do favorecido**. Renomear não mexe na
  categoria; o desfazer da revisão devolve o nome e o cadastro anteriores.
- **Favorecidos (ADR-0008):** o favorecido virou cadastro: nomes do extrato, apelido,
  categoria padrão (o antigo "sempre para este favorecido") e "sou eu" (saída para uma
  conta sua vai para "Não é gasto"). Tela própria para conferir, juntar nomes cortados
  pelo banco (a tela sugere) e separar. Toda mudança é reaplicada nas transações que
  seguiam o cadastro; as escolhidas a mão ficam.
- **Regras com condição (ADR-0008):** "quando for R$ 55 para o Beltrano, é Futebol" sem
  que o churrasco vire futebol. Na sidebar, "Regra" com condição de valor (igual, entre,
  até, a partir de) e/ou de descrição dá nome e categoria; na revisão, o `L`
  alterna entre não lembrar, lembrar para o favorecido e lembrar quando for o mesmo valor.
  Na tela Favorecidos aparecem as regras do favorecido (editar é na tela Regras). Faixa
  serve para o salário, que varia com os descontos. Os recorrentes agrupam pela regra: o
  futebol é um recorrente próprio.
- **Motor de regras (ADR-0012):** a regra não pertence mais a um favorecido. O favorecido
  é uma condição ("é Aurora", ou "nome contém AURORA", que pega `AuroraVilanova` e as
  outras variações), junto com descrição (é/contém), tipo, valor e dia do mês. A regra dá
  nome, categoria e/ou **marca extraordinário** ("PIX Marketplace a partir de R$ 500").
  Cada campo vem da primeira regra que o define, então uma regra só de nome e outra só de
  categoria convivem. Regra nova entra no topo da prioridade; salvar a partir de uma
  transação que já segue uma regra edita essa regra. Criar, editar e excluir regra fica no
  histórico e se desfaz.
- **Tela Regras (ADR-0012):** todas as regras numa lista só, em ordem, cada uma em prosa
  ("Ciclano Batera · descrição é PIX ENVIADO · saída · R$ 390 → Aula Bateria"), com quantas
  transações a seguem e o último mês. Dá para subir e descer, ligar e desligar, criar,
  editar com qualquer condição (inclusive "qualquer favorecido", tipos e dia do mês) vendo a
  prévia, e excluir vendo o que volta para a revisão. Da tela Favorecidos, "Ver e editar em
  Regras" abre a lista só com as regras daquele favorecido.
- **Sugestões de regra (ADR-0012):** ao abrir a sidebar (e na revisão, sobre a transação
  da vez), o app sugere regra quando você já escolheu à mão a mesma categoria 2 vezes para
  o mesmo favorecido (para pessoa, só com o mesmo valor) ou quando o nome começa igual ao
  de um favorecido que já tem categoria ("AuroraVilanova parece Aurora"). "Criar regra"
  preenche a regra com a prévia; "Não sugerir" não mostra aquela sugestão de novo.
- **Prévia da regra (ADR-0012):** antes de salvar, a sidebar diz quantas transações mudam
  e "Ver o que muda" abre a lista (antes → depois), as regras de que a nova tira
  transações, as regras acima que continuam pegando (com "Pôr acima") e as transações
  escolhidas à mão que a regra casa, que podem ser marcadas para passar a segui-la.
- **Resolução gravada (ADR-0012):** nome, favorecido e a regra que dá o nome, a categoria e
  o extraordinário ficam gravados em cada transação e são refeitos ao fim de cada ação;
  as telas só leem. A primeira subida depois da atualização preenche as transações antigas.
- **Conta (ADR-0011):** o saldo da conta corrente segundo o último extrato importado (com a data e o
  aviso de quando atualiza), a variação no mês, a curva do saldo dia a dia (entradas e
  extraordinários marcados; mês sem extrato aparece como faixa hachurada, e passando o
  mouse aparece o saldo do dia) e o livro mês a mês: saldo inicial, entradas, saídas,
  saldo final, com ✓ quando o mês abre com o saldo do anterior. No Mês, a sobra
  (entradas − gastos) passou a se chamar "Sobrou", para não confundir com o saldo.
- **Tendências (ADR-0013):** o gasto entre meses, em 6 ou 12 meses, no dia a dia ou com
  extraordinários: os meses lado a lado (gasto, entradas, sobrou; mês sem extrato hachurado
  e mês com pendentes marcado) e cada categoria com uma barra por mês, o último mês, a
  média dos anteriores e a variação (em cor quando passa de 20% e R$ 50). Abrir a categoria
  mostra as subcategorias e quem mais pesa. Os números de cada mês são os mesmos do Mês.
- **Fora do normal no Mês:** até 3 categorias do dia a dia com variação relevante contra
  a média dos meses anteriores ("Compras: 67% acima da média de 4 meses"), com link para
  as Tendências.
- **Recorrentes (ADR-0007):** detectados sozinhos (mesmo favorecido, valor e dia parecidos,
  na maioria dos meses); "comprometido todo mês" e quanto do dia a dia foi recorrente;
  "provável" com só 2 meses; "não é recorrente" para falso positivo.

## API

| Método | Rota | O que faz |
|---|---|---|
| `POST` | `/api/statements` (multipart `file`) | Importa um extrato; `status` = `IMPORTED` \| `ALREADY_IMPORTED` \| `BALANCE_MISMATCH` |
| `GET` | `/api/statements` | Meses importados e se o PDF está guardado |
| `GET` | `/api/statements/{id}/reprocess` | O que reler o mês mudaria (nada é gravado) |
| `POST` | `/api/statements/{id}/reprocess` | Relê o mês (um lote no histórico, desfazível) |
| `GET` | `/api/transactions?period=2026-08` | Transações do mês |
| `GET` | `/api/transactions/summary?period=2026-08` | Gasto por categoria, entradas e pendentes |
| `POST` | `/api/notes/{period}` | Associa as anotações coladas às transações do mês |
| `PUT` | `/api/transactions/{id}/note` | Define (ou remove) a anotação de uma transação |
| `GET` | `/api/history?limit=50` | Os lotes mais recentes do histórico (tela Atividade) |
| `GET` | `/api/transactions/{id}/history` | A linha do tempo de uma transação |
| `GET` | `/api/payees` | Favorecidos e chaves sem cadastro, com movimento e sugestões de juntar |
| `POST` | `/api/payees` | Cadastra uma chave do extrato (idempotente) |
| `PUT` | `/api/payees/{id}` | Apelido, categoria padrão e "sou eu" |
| `POST` | `/api/payees/{id}/merge` | Junta outro favorecido (ou chave) neste |
| `DELETE` | `/api/payees/{id}/aliases/{key}` | Separa um nome do extrato |
| `POST` | `/api/transactions/{id}/rule` | Cria a regra a partir da transação, ou edita a que ela segue (`byPayee`, `counterpartyOp`/`Text`, `descriptionOp`/`Text`, `kinds`, `amountMin`/`Max`, `dayMin`/`Max`, `title`, `categoryId`, `extraordinary`; da prévia, `adopt` e `aboveRuleId`) |
| `POST` | `/api/transactions/{id}/rule/preview` | Prévia do que salvar faria, sem gravar: o que muda, de quais regras tira, quais regras acima a escondem e as manuais que casa (sem condição além do favorecido, a prévia do padrão dele) |
| `GET` | `/api/rules` | Todas as regras em ordem, em prosa, com quantas transações seguem cada uma e o último mês |
| `GET` | `/api/rules/payees` | Favorecidos cadastrados, para a condição "favorecido é" |
| `POST` | `/api/rules` | Cria uma regra no topo |
| `PUT` | `/api/rules/{id}` | Edita no lugar (`enabled` liga e desliga) |
| `DELETE` | `/api/rules/{id}` | Exclui |
| `PUT` | `/api/rules/order` | Nova ordem (os ids de todas, a primeira vale antes) |
| `POST` | `/api/rules/preview` | A mesma prévia para criar, editar ou excluir (`delete`) uma regra fora da sidebar |
| `GET` | `/api/rules/suggestions?transactionId=` | Regras que valeria criar a partir desta transação (correção repetida, nome parecido) |
| `POST` | `/api/rules/suggestions/dismiss` | "Não sugerir de novo" (`signature`) |
| `GET` | `/api/categories` | Todas as categorias (inclusive arquivadas), topo primeiro |
| `POST` | `/api/categories` | Cria categoria (`parentId` = subcategoria) |
| `PATCH` | `/api/categories/{id}` | Renomeia (`name`) e/ou arquiva/restaura (`archived`) |
| `POST` | `/api/categories/{id}/move` | Reordena (`direction`: `UP` \| `DOWN`) |
| `GET` | `/api/review/pending?period=2026-08` | Fila de revisão do mês |
| `POST` | `/api/review/{id}` | Categoriza na revisão (`scope` `ONLY_THIS` / `PAYEE` / `AMOUNT`); responde o `batchId` |
| `POST` | `/api/history/{batchId}/undo` | Desfaz um lote do histórico (409 com os lotes a desfazer antes, se algo mudou depois) |
| `POST` | `/api/transactions/{id}/correction` | Correção da sidebar (nome e categoria) num lote só |
| `GET` | `/api/overview` | Meses (e buracos), a importar, a revisar por mês, nº de regras |
| `GET` | `/api/account` | Conta: saldo do último extrato, livro mês a mês, saldo de cada dia e destaques |
| `GET` | `/api/trends?to=2026-08&months=6` | Tendências: os meses da janela e, por categoria, o gasto de cada mês (com e sem extraordinários), as subcategorias e os favorecidos |
| `GET` | `/api/recurring?period=2026-09` | Recorrentes vistos a partir do mês |
| `POST` | `/api/recurring/ignore` / `restore` | "Não é recorrente" e desfazer |
| `GET` | `/api/health` | Health check |

## Pré-requisitos

- **JDK 25.** O `java` do PATH nesta máquina é o 23; o `.bat` usa o caminho completo
  (`C:\Users\Dell\.jdks\temurin-25.0.2`). O `mvn` já usa o JDK certo via `JAVA_HOME`.
- Maven. Node e npm são baixados pelo próprio build (`frontend-maven-plugin`).

## Como rodar

```powershell
cd back
mvn clean install                                   # builda front + back e roda os testes
mvn install -Dskip.installnodenpm -Dskip.npm        # só o back (mais rápido)
```

Depois, dê dois cliques em `subir-financas.bat`, que sobe o jar e abre
http://localhost:8081.

Os dados ficam em `%USERPROFILE%\.financas\financas.db`. Para usar outro arquivo:
`-Dfinancas.data.db-path=...`.

Antes de cada migração do banco, o app faz um backup em
`%USERPROFILE%\.financas\backups\` (guarda os 5 mais recentes). Para voltar uma release:
parar o app, apagar `financas.db-wal` e `financas.db-shm`, copiar o backup
`financas-…-antes-V<n>.db` por cima de `financas.db` e subir o jar anterior (ADR-0009). Com o
app ligado, copiar só o `financas.db` não é backup: o que está no `-wal` fica de fora.

### Front em modo dev

```powershell
cd front
npm install
npm start          # http://localhost:4200, com proxy de /api para :8081
```

## Testes

- `SantanderStatementParserTest`: parser contra um extrato fictício (`SantanderFixture`).
- `RealSampleStatementTest`: lê todo PDF em `amostras/` e exige saldos conferindo ao
  centavo; é pulado se a pasta não existir.
- `StatementApiIntegrationTest`: ponta a ponta via HTTP com SQLite temporário.
- `AccountApiIntegrationTest`: a tela Conta com dois meses e um buraco no meio.
- **Front (Vitest, `npm test` em `front/`):** as regras da sidebar (`correction.spec.ts`:
  qual chamada salvar faz em cada caso, o que impede salvar), a sidebar montada criando
  uma regra pela tela (`transaction-drawer.spec.ts`), o formato de dinheiro com os valores
  escondidos (`format.spec.ts`) e os buracos da curva da Conta (`balance-chart.spec.ts`).
- `mvn install` roda os dois lados; `-DskipTests` pula os dois (`-Dskip.npm` pula a
  instalação e o build do front, mas não os testes dele).

## Desenvolvimento

O Cofre está numa reescrita lado a lado (ADR-0014 e ADR-0015; plano em `docs/plan/`). Até o
corte (R7), o jar carrega dois apps:

| | App atual (v0) | App novo |
|---|---|---|
| Entrada | `presentation.web.WebApplication` | `boot.CofreApplication` |
| Configuração | `application.yml` | `cofre.yml` (`spring.config.name=cofre`) |
| Banco | `~/.financas/financas.db`, `db/migration` | `~/.financas/cofre.db`, `db/cofre` |
| Porta | 8081 (`subir-financas.bat`) | 8082 (`subir-cofre-dev.bat`) |

O app novo responde em `GET /api/health` (`{status, version, db}`). Para outro banco:
`-Dcofre.data.db-path=...` ou `COFRE_DATA_DBPATH`. Os backups antes de migrar vão para a mesma
pasta `backups/`, com o prefixo `cofre-`.

### Fluxo de trabalho

1. Uma branch por tarefa, com o prefixo do tipo: `feat/`, `fix/`, `docs/`, `refactor/`, `test/`,
   `chore/`, `perf/`.
2. PR para a `main`, com título em Conventional Commits, em português (`feat: livro em partida
   dobrada, domínio (R1)`). O CI (`.github/workflows/ci.yml`) roda o `mvn -B install` (front e
   back, todos os testes) e confere o título.
3. **CI verde antes do merge** (o repositório não tem proteção de branch; a regra é do
   `CLAUDE.md`). Merge só por squash; a branch é apagada no merge.
4. Releases pelo release-please (`.github/workflows/release.yml`): a cada merge na `main` ele
   atualiza um PR de release com a versão (SemVer, a partir dos títulos) e o `CHANGELOG.md`. Ao
   mergear esse PR, sai a tag `vX.Y.Z` e a GitHub Release com `financas-X.Y.Z.jar` e o SHA256. As
   fases da reescrita saem como `0.x`; o corte é a `v1.0.0`. A versão no `pom.xml` e no
   `front/package.json` é do release-please: não mude à mão.

### Testes do app novo

- **Domínio** em TDD, sem Spring nem mocks; invariantes com **jqwik** (`@Property`).
- **Fluxos via HTTP**: estenda `boot.support.FlowTest`. Cada classe sobe o `CofreApplication`
  numa porta aleatória, com uma cópia do banco-modelo (migrado uma vez por execução a partir de
  `db/cofre`, em `TemplateDatabase`). SQLite de verdade, nunca H2.
- **Arquitetura**: `ArchitectureTest` (ArchUnit) com as regras do ADR-0015, item 4.

```powershell
cd back
mvn test -Dskip.installnodenpm -Dskip.npm -Dtest='dev.financas.boot.**'   # testes de um contexto
```
