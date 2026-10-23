---
name: madrugada
description: A rodada do agente da madrugada (ADR-0031, #214). Pega a issue mais antiga do milestone "Madrugada" que pode ser liberada, implementa seguindo o CLAUDE.md, abre o PR em rascunho e tira a issue do milestone. Use quando o pedido for "rodada da madrugada", "siga a skill madrugada" ou quando a tarefa agendada da madrugada disparar.
---

# A rodada da madrugada

Uma rodada faz **uma** issue do milestone **Madrugada** e termina com um PR em rascunho, ou com um
comentário na issue dizendo por que não deu. A rotina dispara uma rodada por noite, numa sessão nova, e
pode haver outra disparada à mão; a reserva (passo 2) impede que duas rodadas peguem a mesma issue. Ninguém está olhando: não pergunte nada ao usuário, decida
pelas regras abaixo e, na dúvida, não faça e diga na issue. As regras são as do `CLAUDE.md` e do
`docs/plan/processo.md`; esta skill só diz o que muda por não haver ninguém na frente. A decisão está no
[ADR-0031](../../../docs/adr/0031-agente-da-madrugada.md).

**Nunca**: fazer merge, mexer na `main` (push, branch, reset), reabrir issue ou PR, fazer mais de uma issue
por rodada, abrir PR pela metade, pôr dado real no repositório.

## 0. O ambiente

O hook `SessionStart` prepara o JDK, o Node e o Chromium (`docs/operacao.md`, "O Claude Code na nuvem") e
põe o resumo no começo da sessão (o `npm ci` do `front/` e do `tools/` também é dele). Leia esse resumo: o
que ele diz que falta não roda nesta sessão. Se faltar o que a issue escolhida precisa (o JDK para o back, o
Node para o front ou o `tools/`, o Chromium para um PR visual), o problema é do ambiente, não da issue: a
rodada termina **sem mexer na issue** (sem comentário, sem tirar do milestone), com o motivo no resumo da
sessão (passo 6).

Para o GitHub, use o **`gh api`** (REST), rodado na raiz do repositório (o `{owner}/{repo}` sai do remote).
Na nuvem o `gh issue …` e o `gh pr …` não funcionam: usam o GraphQL, que as sessões não alcançam (403). Sem
o `gh`, as ferramentas do GitHub da sessão (`mcp__github__*`) fazem o mesmo. Corpo de comentário, de issue ou
de PR vai num arquivo no diretório de rascunho da sessão e entra com `-F body=@arquivo`.

## 1. Escolher a issue

Liste as issues abertas do milestone, a mais antiga primeiro:

```bash
m=$(gh api 'repos/{owner}/{repo}/milestones?state=open' --jq '.[] | select(.title=="Madrugada") | .number')
gh api "repos/{owner}/{repo}/issues?milestone=$m&state=open&sort=created&direction=asc&per_page=100" \
  --jq '.[] | select(.pull_request | not) | "\(.number) \(.title)"'
```

**Lista vazia → a rodada termina aqui**, sem abrir nada e sem comentar nada. Diga na sessão que o milestone
estava vazio.

## 2. Conferir se a issue pode ser liberada

Leia a issue **com os comentários** (`gh api repos/{owner}/{repo}/issues/<N>` e `…/issues/<N>/comments`):
um comentário pode mudar o corpo. Ela
serve se **tudo** isto vale:

- exatamente um rótulo, e ele é `bug`, `melhoria` ou `manutenção` (`ideia` termina numa decisão do usuário);
- "Em aberto" vazio ou "Nada", também nos comentários (pergunta sem resposta conta como em aberto);
- "Pronto quando" verificável por você nesta sessão (teste, comando, saída), sem depender de olhar algo no
  PC ou no Cofre instalado;
- a mudança não toca `deploy/` nem `installer/` (a nuvem não tem Windows nem PowerShell);
- a issue não depende de outra ainda aberta, e os arquivos, funções e ADRs que ela cita ainda existem;
- nenhuma outra rodada a reservou nas últimas 6 horas (a próxima pode estar no meio do trabalho dela):
  `gh api 'repos/{owner}/{repo}/issues/<N>/comments?per_page=100' --jq '[.[] | select(.body | contains("<!-- madrugada:reserva -->")) | select(now - (.created_at | fromdateiso8601) < 21600)] | length'`
  dá `0`. Issue reservada: passe para a próxima **sem comentar e sem tirar do milestone**;
- nenhum PR aberto já cita a issue:
  `gh api 'repos/{owner}/{repo}/pulls?state=open&per_page=100' --jq '.[] | select((.body // "") | test("(Closes|Refs) #<N>\\b")) | .number'`
  sai vazio.

Issue com PR aberto: comente na issue qual PR já a trata, tire-a do milestone e passe para a próxima.

Se não servir: comente na issue o que falta (uma lista curta, cada item dizendo o que o usuário precisa
decidir ou escrever; `gh api repos/{owner}/{repo}/issues/<N>/comments -F body=@arquivo`), tire a issue do
milestone (`gh api -X PATCH repos/{owner}/{repo}/issues/<N> -F milestone=null`) e volte ao passo 1
com a próxima. Se nenhuma servir, a rodada termina sem PR.

**Reservar.** Com a issue liberada e o ambiente conferido (passo 0), antes de qualquer outra coisa, comente
na issue:

```markdown
<!-- madrugada:reserva -->
Rodada da madrugada em andamento nesta issue (ADR-0031). Se não houver PR nem outro comentário em 6 horas,
a rodada parou no meio, e a issue volta a valer para as próximas.
```

A reserva vale 6 horas: uma rodada que caia sem terminar não prende a issue além da noite.

## 3. Implementar

1. Branch a partir da `main` atual, com o prefixo do tipo e o número: `fix/<N>-<resumo>` (bug),
   `feat/<N>-<resumo>` (melhoria), `chore/<N>-<resumo>` (manutenção; `docs/<N>-…` se só mexe em docs).
   O resumo é curto, em minúsculas, com hífens. `git fetch origin main && git checkout -b <branch> origin/main`.
2. Leia o `CLAUDE.md` inteiro e o que a issue cita. O plano, que de dia o usuário aprovaria, vai no corpo do
   PR ("O que muda").
3. Implemente pelas regras do `CLAUDE.md`: domínio em TDD, fluxos via HTTP com o `FlowTest`, migração nova em
   vez de editar, mensagens em português com acento, `docs/dominio.md` e `docs/operacao.md` se o que eles
   descrevem mudou. Decisão de arquitetura nova não se toma de madrugada: é o passo 7.
4. Correção pequena achada no caminho (cabe no PR, não pede decisão, não adianta outra etapa, fora de
   `deploy/` e `installer/`) entra no PR, anotada com `→ resolvida aqui` (ADR-0034). O resto fora do
   escopo → **issue nova**, com as seções do template do tipo
   (`.github/ISSUE_TEMPLATE/`), exatamente um rótulo e **sem milestone**
   (`gh api repos/{owner}/{repo}/issues -f title=… -F body=@arquivo -f 'labels[]=<tipo>'`). Não implemente. Anote no PR com o destino (`→ #M`).

## 4. Verificar

Rode o que a mudança pede e veja passar; teste que falha não se contorna (nada de pular, desligar ou
`@Disabled`):

- back: `cd back && mvn install -Dskip.installnodenpm -Dskip.npm`;
- front: `cd front && npm test` e, depois, o build completo `cd back && mvn install` (monta o front de
  produção dentro do jar e roda todos os testes; o Vitest não pega erro do `ng build`);
- `tools/`: `node --test tools/*.test.mjs`;
- sempre: `node tools/verificar.mjs`.

Depois, **o `/code-review`, sempre**. Antes, faça o commit local (sem enviar), para os arquivos novos
entrarem no diff; então rode a skill `code-review` com `origin/main...HEAD`. Sem ele não há PR: se a skill
não existir ou não rodar, o problema é do ambiente, e a rodada termina como no passo 0, sem mexer na issue.
Corrija o que for defeito de verdade
(bug, regra do `CLAUDE.md` quebrada, "Pronto quando" que deixa de valer) e rode os testes de novo; o que
ficar sem corrigir vai no PR, achado por achado, com o motivo.

Releia também o diff como o revisor: mensagens ao usuário em português com acento; comentários no estilo
dos vizinhos (onde eles têm acento, o novo também); imports na ordem dos arquivos vizinhos; nada de anotação
ou biblioteca nova no `domain` (é Java puro). As correções entram em commits novos na mesma branch.

## 5. Abrir o PR em rascunho

1. Commits com mensagem em Conventional Commits, em português, e `git push -u origin <branch>`, só agora,
   com tudo verificado e revisado.
2. PR **em rascunho** para a `main`, pela `mcp__github__create_pull_request` com `draft: true` (o hook do
   verificador confere o título, o corpo e a branch antes). Sem ela, rode `node tools/verificar.mjs`, confira
   você mesmo que o corpo tem o `Closes #<N>` e o `## Handoff` (o hook não vê esse caminho) e use
   `gh api repos/{owner}/{repo}/pulls -f title=… -f head=<branch> -f base=main -F body=@arquivo -F draft=true`:
   - título em Conventional Commits, em português, com o tipo da branch;
   - corpo pelo `.github/pull_request_template.md`, com `Closes #<N>` na primeira linha (o "Pronto quando"
     inteiro de pé; se não ficou, não há PR: passo 7), as caixas de "Como foi verificado" marcadas só para o
     que rodou de verdade, os achados do `/code-review` que ficaram e as pendências com o destino;
   - uma seção **`## Handoff`**, sempre, porque ninguém acompanhou a rodada: feito, pendente (o que a
     revisão precisa decidir ou corrigir), decisões que você tomou sozinho, pegadinhas e pendências
     descobertas (`→ resolvida aqui` ou `→ #M`). Na caixa do template sobre plano em arquivo, escreva que não há plano e que o
     handoff está nessa seção, sem marcá-la;
   - logo abaixo do `Closes`, a linha: `Rodada da madrugada (ADR-0031): PR aberto pelo agente agendado, sem
     revisão humana ainda.`

   Se o PR não abrir (o hook do verificador nega, a chamada falha) e você não conseguir corrigir: apague a
   branch que acabou de enviar (`git push origin --delete <branch>`, só ela) e siga o passo 7.
3. **Logo depois de o PR abrir**, tire a issue do milestone (`gh api -X PATCH … -F milestone=null`), antes
   de qualquer outro passo: se a sessão parar daqui em diante, a próxima rodada não repete a issue.
4. PR visual (tela, texto, layout, fluxo): comprove com a skill `comprovar-pr` sobre o PR aberto. PR que não
   aparece na demonstração diz isso no corpo. Se a comprovação falhar, o PR fica em rascunho e você comenta
   nele o que falhou e por quê; o usuário decide.

A rodada termina aqui: não acompanhe o CI nem a revisão (ADR-0031, item 4). O aviso ao usuário é o e-mail do
GitHub do PR aberto.

## 6. Resumo na sessão

Termine com um resumo curto: a issue escolhida (ou "milestone vazio"), as que foram puladas e por quê, o PR
aberto e o que rodou.

## 7. Quando não dá para terminar

Teste que não passa e cuja causa você não acha, "Pronto quando" que não se cumpre, decisão que é do usuário,
mudança que acabou tocando `deploy/` ou `installer/`: **não abra PR**.
Comente na issue o que descobriu (o que tentou, onde parou, o que falta decidir ou corrigir) e tire a issue do
milestone. Não envie a branch. A rodada termina sem pegar outra issue.
