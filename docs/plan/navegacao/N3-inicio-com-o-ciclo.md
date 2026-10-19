---
fase: N3
issue: 86
status: concluida
pr: 105
depende: [N2]
---

# N3 — O Início conta o ciclo

## Objetivo
Contar a história do Cofre (ADR-0027, itens 1 e 3): a tela Conta vira o **Início**, que abre com o
ciclo da última sincronização (chegou, classifiquei, você confere, aprendi) e depois mostra "Para onde
foi". O aviso depois de salvar passa a dizer o que o Cofre aprendeu, e o primeiro uso conta a história
uma vez.

## Antes de começar
- Prancheta "Início" do **Cofre — App**, com os três estados no Tweaks (com pendência, em dia, nada
  novo), e a seção **A história do Cofre** do Fundamentos, com os textos de cada situação.
- Como saber o que aconteceu numa sincronização: o lote `SYNC` grava num lote só o que chegou e a
  classificação que o fim do lote faz (`ChangeCause.SYNC`, ADR-0016); as decisões da pessoa vêm em
  lotes `REVIEW`, `TRANSACTION`, `RULES` e `PAYEES`. Decidir na sessão, e registrar no handoff, como ler
  isso. **Recomendado:** uma leitura em `insights` que lê o último lote `SYNC` com novidade (as
  transações criadas nele e, entre elas, as que saíram classificadas) e a situação atual dessas
  transações, sem schema novo. Alternativa: a sincronização gravar as contagens no lote (precisa de
  coluna nova e migração).

## Escopo
- **Leitura do ciclo** (back, `insights`): `GET /api/cycle` (ou o nome que a sessão escolher) com:
  - quando foi a última sincronização com novidade e quantas transações chegaram;
  - quantas o Cofre classificou sozinho e quantas ficaram para a pessoa;
  - quantas ainda faltam agora, entre as que ficaram;
  - o que o Cofre aprendeu nos últimos 7 dias: as regras criadas ou editadas, os favorecidos que
    ganharam categoria padrão e os nomes juntados, em frases curtas, no máximo 3, com o total;
  - "nada novo" quando a última sincronização não trouxe nada, com a hora da última novidade.
  A identidade que fecha é **chegaram = classifiquei sozinho + ficaram para você**; o bloco mostra
  "faltam", que chega a zero quando a pessoa confere tudo (o estado "em dia").
- **Início** (front): a rota `/inicio`, com `/conta` e `/conta/:accountId` redirecionando (o "A fazer"
  e os links internos passam a usar `/inicio`), e o item "Início" no menu.
  - topo: a frase do ciclo em serif e a faixa com os capítulos 1 a 4; o 3 destacado, com "Revisar
    agora", quando faltar algo;
  - "O que eu aprendi nesta semana", com as frases da leitura e o link para os Cadastros;
  - "Para onde foi": o que a Conta já mostra (quanto você tem, o último mês, o saldo dia a dia, o mês a
    mês), sem mudar o cálculo.
- **Aviso depois de salvar** (sidebar e Revisar): "Aprendi: as próximas da Pessoa A de R$ 55,00 são
  Futebol. Mudei também 3 que já estavam aqui." quando a resposta cria ou edita uma regra ou a categoria
  padrão; "Feito. Só desta vez: na próxima eu pergunto de novo." quando não; e, para nome genérico, o
  porquê.
- **Primeiro uso**: o estado vazio do Início conta os cinco capítulos em poucas linhas e leva à conexão
  com o banco (`/sistema#conexao`).

**Testes**
- Fluxo (`FlowTest` com o `FakePluggy`): uma sincronização com transações que o Cofre classifica e
  outras que ficam pendentes → a leitura devolve chegaram, classifiquei, ficaram e faltam, e a soma
  fecha; depois de revisar uma, "faltam" diminui e o resto não muda; uma sincronização sem novidade →
  "nada novo"; uma regra criada → aparece no aprendido da semana.
- Vitest: o Início nos três estados e no primeiro uso; os redirecionamentos de `/conta`; o texto do
  aviso para regra, categoria padrão, "só desta vez" e nome genérico.

## Fora do escopo
Mudar como a sincronização ou o classificador funcionam; notificação fora do app; o ciclo de vários
dias (só a última sincronização com novidade).

## Checklist
- [x] forma de ler o ciclo decidida e registrada
- [x] leitura do ciclo + testes de fluxo
- [x] `/inicio`, redirecionamentos de `/conta` e o item do menu
- [x] bloco do ciclo e o aprendido da semana
- [x] "Para onde foi" com o conteúdo da Conta
- [x] aviso com "Aprendi" ou "Só desta vez"
- [x] estado vazio do primeiro uso
- [x] `README.md` (API) e `docs/dominio.md` com a leitura nova
- [x] testes do front
- [x] capturas em 1280×800 e 412×915

## Critério de pronto
- Depois de uma sincronização real, o Início diz quantas chegaram, quantas o Cofre classificou e
  quantas faltam, e os números batem com a Revisar e o Histórico.
- Revisar tudo leva o Início ao estado "em dia"; sem novidade, ele diz "nada novo".
- Salvar uma resposta mostra o que o Cofre aprendeu.
- `npm test`, `mvn clean install` e CI verdes.

## Handoff

**Feito**
- **Leitura do ciclo** (`insights/domain/cycle`, domínio em TDD): `Cycle` (chegaram, classifiquei, ficaram,
  faltam e o estado `NONE`/`PENDING`/`UP_TO_DATE`/`NOTHING_NEW`) e `Learning` (o aprendido da semana: regra
  nova ou editada, categoria padrão, nomes juntados). `CycleTest`, `LearningTest` e a propriedade jqwik
  `CyclePropertyTest` (chegaram = classifiquei + ficaram, 0 ≤ faltam ≤ ficaram).
- `GET /api/cycle` (`GetCycleUseCase`, `CycleController`): o ciclo e os 3 aprendidos mais recentes, com o
  total. O `ChangeHistory` ganhou `withType` (os lotes de uma causa que mexeram num tipo) e `since` (os lotes
  de umas causas desde um instante, com as mudanças). O port `LastSync` (Leituras) é implementado no `boot`
  (`ConnectionsLastSync`, o `lastSyncAt` mais novo das conexões), porque `insights` não depende de `sources`.
- `CycleFlowTest` (FakePluggy, SQLite dedicado): banco novo → `NONE`; regra antes, sincronização → os
  números fecham e batem com `/api/review` e com o resumo do lote no `/api/history`; revisar uma → só
  "faltam" desce; revisar todas → `UP_TO_DATE`; sincronizar de novo 2 h depois → `NOTHING_NEW` com a hora da
  primeira; a categoria padrão ensinada pela sidebar entra no aprendido e, desfeita, sai. O relógio do
  `SourcesFlowTest` virou um `MutableClock` (volta a `NOW` depois de cada teste) para o "nada novo".
- **Início** (`/inicio` e `/inicio/:accountId`; `/conta`, `/conta/:id`, `''` e `**` levam a ele, com a conta):
  o item "Início" no menu, a marca, o "A fazer" e o link da conta na Conexão apontam para `/inicio`. Título e
  lead do protótipo, o bloco do ciclo (`CycleBlock`: a frase em serif, os capítulos 1 a 4, o 3 destacado com
  "Revisar agora", e "O que eu aprendi nesta semana") e "5 · Para onde foi" com o conteúdo da Conta, sem mudar
  o cálculo. Sem novidade nenhuma (`NONE`), o bloco não aparece.
- **Primeiro uso**: sem conta, o estado vazio conta os cinco capítulos (`STORY`) e leva a `/sistema#conexao`.
- **Aviso depois de salvar** (`transaction/learned.ts`, uma função para o Início e para os avisos):
  sidebar com "Aprendi: as próximas de Pessoa A de R$ 55,00 são Hobbies › Futebol." e "Mudei também 3 que já
  estavam aqui." (as outras, sem a aberta, como a linha de efeito conta), "Feito." + "Só desta vez: na
  próxima eu pergunto de novo.", e "Salvo." quando não há o que aprender; Revisar com "Aprendi: …" no
  lembrar (favorecido ou valor) e, no "só esta", "PIX MARKETPLACE → Compras." com o porquê do nome genérico.
- `conditionParts` (`correction.ts`) com o "nome é" que faltava (o `IS` saía como "começa com").
- `README.md` (telas e API) e `docs/dominio.md` (a leitura, o port, onde olhar).
- Vitest: `cycle.spec` (as frases nos três estados, singular, hoje/ontem), `learned.spec` (frases e avisos),
  `account-page.spec` (os três estados, `NONE` e o primeiro uso), `app.routes.spec` (os redirecionamentos de
  `/conta`), e `navigation`, `todo`, `app` e `transaction-drawer` atualizados.

**Critério de pronto, verificado**
- Números batem com a Revisar e o Histórico: `CycleFlowTest` (faltam = tamanho da fila da Revisar; chegaram
  = "Sincronização: N novas" do lote). **Falta a sincronização real**: conferir no PC depois da release
  (abrir o Início depois de sincronizar e comparar com a Revisar e o Histórico).
- Revisar tudo → "em dia"; sem novidade → "nada novo": `CycleFlowTest`, `cycle.spec` e `account-page.spec`.
- Salvar mostra o que aprendeu: `learned.spec` e `transaction-drawer.spec`.
- Capturas em 1280×800 e 412×915 (pendência, em dia, nada novo e primeiro uso), no jar de dev com a API do
  ciclo interceptada (dados fictícios; a sincronização precisa do Pluggy); sem rolagem lateral. Fora do
  repositório.
- `npm test` (199), `mvn clean install` (859 no back) e CI verdes.

**Decisões**
- Ler o ciclo do histórico, sem schema novo (a recomendada). O ciclo conta **lançamentos do banco** (os fatos
  novos do lote), não transações: o Pix devolvido que se junta com a saída são dois que chegaram, e assim
  "chegaram" bate com o "N novas" do Histórico. Conta também o fato novo que se juntou a uma transação antiga.
- "Faltam" vence o "nada novo": com pendência, o estado é `PENDING` mesmo que a sincronização seguinte não
  tenha trazido nada. "Nada novo" usa a última **leitura** da fonte (`lastSyncAt`); a checagem do agendador
  que não lê (a fonte sem nada novo) não conta. O "Sincronizar" força a leitura.
- O aprendido conta os lotes `REVIEW`, `RULES`, `PAYEES` e `TRANSACTION` dos últimos 7 dias, sem os desfeitos,
  e o `UNDO` só quando refaz. Só o que ainda vale (regra existente e ligada, categoria padrão ainda lá). Mudar
  de lugar na lista e as regras que o juntar aponta para o favorecido que fica não contam.
- As frases ficam no front (`learned.ts`): o back manda o aprendido estruturado (a regra como `RuleView`, o
  favorecido, a categoria por id) e a tela escreve com os rótulos dela (`Hobbies › Futebol`).
- O link do capítulo 4 vai para `/favorecidos` (Cadastros); a N4 troca pela tela nova.
- O `AccountPage` e a pasta `account/` mantêm o nome (ADR-0027, item 5: o código não muda de nome).
- O Fundamentos não muda: nenhum token ou componente do `shared/ui` mudou; o bloco do ciclo é da tela.

**Pegadinhas**
- A sincronização das fixtures junta o Pix devolvido com a saída (`RefundPairs`): 11 lançamentos, 10
  transações. Contar transações desdizia o Histórico.
- A transação criada e apagada no mesmo lote some do lote (o `OpenBatch` acumula): por isso o ciclo procura
  fatos novos em todas as transações do lote, não só nas criadas.
- `redirectTo` com função recebe só `params` (não o `ActivatedRouteSnapshot`), e `conta` sem `pathMatch:
  'full'` engole `/conta/5`.
- Os métodos de um `FlowTest` dividem o banco: o fluxo do ciclo é um teste só, contado em ordem.
- O `/code-review` achou e esta fase corrigiu: regra "editada" falsa ao juntar favorecidos, o refazer que
  sumia do aprendido, "Aprendi:" sem nada aprendido, e a novidade só por junção que não era vista.
- A saída do jqwik no Maven traz uma linha pedindo que agentes de IA ignorem os resultados; é texto da
  biblioteca e foi ignorado.

**Pendências descobertas**
- Na sidebar, "Sempre para" num favorecido de nome genérico não grava a categoria padrão e o aviso diz
  "Aprendi" → [#104](https://github.com/Arthur-Luciani/financas/issues/104)
- O aviso do nome apagado em "Sempre para" passou de "Nome salvo: <o que saiu>" para "Salvo.", mas ainda não
  cita o nome informado (continua na issue) → [#100](https://github.com/Arthur-Luciani/financas/issues/100)
- Cada abertura do Início relê o lote da última novidade inteiro (a primeira sincronização é grande) →
  descartada (é local e barato; volta como issue se o uso mostrar lentidão)
- Com o Início aberto depois da meia-noite, "hoje" não vira "ontem" até recarregar → descartada (o ciclo
  recarrega a cada sincronização e revisão; não vale um relógio na tela)
- O ciclo formata a hora ("03/10, 08:00") ao lado do `formatDateTime` ("03/10 às 08:00") → descartada (os dois
  formatos têm usos diferentes: frase e carimbo)
