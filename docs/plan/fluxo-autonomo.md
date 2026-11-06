# Fluxo autônomo: o Piloto

Issue: [#299](https://github.com/Arthur-Luciani/financas/issues/299). Decisões:
[ADR-0037](../adr/0037-fluxo-autonomo.md). Processo: [`processo.md`](processo.md), itens 4 (contrato e
entrega) e 7 (o Piloto).

Trabalho grande passa a andar sozinho: o usuário decide antes (o **preparar**, que escreve um contrato por
etapa), destrava quando o agente para e revisa a entrega no PR final. Entre uma coisa e outra, o
`piloto.yml` encadeia as etapas, cada uma numa sessão nova na nuvem, numa branch `entrega/<N>-<nome>`, com
merge automático pelos portões. A madrugada (ADR-0031) sai.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../../.github/readme/o-piloto-pt-BR-escuro.svg">
  <img src="../../.github/readme/o-piloto-pt-BR-claro.svg" width="960" alt="O Piloto em três faixas: você, o GitHub e a nuvem. Você desce o contrato das etapas para a issue; o piloto.yml manda cada etapa para uma sessão do Claude Code na nuvem; o agente trabalha e o PR sobe para o GitHub; o CI e o conferir-contrato aprovam, ele vira um commit na entrega/N e a issue ganha o [x]. Quando uma etapa para, a pergunta sobe até você e a resposta desce. No fim, o PR final vai para a main, e o merge é seu.">
</picture>

**Fora do escopo:** merge automático na `main` (sempre do usuário); paralelismo de etapas ou de issues;
`deploy/` e `installer/` no fluxo autônomo (continuam no PC); um agente por camada.

## Como usar

Este plano é o primeiro escrito no formato de contrato, e serve de exemplo. O Piloto ainda não existe
enquanto ele anda, então **as etapas desta issue andam à mão**: uma sessão por etapa com
`/longa 299 <k> docs/plan/fluxo-autonomo.md`, PR direto na `main` com `Refs #299` (a última, `Closes #299`),
merge do usuário. Todas estão com `Revisar: sim` por isso. A sessão segue o contrato da etapa como a skill
`etapa` seguiria (o "Parar se" vale: parar é perguntar ao usuário na sessão) e preenche o Handoff no PR.

A partir do ensaio (etapa 7) o fluxo é o novo, na #293.

| # | Etapa | Depende de | Quem |
|---|---|---|---|
| 1 | [Docs](#1-docs) | — | sessão |
| 2 | [Verificador](#2-verificador) | 1 | sessão |
| 3 | [O workflow do Piloto](#3-o-workflow-do-piloto) | 2 | sessão |
| 4 | [O conferir-contrato](#4-o-conferir-contrato) | 1 | sessão |
| 5 | [As skills preparar e etapa](#5-as-skills-preparar-e-etapa) | 2, 3, 4 | sessão |
| 6 | [Configuração fora do repositório](#6-configuração-fora-do-repositório) | 3, 5 | usuário, com uma sessão |
| 7 | [Ensaio na #293](#7-ensaio-na-293) | 6 | o Piloto |
| 8 | [O conferir-desenho](#8-o-conferir-desenho) | 7 | sessão, na próxima issue de tela |
| 9 | [Backlog revisto](#9-backlog-revisto) | 7 | sessão |

```mermaid
flowchart LR
    E1[1 · docs] --> E2[2 · verificador]
    E1 --> E4[4 · conferir-contrato]
    E2 --> E3[3 · piloto.yml]
    E3 --> E5[5 · skills]
    E4 --> E5
    E2 --> E5
    E5 --> E6[6 · configuração]
    E3 --> E6
    E6 --> E7[7 · ensaio #293]
    E7 --> E8[8 · conferir-desenho]
    E7 --> E9[9 · backlog]
```

## Vocabulário fixo

Os nomes abaixo valem para todas as etapas; a etapa que precisar mudar um deles muda aqui também, no mesmo PR.

| Coisa | Nome |
|---|---|
| Milestone | `Piloto` |
| Branch de entrega | `entrega/<N>-<nome>`, onde `<nome>` é o nome do arquivo do plano sem `.md` |
| Workflow | `.github/workflows/piloto.yml`; a lógica em `tools/piloto.mjs`, testada em `tools/piloto.test.mjs` |
| Subagentes | `.claude/agents/conferir-contrato.md`, `.claude/agents/conferir-desenho.md` |
| Skills | `.claude/skills/preparar/SKILL.md`, `.claude/skills/etapa/SKILL.md` |
| Tarefa agendada | "etapa" (só gatilho de API, sem horário) |
| Marcadores | `<!-- piloto:reserva etapa=<k> -->` (comentário na issue), `<!-- piloto:etapa <k> -->` (corpo do PR de etapa), `<!-- conferir-contrato: aprovado sha=<sha> -->` ou `reprovado`, `<!-- conferir-desenho: ok sha=<sha> -->` ou `diferencas` (comentários no PR), `<!-- piloto:parada etapa=<k> -->` (comentário na issue) |
| Segredos do repositório | `PILOTO_GATILHO_URL`, `PILOTO_GATILHO_TOKEN` (o gatilho de API da tarefa "etapa"), `PILOTO_GH_TOKEN` (token do GitHub só para abrir o PR final) |

## 1. Docs

**Revisar:** sim — etapa desta issue, à mão.

### Objetivo
Registrar a decisão (ADR-0037), o processo (contrato, entrega, o Piloto) e escrever este plano com o
contrato de cada etapa seguinte: o primeiro preparar, à mão.

### Onde mexe
`docs/adr/0037-fluxo-autonomo.md` (novo), `docs/adr/0031-agente-da-madrugada.md` (status),
`docs/adr/README.md`, `docs/plan/processo.md` (itens 1, 4 e 7), `CLAUDE.md` (tabela e Processo),
`docs/plan/README.md`, este arquivo. Não mexe na skill `madrugada` (sai na etapa 5), no verificador (etapa 2)
nem no `docs/operacao.md` (etapa 3).

### Comportamentos
Só docs: `node tools/verificar.mjs` acha o ADR, o status do ADR-0031 batendo com o índice e os links deste
plano.

### Decidido
- ADR-0031 `substituido` já agora, com a madrugada rodando até a etapa 5: o `processo.md` diz isso na nota
  "Em implantação". Apagar o texto da madrugada antes de a skill sair deixaria a rotina sem documentação.
- Formato do contrato com `**Revisar:**` em negrito na primeira linha e o resto em `###`: fácil de ler à mão e
  por regex.
- O ensaio fica com as etapas 4 e 5 da #293: a 3 (migração) foi mergeada à mão (#298) antes deste plano.

### Parar se
—

### Pronto quando
`node tools/verificar.mjs` e `node --test tools/*.test.mjs` verdes; os contratos 2 a 9 passam no teste do
contrato numa releitura.

### Handoff

**Feito.** ADR-0037 aceito, ADR-0031 substituído (cabeçalho, nota no Status e índice). `processo.md`: item 1
com o prefixo `entrega/`; item 4 com o formato do contrato (onde está cada coisa, obrigatórios, `Revisar`,
teste do contrato, issue de uma etapa) e a entrega; item 7 reescrito (à mão, o Piloto, a nota "Em implantação"
e a madrugada encolhida até sair). `CLAUDE.md`: a linha da tabela e o bullet do Piloto em Processo. Este plano.

**Decisões.**
- O plano se acha pela linha `Issue: [#N](…)` e a seção `## k.` é o k-ésimo item do checklist: o
  `piloto.yml` (etapa 3) e a skill `etapa` (5) não precisam de outra convenção, e o verificador (2) cobra.
- O vocabulário fixo (nomes de marcadores, segredos e arquivos) fica neste plano, não no ADR: são detalhes que
  as etapas 2 a 5 implementam e podem ajustar, com a mudança registrada aqui.
- O `piloto.yml` roda no runner do GitHub, não no do PC (etapa 3, Decidido): a orquestração não pode depender
  do PC ligado.
- **Destravar sem disparo à mão** (muda o texto da #299, que pedia "Executar agora"): o vigia roda também quando
  uma issue entra no milestone e quando um plano entra na `main`, então devolver a issue ao Piloto já a dispara,
  e o merge do plano começa a primeira etapa. O vigia deixa de precisar olhar a parada: ela tira a issue do
  milestone. O disparo à mão fica para testar.

- **A revisão (`/code-review`) mudou o desenho em quatro pontos**, todos já no texto: a reserva vale só para a
  etapa que nomeia (senão travaria cada passagem de etapa por 6 horas); o vigia passa todo PR aberto pelo
  portão (cobre o evento perdido na fila do grupo único de `concurrency`) e retoma o PR parado com parecer
  reprovado, não só o vermelho; a parada envia a branch como está (o contêiner some); o `piloto.yml` roda o
  `tools/piloto.mjs` da `main` (o evento da entrega rodaria o da entrega). O ADR ganhou a tabela do que
  garante cada coisa (item 9).

**Pegadinhas.**
- O `/longa` e o `prompt-de-sessao.md` não mudaram: continuam sendo o caminho à mão, e as etapas desta issue
  andam por eles.
- O ADR-0034 cita a madrugada como era: é registro, fica.

**Pendências descobertas.**
- A etapa 3 da #293 (#298) foi mergeada, mas o checklist da issue pode ainda não ter o `[x]`; o ensaio pega
  a primeira etapa sem `[x]` → conferir e marcar antes do preparar da etapa 7 (contrato da 7, "Onde mexe").

## 2. Verificador

**Revisar:** sim — etapa desta issue, à mão.

### Objetivo
O verificador cobra a estrutura do Piloto: o prefixo `entrega/`, o `Refs`/`Closes` certo pela base do PR e
os campos do contrato em todo plano de contrato.

### Onde mexe
- `tools/verificar.mjs`: `PREFIXOS_BRANCH` ganha `entrega/`; `verificarPr` ganha `base`; função nova
  `verificarContratos(raiz)`, chamada em `verificarRepositorio`; o `--pr` passa `pr.base.ref`; o hook passa
  `input.base` (`mcp__github__create_pull_request`) e, no `gh pr create`, o `--base` quando `lerGhPrCreate`
  conseguir ler (senão fica para o CI, como o corpo).
- Exportar `lerContratos(texto)` (as etapas de um plano, com número, linha, `revisar`, presença e conteúdo de
  `Parar se`, `Pronto quando` e `Desenho`): o `tools/piloto.mjs` da etapa 3 o reaproveita.
- `tools/verificar.test.mjs`: os casos abaixo.
- `docs/plan/processo.md`, item 6: a lista do que o verificador confere; item 7: a nota "Em implantação" diz
  que o verificador chegou.

### Comportamentos
- Branch `entrega/293-regras` passa no `pr/branch`.
- PR com base `entrega/*`: o corpo cita a issue com `Refs #N`; `Closes`/`Fixes`/`Resolves` ali é achado
  (`pr/issue`), porque quem fecha a issue é o PR final.
- PR com head `entrega/<N>-…` (o PR final): o corpo tem `Closes #N`, com o mesmo `N` da branch.
- PR sem base informada (o hook do `gh pr create` sem `--base`): as duas regras acima não se aplicam.
- Plano de contrato = `docs/plan/*.md` (só a raiz de `docs/plan/`, não as pastas antigas, e fora o
  `processo.md`, `README.md` e `prompt-de-sessao.md`) com ao menos uma linha que começa com `**Revisar:**`
  fora de bloco de código. Linhas dentro de blocos de código não contam em nenhuma das regras abaixo. Nele:
  - a primeira linha não vazia depois do título e antes da primeira `##` contém `Issue: [#N](`;
  - cada seção `## <k>. …` tem, como primeira linha não vazia, `**Revisar:** sim` ou `**Revisar:** não`
    (com ou sem ` — motivo`);
  - cada seção tem `### Parar se` e `### Pronto quando`, os dois com texto (o `—` sozinho conta como texto:
    "nada a parar" é uma decisão);
  - os números das seções são crescentes e sem repetição.
- Plano sem `**Revisar:**` (o `revisao.md` e os antigos) não gera achado; o `processo.md`, com o modelo do
  contrato num bloco de código, também não.
- Este plano (`fluxo-autonomo.md`) passa sem achado.

### Decidido
- Offline, sem perguntar ao GitHub se a issue está no milestone: o verificador só fala com o GitHub no `--pr`
  (ADR-0026, item 7). Plano com `**Revisar:**` é plano de contrato, esteja ou não no Piloto.
- `Closes` em PR de etapa é erro, não aviso: o GitHub só fecha a issue quando a base é a branch padrão, e um
  `Closes` no meio da entrega engana quem lê.
- Os nomes das regras novas: `pr/issue` (as de `Refs`/`Closes`) e `plano/contrato`.

### Parar se
- O job `docs` do CI roda o `--pr` num evento sem `pull_request.base` (não deveria; seria outro desenho).
- Alguma regra pedir que o verificador leia o milestone ou outro estado do GitHub fora do `--pr`.

### Pronto quando
- `node --test tools/*.test.mjs` com os casos novos verdes (um teste por bullet de "Comportamentos").
- `node tools/verificar.mjs` verde na `main` com este plano.
- `processo.md`, item 6, atualizado.

### Handoff

**Feito.** `tools/verificar.mjs`: `entrega/` em `PREFIXOS_BRANCH`; `verificarPr` ganha `base` e a função
`verificarEntrega` (base `entrega/*` com `Closes`/`Fixes`/`Resolves` é `pr/issue`; head `entrega/<N>-…` para outra
base sem `Closes #N` do mesmo N também); `lerGhPrCreate` lê `--base`/`-B` e o hook e o `--pr` passam a base;
`citacoesDoCorpo` (palavra, número, se fecha) por baixo do `issuesDoCorpo`, que não mudou; `lerContratos` e
`verificarContratos` (regra `plano/contrato`) em `verificarRepositorio`. `tools/verificar.test.mjs`: um teste por
bullet de "Comportamentos", mais o hook negando `Closes` num PR de etapa e o plano deste repositório lido por
`lerContratos`. `processo.md`: item 6 (as duas regras novas) e a nota "Em implantação" do item 7.
`node --test tools/*.test.mjs` (92) e `node tools/verificar.mjs` (com e sem `--base origin/main`) verdes. Sem
back, front, `deploy/` nem `installer/`: não há `mvn install` nesta etapa.

**Decisões.**
- `lerContratos` devolve `{ ehContrato, issue, linhaIssue, etapas }`, não só a lista: o `piloto.mjs` (etapa 3)
  precisa do `issue` para `planoDaIssue`. Cada etapa traz `numero`, `linha`, `titulo`, `revisar` (`'sim'`,
  `'não'` ou `null`), `parar` e `pronto` (`{ presente, texto }`) e `desenho` (boolean).
- As regras de `Refs`/`Closes` só valem com base conhecida e corpo legível, e só quando o corpo cita alguma
  issue (sem citação quem acusa é o `pr/issue` que já existia, para não duplicar o achado).
- Plano que usa `**Revisar:**` mas não tem nenhuma seção `## k.` é achado: sem isso um `## Etapa 1` passaria
  calado. Veio do `/code-review`.
- O teste do plano real (`fluxo-autonomo.md`) confere issue, sequência e presença dos campos, não "9 etapas, todas
  `sim`": o plano muda com o trabalho. Também do `/code-review`.

**Pegadinhas.**
- `lerGhPrCreate` agora devolve `base`: quem comparar o objeto inteiro (os testes antigos faziam) precisa dele.
- A seção de uma etapa termina em qualquer `##`, numerado ou não: um `## Referências` no fim do plano não vira
  parte da última etapa, e um `### Parar se` sob um `##` sem número não é de etapa nenhuma.
- Na branch `claude/…` desta sessão a regra do PR final não se aplica (o prefixo é outro): vale só para
  `entrega/<N>-…`.

**Pendências descobertas** (do `/code-review`, cada uma com destino).
- `Closes #M` de uma issue pequena resolvida no caminho, num PR de etapa, é achado: o contrato manda que seja
  assim (o `Closes` no meio da entrega engana quem lê) → descartada (contrato da etapa, "Decidido"); a issue
  pequena entra no corpo como `Refs`.
- A regra não compara o `N` do `Refs #N` com o da entrega → descartada (o contrato não pede; o verificador é
  offline e a base `entrega/<N>-…` só diz o N pela convenção de nome).
- `gh pr create` em `entrega/<N>-…` sem `--base` passa no hook e só o CI acusa → descartada (o contrato manda
  não aplicar as regras sem base; o CI sempre tem a base).
- `Issue:` aceita em qualquer ponto da primeira linha, não só no começo → descartada (o contrato diz "contém"; o
  `piloto.mjs` da etapa 3 usa a mesma `lerContratos`, então os dois leem igual).
- A detecção de bloco de código existe em três funções do verificador, com regex ligeiramente diferentes →
  descartada (unificar mexe em regras que funcionam e não é desta etapa; se divergir na prática, abre-se a issue).

## 3. O workflow do Piloto

**Revisar:** sim — etapa desta issue, à mão.

### Objetivo
A orquestração sem LLM: o `piloto.yml` decide quando uma etapa entra na entrega, marca o `[x]`, dispara a
próxima sessão, abre o PR final e, no vigia, dispara de novo o que caiu.

### Onde mexe
- `.github/workflows/piloto.yml` (novo): só chama o `tools/piloto.mjs` com o evento.
- `tools/piloto.mjs` (novo): a lógica, em funções puras exportadas (as decisões) e um `principal` fino que lê
  o evento, chama a API do GitHub (`fetch`, com o token do ambiente) e o gatilho. Node puro, sem dependências,
  como o `verificar.mjs`; reaproveita o `lerContratos` dele.
- `tools/piloto.test.mjs` (novo): as funções puras, com o GitHub como dados de entrada (sem rede).
- `docs/operacao.md`: seção nova "O Piloto" (o que o workflow faz, os segredos, como disparar à mão, como ler
  o log); `docs/plan/processo.md`, item 7: a nota "Em implantação".

### Comportamentos
Funções puras, cada uma com testes:
- `etapaDaVez(corpoDaIssue)`: o número do primeiro item sem `[x]` do checklist "## Etapas" (1-based); `null`
  se não há.
- `marcarEtapa(corpoDaIssue, k)`: o corpo com o item k em `[x]`; idempotente; não toca outro item nem texto.
- `planoDaIssue(arquivos, n)`: o plano cuja linha `Issue:` cita `#n`; `null` sem plano (issue de uma etapa).
- `portao({ pr, ci, comentarios, contrato })` → `{ merge: boolean, motivo }`:
  - `merge` só com base `entrega/*`, o PR com `<!-- piloto:etapa k -->` e k igual à etapa da vez;
  - CI: o run do workflow `CI` para `pr.head.sha` concluído com `success`, e nenhum check-run do SHA com
    `failure`, `cancelled` ou `timed_out`;
  - parecer: o último comentário com `conferir-contrato:` é `aprovado` com `sha=` igual a `pr.head.sha`;
  - desenho: se o contrato tem `### Desenho`, o último `conferir-desenho:` é `ok` para o mesmo SHA;
  - `Revisar: não` no contrato da etapa k;
  - o motivo diz o primeiro portão que falhou, em português.
- `depoisDoMerge({ issue, plano })` → `{ marcar: k, proxima: 'disparar' | 'pr-final' }`: depois do `[x]`, se
  ainda há etapa, disparar; se não, abrir o PR final.
- `vigia({ issues, prs, comentarios, agora, arquivosDaMain })` → lista de `{ issue, motivo }` a disparar:
  - issue aberta no Piloto, sem PR aberto que a cite e sem reserva válida da etapa da vez → disparar. A
    reserva vale 6 horas, só para a etapa que ela nomeia (`etapa=<k>`), e deixa de valer com uma
    `piloto:parada` depois dela; a parada tira a issue do Piloto, então estar no milestone já quer dizer
    destravada;
  - issue de mais de uma etapa cujo plano não está na `main` → não dispara;
  - todo PR de etapa aberto passa pelo `portao`: o que passa é mergeado ali mesmo (cobre o evento de portão
    que se perdeu na fila);
  - PR de etapa aberto, sem commit nem comentário há mais de 2 horas, que não passa no portão por motivo da
    sessão (CI vermelho, parecer `reprovado` ou sem parecer para o SHA atual, conflito com a entrega) →
    disparar (a sessão continua o PR). CI ainda rodando não conta;
  - PR de etapa com `Revisar: sim` e tudo o mais verde, esperando o usuário → não dispara.
- `textoDoDisparo(n)`: o texto do gatilho, `Issue #<n>` (a skill lê o número dele).

No workflow:
- Eventos do portão: `workflow_run` (o `CI`, `completed`), `issue_comment` (`created`, só com um dos
  marcadores) e `pull_request` (`closed`, base `entrega/**`, `merged == true`: o merge feito pelo usuário numa
  etapa com `Revisar: sim`, que segue para o `[x]` e o disparo).
- Eventos do vigia: `schedule` (de hora em hora, fora do minuto 0), `push` na `main` com `docs/plan/**` (o
  plano mergeado começa a primeira etapa), `issues` (`milestoned`: a issue pequena posta no Piloto, ou a
  destravada que voltou) e `workflow_dispatch` (input `issue` opcional, para testar).
- No portão aprovado, **no mesmo job**: squash do PR na entrega (`GITHUB_TOKEN`), `[x]` na issue, e o
  disparo da próxima ou o PR final.
- O PR final `entrega/<N>-<nome>` → `main` abre com `PILOTO_GH_TOKEN`, título `<tipo>: <título da issue>
  (#N)` no tipo da maioria das etapas, corpo com `Closes #N`, o link de cada PR de etapa e o Handoff de cada
  uma, copiado do plano como está na entrega (o registro; o corpo do PR de etapa não é lido).
- O disparo: `POST` para `PILOTO_GATILHO_URL` com `Authorization: Bearer PILOTO_GATILHO_TOKEN` e o texto do
  disparo, no formato que a documentação das tarefas agendadas do Claude Code pede (conferir na hora).
- `permissions`: `contents: write`, `pull-requests: write`, `issues: write`, `actions: read`, `checks: read`.

### Decidido
- **Runner do GitHub** (`ubuntu-latest` fixo, sem `RUNNER_LINUX`): a orquestração não pode depender do PC
  ligado e não monta nada. O CI continua no PC; a etapa só entra quando ele roda.
- **Merge, `[x]` e disparo no mesmo job**, porque o que o `GITHUB_TOKEN` faz não dispara outros workflows
  (ADR-0037, Consequências). Pelo mesmo motivo, o PR final abre com `PILOTO_GH_TOKEN`: aberto pelo
  `GITHUB_TOKEN`, ele não rodaria o CI.
- **`concurrency: piloto`**, um grupo só, sem cancelar o que roda: é um usuário e poucos eventos. Um evento
  na fila pode ser trocado por um mais novo; o vigia cobre o que se perder.
- **A lógica em `tools/piloto.mjs`, não no YAML**: o YAML não se testa; as funções puras sim.
- **O job roda o `tools/piloto.mjs` da `main`** (`actions/checkout` com `ref: main`), em qualquer evento: no
  `pull_request` com base na entrega, o GitHub roda o workflow da entrega, que pode estar atrás de uma
  correção feita na `main` no meio da entrega. O YAML continua o da base; mudar o YAML no meio de uma entrega
  pede o merge da `main` nela.
- Etapa da vez pelo checklist, não pelo plano: o checklist é o estado oficial (ADR-0026).

### Parar se
- O gatilho de API das tarefas agendadas não aceitar texto por disparo: perguntar se a skill `etapa` deve
  escolher a issue sozinha (a primeira do Piloto que o vigia dispararia).
- Não houver como abrir o PR final que rode o CI sem um token pessoal (`PILOTO_GH_TOKEN`), e o usuário
  preferir não criar um.
- O `workflow_run` do CI não trouxer o PR (PR de fork, ou o campo vazio) e não houver outro jeito de achar o
  PR pelo SHA.

### Pronto quando
- `node --test tools/*.test.mjs` verde, com os testes das funções de "Comportamentos".
- O `piloto.yml` passa no `actionlint` (se o CI o tiver) e no verificador (versões dos workflows).
- **Validado de verdade, com o resultado no Handoff**, numa issue e numa entrega de teste (`entrega/<N>-teste`,
  apagadas no fim): (1) um squash feito pelo `GITHUB_TOKEN` não dispara outro workflow; (2) o `workflow_dispatch`
  com uma issue chama o gatilho (a sessão abre, mesmo que a skill ainda não exista: o teste é o disparo);
  (3) o PR final aberto com o `PILOTO_GH_TOKEN` roda o CI. Sem os segredos ainda (etapa 6), o (2) e o (3)
  passam para o Pronto quando da etapa 6, anotados aqui.
- `docs/operacao.md` com a seção "O Piloto".

### Handoff

**Feito.** `tools/piloto.mjs`: as decisões em funções puras (`etapaDaVez`, `marcarEtapa`, `planoDaIssue`, `portao`,
`depoisDoMerge`, `vigia`, `textoDoDisparo`, mais `tipoDaMaioria`, `handoffsDoPlano`, `corpoDoPrFinal`, `nomeDaEntrega`
e `deConfianca`) e `executar`, que lê o GitHub (REST, `fetch` injetado), chama as funções e escreve: squash na
entrega, `[x]`, disparo, PR final e vigia. `.github/workflows/piloto.yml`: os sete eventos do contrato, `ubuntu-latest`,
`concurrency: piloto` sem cancelar, checkout da `main`. `tools/piloto.test.mjs`: um teste por bullet de
"Comportamentos" e os fluxos do `executar` com um GitHub de mentira. `docs/operacao.md`: seção "O Piloto" e a linha
na tabela do CI; `processo.md`, item 7. `node --test tools/*.test.mjs` (148) e `node tools/verificar.mjs` verdes; o
YAML foi lido pelo PyYAML (não há `actionlint` aqui nem no CI). Sem back, front, `deploy/` nem `installer/`: não há
`mvn install`.

**Decisões.**
- Assinaturas que mudaram do contrato, para as funções ficarem puras: `portao` recebe também `etapaDaVez` e devolve
  `daSessao` (quem resolve é a sessão: CI vermelho, parecer, conflito), que o vigia usa para retomar o PR parado;
  `depoisDoMerge` recebe o `corpo` da issue; `vigia` recebe os PRs já avaliados (`portao` e `ultimaAtividade`) e
  devolve `{ mergear, disparar }`.
- **Só vale parecer de `OWNER`, `MEMBER` ou `COLLABORATOR`** (`deConfianca`): sem isso qualquer comentário com o
  marcador liberava o merge. A sessão comenta como o usuário, então passa.
- O SHA do parecer tem de ter 7 a 40 caracteres hexadecimais e ser prefixo do `head`.
- A última etapa abre o PR final **antes** do `[x]`: se o PR falhar, o `[x]` não deixa a entrega órfã (sem etapa
  pendente o vigia não olha a issue). As outras marcam o `[x]` e depois disparam; se o disparo falhar, o vigia
  dispara de novo.
- O vigia cobre o evento perdido na fila do `concurrency` (o GitHub guarda só um pendente por grupo): etapa da vez já
  mergeada na entrega e sem `[x]` é tratada como o evento `closed` trataria. Veio do `/code-review`.
- Cada item da rodada (PR, issue) falha sozinho; o erro vira `::error::` e o job falha no fim com todos eles.
- O vigia lê o PR de novo (`GET /pulls/N`), porque a listagem não traz o `mergeable_state` (o conflito nunca seria visto).
- O PR de etapa é associado à primeira `Refs #N` do corpo; o CI é o run `CI` do evento `pull_request` do SHA.
- Sem os segredos (a etapa 6 os cria), o `[x]` é marcado e o disparo e o PR final são pulados com `::warning::`.

**Pegadinhas.**
- O texto do disparo chega à sessão dentro de um bloco `<routine-fire-payload>`, como dado não confiável: o prompt da
  tarefa "etapa" precisa mandar ler o número dali (ajustado no contrato da etapa 6, abaixo).
- O endpoint do gatilho é recurso em pesquisa, com o cabeçalho `anthropic-beta: experimental-cc-routine-2026-04-01`;
  mudou, ajusta-se em `disparar`.
- `mergeable_state` pode vir `unknown` na primeira leitura; nesse caso o conflito só aparece quando o `PUT /merge`
  falhar (o erro é isolado e o vigia tenta na hora seguinte).
- O `concurrency` substitui o evento pendente por um mais novo; o que se perder, o vigia (hora a hora) cobre.

**Validação de verdade (Pronto quando).** **Não feita nesta sessão**: exige o workflow na `main`, uma issue e uma
entrega de teste e os segredos, e criar issue, branch e PR de teste no GitHub não estava autorizado. Passam para o
"Pronto quando" da etapa 6, com as três conferências: (1) um squash feito pelo `GITHUB_TOKEN` não dispara outro
workflow; (2) o `workflow_dispatch` com uma issue chama o gatilho e a sessão abre; (3) o PR final aberto com o
`PILOTO_GH_TOKEN` roda o CI. → etapa 6 desta issue.

**Pendências descobertas.**
- Prompt da tarefa "etapa" sem citar o `routine-fire-payload` → resolvida aqui (etapa 6 ajustada).
- `actionlint` não existe no CI → descartada (o contrato diz "se o CI o tiver"; o verificador de versões dos
  workflows passa).
- O `PATCH` da issue reescreve o corpo lido milissegundos antes; uma edição nesse intervalo se perde → descartada
  (janela desprezível, e o corpo só muda aqui e pelo usuário).
- O `/code-review` (medium) trouxe nove achados; os nove entraram (autoria do parecer, `mergeable_state`, erro isolado,
  PR final antes do `[x]`, merge perdido, filtro do CI, paralelismo, `Refs`, SHA).

## 4. O conferir-contrato

**Revisar:** sim — etapa desta issue, à mão.

### Objetivo
Um subagente que compara o diff da etapa com o contrato dela, sem o viés de quem implementou, e devolve um
parecer que o `piloto.yml` lê.

### Onde mexe
`.claude/agents/conferir-contrato.md` (novo); `docs/plan/processo.md`, item 7 (a nota "Em implantação").

### Comportamentos
- Cabeçalho do agente: `name: conferir-contrato`, `description` dizendo quando usar, `tools: Read, Grep,
  Glob, Bash` (o Bash só para `git diff`, `git log` e `git show`; o prompt proíbe o resto), `model: sonnet`.
- Recebe: o caminho do plano, o número k da etapa, a base (`entrega/<N>-<nome>` ou `main`) e o SHA.
- Lê o contrato k, os Handoffs anteriores, o `CLAUDE.md` e `git diff <base>...<sha>`.
- Prompt adversarial: "procure o que o diff faz e o contrato não pede, e o que o contrato pede e o diff não
  faz". Confere item por item: Onde mexe, Comportamentos (o teste existe e afirma isso), Decidido (seguido),
  Pronto quando (o que dá para conferir no diff), Handoff da etapa preenchido.
- Não é desvio: correção pequena anotada `→ resolvida aqui` (ADR-0034); arquivo gerado que o `CLAUDE.md` manda
  regenerar.
- Devolve o texto do comentário, pronto: uma tabela (item do contrato · atendido ou desvio · onde), a lista
  "faz e não foi pedido", a lista "pedido e não feito" e, na última linha,
  `<!-- conferir-contrato: aprovado sha=<sha> -->` (nenhum desvio) ou `reprovado`.
- Não comenta nem muda nada: quem posta o texto, sem editar, é a sessão (skill `etapa`).

### Decidido
- Só leitura, e quem posta é a sessão: o subagente não precisa de ferramenta do GitHub, e o parecer fica
  num lugar que o workflow lê. A garantia de que a sessão não altera o parecer é de instrução (ADR-0037,
  item 9), e a revisão final do usuário é a segunda verificação.
- Sonnet: a tarefa é comparar, não criar.

### Parar se
- O formato de subagente do Claude Code (`.claude/agents/`) não aceitar restringir ferramentas ou o modelo.

### Pronto quando
- O agente aparece na sessão (lista de agentes) e roda sobre a etapa 2 desta issue (contrato 2 e o diff do
  PR dela): parecer `aprovado`, ou desvios reais que o Handoff da 2 explica.
- Numa branch de rascunho com uma mudança fora do contrato 2 (um arquivo qualquer de `docs/` alterado),
  o parecer é `reprovado` e aponta a mudança. A branch não é enviada.
- Os dois pareceres vão no PR desta etapa, como evidência.

### Handoff

**Feito.** `.claude/agents/conferir-contrato.md`: `name`, `description`, `tools: Read, Grep, Glob, Bash` e
`model: sonnet`; o prompt só lê (Bash só para `git diff`, `git log` e `git show`), recebe plano, k, base e SHA, lê o
contrato k na versão do SHA (`git show <sha>:<plano>`), os Handoffs anteriores, o `CLAUDE.md` e o diff, confere
Onde mexe, Comportamentos, Decidido, Parar se, Pronto quando e Handoff, e devolve a tabela, as duas listas e o
marcador na última linha. `processo.md`, item 7: a nota "Em implantação" diz que o `conferir-contrato` chegou. Sem
back, front, `deploy/` nem `installer/`: não há `mvn install`. `node tools/verificar.mjs` e `node --test
tools/*.test.mjs` (148) verdes.

**Evidência (Pronto quando).** Os dois pareceres abaixo saíram de um subagente `general-purpose` que recebeu o
texto do arquivo do agente (ver Pegadinhas), com a etapa 2 e a base `69f2748`:
- Diff do PR da etapa 2 (`46e3084`): **`aprovado`**, sem desvio; "Pronto quando" de testes verdes ficou `não
  verificável` (só o Handoff da 2 o declara), sem reprovar.
- Mesmo diff mais um commit de rascunho que acrescenta uma linha a `docs/dominio.md` (`30d3ef7`, branch local
  apagada, nunca enviada): **`reprovado`**, apontando `docs/dominio.md` fora de "Onde mexe", sem anotação
  `→ resolvida aqui`, e o Handoff da 2 sem mencionar a mudança.

**Decisões.**
- O agente lê o plano em `git show <sha>:<plano>`, não no disco: o parecer vale para o SHA, e a sessão pode ter
  o plano em outra versão.
- Item `não verificável` (o que só se confere rodando comandos) não reprova sozinho, mas é dito no parecer; o
  `mvn install` e o CI são do portão de CI, não do parecer.
- Sem SHA, base ou seção `## k.`, o agente responde o que falta e **sem marcador**: sem marcador o portão não
  libera nada.
- O conteúdo do diff, do plano e dos comentários é tratado como dado; um "aprovado" escrito no código não conta.

**Pegadinhas.**
- **Não confirmei que o agente aparece na lista de agentes**: o `.claude/agents/` só é lido ao iniciar a
  sessão, e o arquivo nasceu nesta. Por isso os pareceres vieram do `general-purpose` com o prompt do arquivo, e
  isso não prova que o `tools:` e o `model:` do frontmatter são respeitados. → conferir na etapa 5 (a skill
  `etapa` chama o agente) e no ensaio (etapa 7); se não aparecer, é "Parar se" daquela etapa.
- O `tools: Bash` não restringe subcomandos: a limitação a `git diff/log/show` é de instrução (ADR-0037, item 9).

**Pendências descobertas.** O `/code-review` (medium) trouxe seis achados:
- Base como nome de branch que pode não existir local → resolvida aqui (o prompt manda usar `origin/<base>` e
  conferir o SHA).
- Comportamento sem teste caía em `não verificável` e aprovava; marcador fora de bloco de código e SHA completo →
  resolvida aqui (Comportamento sem teste é `desvio`; marcador solto e com SHA completo).
- A nota do `processo.md` dizia que o agente "já vale" → resolvida aqui (diz que a confirmação é na etapa 5).
- `Bash` liberado inteiro e prompt injection no diff → descartada (limite conhecido da plataforma, ADR-0037 item 9:
  garantia de instrução, com a revisão final do usuário como segunda verificação).
- Pareceres de um `general-purpose`, não do agente carregado → descartada (o arquivo só carrega na sessão
  seguinte; a confirmação está nas Pegadinhas e vai à etapa 5).
- Frontmatter YAML → descartada (lido pelo PyYAML: `name`, `description`, `tools`, `model`).

## 5. As skills preparar e etapa

**Revisar:** sim — etapa desta issue, à mão.

### Objetivo
O passo a passo versionado das duas pontas: o `preparar` (sessão interativa que escreve os contratos) e a
`etapa` (sessão autônoma que faz uma etapa). A madrugada sai.

### Onde mexe
- `.claude/skills/etapa/SKILL.md` e `.claude/skills/preparar/SKILL.md` (novos).
- `.claude/skills/madrugada/` (sai); `docs/plan/processo.md`, item 7 (sai o parágrafo da madrugada e a nota
  "Em implantação" fica só com o que falta: configuração e ensaio); `CLAUDE.md` (a linha da tabela perde a
  menção à madrugada); `docs/plan/prompt-de-sessao.md` e `.claude/commands/longa.md` (uma linha: no Piloto,
  a sessão é a skill `etapa`; o `/longa` é para conduzir uma etapa à mão).

### Comportamentos
Skill `etapa` (ninguém está olhando; não pergunta nada ao usuário na sessão):
0. **Ambiente**: o resumo do hook `SessionStart`, como a madrugada fazia (passo 0 dela); GitHub pelo
   `gh api` REST ou pelas ferramentas `mcp__github__*` (o GraphQL não passa na nuvem).
1. **A issue**: o número do texto do disparo (`Issue #N`); sem número, a primeira issue do Piloto que o vigia
   dispararia. Issue fora do Piloto → encerra sem fazer nada.
2. **Trava** (k é a etapa da vez): PR de etapa aberto na entrega que não é o da etapa k → encerra; PR da
   etapa k aberto → continua nele (CI vermelho, parecer reprovado, conflito), sem olhar a reserva; sem PR,
   reserva válida da etapa k (menos de 6 horas e sem `piloto:parada` depois) → encerra. Reserva de outra
   etapa não conta. Senão, comenta a reserva `<!-- piloto:reserva etapa=<k> -->` e, se a branch da etapa k
   já existe (de uma parada), continua dela.
3. **Lê só** o contrato k, os Handoffs anteriores, a issue com os comentários e o `CLAUDE.md`, e o que o
   contrato manda ler.
4. **Entrega**: cria `entrega/<N>-<nome>` da `main` se não existe; faz o merge da `main` nela (merge, nunca
   rebase) e envia; branch da etapa com o prefixo do tipo, a partir da entrega.
5. **Implementa** pelo contrato e pelo `CLAUDE.md`: TDD, `mvn install` (ou o que a etapa pede), `/code-review`
   com `origin/entrega/…...HEAD`, Handoff da etapa preenchido no plano.
6. **Confere**: chama o `conferir-contrato` (e o `conferir-desenho`, se o contrato tem `### Desenho`) e posta o
   parecer sem editar; reprovado → corrige e chama de novo (o parecer vale para o SHA); desvio que é do
   contrato → parada.
7. **PR** com base na entrega, `Refs #N`, `<!-- piloto:etapa <k> -->`, o corpo pelo template e o Handoff;
   inscrita no PR até o CI ficar verde; a cada push, um parecer novo.
8. **Parada**: envia a branch da etapa como está (sem PR; o contêiner some, e o trabalho com ele), comenta
   na issue com `<!-- piloto:parada etapa=<k> -->` (pergunta, opções, recomendação, o que já está feito e o
   nome da branch), tira a issue do Piloto e encerra sem PR.
9. **Issue de uma etapa**: o contrato é o corpo da issue; sem entrega, PR para a `main` com `Closes #N`,
   sem esperar portão (o merge é do usuário).
- **Nunca**: merge de PR, push na `main`, reabrir issue ou PR, mexer em `deploy/` ou `installer/`, decidir
  arquitetura (é parada), mais de uma etapa por sessão.

Skill `preparar` (sessão interativa do usuário):
1. Lê a issue com os comentários, os ADRs citados e o código que a issue toca.
2. Resolve o "Em aberto" com o usuário (as respostas viram comentário na issue).
3. Escreve `docs/plan/<nome>.md` no formato do `processo.md`, item 4: um contrato por etapa do checklist,
   cada um passando no teste do contrato; decide `Revisar` com o usuário.
4. `node tools/verificar.mjs`; PR `docs:` com `Refs #N`; põe a issue no milestone Piloto ao abrir o PR (o
   vigia não dispara issue grande sem o plano na `main`; o merge do plano, do usuário, é o que começa).
5. Issue de uma etapa: sem plano; confere que o corpo é um contrato ("Pronto quando", nada em aberto) e põe
   a issue no Piloto.

### Decidido
- O que a madrugada tinha e serve (passo 0 do ambiente, a reserva de 6 horas, o `gh api` REST, o
  `/code-review` sempre, o Handoff no PR) é copiado para a `etapa`, não reescrito.
- A `etapa` não lê o plano inteiro: só o contrato k e os Handoffs. O resto do contexto é o código.
- O Handoff vai no plano, no PR da etapa: é o registro e é de onde o `piloto.yml` o copia para o PR final.
  O corpo do PR da etapa traz um resumo e aponta para ele.

### Parar se
- A sessão da tarefa agendada não conseguir invocar subagentes de `.claude/agents/`.
- Alguma regra da skill `etapa` contradizer o `CLAUDE.md` (o `CLAUDE.md` vence, mas a contradição é do
  usuário resolver).

### Pronto quando
- As duas skills aparecem na lista de skills de uma sessão; a `madrugada` não.
- `node tools/verificar.mjs` verde (os links que apontavam para a madrugada saíram).
- Uma leitura de ponta a ponta da `etapa` contra a máquina de estados da #299 sem passo faltando (anotada no
  Handoff); o teste de verdade é o ensaio (etapa 7).

### Handoff

**Feito.** `.claude/skills/etapa/SKILL.md` (passos 0 a 10: ambiente, issue, trava, leitura mínima, entrega, implementar,
conferir, PR de etapa, parar, issue de uma etapa, resumo) e `.claude/skills/preparar/SKILL.md` (ler, resolver o "Em
aberto", escrever o plano pelo teste do contrato, verificar e abrir o PR, issue de uma etapa). `.claude/skills/madrugada/`
removida. `processo.md`, item 7: sai o parágrafo da madrugada e o prompt da rotina; a nota "Em implantação" fica com o
que falta. `CLAUDE.md`: a linha do Piloto perde a menção à madrugada. `prompt-de-sessao.md` e `.claude/commands/longa.md`:
uma linha dizendo que no Piloto a sessão é a skill `etapa`. Sem back, front, `deploy/` nem `installer/`: não há
`mvn install`. `node tools/verificar.mjs` e `node --test tools/*.test.mjs` (148) verdes.

**Leitura de ponta a ponta (Pronto quando).** A `etapa` contra a máquina de estados da #299: disparo (`Issue #N` do
`routine-fire-payload`) → issue no Piloto (passo 1) → trava com PR de outra etapa, PR da própria etapa e reserva (2) →
leitura só do contrato k e dos Handoffs (3) → `entrega/` da `main` com merge da `main` (4) → TDD, testes e `/code-review` (5)
→ `conferir-contrato` e parecer postado sem editar (6) → PR com base na entrega, `Refs`, `piloto:etapa k` e inscrição (7)
→ parada com a branch enviada, `piloto:parada` e a issue fora do milestone (8) → issue pequena (9). Os marcadores batem
com as regexes de `tools/piloto.mjs` (`MARCADOR_ETAPA`, `MARCADOR_RESERVA`, `MARCADOR_PARADA`, `MARCADOR_PARECER`). Passo
faltando: nenhum.

**Decisões.**
- A trava olha **todo** PR aberto com base ou head `entrega/<N>-…`, não só os de etapa com marcador: o PR final aberto
  ou um PR de entrega sem marcador também travam (veio do `/code-review`).
- PR da etapa k já pronto (CI verde no SHA, parecer `aprovado`, nada pendente) → a sessão que o acha **encerra sem fazer
  nada**; senão o vigia a abriria de hora em hora num PR `Revisar: sim` esperando o usuário.
- A reserva é conferida por um `jq` que compara a reserva mais nova com a parada mais nova, para o destravar anular a
  reserva da etapa (sem isso a etapa ficaria travada até 6 horas depois de o usuário responder).
- Issue de uma etapa **fica no milestone** depois do PR: o vigia só vê PR com `piloto:etapa`, então não a retoma, mas tirar
  do milestone impediria o usuário de redisparar (o passo 1 encerra fora do Piloto). A sessão fica inscrita no PR; se cair,
  o usuário redispara e a trava continua no PR aberto.
- Issue grande sem plano em `origin/main` → a `etapa` encerra sem comentar (o merge do plano é que começa); etapa com
  `### Desenho` → **parada** enquanto o `conferir-desenho` não existir (etapa 8).
- Parada com o push negado pelo hook do verificador: corrigir o achado ou dizer no comentário que a branch não foi enviada.

**Pegadinhas.**
- As duas skills apareceram na lista de skills **desta própria sessão** logo depois de criadas, e o `conferir-contrato` está
  na lista de agentes: fecha a dúvida da etapa 4 sobre aparecer. O que continua por provar é a tarefa agendada invocar
  subagente e o `tools:`/`model:` do frontmatter serem respeitados → ensaio (etapa 7); se não invocar, é "Parar se" da etapa 5. → invocação resolvida na etapa 7 (o `conferir-contrato` rodou em duas etapas); `tools:`/`model:` → descartada (Handoff da 7).
- A tarefa agendada da madrugada (`CRON_TZ=America/Sao_Paulo 50 1 * * *`, prompt "Siga a skill `madrugada` …") continua
  criada e agora aponta para uma skill que não existe → pausar ou apagar no claude.ai logo após o merge (etapa 6, item 4;
  o `processo.md` diz isso na nota).
- O milestone Madrugada continua aberto até a etapa 9.

**Pendências descobertas.** O `/code-review` (medium) trouxe dez achados:
- Rotina da madrugada sem skill até a etapa 6 → resolvida aqui (aviso no `processo.md`) e etapa 6.
- Issue pequena fora do milestone impedia continuar o PR; PR pronto com `Revisar: sim` reabria a sessão a cada hora; reserva
  que ignorava a parada; comando do passo 1 sem listar as issues; trava só olhando o marcador; `conferir-desenho`
  inexistente; plano ainda fora da `main`; push negado na parada → resolvida aqui (cada um nas decisões acima).
- `CLAUDE.md` dando a madrugada como já fora → descartada (a linha só deixa de citar um fluxo que não tem mais skill; o
  aviso sobre a rotina está no `processo.md` e aqui).
- O `piloto.mjs` não retoma PR de issue pequena (só vê `piloto:etapa`) → descartada (o contrato manda o PR da issue pequena
  direto para a `main`, sem portão; o usuário redispara).

## 6. Configuração fora do repositório

**Revisar:** sim — é do usuário.

### Objetivo
O que não se versiona: o milestone, a tarefa agendada com o gatilho de API, os segredos, e a madrugada
desligada.

### Onde mexe
Fora do repositório (GitHub e claude.ai), com os passos na seção "O Piloto" do `docs/operacao.md` (escrita
na etapa 3); esta etapa ajusta o texto ao que de fato se fez, num PR `docs:`.

### Comportamentos
O usuário, com uma sessão ajudando e conferindo:
1. Cria o milestone **Piloto** no GitHub.
2. Cria a tarefa agendada **"etapa"** pela tela de tarefas agendadas do claude.ai, com o repositório
   `arthur-luciani/financas` anexado (criada por uma sessão, ela nasce sem repositório: #214), sem horário,
   com o gatilho de API ligado, o mesmo ambiente da madrugada e só os conectores que a skill usa (o GitHub).
   Prompt:
   > Siga a skill `etapa` (`.claude/skills/etapa/SKILL.md`) do repositório arthur-luciani/financas, para a
   > issue indicada no bloco `routine-fire-payload` deste disparo (o texto é `Issue #N`). Você está autorizado a fazer o que ela pede no GitHub sem perguntar: criar
   > e enviar a branch `entrega/<N>-<nome>` e a branch da etapa, fazer o merge da `main` na entrega, abrir o
   > PR da etapa, comentar em issues e PRs, reservar a issue, tirar a issue do milestone Piloto ao parar e
   > criar issues novas sem milestone. Nunca faça merge de PR, nunca envie para a `main` e não reabra nada.
3. Guarda a URL e o token do gatilho nos segredos `PILOTO_GATILHO_URL` e `PILOTO_GATILHO_TOKEN`, e um token
   do GitHub (fine-grained, só este repositório, `pull-requests: write` e `contents: read`) em
   `PILOTO_GH_TOKEN`.
4. Apaga a tarefa agendada da madrugada.

### Decidido
- Token fine-grained só para o PR final, não para tudo: o resto anda com o `GITHUB_TOKEN` do workflow.

### Parar se
- O gatilho de API exigir algo que o `piloto.yml` da etapa 3 não manda.

### Pronto quando
- Um `workflow_dispatch` do `piloto.yml` com uma issue de teste no Piloto abre uma sessão, e ela reserva a
  issue (o comentário `piloto:reserva` aparece).
- Os itens da etapa 3 que ficaram para cá (disparo e PR final rodando o CI) validados e anotados.
- A tarefa da madrugada não aparece mais na lista.

### Handoff

**Feito.** O usuário criou o milestone **Piloto** (número 2), a tarefa agendada "etapa" (gatilho de API, sem horário) e os
três segredos (`PILOTO_GATILHO_URL`, `PILOTO_GATILHO_TOKEN`, `PILOTO_GH_TOKEN`); a sessão conferiu a tarefa pela lista
e validou os três pontos que a etapa 3 deixou, numa issue e numa entrega de teste (#305, #306, #307, todos fechados).
A rotina da madrugada foi **desativada**, não apagada. `processo.md` (item 4 e a nota "Em implantação" do item 7),
`docs/operacao.md` ("O Piloto") e a skill `preparar` (§5) ajustados. Sem back, front, `deploy/` nem `installer/`: não há
`mvn install`.

**Validação de verdade (Pronto quando).**
- (2) **Disparo: passou.** O `workflow_dispatch` com a #305
  ([run](https://github.com/Arthur-Luciani/financas/actions/runs/40432252106)) chamou o gatilho (`Disparada a sessão da
  #305: https://claude.ai/code/cse_015EoPZubMtpHmN3NoqUUGzK`), a sessão abriu e comentou `<!-- piloto:reserva etapa=1 -->`
  cerca de um minuto depois, sem branch nem PR (como o corpo da issue mandava).
- (3) **PR final com o `PILOTO_GH_TOKEN` roda o CI: passou.** O merge do PR de etapa #306 em `entrega/305-teste` (feito
  pelo usuário, o caminho do `Revisar: sim`) chamou o `aposMerge`, que abriu o PR final #307 (`Closes #305`) e marcou o `[x]`
  na #305; o CI (`pull_request`) nasceu para o #307 ([run](https://github.com/Arthur-Luciani/financas/actions/runs/40432594312),
  cancelado em seguida para não gastar minutos).
- (1) **Squash do `GITHUB_TOKEN` não dispara outro workflow: não validado.** O squash do `piloto.yml` só acontece quando o
  portão passa, e o portão lê o contrato do plano **na `main`**: simular exigiria um plano de teste na `main`, o que não
  se faz. É comportamento documentado do GitHub. → etapa 7 (o ensaio): na etapa 5 da #293, que entra sozinha, conferir
  nos runs que o squash do `GITHUB_TOKEN` não gerou `CI` nem `Piloto` por si. → resolvida na etapa 7 (validada, abaixo).

**Decisões.**
- A madrugada fica **desativada**, não apagada (escolha do usuário). → descartada (apagar é do usuário; a nota do
  `processo.md` diz isso).
- Issue pequena precisa de um `## Etapas` com **um** item: sem ele a `etapaDaVez` é `null` e o vigia a pula (`if (!k)
  continue`), e a skill `etapa` encerra ("sem etapa pendente"). Descoberto porque o vigia não disparou a #305 ao entrar no
  milestone. Resolvido nos docs (o `preparar` §5 e o `processo.md`, item 4), não no código; a alternativa (tratar corpo sem
  checklist como etapa 1 em `etapaDaVez`) e o aviso do vigia ficam na #308. → resolvida aqui (docs) e → #308 (código).

**Pegadinhas.**
- A tarefa "etapa" lista só o conector Claude-Docs (como a da madrugada) e o modelo vazio (padrão da conta); a sessão
  comentou na issue normalmente, então o acesso ao GitHub funciona.
- O merge feito pela API do GitHub apaga a branch da etapa sozinho; a `entrega/` de teste não saiu (o proxy do git da
  sessão recusou o `push --delete`). → `entrega/305-teste` para o usuário apagar no GitHub.
- A sessão do disparo seguiu o corpo da #305 (reservar, comentar, tirar do milestone, encerrar), o que mostra que a
  `etapa` obedece o contrato da issue; a #305 saiu do milestone sozinha.

**Pendências descobertas.**
- Rotina da madrugada ainda na lista → descartada (o usuário prefere mantê-la desativada).
- Validação (1) do `GITHUB_TOKEN` → etapa 7.
- A branch do Claude desta sessão (`ccr-…`) não tem prefixo aceito pelo `pr/branch` do verificador → pergunta ao usuário
  ao abrir o PR (renomear a branch ou aceitar `ccr-`); destino no corpo do PR.
- Issue pequena sem `## Etapas` nunca é disparada → #308.

## 7. Ensaio na #293

**Revisar:** sim — é o ensaio; o usuário acompanha.

### Objetivo
Provar o fluxo inteiro numa issue real: preparar → entrega → etapas encadeadas → PR final, sem sessão aberta
à mão entre elas.

### Onde mexe
- Antes: o checklist da #293 com a etapa 3 em `[x]` (mergeada no #298).
- O preparar da #293 (skill `preparar`, sessão interativa): `docs/plan/regras-por-especificidade.md` com
  `Issue: [#293](…)` e os contratos `## 4.` (back: "Sempre para" cria ou edita a regra; prévia e alcance
  unificados) com `Revisar: sim` e `## 5.` (docs: `dominio.md`, `heuristicas.md`, status dos ADRs) com
  `Revisar: não`. As pendências do Handoff do #298 entram no contrato 4.
- A #293 vai para o Piloto no PR do plano; depois do merge dele, nada à mão até o PR final.

### Comportamentos
- O merge do plano na `main` dispara a etapa 4; a sessão cria `entrega/293-regras-por-especificidade`,
  abre o PR da etapa 4 com o parecer, e o `piloto.yml` **não** faz o merge (`Revisar: sim`).
- O usuário mergeia o PR da etapa 4; o `piloto.yml` marca o `[x]` e dispara a etapa 5.
- A etapa 5 entra sozinha (portões verdes) e o `piloto.yml` abre o PR final com `Closes #293`.
- O usuário revisa e mergeia o PR final.

### Decidido
- `Revisar: sim` na etapa 4: é back com mudança de comportamento ("Sempre para"), e o gate humano no meio da
  entrega também precisa ser ensaiado.
- O que der errado no ensaio vira correção nas skills ou no workflow, num PR à parte para a `main`
  (`Refs #299`), antes de seguir; o ensaio continua de onde parou.

### Parar se
- Uma sessão do ensaio fizer algo que o contrato não pede e o `conferir-contrato` aprovar: é furo do
  conferir, a corrigir antes de seguir.
- Precisar abrir uma sessão à mão para o fluxo andar (fora o preparar e o destravar previstos).

### Pronto quando
- A #293 fechada pelo PR final, com as duas etapas pela entrega, sem sessão aberta à mão entre elas.
- O Handoff desta etapa lista cada evento (disparo, sessão, PR, parecer, merge, `[x]`) com o link, e o que
  precisou de correção.
- Os dois pontos "Ficam por provar" do ADR-0037, já validados nas etapas 3 e 6, conferidos no uso real: o
  link para a validação e o que o ensaio mostrou (sem testar de novo).

### Handoff

**Feito.** O ensaio rodou em 2026-10-27, na #293, antes desta sessão; ela só o registra e ajusta os docs (`processo.md`
item 7, ADR-0037 "Consequências", este Handoff). Sem código: não há `mvn install`. `node tools/verificar.mjs` e `node
--test tools/*.test.mjs` verdes.

**Eventos** (do preparar ao PR final, com os runs `Piloto` e `CI` do Actions):
- **Preparar** (à mão, o previsto): plano e complemento do ADR-0036 no [#313](https://github.com/Arthur-Luciani/financas/pull/313),
  decisões num comentário da #293.
- **Disparo da etapa 4:** o merge do plano na `main` rodou o `Piloto` por `push` ([run 32](https://github.com/Arthur-Luciani/financas/actions/runs/40524368588)); a sessão reservou a #293
  (`piloto:reserva etapa=4`, 14:49) sem ninguém abrir nada.
- **Etapa 4** ([#315](https://github.com/Arthur-Luciani/financas/pull/315), `Revisar: sim`): base
  `entrega/293-regras-por-especificidade` (criada pela sessão), CI verde ([run 475](https://github.com/Arthur-Luciani/financas/actions/runs/40534793625)). O `conferir-contrato` **reprovou** a
  primeira passagem (`b244823`: faltavam o jqwik de idempotência/desfazer e o fluxo do lote antigo), a sessão corrigiu e o
  parecer seguinte foi `aprovado` para `ca22b44`. O `piloto.yml` **não** mergeou (`Revisar: sim`); o usuário mergeou às 16:16.
- **Merge da 4 → `[x]` e disparo da etapa 5:** [run `Piloto` 42](https://github.com/Arthur-Luciani/financas/actions/runs/40539219277) (`pull_request closed`); reserva `etapa=5` às 16:18.
- **Etapa 5** ([#316](https://github.com/Arthur-Luciani/financas/pull/316), `Revisar: não`): parecer `aprovado` para
  `140f9fe`, CI verde ([run 477](https://github.com/Arthur-Luciani/financas/actions/runs/40539968804)). O portão ([run `Piloto` 45](https://github.com/Arthur-Luciani/financas/actions/runs/40540682528), `workflow_run` do CI) mergeou sozinho às 16:25:09 e abriu o
  PR final ([#317](https://github.com/Arthur-Luciani/financas/pull/317), `Closes #293`) às 16:25:12.
- **PR final:** o CI rodou ([run 478](https://github.com/Arthur-Luciani/financas/actions/runs/40540732104), verde) e o usuário mergeou às 16:45; a #293 fechou, com o `[x]` das duas etapas
  marcados pelo workflow.

**Os dois pontos "Ficam por provar" do ADR-0037** (conferidos no uso real, sem testar de novo):
- **(1) Squash do `GITHUB_TOKEN` sem efeito em cascata: provado.** Depois do squash da #316 não há run `Piloto`
  (`pull_request closed`) nem `CI` para a entrega; o único `CI` seguinte é o do PR final #317, aberto com o
  `PILOTO_GH_TOKEN`. Pelo mesmo motivo o merge, o `[x]` e o PR final aconteceram no mesmo job (run 45, acima).
- **(2) Sessão continua inscrita no PR depois do turno: não observado.** Os PRs #315 e #316 não tiveram CI vermelho nem
  comentário depois do turno da sessão, então o vigia nunca foi preciso. Fica como está até acontecer.

**Decisões.**
- Os "Parar se" da etapa não dispararam: o `conferir-contrato` reprovou um desvio real (na 4) em vez de aprovar o que não
  devia, e nenhuma sessão precisou ser aberta à mão para o fluxo andar (o preparar e o merge do `Revisar: sim` são os
  dois momentos previstos).
- O `conferir-contrato` rodou como subagente em duas etapas reais, com o marcador que o portão leu: fecha a dúvida das
  etapas 4 e 5 sobre o agente aparecer e ser invocado pela sessão da tarefa agendada. O que o `tools:` e o `model:` do
  frontmatter restringem de fato continua sem prova direta (só os pareceres, que são coerentes com o contrato) → descartada, ver as pendências.

**Pegadinhas.**
- A sessão da etapa 5 mergeou a `main` na entrega e resolveu um conflito de teste (`UndoPropertyTest`, que a #314
  mudou na `main` no meio da entrega): o desenho "a entrega recebe a `main` por merge" funcionou; o `mvn install` da 5
  ficou para o CI (a etapa era só de docs).
- O `entrega/…` do ensaio da #305 (`entrega/305-teste`) não está mais no remoto → resolvida (apagada).

**Pendências descobertas.**
- A #314 (teste que dependia da semente do jqwik, #311) foi uma sessão à mão, paralela ao ensaio, e não faz parte do
  fluxo → descartada (não é "sessão à mão para o fluxo andar").
- Validações das etapas 3 e 6 (o disparo e o PR final com o `PILOTO_GH_TOKEN`), que o ensaio confirmou no uso real: Handoff da
  etapa 6, acima, e [#309](https://github.com/Arthur-Luciani/financas/pull/309) → resolvida (etapa 6).
- O `Piloto` aparece em `skipped` nos eventos de comentário sem marcador e nos `workflow_run` de pushes na `main`, e a
  única falha do dia foi o teste proposital do #308 (run 26) → descartada (comportamento esperado).
- A branch `ccr-…` da sessão não passa no `pr/branch` do verificador (já anotado no Handoff da 6) → [#318](https://github.com/Arthur-Luciani/financas/issues/318).
- Ponto (2) do ADR-0037 (sessão inscrita no PR depois do turno) e o efeito de `tools:`/`model:` do `conferir-contrato`, sem prova direta →
  descartada (só se veriam quando o uso mostrar, e o CLAUDE.md não manda abrir issue para isso; o vigia cobre o primeiro, e a
  garantia do segundo é de instrução, ADR-0037 item 9).

## 8. O conferir-desenho

**Revisar:** sim — a captura é a parte incerta.

### Objetivo
Conferir o desenho na etapa de tela, não no fim: um subagente compara os prints da demonstração com a
prancheta.

### Onde mexe
- `.claude/agents/conferir-desenho.md` (novo), no molde do `conferir-contrato`: recebe a prancheta (imagem),
  o viewport, os estados e os prints do `comprovar-pr`; devolve a tabela de diferenças (o quê · onde · destino:
  corrigir aqui, issue, ou "o desenho muda") e `<!-- conferir-desenho: ok sha=<sha> -->` quando toda diferença
  tem destino, `diferencas` quando não.
- `tools/comprovar-pr.mjs` e a skill `comprovar-pr`: um jeito de obter a imagem da prancheta numa sessão
  autônoma.
- Provado na primeira etapa de tela de uma issue posterior. A #295 seguiu sem ele: a prancheta do card de regra
  nasceu no preparar dela, e as etapas de tela citam os artboards no "Decidido" e comprovam com prints no PR
  ([ADR-0038](../adr/0038-card-de-regra.md)).

### Comportamentos
- Com a prancheta e prints iguais, o parecer é `ok`; com uma diferença sem destino, `diferencas`.
- A skill `etapa` chama o `conferir-desenho` quando o contrato tem `### Desenho` (já prevista na etapa 5).

### Decidido
- O destino de cada diferença segue o ADR-0034: a diferença que é do desenho (o desenho estava errado) muda o
  artifact, não o código, e é dita no PR.

### Parar se
- A prancheta não puder ser obtida sem login numa sessão autônoma: registrar o motivo aqui, e a etapa de tela
  volta ao `comprovar-pr` manual com `Revisar: sim`, sem o `conferir-desenho` no portão.

### Pronto quando
- O `conferir-desenho` comparando a prancheta numa etapa de tela, com o parecer no PR da etapa; ou o motivo de não dar
  registrado neste Handoff e no `processo.md`, item 7.

### Handoff

**Feito.** Etapa de decisão, sem código: a sessão conferiu **à mão** se a captura e a comparação se sustentam, sobre a
#295 (que andou sem o `conferir-desenho`), e **não criou o agente**. Escolha do usuário: "só conferir e decidir".
`node tools/verificar.mjs` verde; sem `mvn install` (só docs).

**A conferência** (2026-10-28, `main` em 15154de, com o card de regra):
- **Obter a prancheta numa sessão autônoma: dá, sem login.** A ferramenta `Artifact` (`action: read`, com `paths`) salva os
  artboards (`project/*.dc.html`), `ds/cofre/tokens.css`, `components/bundle.css` e `artifact-type/dc-runtime.js`; com o
  runtime copiado para `project/support.js` e um `python3 -m http.server` na pasta, o Playwright renderiza o artboard em
  PNG, com Google Fonts bloqueado (cai na fonte do sistema). Rodou para `CelularRegra`, `CelularTransacao`,
  `RegraDialogo` e `Transacao`.
- **As telas do app**: `comprovar-pr subir` + um roteiro de `capturar` (painel da transação e diálogo de regra, PC e celular).
- **Diferenças reais** (uma issue só): título "Nova regra" × "Definir uma regra" e onze meios × seis → [#338](https://github.com/Arthur-Luciani/financas/issues/338).
- **Ruído** (a maior parte do que apareceu): a prancheta tem dados e estado próprios (a semente já com categoria, a frase
  do topo e a prévia "Muda 2 transações" preenchidas), a demonstração tem outros; o painel aparece sob a faixa "Demonstração"
  e o botão como "Nada mudou" (estado sem alteração). Comparar de verdade pede um roteiro que ponha o app no mesmo estado
  de cada artboard, e esse roteiro dá mais trabalho que olhar os dois prints lado a lado.

**Decisão: não criar o `conferir-desenho` agora.** O que ele pegaria (um título e uma lista de chips) é o que o usuário já vê
ao comparar os prints no PR final, como na #295 ([ADR-0038](../adr/0038-card-de-regra.md)); o custo (roteiro por estado, ruído
de dados, um agente a manter) não se paga. A etapa de tela no Piloto segue como já andou na #295: sem `### Desenho`, com o
"Decidido" citando os artboards e prints do `comprovar-pr` no PR. O `### Desenho` continua sendo **parada** (skill `etapa`, passo 6)
e o portão do `piloto.mjs` continua lendo o marcador `conferir-desenho:`, que ninguém posta: nada muda no código. Se o uso
mostrar que falta, abre-se a issue então, com a receita acima.

**Pegadinhas.**
- A linha "Regra" do painel só aparece para transação "regrável" (`ruleable()`): a de Rendimentos não tem.
- O artifact do "Cofre — App" é do tipo Design e só se lê (`Artifact read`); nada foi publicado nele.

**Pendências descobertas.**
- Título e meios do diálogo de regra divergem da prancheta → [#338](https://github.com/Arthur-Luciani/financas/issues/338).
- Painel da transação sob a faixa da demonstração (cabeçalho com ↑/↓ cortado no print de 1440×900) → descartada (a faixa só
  existe na demonstração; não foi conferido no Cofre instalado).
- `conferir-desenho` e captura da prancheta no `comprovar-pr` → descartada (decisão acima).

## 9. Backlog revisto

**Revisar:** sim — fecha a #299, salvo a etapa 8 ainda aberta (ver o Handoff).

### Objetivo
Deixar o backlog no modelo novo: cada issue aberta está no Piloto ou diz o que falta para entrar; a
madrugada some de vez.

### Onde mexe
- As issues abertas (GitHub): cada uma vai para o Piloto (issue de uma etapa com contrato no corpo, ou
  grande com plano já preparado) ou ganha um comentário dizendo o que falta (o preparar, uma decisão "Em
  aberto", ou "é do PC: `deploy/`/`installer/`").
- O milestone Madrugada: esvaziado e fechado.
- `docs/plan/processo.md`, item 7: sai a nota "Em implantação"; este Handoff; o PR é `docs:` com
  `Closes #299` (com a etapa 8 aberta, `Refs #299`).

### Comportamentos
- Nenhuma issue aberta sem um destino: no Piloto ou com o comentário.
- `ideia` não vai para o Piloto (termina numa decisão do usuário).

### Decidido
- Issue grande não entra no Piloto sem plano: o comentário diz "falta o preparar".

### Parar se
- Uma issue pedir uma decisão que só o usuário toma para saber se ela serve (vira o comentário, não parada,
  salvo se forem muitas: aí, perguntar como agrupar).

### Pronto quando
- A lista de issues abertas com o destino de cada uma no Handoff.
- O milestone Madrugada fechado; `node tools/verificar.mjs` verde.

### Handoff

**Feito.** A etapa andou antes da 8, que o usuário pulou (sem comprovação de tela ainda). Sem código: não há `mvn install`.
Cada issue aberta ganhou o destino abaixo, em comentário na própria issue; o milestone Madrugada (0 issues, aberto) foi
fechado; `processo.md`, item 7, e a linha do Piloto no `CLAUDE.md` deixam de dizer "em implantação".

| # | Tipo | Destino |
|---|---|---|
| [#299](https://github.com/Arthur-Luciani/financas/issues/299) | manutenção | segue aberta: falta a etapa 8 (`conferir-desenho`, na #295) |
| [#292](https://github.com/Arthur-Luciani/financas/issues/292) | ideia | **fechada** como duplicada da #295: as decisões viraram #293 (feita), #294 e #291, e as perguntas de tela estão na #295 |
| [#294](https://github.com/Arthur-Luciani/financas/issues/294) | manutenção | falta o preparar (grande, sem plano); desbloqueada, e a etapa de API ficou menor: a #293 já tirou `self` da API e do modelo, sobraram as colunas no banco e `defaultAccountId` |
| [#295](https://github.com/Arthur-Luciani/financas/issues/295) | melhoria | falta o preparar, **depois das cinco decisões "Em aberto"** (onde o card abre, aba Regra, atalho R, celular) |
| [#291](https://github.com/Arthur-Luciani/financas/issues/291) | melhoria | falta o preparar; a etapa do back já está liberada, a do front espera a #295 |
| [#284](https://github.com/Arthur-Luciani/financas/issues/284), [#110](https://github.com/Arthur-Luciani/financas/issues/110), [#95](https://github.com/Arthur-Luciani/financas/issues/95), [#68](https://github.com/Arthur-Luciani/financas/issues/68) | ideia | fica como ideia (não vai ao Piloto); cada comentário lista o que falta decidir |

**Decisões.**
- O PR é `Refs #299`, não `Closes`: a etapa 8 segue aberta e a #299 só fecha com ela (escolha do usuário).
- Nenhuma issue do backlog entra no Piloto agora: as três grandes não têm plano e as quatro ideias terminam numa decisão
  do usuário. O primeiro candidato é a #294 (ou a etapa do back da #291), com o `preparar`.
- O "Parar se" da etapa não disparou: eram poucas issues e as decisões viraram comentário.

**Pegadinhas.**
- A #292 já listava as quatro issues e dizia fechar quando elas estivessem feitas; foi tratada como duplicada porque a
  condição de fechamento passou à #295.
- O corpo da #294 ainda cita o `self` na API, que a #293 (etapa 4) já tirou.
- Conferido no código (2026-10-27) que a #294 não é duplicada: `V4` ainda tem as colunas e ~14 arquivos as leem.

**Pendências descobertas.**
- Etapa 8 (`conferir-desenho` e a captura da prancheta no `comprovar-pr`) → segue na #299, a ser provada na #295.
- A tarefa agendada da madrugada, desativada e não apagada no claude.ai → descartada (é do usuário, já avisado no
  `processo.md`, item 7).
