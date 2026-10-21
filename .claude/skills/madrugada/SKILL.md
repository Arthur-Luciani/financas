---
name: madrugada
description: A rodada do agente da madrugada (ADR-0031, #214). Pega a issue mais antiga do milestone "Madrugada" que pode ser liberada, implementa seguindo o CLAUDE.md, abre o PR em rascunho e tira a issue do milestone. Use quando o pedido for "rodada da madrugada", "siga a skill madrugada" ou quando a tarefa agendada da madrugada disparar.
---

# A rodada da madrugada

Uma rodada faz **uma** issue do milestone **Madrugada** e termina com um PR em rascunho, ou com um
comentário na issue dizendo por que não deu. Ninguém está olhando: não pergunte nada ao usuário, decida
pelas regras abaixo e, na dúvida, não faça e diga na issue. As regras são as do `CLAUDE.md` e do
`docs/plan/processo.md`; esta skill só diz o que muda por não haver ninguém na frente. A decisão está no
[ADR-0031](../../../docs/adr/0031-agente-da-madrugada.md).

**Nunca**: fazer merge, mexer na `main` (push, branch, reset), reabrir issue ou PR, fazer mais de uma issue
por rodada, abrir PR pela metade, pôr dado real no repositório.

## 0. O ambiente

O hook `SessionStart` prepara o JDK, o Node e o Chromium (`docs/operacao.md`, "O Claude Code na nuvem") e
põe o resumo no começo da sessão. Leia esse resumo: o que ele diz que falta não roda nesta sessão. Se faltar
o que a issue escolhida precisa (o JDK para o back, o Node para o front ou o `tools/`, o Chromium para um PR
visual), trate como o passo 7.

Para o GitHub, use o `gh` se ele responder (`gh api repos/{owner}/{repo} --jq .full_name`); senão, as
ferramentas do GitHub da sessão (`mcp__github__*`). O hook do `.claude/settings.json` roda o verificador antes
do `git push` e antes de abrir o PR pelos dois caminhos.

## 1. Escolher a issue

Liste as issues abertas do milestone, a mais antiga primeiro:

```bash
gh issue list --milestone Madrugada --state open --limit 50 \
  --json number,title,labels,createdAt --jq 'sort_by(.createdAt) | .[] | "\(.number) \(.title)"'
```

(Sem o `gh`: `mcp__github__search_issues` com `repo:<owner>/<repo> is:issue is:open milestone:Madrugada`,
ordenado por criação, crescente.)

**Lista vazia → a rodada termina aqui**, sem abrir nada e sem comentar nada. Diga na sessão que o milestone
estava vazio.

## 2. Conferir se a issue pode ser liberada

Leia a issue **com os comentários** (`gh issue view <N> --comments`): um comentário pode mudar o corpo. Ela
serve se **tudo** isto vale:

- exatamente um rótulo, e ele é `bug`, `melhoria` ou `manutenção` (`ideia` termina numa decisão do usuário);
- "Em aberto" vazio ou "Nada", também nos comentários (pergunta sem resposta conta como em aberto);
- "Pronto quando" verificável por você nesta sessão (teste, comando, saída), sem depender de olhar algo no
  PC ou no Cofre instalado;
- a mudança não toca `deploy/` nem `installer/` (a nuvem não tem Windows nem PowerShell);
- a issue não depende de outra ainda aberta, e os arquivos, funções e ADRs que ela cita ainda existem.

Se não servir: comente na issue o que falta (uma lista curta, cada item dizendo o que o usuário precisa
decidir ou escrever), tire a issue do milestone (`gh issue edit <N> --remove-milestone`) e volte ao passo 1
com a próxima. Se nenhuma servir, a rodada termina sem PR.

## 3. Implementar

1. Branch a partir da `main` atual, com o prefixo do tipo e o número: `fix/<N>-<resumo>` (bug),
   `feat/<N>-<resumo>` (melhoria), `chore/<N>-<resumo>` (manutenção; `docs/<N>-…` se só mexe em docs).
   O resumo é curto, em minúsculas, com hífens. `git fetch origin main && git checkout -b <branch> origin/main`.
2. Leia o `CLAUDE.md` inteiro e o que a issue cita. O plano, que de dia o usuário aprovaria, vai no corpo do
   PR ("O que muda").
3. Implemente pelas regras do `CLAUDE.md`: domínio em TDD, fluxos via HTTP com o `FlowTest`, migração nova em
   vez de editar, mensagens em português com acento, `docs/dominio.md` e `docs/operacao.md` se o que eles
   descrevem mudou. Decisão de arquitetura nova não se toma de madrugada: é o passo 7.
4. Item fora do escopo descoberto no caminho → **issue nova**, com o template do tipo, exatamente um rótulo e
   **sem milestone**. Não implemente. Anote no PR com o destino (`→ #M`).

## 4. Verificar

Rode o que a mudança pede e veja passar; teste que falha não se contorna (nada de pular, desligar ou
`@Disabled`):

- back: `cd back && mvn install -Dskip.installnodenpm -Dskip.npm`;
- front: `cd front && npm test`;
- `tools/`: `node --test tools/*.test.mjs`;
- sempre: `node tools/verificar.mjs`.

Depois, o `/code-review` sobre o diff da branch. Corrija o que for defeito de verdade e rode os testes de
novo; o que ficar sem corrigir vai no PR com o motivo.

## 5. Abrir o PR em rascunho

1. Commit (mensagem em Conventional Commits, em português) e `git push -u origin <branch>`.
2. PR **em rascunho** para a `main` (`gh pr create --draft --base main --title … --body-file …`, ou
   `mcp__github__create_pull_request` com `draft: true`):
   - título em Conventional Commits, em português, com o tipo da branch;
   - corpo pelo `.github/pull_request_template.md`, com `Closes #<N>` na primeira linha, as caixas de
     "Como foi verificado" marcadas só para o que rodou de verdade, e as pendências com o destino;
   - logo abaixo do `Closes`, a linha: `Rodada da madrugada (ADR-0031): PR aberto pelo agente agendado, sem
     revisão humana ainda.`
3. PR visual (tela, texto, layout, fluxo): comprove com a skill `comprovar-pr` sobre o PR aberto. PR que não
   aparece na demonstração diz isso no corpo.
4. Tire a issue do milestone: `gh issue edit <N> --remove-milestone`.

A rodada termina aqui: não acompanhe o CI nem a revisão (ADR-0031, item 4). O aviso ao usuário é o e-mail do
GitHub do PR aberto.

## 6. Resumo na sessão

Termine com um resumo curto: a issue escolhida (ou "milestone vazio"), as que foram puladas e por quê, o PR
aberto e o que rodou.

## 7. Quando não dá para terminar

Teste que não passa e cuja causa você não acha, "Pronto quando" que não se cumpre, decisão que é do usuário,
ambiente sem o que a issue precisa, mudança que acabou tocando `deploy/` ou `installer/`: **não abra PR**.
Comente na issue o que descobriu (o que tentou, onde parou, o que falta decidir ou corrigir) e tire a issue do
milestone. Não envie a branch. A rodada termina sem pegar outra issue.
