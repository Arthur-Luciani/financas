# Piloto mais legível

Issue: [#514](https://github.com/Arthur-Luciani/financas/issues/514). Decisões:
[ADR-0049](../adr/0049-piloto-legivel.md), que substitui em parte o [ADR-0037](../adr/0037-fluxo-autonomo.md).
Processo: [`processo.md`](processo.md), itens 4 e 7.

O Piloto continua fazendo o mesmo trabalho, mas passa a ser fácil de acompanhar:

- o estado de cada issue fica escrito num arquivo, e só o workflow escreve nele;
- a sessão avisa o workflow por evento, sem comentar na issue;
- um GitHub App pessoal fala na issue, com um painel e paradas num formato fixo;
- comandos substituem o milestone.

**Fora do escopo:**
- levar o mecanismo para outro repositório ou transformá-lo em plugin;
- o PR de etapa e o parecer com outro nome que não o do usuário (a sessão não tem o token do App);
- paralelismo de etapas ou de issues;
- mudar os portões do merge.

## Como usar

Esta issue anda **no próprio Piloto**, como qualquer outra. Isso funciona porque nada do que ela muda vale antes
do PR final:

- as etapas entram na `entrega/514-piloto-legivel`, e a `main` só recebe tudo no PR final, com o merge do usuário;
- o `piloto.yml` sempre roda o `tools/piloto.mjs` da `main`, então o portão, o `[x]` e o disparo de cada etapa são
  os de hoje;
- a sessão de cada etapa segue a skill `etapa` de hoje e mexe na nova só na branch dela.

**Todas as etapas estão com `Revisar: não`.** A revisão é o PR final. Há também uma razão mecânica: o merge que o
usuário faz numa etapa (o caminho do `Revisar: sim`) dispara o evento `pull_request`, que roda o `piloto.yml` **da
entrega**. Esse arquivo muda em todas as etapas. Já o merge pelo portão vem do `workflow_run` e do
`issue_comment`, que rodam o da `main`.

**A virada é o merge do PR final.** Daí em diante vale o fluxo novo:
- uma issue que estivesse no meio do Piloto antigo recomeça com `/piloto iniciar`; a transição a leva ao PR que
  ela tiver aberto;
- o primeiro uso real é o ensaio, e o que ele mostrar de errado vira `bug`;
- antes do merge, o usuário cria o GitHub App e grava os segredos (etapa 3), senão o App não fala.

| # | Etapa | Depende de |
|---|---|---|
| 1 | [A máquina de estados](#1-a-máquina-de-estados) | — |
| 2 | [Os eventos da sessão](#2-os-eventos-da-sessão) | 1 |
| 3 | [O App na issue](#3-o-app-na-issue) | 1 |
| 4 | [Os comandos e a saída do milestone](#4-os-comandos-e-a-saída-do-milestone) | 2, 3 |

## Vocabulário fixo

Os nomes abaixo valem para todas as etapas. A etapa que precisar mudar um deles muda aqui também, no mesmo PR.

| Coisa | Nome |
|---|---|
| Branch do estado | `piloto`, sem histórico em comum com a `main` (nasce de um commit sem pai, com um `README.md` que diz para que serve) |
| Arquivo do estado | `estado/<N>.json` na branch `piloto` |
| Função da máquina | `transicao(estado, evento, contexto)` em `tools/piloto.mjs`, testada em `tools/piloto.test.mjs` |
| Evento da sessão | `repository_dispatch` com `event_type: piloto` e `client_payload: { issue, etapa, evento, dados }` |
| Eventos da sessão | `comecei`, `parei`, `pr` |
| Comandos | `/piloto iniciar`, `/seguir <decisão>`, `/piloto pausar`, `/piloto status` (comentário de `OWNER` na issue, primeira linha) |
| Segredos do App | `PILOTO_APP_ID`, `PILOTO_APP_CHAVE` (a chave privada, em PEM) |
| Segredos que ficam | `PILOTO_GATILHO_URL`, `PILOTO_GATILHO_TOKEN` |
| Segredo que sai | `PILOTO_GH_TOKEN` (substituído pelo App, etapa 3) |
| Marcadores que ficam | `<!-- piloto:etapa <k> -->` (corpo do PR de etapa), `<!-- conferir-contrato: aprovado sha=<sha> -->` ou `reprovado` (comentário no PR) |
| Marcadores novos | `<!-- piloto:painel -->` (o comentário do painel), `<!-- piloto:parada etapa=<k> -->` (agora escrito pelo App) |
| Marcadores que saem | `<!-- piloto:reserva etapa=<k> -->`, `<!-- piloto:invalida -->`, `<!-- conferir-desenho: … -->` |
| Prazos | `DISPARO_HORAS = 1`, `SEM_SINAL_HORAS = 6`, `PARADO_HORAS = 2`, `MAX_TENTATIVAS = 3` |

## O arquivo do estado

```json
{
  "versao": 1,
  "issue": 483,
  "estado": "parada",
  "etapa": 2,
  "desde": "2026-11-07T21:55:23Z",
  "tentativas": 0,
  "entrega": "entrega/483-racha",
  "pr": null,
  "painel": 6713084194,
  "sessao": "https://claude.ai/code/…",
  "pergunta": {
    "texto": "Desfazer o lote deve apagar o favorecido que já existia antes dele?",
    "porque": "O contrato manda desfazer apagar o favorecido, mas ele nasce fora do lote.",
    "opcoes": [
      { "letra": "A", "texto": "Desfazer remove a regra e devolve a conta; o favorecido fica", "recomendada": true },
      { "letra": "B", "texto": "O favorecido só nasce no lote", "recomendada": false }
    ],
    "feito": "Tudo o mais da etapa, na branch feat/483-regra-primeiro-pix.",
    "branch": "feat/483-regra-primeiro-pix"
  },
  "resposta": null,
  "anterior": null,
  "historico": [
    { "em": "2026-11-07T21:55:23Z", "de": "executando", "para": "parada", "evento": "parei", "nota": "etapa 2" }
  ]
}
```

- `entrega` é `null` na issue de uma etapa só.
- `pr` é o PR de etapa aberto (ou o PR final, em `entrega_aberta`).
- `painel` é o id do comentário do painel.
- `sessao` é a URL que o gatilho devolveu no último disparo.
- `pergunta` nasce em `parada` e, depois do `/seguir`, fica ao lado da `resposta` (a sessão seguinte lê nela as
  opções e a recomendada), até o merge da etapa. `resposta` é o texto do último `/seguir`, até o merge da etapa.
- `anterior` existe só em `pausada`.
- O `historico` guarda as últimas 200 transições.

## A máquina de estados

**Estados:**

| Estado | Quer dizer |
|---|---|
| `aguardando_plano` | o usuário pediu `/piloto iniciar`, mas a issue é grande e o plano ainda não está na `main` |
| `disparada` | a sessão da etapa foi pedida ao gatilho e ainda não disse `comecei` |
| `executando` | a sessão disse `comecei` (é a reserva de hoje) |
| `parada` | a sessão parou e espera um `/seguir` |
| `em_revisao` | o PR da etapa está aberto: o portão decide, ou o usuário (`Revisar: sim`, ou a issue de uma etapa, cujo PR vai para a `main`) |
| `entrega_aberta` | todas as etapas estão na entrega, e o PR final espera o usuário |
| `pausada` | o usuário pediu `/piloto pausar` |
| `concluida` | a issue foi fechada |

**Eventos** (de onde vêm):

| Evento | Origem |
|---|---|
| `iniciar` | `/piloto iniciar`, ou `workflow_dispatch` com o número da issue |
| `seguir` `{ texto }` | `/seguir <texto>` |
| `pausar` | `/piloto pausar` |
| `status` | `/piloto status` |
| `plano` | `push` na `main` em `docs/plan/**` que traz o plano da issue |
| `comecei` | a sessão |
| `parei` `{ pergunta }` | a sessão |
| `pr` `{ numero }` | a sessão |
| `aprovado` `{ numero }` | o portão passou (CI, comentário de parecer ou vigia) |
| `mergeada` `{ numero, etapa }` | o merge da etapa na entrega, pelo workflow ou pelo usuário |
| `relogio` `{ prParado }` | o `schedule` (o vigia); `prParado` é o motivo do portão, se o PR está parado há mais de `PARADO_HORAS` por motivo da sessão |
| `fechada` | a issue foi fechada (`issues: closed`) |

O `contexto` da `transicao` traz o que ela não guarda: `agora`, o contrato da issue (`contratoDaIssue`), se o
plano está na `main`, a etapa da vez pelo checklist, se ela é a última, o nome da entrega e o PR de etapa aberto
da etapa da vez (`prDaEtapa`), se houver.

**Transições.** Uma linha por par. Tudo o que não está aqui é inválido: o estado não muda, e o efeito é
`reagir: confuso` para um comando ou um `::warning::` no log para os outros eventos.

| De | Evento | Condição | Para | Efeitos |
|---|---|---|---|---|
| sem estado, `pausada`, `concluida` | `iniciar` | contrato inválido | (igual) | `comentar: recusa` com as faltas |
| sem estado, `pausada`, `concluida` | `iniciar` | grande, sem plano na `main` | `aguardando_plano` | `reagir: entendi`, `painel` |
| sem estado, `pausada`, `concluida` | `iniciar` | há `prDaEtapa` | `em_revisao` | `reagir: entendi`, `painel` (guarda o `pr`) |
| sem estado, `pausada`, `concluida` | `iniciar` | pequena, ou plano na `main` | `disparada` | `reagir: entendi`, `disparar`, `painel` |
| `aguardando_plano` | `plano` | — | `disparada` | `disparar`, `painel` |
| `disparada` | `comecei` | — | `executando` | `painel` |
| `disparada`, `executando` | `parei` | — | `parada` | `comentar: parada`, `painel` |
| `disparada`, `executando` | `pr` | — | `em_revisao` | `painel` (tentativas voltam a 0) |
| `parada` | `seguir` | — | `disparada` | `reagir: entendi`, `disparar`, `painel` (guarda a `resposta`; tentativas voltam a 0) |
| `em_revisao` | `aprovado` | — | (igual) | `mergear` (o merge gera o `mergeada` no mesmo job) |
| `em_revisao` | `mergeada` | há próxima etapa | `disparada` | `marcar`, `disparar`, `painel` (etapa + 1; tentativas voltam a 0) |
| `em_revisao` | `mergeada` | era a última | `entrega_aberta` | `marcar`, `pr_final`, `comentar: entrega`, `painel` |
| `disparada` | `relogio` | há mais de `DISPARO_HORAS` | `disparada` | `disparar`, `painel` (tentativa + 1) |
| `executando` | `relogio` | sem sinal há mais de `SEM_SINAL_HORAS` | `disparada` | `disparar`, `painel` (tentativa + 1) |
| `em_revisao` | `relogio` | `prParado` | `disparada` | `disparar`, `painel` (tentativa + 1) |
| `disparada`, `executando`, `em_revisao` | `relogio` | a tentativa seria a `MAX_TENTATIVAS`-ésima | `parada` | `comentar: parada` com a pergunta do próprio Piloto, `painel` |
| qualquer, menos `concluida` e `pausada` | `pausar` | — | `pausada` | `reagir: entendi`, `painel` (guarda o `anterior`) |
| qualquer, menos `concluida` | `status` | — | (igual) | `reagir: entendi`, `painel` |
| qualquer, menos `concluida` | `fechada` | — | `concluida` | `painel` |

- **Os efeitos** são dados: `mergear`, `marcar` (o `[x]` da etapa), `pr_final`, `comentar` (`recusa`, `parada`
  ou `entrega`), `painel` (cria ou edita o comentário do painel), `reagir` (`entendi` = 👀, `confuso` = 😕) e
  `disparar`. O `executar` os faz sempre nesta ordem, que não é a da tabela:
  1. todos menos o `disparar`, cada um idempotente (o `[x]` já marcado, o PR final que já existe e o painel editado
     não se repetem);
  2. a gravação do estado novo, com o id do painel;
  3. o `disparar`, por último.

  Se algo falha antes da gravação, a transição não é gravada, e o próximo evento ou o vigia a refaz. Se o
  `disparar` falha, o estado já diz `disparada`, e o `relogio` redispara depois de `DISPARO_HORAS`.
- **`relogio` sem condição cumprida** (dentro do prazo, ou PR esperando o usuário) não muda nada e não avisa.
- **A pergunta do próprio Piloto**, depois de `MAX_TENTATIVAS`: "A sessão da etapa k caiu ou parou de responder
  3 vezes. O que faço?", com as opções A) "tentar de novo" (`/seguir A`) e B) "pausar e olhar à mão"
  (`/piloto pausar`). A recomendada é a A.
- **`iniciar` em `pausada`** confere o contrato e recomeça como uma issue sem estado: com o PR da etapa aberto,
  vai para `em_revisao`; sem ele, a sessão disparada encontra a branch que existir (a trava dela continua: passo 2
  da skill `etapa`). É o mesmo caminho da issue que estava no Piloto antigo na hora da virada.
- **`iniciar` em `concluida`** (a issue reaberta, #521) faz o mesmo que em `pausada`. A issue fechada não chega à
  tabela (o `aplicar` recusa o `iniciar` com 😕), e o `fechada` continua levando a `concluida`: só o `iniciar`
  explícito tira de lá.
- **As linhas do `iniciar`** valem na ordem da tabela: a primeira condição que se cumpre decide.
- **O portão** é o `portao()` de hoje, sem o desenho. O resultado dele vira o evento `aprovado`, ou nada.

## 1. A máquina de estados

**Revisar:** não — a revisão é o PR final (veja "Como usar").

### Objetivo
A orquestração passa a ler e gravar o estado de cada issue em `estado/<N>.json` e a decidir pela `transicao`, em
vez de reconstruir o estado a partir dos marcadores e do milestone.

### Onde mexe
- `tools/piloto.mjs`:
  - a `transicao` e as constantes de prazo;
  - a leitura e a gravação do estado: `lerEstado(n)`, `gravarEstado(estado, mensagem)`, pela API de conteúdo, com o
    `sha`; e a criação da branch `piloto` pela API de dados do Git quando ela não existe;
  - o `executar`, que traduz cada evento do GitHub num evento da máquina e executa os efeitos;
  - o vigia reduzido: lista `estado/` na branch `piloto` e entrega `relogio` a cada issue que não está em
    `concluida`, `pausada`, `parada` nem `aguardando_plano`;
  - saem `reservaValida`, `MARCADOR_RESERVA`, `MARCADOR_DESENHO`, o portão do desenho, `recusar` (o milestone) e a
    leitura do milestone.
- `tools/piloto.test.mjs`: a tabela de transições, e os testes das funções que mudam.
- `.github/workflows/piloto.yml`: sai o `issues: milestoned`; entra o `issues: closed`; o `workflow_dispatch` com
  número vira `iniciar`.
- `docs/operacao.md`, "O Piloto": a branch `piloto`, o arquivo do estado e como ler o log.

### Comportamentos
- Cada linha da tabela de transições tem um teste que parte do estado e do evento e afirma o estado novo, os campos
  que mudam (`etapa`, `tentativas`, `resposta`, `anterior`, `desde`) e o conjunto de efeitos.
- Pares inválidos (ao menos: `seguir` fora de `parada`, `comecei` em `parada`, `pr` em `aguardando_plano`, qualquer
  evento em `concluida`, menos o `iniciar` da issue reaberta, #521) mantêm o estado e devolvem `reagir: confuso` (comando) ou só o aviso (os outros).
- As tentativas: três `relogio` seguidos em `executando` sem sinal levam a `parada`, com a pergunta do próprio
  Piloto; `pr`, `mergeada` e `seguir` zeram a contagem.
- O `historico` ganha uma entrada por transição válida e fica nas últimas 200.
- `executar`, com o GitHub e o gatilho de mentira (como os testes de hoje):
  - `workflow_dispatch` com número cria `estado/<N>.json` na branch `piloto`, criando a branch quando ela não
    existe, e dispara;
  - um CI verde com parecer aprovado faz o squash, marca o `[x]`, grava `disparada` com a etapa seguinte e dispara;
  - na última etapa, abre o PR final e grava `entrega_aberta`;
  - um `push` na `main` com o plano leva `aguardando_plano` a `disparada`;
  - `issues: closed` grava `concluida`;
  - o efeito que falha antes da gravação não grava a transição; o disparo que falha deixa `disparada` gravada.
- O portão continua com os testes de hoje, menos os do desenho.

### Decidido
- **Estado na branch `piloto`, gravado com o `GITHUB_TOKEN`:** o commit não dispara o CI (o `ci.yml` só roda em
  `push` na `main` e em PR), nem outro workflow.
- **Escrita pela API de conteúdo** (`PUT /contents/estado/<N>.json` com o `sha`), sem checkout: o `piloto.mjs`
  continua Node puro, só com `fetch`. Um `409` ou `422` de `sha` desatualizado é erro (o `concurrency` não deveria
  deixar acontecer); o vigia refaz.
- **Mensagem do commit:** `piloto: #<N> <de> → <para> (<evento>)`.
- **A etapa da vez continua no checklist**, e o `[x]` continua sendo escrito pelo workflow: o estado guarda a
  etapa para o painel e para a sessão, mas, depois do merge, a próxima é a de `etapaDaVez` no corpo com o `[x]`.
- **Os eventos da sessão ainda não existem nesta etapa:** a `transicao` já os trata e tem teste, mas só a etapa 2
  ensina a sessão a mandá-los. Não há problema, porque nada disto chega à `main` antes do PR final.

### Parar se
- O `portao()` precisar mudar além de perder o desenho: os portões ficam como estão (ADR-0049).
- A tabela de transições não fechar com o código: uma transição que falta ou se contradiz muda a tabela com o
  usuário, não no improviso.

### Pronto quando
- `node --test tools/*.test.mjs` verde, com um teste por linha da tabela e os inválidos.
- `node tools/verificar.mjs` verde.
- `grep -n "milestone\|MILESTONE\|reserva\|desenho" tools/piloto.mjs` só acha comentários que explicam a mudança,
  ou nada.

### Handoff

**Feito.**
- `tools/piloto.mjs`: a `transicao(estado, evento, contexto)` pura, com a tabela numa lista de regras (`REGRAS`, uma
  por linha, na ordem: a primeira que se cumpre decide); as constantes `DISPARO_HORAS`, `SEM_SINAL_HORAS`,
  `PARADO_HORAS`, `MAX_TENTATIVAS` e `MAX_HISTORICO`; o `armazemDoEstado(gh)` com `lerEstado(n)`,
  `gravarEstado(estado, mensagem)` e `listar()`, pela API de conteúdo e com o `sha` guardado de cada leitura (a branch
  `piloto` nasce de um commit sem pai com o `README.md`, pela API de dados do Git); o `eventoDoVigia` (puro), que diz
  o evento de cada issue com estado; e o `executar`, que traduz o evento do GitHub, chama a `transicao` e faz os
  efeitos na ordem do plano (todos menos o `disparar`, a gravação, o `disparar`).
- Saíram `vigia`, `depoisDoMerge`, `reservaValida`, `recusar`, `recuperarMerges`, `MILESTONE`, `RESERVA_HORAS`, os
  marcadores da reserva, do contrato inválido e do desenho, e o portão do desenho.
- `.github/workflows/piloto.yml`: sai o `issues: milestoned`, entra o `issues: closed`; o `workflow_dispatch` com
  número é o `iniciar`.
- `tools/piloto.test.mjs`: um teste por linha da tabela (as de vários estados de partida, um por estado), os pares
  inválidos, o relógio e as tentativas, o histórico, o `eventoDoVigia` e o `executar` com o GitHub de mentira, que
  agora guarda a branch `piloto` e os arquivos do estado.
- `docs/operacao.md`, "O Piloto": o estado, a branch, a ordem dos efeitos, o vigia como relógio e como ler o log.

**Decisões.**
- `relogio` em `concluida` é inválido (aviso no log), como todo evento em `concluida` (menos o `iniciar`, #521); nos outros estados, sem prazo
  vencido, não faz nada e não avisa.
- `iniciar` sem etapa pendente (tudo em `[x]`) é inválido: nenhuma linha da tabela o cobre, e cair na de
  `disparada` pediria uma sessão sem etapa. O `iniciar` numa issue fechada é ignorado no `executar`, com aviso.
- O PR do estado fechado sem merge conta, no vigia, como PR parado (`prParado` com o motivo): a sessão é pedida de
  novo e abre outro. Sem isso a issue ficava em `em_revisao` calada para sempre.
- A `proximaEtapa` do contexto sai da etapa do `mergeada`, não da etapa da vez: o `mergeada` refeito depois de o
  `[x]` já estar escrito (falha depois do `marcar`) não pula a etapa seguinte.
- O `pr_final` vem antes do `marcar` nos efeitos da última etapa (a ordem da tabela não é a de execução): se o PR
  final falha, nada é gravado e o vigia refaz.
- O `prDaEtapa` (a lista dos PRs abertos) só é lido no `iniciar`.
- `mergeada` só vale com a etapa do evento igual à do estado: é o que barra o evento repetido.
- A pausa e o `status` também entram no `historico` (são transições válidas da tabela), com um commit cada.
- O URL da sessão chega depois da gravação (o `disparar` é o último efeito), então há uma segunda gravação só com
  ele, com a mensagem `piloto: #<N> sessão da etapa <k>`.
- Sem estado, só o `iniciar` faz algo: o `fechada`, o `mergeada` e o `aprovado` de uma issue fora do Piloto são
  ignorados com uma linha no log, sem aviso (senão cada issue fechada no repositório daria um).
- Os textos do painel, da parada, da recusa e da entrega são provisórios (`textoDoPainel`, `textoDoComentario`, com o
  `GITHUB_TOKEN`); a etapa 3 os troca. O `reagir` só reage quando o evento traz o id do comentário, o que só acontece
  com os comandos da etapa 4.

**Pegadinhas.**
- O `estado: null` da `transicao` (a recusa sem estado) quer dizer "não grave": a issue continua fora do Piloto.
- O `aprovado` grava `em_revisao` com a entrada no histórico e só então aplica o `mergeada` que o `mergear` gera: são
  dois commits na `piloto` por merge.
- O painel é editado depois da transição, mas antes do disparo: ele mostra a sessão anterior até o próximo evento.

**Pendências descobertas.**
- Pela tabela, o `aprovado` e o `mergeada` só valem em `em_revisao`. A issue sai de lá pelo relógio (PR parado →
  `disparada`) e só volta com um `pr` da sessão. Então a sessão que **continua** um PR (passo 7 da skill, "Continuar
  um PR") também tem de mandar o `pr` no fim, senão o portão verde e o merge do usuário viram só aviso, e o relógio
  redispara até a terceira tentativa. O mesmo vale para o `pr` que se perder (o `repository_dispatch` falhou). Hoje
  o `/piloto pausar` seguido de `/piloto iniciar` recupera (o `iniciar` acha o `prDaEtapa`). → #514, etapa 2: a skill
  manda o `pr` também ao continuar um PR.
- A trava da skill `etapa` ainda conta a reserva por comentário. → #514, etapa 2 (já no contrato dela).

## 2. Os eventos da sessão

**Revisar:** não — a revisão é o PR final (veja "Como usar").

### Objetivo
A sessão da etapa avisa o workflow por `repository_dispatch` (`comecei`, `parei`, `pr`) e não comenta mais na
issue. A trava passa a ler o arquivo do estado.

### Onde mexe
- `.github/workflows/piloto.yml`: `repository_dispatch` com `types: [piloto]`.
- `tools/piloto.mjs`: traduz o `client_payload` no evento da máquina, e valida o payload. A issue, a etapa e o
  evento são obrigatórios. A etapa tem de ser a do estado; senão, é aviso e nada muda.
- `tools/piloto.test.mjs`: os payloads válidos e os recusados.
- `.claude/skills/etapa/SKILL.md`:
  - passo 2 (a trava): lê `estado/<N>.json` (`git fetch origin piloto`, `git show origin/piloto:estado/<N>.json`);
    segue só em `disparada` ou `executando` da etapa k, ou em `em_revisao` para continuar o PR; continua conferindo
    os PRs como hoje;
  - a reserva vira `comecei`;
  - o passo 8 (parar) vira `parei`, com a pergunta, o porquê, as opções (com a recomendada), o que já foi feito e a
    branch. Sai o "tire a issue do milestone";
  - o passo 7 manda `pr` depois de abrir o PR;
  - sai o passo 6.2 (o `conferir-desenho`): etapa com `### Desenho` continua sendo parada, agora pelo `parei`;
  - a resposta de uma parada vem de `resposta` no estado.
- `.claude/agents/conferir-contrato.md`: a primeira linha do parecer diz que é um parecer automático do
  subagente, postado pela sessão do Piloto.
- `docs/operacao.md`, "O Piloto": os eventos da sessão e o formato do payload.

### Comportamentos
- `client_payload` `{ issue, etapa, evento: 'comecei' | 'parei' | 'pr', dados }` vira o evento da máquina com os
  mesmos campos; `parei` exige `dados.pergunta.texto` e ao menos uma opção; `pr` exige `dados.numero`.
- Payload sem issue, com evento desconhecido ou com etapa diferente da do estado → aviso no log, estado intacto.
- `repository_dispatch` de outro `event_type` → ignorado.

### Decidido
- **`repository_dispatch` e não `workflow_dispatch`:** o payload é JSON livre, e o `event_type` separa os do
  Piloto. A chamada: `gh api repos/{owner}/{repo}/dispatches --input <arquivo.json>`, com o JSON no diretório de
  rascunho da sessão.
- **O payload tem até 10 propriedades no topo** (limite do GitHub): tudo o que é da pergunta vai dentro de
  `dados`.
- **Falhou o `repository_dispatch`:** a sessão tenta 3 vezes (2, 4 e 8 segundos). Se ainda falhar, é problema de
  ambiente: ela encerra com o motivo no resumo, sem comentar na issue, e o relógio do vigia redispara (e para em
  `MAX_TENTATIVAS`).
- **A sessão não sabe a própria URL:** quem guarda a `sessao` é o workflow, com a resposta do gatilho.

### Parar se
- A sessão da nuvem não alcançar `POST /repos/{owner}/{repo}/dispatches` (403 ou bloqueio do proxy): o desenho da
  etapa muda.

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes.
- ~~Desta sessão, um `repository_dispatch` de teste (issue de mentira, evento `comecei`) é aceito pela API (`204`).~~
  Saiu na parada da etapa 2 (opção C, [resposta na issue](https://github.com/Arthur-Luciani/financas/issues/514#issuecomment-6801946935)):
  o `repository_dispatch` chegando ao workflow é item do ensaio no primeiro uso real (etapa 4, "Pronto quando").
- `grep -n "milestone\|piloto:reserva\|conferir-desenho" .claude/skills/etapa/SKILL.md` não acha nada.

### Handoff

**Feito.**
- `tools/piloto.mjs`: `eventoDaSessao(payload, estado)`, pura, traduz o `client_payload` no evento da máquina e o
  confere (issue, etapa e evento obrigatórios; `parei` com `dados.pergunta.texto` e ao menos uma opção; `pr` com
  `dados.numero`; a etapa tem de ser a do estado). O `tratar` ganha o `repository_dispatch`: outro `event_type` é
  ignorado com uma linha no log; o payload recusado é um `::warning::` e nada é gravado; o válido vai ao `aplicar`
  como qualquer evento (e o par fora da tabela, como `comecei` em `parada`, é o aviso de sempre).
- `tools/piloto.test.mjs`: os payloads válidos e os recusados (`eventoDaSessao`) e o `executar` com o
  `repository_dispatch` (`comecei`, `parei`, `pr`, os recusados, o fora da tabela e o outro `event_type`).
- `.github/workflows/piloto.yml`: `repository_dispatch` com `types: [piloto]`.
- `.claude/skills/etapa/SKILL.md`: os eventos (payload, a chamada, as 3 tentativas); a issue e a trava pelo
  `estado/<N>.json` da branch `piloto`; a reserva virou `comecei`; o passo 7 manda o `pr` ao abrir o PR e ao
  continuar um (a pendência da etapa 1); a parada virou `parei`, sem milestone; saiu o 6.2 (etapa com `### Desenho`
  continua sendo parada); a resposta de uma parada vem de `resposta`. A sessão não comenta mais na issue.
- `.claude/agents/conferir-contrato.md`: a primeira linha do parecer diz que é automático, postado pela sessão.
- `docs/operacao.md`, "O Piloto": a linha do `repository_dispatch` na tabela e "Os eventos da sessão".

**Decisões.**
- A issue e a etapa aceitam número ou texto só de dígitos (`"514"`), porque o JSON escrito à mão costuma vir assim;
  o resto é recusado.
- A sessão de uma issue sem estado é um `::warning::` (só a sessão manda `repository_dispatch`, então é algo
  estranho, ao contrário do `issues: closed` de uma issue qualquer).
- Na trava, `executando` segue (como o contrato diz): é a sessão anterior que o vigia ainda não deu por caída, e a
  nova parte da branch dela. O `comecei` só vai em `disparada`; o `pr`, só quando o estado não é `em_revisao`, para não
  encher o log de avisos.
- A issue sem `## Etapas` e o `[x]` que diverge do estado encerram a sessão com o motivo no resumo, sem comentário:
  a sessão não fala mais na issue.
- Sem número no disparo, a sessão pega a issue em `disparada` de `desde` mais antigo (o que o milestone fazia).
- `parei` recusa a opção sem `letra` ou sem `texto` (texto não vazio): a opção quebrada derrubava o texto da parada
  no meio dos efeitos, e nada era gravado (achado do `/code-review`).
- Ao continuar um PR em `disparada`, a sessão manda o `comecei` antes de tudo, e o `pr` logo depois do push, antes do
  parecer; ao abrir um PR, o `pr` também vem antes do parecer. Sem isso o vigia redisparava a sessão que ainda
  corrigia, e o CI ou o parecer que chegassem antes do `pr` só esperavam a passada seguinte do vigia (achados do
  `/code-review`).

**Pegadinhas.**
- O `event_type` chega ao workflow como `github.event.action`; o `client_payload`, como `github.event.client_payload`.
- O `parei` só vale em `disparada` e `executando` (a tabela): a sessão que continua um PR com o estado já em
  `em_revisao` (só num disparo à mão) não consegue parar pelo evento.

**A parada.** A primeira sessão parou no teste do `204`: o controle de permissões dela bloqueou o
`POST /repos/{owner}/{repo}/dispatches` antes de a chamada sair, então não se sabe se o GitHub ou o proxy aceitariam.
O usuário respondeu "Opção C": o teste sai do "Pronto quando" desta etapa e fica para o primeiro uso real, que o PR
final já lista. A segunda sessão só retomou a branch, rodou de novo os testes e abriu o PR.

**Pendências descobertas.**
- O `repository_dispatch` saindo da sessão da nuvem não foi provado (a parada, acima). Se o primeiro uso real mostrar
  o mesmo bloqueio, o fluxo novo inteiro não anda: a skill pede o `dispatches` liberado no prompt da tarefa agendada
  "etapa". → resolvida (etapa 4: o PR final lista o `repository_dispatch` chegando entre o que só o primeiro uso prova;
  o que falhar nele vira `bug`).
- O texto da parada mostra só a pergunta e as opções; o `porque`, o `feito` e a `branch` do `parei` ficam guardados,
  mas não aparecem. → #514, etapa 3 (a parada no formato novo, com o "já feito" num `<details>`).
- O `pr` aceita qualquer número, sem conferir que é o PR aberto da etapa. → descartada (quem manda é a sessão, que
  acabou de abrir ou continuar o PR; um número errado cai no relógio do vigia, que redispara).
- O `parei` em `em_revisao` (acima). → descartada (só acontece num disparo à mão; o vigia leva a issue a
  `disparada` antes de pedir a sessão, e a tabela não muda sem o usuário).

## 3. O App na issue

**Revisar:** não — a revisão é o PR final (veja "Como usar").

### Objetivo
O que o Piloto diz na issue sai com o nome do GitHub App, num painel único editado no lugar, e a parada ganha o
formato fixo. O App também abre o PR final.

### Onde mexe
- `.github/workflows/piloto.yml`: um passo com `actions/create-github-app-token` (só quando há `PILOTO_APP_ID` no
  ambiente do job) e o token do App passado ao `node tools/piloto.mjs` como `PILOTO_APP_TOKEN`. Sai o
  `PILOTO_GH_TOKEN`.
- `tools/piloto.mjs`:
  - o cliente do App para comentar, editar o painel e abrir o PR final; sem o token do App, o `GITHUB_TOKEN`, com
    `::warning::`, e o PR final é pulado;
  - as funções puras que montam o texto: `textoDoPainel(estado, issue, etapas)`, `textoDaParada(estado)`,
    `textoDaRecusa(faltas)` e `textoDaEntrega(estado)`;
  - o painel é criado no primeiro efeito `painel` e editado depois, pelo id guardado em `painel`.
- `tools/piloto.test.mjs`: os textos (com instantâneo do Markdown), e o cliente escolhido com e sem o token.
- `docs/operacao.md`, "O Piloto": criar o App (nome, permissões, instalação só neste repositório), os dois
  segredos novos, o `PILOTO_GH_TOKEN` saindo e a tabela de segredos.

### Comportamentos
- **Painel:**
  - a primeira linha diz o estado em palavras, com um emoji por estado, a etapa (`k de n`) e há quanto tempo;
  - depois vêm a sessão (link), a entrega e o PR;
  - por fim, uma tabela das etapas com o título do checklist, ✅ / ▶️ / ⏸️ / — e o PR de cada uma;
  - termina com `<!-- piloto:painel -->` e uma linha com os comandos que valem no estado atual.
- **Parada:**
  - começa com `<!-- piloto:parada etapa=<k> -->` e o título `⏸️ Etapa <k> parada: preciso de uma decisão`;
  - depois, a pergunta em uma frase e o porquê;
  - a tabela das opções, com a recomendada em negrito e marcada "(recomendada)";
  - a linha "Responda `/seguir <letra da recomendada>` (ou `/seguir` e o que quiser dizer)";
  - por fim, um `<details>` com o que já foi feito e a branch.
- **Recusa:** a lista do que falta (as faltas do `contratoDaIssue`) e "Corrija o corpo e comente
  `/piloto iniciar` de novo".
- **Entrega:** "Entrega pronta para a sua revisão: PR #N", com o link.
- Com o token do App, os comentários e o PR final usam o App; sem ele, o `GITHUB_TOKEN`, com o aviso, e nenhum PR
  final.

### Decidido
- **Permissões do App:** `Issues: write`, `Pull requests: write`, `Contents: read`, `Metadata: read`; instalado só
  neste repositório. O nome do App é do usuário (a sessão sugere `cofre-piloto`).
- **O merge na entrega, o `[x]` e o estado continuam com o `GITHUB_TOKEN`** (ADR-0049, item 3).
- **Instantâneo do Markdown nos testes:** o texto é a interface com o usuário, e mudar o formato tem de aparecer
  no diff do teste.
- **Sem emoji além dos do painel e da parada:** o resto do texto segue o estilo das docs.

### Parar se
- Uma mensagem precisar de uma decisão de conteúdo que este contrato não fixa (o que dizer, não como dizer).

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes.
- O instantâneo do painel, da parada, da recusa e da entrega está no teste, e o PR mostra um exemplo de cada no
  corpo.
- `grep -n "PILOTO_GH_TOKEN" -r .github tools docs/operacao.md` não acha nada.

### Handoff

**Feito.**
- `.github/workflows/piloto.yml`: o passo `app` (`actions/create-github-app-token@v3`, `client-id` e `private-key` dos
  segredos `PILOTO_APP_ID` e `PILOTO_APP_CHAVE`), só quando o `PILOTO_APP_ID` está no `env` do job e com
  `continue-on-error`; o token chega ao `tools/piloto.mjs` como `PILOTO_APP_TOKEN`. Saiu o `PILOTO_GH_TOKEN`.
- `tools/piloto.mjs`:
  - os textos puros `textoDoPainel(estado, issue, etapas, agora)`, `textoDaParada(estado)`, `textoDaRecusa(faltas)`
    e `textoDaEntrega(estado)`, e o `haQuanto`; saíram o `textoDoComentario` e os textos provisórios da etapa 1;
  - o cliente do App (`ctx.app`): os comentários, o painel e as reações saem por ele (`falar`), e o PR final só abre
    com ele; sem o token, o `GITHUB_TOKEN` com um `::warning::` por execução, e o PR final é pulado com o aviso dele;
  - o painel lê o checklist da issue e os PRs de etapa mergeados na entrega (lidos uma vez por execução, `ctx.fechados`,
    também usados pelo PR final).
- `tools/piloto.test.mjs`: os instantâneos do Markdown (painel em revisão e parado, a primeira linha e os comandos de
  cada estado, a issue de uma etapa, a parada da sessão e a do Piloto, a recusa, a entrega com e sem PR) e o
  `executar` com e sem o token do App (quem escreve cada coisa, o painel criado uma vez e depois editado, o painel que
  não se edita).
- `docs/operacao.md`, "O Piloto": os segredos do App na tabela, o token pessoal saindo, como criar e instalar o App, e
  o que ele escreve na issue.

**Decisões.**
- A assinatura do painel ganhou o `agora` (`textoDoPainel(estado, issue, etapas, agora)`): o "há quanto tempo" é
  relativo, e a função continua pura. `issue` é a issue do GitHub (o corpo dá os títulos e os `[x]`); `etapas`, os PRs
  de etapa mergeados (`[{ etapa, numero }]`); o PR da etapa da vez sai do estado.
- Emojis do painel: ⏳ esperando o plano, 🚀 sessão pedida, 🛠️ em andamento, ⏸️ parada, 🔍 em revisão, 📦 entrega
  pronta, 💤 pausada, ✅ concluída. Na tabela: ✅ feita, ▶️ a da vez andando, ⏸️ a da vez parada ou pausada, — o resto.
  A entrega e a recusa ficam sem emoji ("Decidido").
- "Etapa k de n" sai em `entrega_aberta` e `concluida` (todas feitas), e o "de n" sai quando o checklist não tem itens.
- Os comandos do fim do painel são os que a tabela de transições aceita no estado: `parada`, `/seguir <letra>` mais
  pausar e status; `pausada`, iniciar e status; `concluida`, nenhum; os outros, pausar e status. Eles só existem na
  etapa 4, mas nada disto chega à `main` antes.
- O link do PR final no aviso de entrega é o `#N`, que o GitHub transforma em link na issue (o texto não sabe o repo).
- A parada do próprio Piloto (sem `feito` nem `branch`) fica sem o `<details>`; a parada sem recomendada pede a letra.
- O texto que vem da sessão (pergunta e opções) fica numa linha só nas células e no negrito: a quebra desmontava a
  tabela (achado do `/code-review`).
- O painel que não se edita com 403 ou 422 (escrito pelo `GITHUB_TOKEN`, antes do App ou numa execução sem ele), além
  do 404, dá lugar a um novo, com aviso; outro erro derruba a transição como antes. Sem isso, a primeira execução com o
  App numa issue que já tinha painel travava a issue (achado do `/code-review`).
- O passo do token com `continue-on-error`: uma chave errada cai no caminho sem App, em vez de derrubar todo evento
  (achado do `/code-review`).
- `client-id` em vez de `app-id` no `create-github-app-token@v3` (o `app-id` está obsoleto nele); os dois aceitam o
  App ID, então o segredo continua `PILOTO_APP_ID` (vocabulário fixo).
- O `reagir` já sai pelo App, como a etapa 4 pede.

**Pegadinhas.**
- O `secrets` não entra no `if` de um passo; o `env` do job entra. Por isso o `PILOTO_APP_ID` está no `env` do job.
- O painel lê a issue depois do `marcar`: a etapa recém-mergeada já aparece com ✅.
- O `::warning::PILOTO_APP_TOKEN ausente` sai uma vez por execução, no primeiro texto; o do PR final é outro aviso.

**Pendências descobertas.**
- O `docs/plan/fluxo-autonomo.md` ainda cita o `PILOTO_GH_TOKEN`. → descartada (é o plano encerrado da #299, registro;
  o vivo é o `docs/operacao.md`).
- O App comentando de verdade e o PR final aberto por ele rodando o CI. → resolvida (etapa 4: o PR final lista o que só
  o primeiro uso real prova, e o usuário cria o App e grava os segredos antes do merge).

## 4. Os comandos e a saída do milestone

**Revisar:** não — a revisão é o PR final (veja "Como usar").

### Objetivo
O usuário conversa com o Piloto por comandos na issue. O milestone sai das docs e das skills, e um ensaio de mesa
leva o fluxo novo do começo ao fim, com o GitHub de mentira.

### Onde mexe
- `.github/workflows/piloto.yml`: no `issue_comment`, além do parecer no PR, o comentário de `OWNER` numa issue
  (não PR) cuja primeira linha começa com `/piloto ` ou `/seguir`.
- `tools/piloto.mjs`: `lerComando(texto)` (pura), a tradução em `iniciar`, `seguir`, `pausar` e `status`, e o
  efeito `reagir` (reação no comentário do comando, pelo App).
- `tools/piloto.test.mjs`: o `lerComando` e o caminho do comentário até a transição.
- `.claude/skills/preparar/SKILL.md`: sai o "ponha no milestone"; no fim, a sessão diz ao usuário para comentar
  `/piloto iniciar` (a issue grande espera o merge do plano em `aguardando_plano`).
- `.claude/skills/etapa/SKILL.md`: o que restar do milestone (o passo 1, que escolhe a issue sem número).
- `docs/plan/processo.md`, item 7, e `docs/operacao.md`, "O Piloto": o fluxo novo inteiro (comandos, painel, estado,
  App).
- `CLAUDE.md`: a linha do Piloto na tabela "Onde está cada coisa" cita o ADR-0049.
- `.github/ISSUE_TEMPLATE/*.yml`: só se algum texto citar o milestone.

### Comportamentos
- `lerComando`:
  - lê só a primeira linha, sem diferenciar maiúsculas;
  - `/piloto iniciar`, `/piloto pausar` e `/piloto status` viram o comando;
  - `/seguir A` e `/seguir pode ir com a A, mas sem o campo X` viram `seguir` com o texto inteiro depois da
    palavra;
  - `/seguir` sozinho também vira `seguir`, com texto vazio: a sessão segue a recomendada;
  - `/piloto qualquer` e texto que não começa por `/` dão `null`.
- Comentário que não é de `OWNER`, ou que é num PR, não vira comando.
- Comando válido → reação 👀; comando que a máquina recusa → 😕.

### Decidido
- **Só a primeira linha é o comando:** o resto do comentário é contexto para a sessão, junto do `/seguir`.
- **`/seguir` sem texto segue a recomendada:** a sessão lê a `pergunta` no estado.
- **O milestone Piloto é fechado à mão pelo usuário** depois do merge do PR final; o código novo não depende dele.

### Parar se
- O ensaio de mesa mostrar uma transição que a tabela não previu: muda a tabela (aqui e no teste) com o usuário, não
  no improviso.

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes.
- **Ensaio de mesa** no `tools/piloto.test.mjs`: o `executar`, com o GitHub e o gatilho de mentira, leva uma issue
  pequena e uma de duas etapas (com uma parada) de `/piloto iniciar` até `concluida`, evento por evento. O teste
  afirma:
  - que a issue recebe só o painel (criado uma vez e depois editado), a pergunta da parada e o aviso de entrega
    pronta;
  - que esses comentários e o PR final usam o token do App;
  - que `/seguir` destrava;
  - que o `estado/<N>.json` gravado tem o histórico das transições, na ordem.
- O PR diz, no corpo, o que só o primeiro uso real vai provar (a branch sem pai criada pelo `GITHUB_TOKEN`, o
  `repository_dispatch` chegando ao workflow, o App comentando) e o que o usuário configura antes do merge do PR
  final.
- `grep -rn "milestone" .claude docs/plan/processo.md docs/operacao.md` só acha o registro histórico (o que
  explica que o milestone saiu).

### Handoff

**Feito.**
- `tools/piloto.mjs`: `lerComando(texto)` (pura): a primeira linha, sem diferenciar maiúsculas; `/piloto iniciar`,
  `pausar` e `status` exatos; `/seguir` com o texto depois da palavra e, depois de uma linha em branco, o resto do
  comentário. `comentarioDeComando(issue, comentario)`: só `OWNER`, só issue. O `tratar` leva o `issue_comment` com
  comando ao `aplicar`, com o id do comentário, e o `reagir` (já pelo App desde a etapa 3) reage nele.
- O comando numa issue sem estado vai à `transicao`, que o recusa com o 😕, sem ler a issue nem os planos; o
  `/piloto iniciar` numa issue fechada também ganha o 😕.
- `.github/workflows/piloto.yml`: o `if` aceita o `issue_comment` de `OWNER` numa issue (não PR) que cita `/piloto`
  ou `/seguir`; o `concurrency` foi do workflow para o job.
- `tools/piloto.test.mjs`: o `lerComando`; o `executar` com cada comando (aceito com 👀, recusado com 😕, de outro
  autor, num PR, que não é comando); e o **ensaio de mesa**: a issue pequena (PR para a `main`, o CI verde sem merge,
  o fechamento) e a de duas etapas (parada, `/seguir`, os dois merges pelo portão, o PR final e o fechamento), cada uma
  de `/piloto iniciar` até `concluida`. O GitHub de mentira aceita outro número de PR e, no ensaio, registra o merge
  como o GitHub faria (`registrarMerges`).
- As skills `preparar` (no fim, o usuário comenta `/piloto iniciar`; sem milestone) e `etapa` (a `pergunta` ao lado da
  `resposta`; o disparo à mão da issue de uma etapa), `docs/plan/processo.md` (item 7, reescrito no fluxo novo),
  `docs/operacao.md` ("Os comandos", "Entrar no Piloto", "Parar e destravar", a linha do `issue_comment`) e a linha do
  Piloto no `CLAUDE.md`, com o ADR-0049. Os formulários de issue não citam o milestone.

**Decisões.**
- O `/piloto iniciar agora` (texto a mais na linha) não é comando: o subcomando é a linha inteira. Já o `/seguir`
  leva qualquer texto.
- O `if` do workflow filtra com `contains` (barato e sem falso negativo por espaço); quem decide é o `lerComando`.
- **A `pergunta` fica no estado depois do `/seguir`**, ao lado da `resposta`, e as duas saem no merge da etapa. O
  "Decidido" desta etapa diz que o `/seguir` sem texto segue a recomendada porque a sessão lê a pergunta no estado, e
  a etapa 1 a apagava no `seguir`. A linha do plano sobre o arquivo do estado mudou junto (achado do `/code-review`).
- **O `concurrency` no job** (achado do `/code-review`): no workflow, todo comentário em qualquer issue, inclusive os
  do App, entrava na fila antes do `if`, e o GitHub guarda um só run pendente por grupo, cancelando o anterior. Um
  `/seguir` podia se perder assim, e o vigia não refaz comando. No job, o run pulado não entra; o que ainda se perder
  fica sem reação, e o `docs/operacao.md` diz para comentar de novo.
- A `resposta` vale até o merge da etapa, não até o `pr`: a sessão que volta por CI vermelho ainda precisa dela.

**Pegadinhas.**
- O painel e a parada do App citam os comandos, e o comentário do App dispara o `issue_comment`; quem barra é o
  `OWNER` do `if` e do `comentarioDeComando` (o App não é `OWNER`). Não afrouxe os dois sem pensar nisso.
- O `/seguir` responde com a letra da opção: sem a `pergunta` no estado, a sessão não saberia o que é "A".

**Pendências descobertas.**
- A issue reaberta em `concluida` não volta: o `iniciar` não tem linha lá. → #521.
- O `/piloto iniciar` recusado pelo contrato não ganha o 😕 (a tabela dá só a recusa, que já é a resposta), e em
  `pausada` grava um `pausada → pausada (iniciar)` no histórico. → descartada (é a tabela; o comentário da recusa já
  responde ao usuário).
- O `/piloto pausar` em `parada` seguido de `/piloto iniciar` recomeça sem a pergunta. → descartada (é a tabela: o
  `iniciar` em `pausada` recomeça como uma issue sem estado, e a sessão nova encontra a branch e para de novo se for o
  caso).
- O que só o primeiro uso real prova (a branch `piloto` sem pai criada pelo `GITHUB_TOKEN`, o `repository_dispatch`
  chegando, o App comentando e abrindo o PR final, o `issue_comment` do dono passando pelo `if`). → resolvida (no
  corpo do PR desta etapa, que o PR final copia; o que falhar no primeiro uso vira `bug`).
- O milestone **Piloto** continua aberto no GitHub. → resolvida (o "Decidido": o usuário o fecha à mão depois do merge
  do PR final).
