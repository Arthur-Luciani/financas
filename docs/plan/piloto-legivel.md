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

Esta issue muda o próprio Piloto, então **as etapas andam à mão**, como as da #299:

- uma sessão por etapa, com `/longa 514 <k> docs/plan/piloto-legivel.md`;
- PR direto na `main`, com `Refs #514` (a última com `Closes #514`), e o merge é do usuário;
- todas as etapas estão com `Revisar: sim` por isso;
- a sessão segue o contrato como a skill `etapa` seguiria: o "Parar se" vale, e parar é perguntar ao usuário na
  sessão. O Handoff é preenchido no PR da etapa.

**O Piloto fica fora de uso** do merge da etapa 2 ao merge da etapa 5: a etapa 2 troca o estado, e a sessão só
aprende os eventos na etapa 3. Nenhuma issue entra no Piloto nesse intervalo. O ensaio (etapa 5) é o primeiro
uso do fluxo novo.

| # | Etapa | Depende de |
|---|---|---|
| 1 | [ADR e plano](#1-adr-e-plano) | — |
| 2 | [A máquina de estados](#2-a-máquina-de-estados) | 1 |
| 3 | [Os eventos da sessão](#3-os-eventos-da-sessão) | 2 |
| 4 | [O App na issue](#4-o-app-na-issue) | 2 |
| 5 | [Os comandos, a saída do milestone e o ensaio](#5-os-comandos-a-saída-do-milestone-e-o-ensaio) | 3, 4 |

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
| Segredo que sai | `PILOTO_GH_TOKEN` (substituído pelo App, etapa 4) |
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
- `pergunta` existe só em `parada`. `resposta` é o texto do último `/seguir`, até o `pr` ou o merge seguinte.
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
plano está na `main`, a etapa da vez pelo checklist, se ela é a última, e o nome da entrega.

**Transições.** Uma linha por par. Tudo o que não está aqui é inválido: o estado não muda, e o efeito é
`reagir: confuso` para um comando ou um `::warning::` no log para os outros eventos.

| De | Evento | Condição | Para | Efeitos |
|---|---|---|---|---|
| sem estado, `pausada` | `iniciar` | contrato inválido | (igual) | `comentar: recusa` com as faltas |
| sem estado, `pausada` | `iniciar` | grande, sem plano na `main` | `aguardando_plano` | `reagir: entendi`, `painel` |
| sem estado, `pausada` | `iniciar` | pequena, ou plano na `main` | `disparada` | `reagir: entendi`, `disparar`, `painel` |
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
- **`iniciar` em `pausada`** confere o contrato e recomeça como uma issue sem estado. A sessão disparada
  encontra a branch e o PR que existirem (a trava dela continua: passo 2 da skill `etapa`).
- **O portão** é o `portao()` de hoje, sem o desenho. O resultado dele vira o evento `aprovado`, ou nada.

## 1. ADR e plano

**Revisar:** sim — etapa desta issue, à mão.

### Objetivo
Registrar as decisões (ADR-0049) e escrever o plano com a tabela de transições fechada.

### Onde mexe
- `docs/adr/0049-piloto-legivel.md` (novo); `docs/adr/0037-fluxo-autonomo.md` (cabeçalho e "Status");
  `docs/adr/README.md`.
- `docs/plan/piloto-legivel.md` (novo); `docs/plan/README.md`.

### Comportamentos
— (só docs).

### Decidido
- O plano vem antes da implementação, como na #299; o Piloto não se usa para mudar a si mesmo.

### Parar se
—

### Pronto quando
- `node tools/verificar.mjs` verde (ADRs, índice, links e o contrato deste plano).

### Handoff
- **Feito:** ADR-0049 aceito; ADR-0037 substituído em parte; este plano com o vocabulário, o arquivo do estado e a
  tabela de transições; o índice dos planos e dos ADRs.
- **Decisões:** as do "Em aberto" da #514 (GitHub App pessoal, o milestone sai, os nomes dos comandos), no
  [comentário de 2026-11-11](https://github.com/Arthur-Luciani/financas/issues/514#issuecomment-6798931277). A
  reação aos comandos passou da etapa 4 para a 5, que é onde os comandos nascem (checklist da issue ajustado).
- **Pendências:** nenhuma.

## 2. A máquina de estados

**Revisar:** sim — etapa desta issue, à mão.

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
- `docs/operacao.md`, "O Piloto": a branch `piloto`, o arquivo do estado, como ler o log, e o aviso "fora de uso
  até a etapa 5 da #514".

### Comportamentos
- Cada linha da tabela de transições tem um teste que parte do estado e do evento e afirma o estado novo, os campos
  que mudam (`etapa`, `tentativas`, `resposta`, `anterior`, `desde`) e o conjunto de efeitos.
- Pares inválidos (ao menos: `seguir` fora de `parada`, `comecei` em `parada`, `pr` em `aguardando_plano`, qualquer
  evento em `concluida`) mantêm o estado e devolvem `reagir: confuso` (comando) ou só o aviso (os outros).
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
- **Os eventos da sessão ainda não existem nesta etapa:** a `transicao` já os trata e tem teste, mas só a etapa 3
  ensina a sessão a mandá-los. Por isso o Piloto fica fora de uso até a etapa 5.

### Parar se
- Alguma issue tiver um PR de etapa aberto ou uma branch `entrega/*` no remote no início da etapa: seria preciso
  converter o estado dela, e esta etapa não converte.
- A API de dados do Git não deixar criar a branch sem pai com o `GITHUB_TOKEN`.

### Pronto quando
- `node --test tools/*.test.mjs` verde, com um teste por linha da tabela e os inválidos.
- `node tools/verificar.mjs` verde.
- `grep -n "milestone\|MILESTONE\|reserva\|desenho" tools/piloto.mjs` só acha comentários que explicam a mudança,
  ou nada.

### Handoff

## 3. Os eventos da sessão

**Revisar:** sim — etapa desta issue, à mão.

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
- Desta sessão, um `repository_dispatch` de teste (issue de mentira, evento `comecei`) é aceito pela API (`204`). O
  resultado vai no Handoff.
- `grep -n "milestone\|piloto:reserva\|conferir-desenho" .claude/skills/etapa/SKILL.md` não acha nada.

### Handoff

## 4. O App na issue

**Revisar:** sim — etapa desta issue, à mão.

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
- O usuário ainda não criou o App e não gravou os segredos quando a etapa precisar conferir o comentário de
  verdade (o código e os testes não dependem disso).

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes.
- O instantâneo do painel, da parada, da recusa e da entrega está no teste, e o PR mostra um exemplo de cada no
  corpo.
- `grep -n "PILOTO_GH_TOKEN" -r .github tools docs/operacao.md` não acha nada.

### Handoff

## 5. Os comandos, a saída do milestone e o ensaio

**Revisar:** sim — etapa desta issue, à mão.

### Objetivo
O usuário conversa com o Piloto por comandos na issue. O milestone sai das docs e das skills, e o fluxo novo é
ensaiado do começo ao fim.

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
  App), e sai o aviso "fora de uso".
- `docs/adr/0037-fluxo-autonomo.md`: nada além do que a etapa 1 já fez.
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
- **O milestone Piloto é fechado à mão pelo usuário** depois do merge desta etapa. O código não depende dele desde a
  etapa 2.

### Parar se
- O App não estiver configurado na hora do ensaio (sem ele, o ensaio não prova a identidade).
- O ensaio mostrar uma transição que a tabela não previu: muda a tabela (aqui e no teste) com o usuário, não no
  improviso.

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes.
- **Ensaio** numa issue pequena e numa de duas etapas, com uma parada provocada (o contrato de ensaio manda parar):
  - na issue ficam só o painel, a pergunta da parada, as respostas do usuário e o aviso de entrega pronta;
  - o que é do Piloto sai com o nome do App;
  - `/seguir` destrava, sem milestone nenhum;
  - `estado/<N>.json` na branch `piloto` mostra o histórico das transições;
  - o PR final, aberto pelo App, rodou o CI.
- O resultado do ensaio, com os links, vai no Handoff.
- `grep -rn "milestone" .claude docs/plan/processo.md docs/operacao.md` só acha o registro histórico (o que
  explica que o milestone saiu).

### Handoff
