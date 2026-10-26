---
status: substituido
substituido-por: [37]
---

# ADR-0031: O agente da madrugada: issues do milestone viram PR em rascunho

## Status
Aceito (2026-10-22), com a rotina rodando (#213 e #214). Proposto em 2026-10-21 com três rodadas por noite;
aceito com uma só (item 3). Substituído pelo [ADR-0037](0037-fluxo-autonomo.md) em 2026-10-26 (o
Piloto: etapas encadeadas numa branch de entrega, com o vigia no lugar da rotina noturna; #299). Complementa o
[ADR-0026](0026-issues-como-origem-do-trabalho.md) e o [ADR-0028](0028-processo-simples.md) sem mudar as
regras deles. Origem: #184.

## Contexto
O trabalho miúdo (manutenção, melhoria pequena, bug com causa clara) só anda quando o usuário está na
frente do Claude Code. As issues desse tipo já trazem tudo o que uma sessão precisa: "Pronto quando"
verificável, nada "Em aberto" e o `CLAUDE.md` com as regras. Faltava um jeito de deixá-las andar sem ele.

O Claude Code tem tarefas agendadas na nuvem (claude.ai/code): cada disparo abre uma sessão nova com o
repositório clonado, sem nada ligado em casa. Esse ambiente tem limites:

- O JDK de lá é o 21; o projeto pede o 25. Sem preparar o ambiente, o back nem compila.
- Não tem Windows nem PowerShell: o motor (`deploy/`) e o instalador (`installer/`) não se testam lá.
- Não tem os dados reais nem as credenciais. Os testes já não chamam nada de fora, então só vale o que
  eles cobrem.
- O CI roda no PC (#210): o PR aberto de madrugada só passa por ele quando o PC liga.

## Decisões

### 1. O milestone "Madrugada" libera a issue
O usuário põe no milestone **Madrugada** a issue que o agente pode fazer sozinho. Os rótulos não mudam:
continua um de tipo por issue (ADR-0028, item 1), e o verificador não ganha regra. Ao abrir o PR ou ao
desistir, o agente tira a issue do milestone.

### 2. Só entra o que está pronto para implementar
`bug`, `melhoria` ou `manutenção`, sem nada "Em aberto" (ADR-0028, item 6) e com "Pronto quando" claro.
`ideia` não entra, porque termina numa decisão do usuário. O que mexe em `deploy/` ou `installer/` também
não. O agente confere de novo antes de começar; se a issue não servir, comenta o que falta e passa para a
próxima.

### 3. Uma rodada por noite, uma issue por rodada
Uma tarefa agendada na nuvem dispara uma vez por noite, por volta das 2h de Brasília. Cada disparo é uma sessão
nova que faz uma issue só, a mais antiga do milestone: as rodadas ficam isoladas (a falha de uma não contamina a
outra). Milestone vazio, a sessão termina sem fazer nada. A proposta era disparar três vezes por noite, com duas
horas entre os disparos; ficou uma até o uso pedir mais, e subir é só mudar o horário da rotina.

Para duas rodadas não pegarem a mesma issue (um disparo à mão no meio da noite, ou mais disparos no futuro), a rodada **reserva** a issue com um comentário marcado antes de começar, e as outras pulam issue
reservada há menos de 6 horas. Uma rodada que caia no meio libera a issue sozinha quando a reserva vence.
Rodadas em paralelo ficaram de fora: pediriam uma trava mais forte, e o CI no PC roda um job por vez de
qualquer jeito.

### 4. O agente abre PR em rascunho e nunca faz merge
O PR segue o mesmo processo de qualquer outro (branch com prefixo e número, `Closes #N`, título em
Conventional Commits, template, verificador, `/code-review`, comprovação se for visual) e abre **em
rascunho**. O usuário o marca como pronto ao revisar; o merge é dele, com CI verde. Se o agente não chegar
ao "Pronto quando", não abre PR pela metade: comenta na issue o que descobriu.

Nesta primeira versão o agente só abre o PR. Voltar a ele (CI vermelho, revisão) fica para quando o uso
pedir. O aviso é o e-mail do GitHub do PR aberto.

### 5. O passo a passo é uma skill versionada
O que a rodada faz fica numa skill do repositório (`.claude/skills/madrugada/`), e o prompt da rotina só
manda segui-la. Mudar o comportamento do agente é um PR, revisado como qualquer outro, e não uma edição
escondida na configuração da rotina.

### 6. O ambiente na nuvem roda os mesmos testes
O ambiente é preparado com o JDK 25, o Node e o Chromium do Playwright por um script versionado (#213).
Abrir PR sem ter rodado os testes não é opção.

## Alternativas consideradas
- **Rótulo `noturno`:** quebraria o "exatamente um rótulo" do ADR-0028 ou pediria uma exceção no
  verificador, para algo que o milestone já resolve.
- **Uma sessão fazendo várias issues em sequência:** o contexto cresce e um erro no meio afeta as seguintes;
  uma sessão por issue isola as rodadas.
- **Comentário do usuário autorizando na issue:** difícil de listar e fácil de errar; o milestone se filtra
  numa chamada.
- **Agente no PC, ou atribuir a issue a um agente pelo GitHub:** o PC teria que ficar ligado. A atribuição
  pelo GitHub foi tentada na #184 e o agente não chegou a iniciar.
- **PR pronto para revisão:** daria no mesmo para o merge, mas o rascunho mostra na lista o que ninguém
  olhou ainda.
- **Depender só do CI, sem o JDK 25 no ambiente:** o agente abriria PR sem nem compilar.

## Consequências
- Trabalho miúdo anda à noite; de manhã há PR em rascunho para revisar.
- PR do agente não tem atalho: mesmas regras, mesmo verificador, mesmo CI, merge do usuário.
- Issue de `deploy/` e `installer/` continua sendo feita no PC.
- `docs/plan/processo.md` ganha a seção do milestone; a skill e a rotina vêm na #214.

## Referências
- ADR-0026 e ADR-0028 (o processo), `docs/plan/processo.md`.
- Issues #184 (a ideia), #213 (o ambiente) e #214 (a skill e a rotina).
