---
status: substituido-em-parte
substituido-por: [49]
---

# ADR-0037: Trabalho grande anda sozinho: contrato por etapa, branch de entrega e merge automático das etapas

## Status
Aceito (2026-10-26). Origem: #299, que aplica este ADR em etapas (a 1ª é este texto, com o plano
[`docs/plan/fluxo-autonomo.md`](../plan/fluxo-autonomo.md)). Substitui o
[ADR-0031](0031-agente-da-madrugada.md) (a madrugada). Complementa o
[ADR-0026](0026-issues-como-origem-do-trabalho.md) e o [ADR-0028](0028-processo-simples.md): a issue continua
a origem do trabalho, com um rótulo de tipo e as etapas num checklist.

Substituído em parte pelo [ADR-0049](0049-piloto-legivel.md) em 2026-11-11 (#514): o estado de cada issue num
arquivo, os eventos da sessão, o GitHub App que fala na issue e os comandos no lugar do milestone mudam os itens 6
e 7 e o modo de a orquestração saber o estado; o resto continua.

## Contexto
Um trabalho grande só anda com o usuário na frente do Claude Code, e três coisas pesam:

- **Decisões no meio da etapa.** Na #293 o ADR-0036 fechou o "o quê", mas o "como" de cada etapa (arquivos,
  testes, o que fazer se algo não bate) ficava para a sessão. O `/longa` pede plan mode e aprovação a cada
  etapa, e o handoff entre sessões é à mão: abrir sessão, limpar, decidir, abrir outra.
- **O desenho só é conferido no fim.** Na #262 a tela Revisar saiu do desenho na etapa 8 (#277), e a
  diferença foi registrada no Handoff e no Fundamentos como se fosse o certo. Só a #280 a pegou, depois de
  toda a implementação.
- **Toda etapa espera a revisão do usuário**, mesmo as de baixo risco.

A madrugada (ADR-0031) resolvia parte disso para issue pequena: uma sessão agendada por noite, PR em
rascunho, merge do usuário. Ela não encadeia etapas, não volta ao PR com CI vermelho e não confere nada
além do `/code-review` da própria sessão.

## Decisões

### 1. O usuário entra em três momentos
**Preparar** (decidir antes: o plano com o contrato de cada etapa, numa sessão interativa), **destravar**
(quando o agente para e pergunta) e **revisar a entrega** (o PR final para a `main`). O resto anda sozinho,
uma etapa por sessão nova. Uma etapa pode pedir a revisão do usuário antes do merge (`Revisar: sim`, item 3),
para o que for de risco (migração, mudança de comportamento que o usuário quer ver).

### 2. Três camadas
| Camada | O que é | Papel |
|---|---|---|
| **Orquestração** | o workflow `piloto.yml` e o estado no GitHub: o milestone **Piloto**, o checklist da issue, os PRs | decide **quando** e **qual** etapa roda. Determinística, sem LLM |
| **Execução** | uma **sessão nova** na nuvem por etapa, aberta pelo gatilho de API da tarefa agendada "etapa" | implementa uma etapa e encerra |
| **Julgamento** | **subagentes** dentro da sessão, com contexto próprio (`conferir-contrato`, `conferir-desenho`) | parecer independente do trabalho da sessão |

O estado mora no GitHub, então nenhuma sessão precisa viver mais que a etapa dela. O contexto de cada etapa
é só o escrito: o plano, a issue e o código.

### 3. Cada etapa tem um contrato
No plano `docs/plan/<nome>.md` (toda issue de mais de uma etapa no Piloto tem um, escrito no preparar), cada
etapa é um contrato: objetivo, onde mexe, comportamentos (o que os testes afirmam), decidido (com o porquê),
**parar se**, desenho (prancheta, viewport e estados; só etapa de tela), **revisar** (`sim` ou `não`) e
**pronto quando**, com o Handoff preenchido no PR da etapa. O formato está no
[`processo.md`](../plan/processo.md), item 4, e o verificador cobra "Revisar", "Parar se" e "Pronto quando" em cada etapa.

O teste do contrato: um agente faria a etapa sem perguntar nada. O que não passa nesse teste é decisão do
preparar, não da sessão.

Issue pequena (uma etapa só) passa pelo mesmo fluxo: o contrato é o corpo da issue ("Pronto quando" e
nada "Em aberto"), sem plano em arquivo e sem entrega; o PR vai direto para a `main`, e o merge é do usuário.

### 4. Branch de entrega
Cada issue grande no Piloto ganha uma branch `entrega/<N>-<nome>`, criada da `main` pela primeira etapa. As
etapas são PRs com o prefixo do tipo (`feat/`, `fix/`…), base na entrega e `Refs #N`. A última etapa leva ao
PR final `entrega/<N>-<nome>` → `main`, com `Closes #N`, squash, o resumo dos Handoffs e o link de cada etapa.
O nome não é `release/`: release é do release-please e só sai da `main`.

### 5. Merge automático só na entrega, e só pelos portões
O `piloto.yml` faz o squash de um PR de etapa na entrega quando **todos** valem:

- CI verde **no SHA atual** do PR;
- parecer `aprovado` do `conferir-contrato` **para esse SHA** (um comentário com o marcador
  `<!-- conferir-contrato: aprovado sha=<sha> -->`); um push depois do parecer o invalida;
- na etapa de tela, as diferenças do `conferir-desenho` com destino (como as pendências do ADR-0034);
- `Revisar: não` no contrato. Com `sim`, o PR espera o merge do usuário, e o fluxo segue dali.

No mesmo job do merge, o workflow marca o `[x]` da etapa na issue e dispara a próxima sessão. Na `main`, o
merge é **sempre** do usuário: o workflow só faz merge de PR com base `entrega/*`.

### 6. Parar é um estado, não uma falha
Num "parar se" do contrato, ou numa decisão que o contrato não cobre, a sessão comenta na issue (pergunta,
opções, recomendação), tira a issue do milestone Piloto e encerra sem PR. Fora do milestone, o `piloto.yml` não
dispara nada. Para destravar, o usuário responde e devolve a issue ao milestone: voltar a ele já dispara a
sessão (item 7), e o disparo à mão no workflow fica para testar.

### 7. Uma etapa por vez, e o vigia cobre as quedas
- O `piloto.yml` só dispara a etapa seguinte depois do merge da anterior, num grupo de `concurrency` só; um
  evento que se perca na fila é coberto pelo vigia, que também passa os PRs abertos pelo portão.
- A sessão reserva a etapa com um comentário marcado (herdado do ADR-0031, item 3) e recusa começar se há
  reserva da mesma etapa com menos de 6 horas, ou um PR aberto na entrega de outra etapa; se o PR aberto é o
  da própria etapa, continua nele.
- A etapa da vez é a primeira sem `[x]` no checklist; quem marca o `[x]` é o workflow, no merge.
- O **vigia** do `piloto.yml` (sem LLM) dispara a issue do Piloto em que nada anda (sem reserva válida e sem
  PR) e o PR de etapa parado que não passa no portão por motivo da sessão (CI vermelho, parecer reprovado,
  conflito). Roda de hora em hora, no merge de um plano na `main` e
  quando uma issue entra no milestone: é ele que começa a primeira etapa, a issue pequena e a destravada, e
  que retoma a sessão que caiu.

### 8. A madrugada sai
Este ADR substitui o ADR-0031: a tarefa agendada das 1h50 e a skill `madrugada` saem, e o vigia cobre o que
a rotina noturna cobria nas falhas. O que o ADR-0031 dizia e continua valendo vem para cá: o passo a passo é
uma skill versionada (mudar o agente é um PR), o ambiente da nuvem roda os mesmos testes (#213), nada toca
`deploy/` nem `installer/` sem o PC, e a reserva de 6 horas.

### 9. O que garante cada coisa
| Garantia | Mecanismo | Nível |
|---|---|---|
| Contexto limpo por etapa | cada disparo do gatilho de API abre uma sessão nova; o contexto é só o escrito | plataforma |
| Uma etapa por vez | o `piloto.yml` só dispara depois do merge da anterior; a sessão recusa com PR de outra etapa aberto ou reserva válida | mecânica, em dupla camada |
| Na ordem do checklist | a sessão pega a primeira etapa sem `[x]`; quem marca o `[x]` é o workflow, no merge | mecânica |
| Nada entra na entrega sem os portões | o merge só com os portões do item 5, avaliados pelo workflow | mecânica |
| Nada entra na `main` sem o usuário | o workflow só faz merge com base `entrega/*` | mecânica |
| O agente segue o contrato | a skill `etapa` | instrução, com duas verificações independentes: o `conferir-contrato` e a revisão final |
| O parecer é o do subagente | a sessão posta o texto dele sem editar | instrução; a revisão final é a segunda verificação |
| Contrato completo antes de começar | o verificador exige "Revisar", "Parar se" e "Pronto quando" em cada etapa | mecânica (CI do PR do plano) |

## Alternativas consideradas
- **Uma sessão orquestradora com um subagente por etapa:** ela teria de viver a entrega inteira (horas ou dias
  esperando CI e merge, e o contêiner é recolhido quando fica inativo; se cai, o estado vai junto), o contexto
  dela cresceria a cada etapa, e subagente não fica inscrito no PR para acordar com CI vermelho ou comentário.
- **Um agente por camada (back, front):** as regras são as mesmas para todos; quem especializa a etapa é o
  contrato. Os dois subagentes que existem servem para um olhar sem o viés de quem implementou.
- **Branch `release/`:** confunde com o release-please, que só sai da `main`.
- **Merge automático também na `main`:** a `main` é o que vai para o Cofre instalado; a revisão final do
  usuário é o momento que ele escolheu manter.
- **Revisar cada etapa:** era o que se tinha; o custo é a espera, e o `Revisar: sim` cobre as de risco.
- **Manter a madrugada ao lado:** dois caminhos para o mesmo trabalho, com reservas e regras diferentes.

## Consequências
- O preparar fica mais pesado: as decisões que hoje vão para o plan mode de cada etapa vão para o contrato.
- Erro de contrato aparece cedo: o `conferir-contrato` reprova o desvio, e o desvio que é do contrato vira
  parada, não improviso.
- O desenho é conferido na etapa de tela, não no fim (`conferir-desenho`, na #295).
- O processo ganha o milestone **Piloto**, o prefixo `entrega/` e o formato do contrato
  ([`processo.md`](../plan/processo.md), itens 1, 4 e 7); o milestone **Madrugada** é fechado.
- Estavam por provar, no "Pronto quando" do `piloto.yml` (o (1) está provado, o (2) segue em aberto): (1) um merge feito com o `GITHUB_TOKEN` não dispara
  outros workflows, por isso merge, `[x]` e disparo ficam no mesmo job; pela mesma regra, um PR aberto com o
  `GITHUB_TOKEN` não roda o CI, e o PR final precisa de outro token; (2) se a sessão da tarefa agendada
  continua inscrita no PR depois do turno; se não, o vigia cobre o CI vermelho. O ensaio na #293 (etapa 7 do
  [plano](../plan/fluxo-autonomo.md)) **provou o (1)**: o squash da etapa 5 pelo `GITHUB_TOKEN` não gerou `Piloto`
  nem `CI`, e o PR final aberto com o `PILOTO_GH_TOKEN` rodou o CI. O **(2) não foi observado** (nenhum PR do ensaio
  teve CI vermelho depois do turno); o vigia segue como a cobertura, e fica assim até acontecer.
- Segredos e tarefa agendada se configuram fora do repositório, à mão, com os passos em
  [`docs/operacao.md`](../operacao.md).

## Referências
- Issue #299 e o plano [`docs/plan/fluxo-autonomo.md`](../plan/fluxo-autonomo.md).
- ADR-0031 (a madrugada, substituída), ADR-0026 e ADR-0028 (o processo), ADR-0034 (pendências com destino).
- Exemplos que motivaram: #293 (decisões por etapa), #262, #277 e #280 (o desenho conferido tarde).
