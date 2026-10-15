# Prompt padrão de sessão

Cole no início de **toda** sessão nova do Claude Code neste repositório, na variante da tarefa. Troque
`<N>` pelo número da issue e, na fase de plano, `<PLANO>/<FASE>` pelo arquivo da fase (ex.:
`instalacao/I3-atualizar-pelo-app`).

---

## Fase de um plano (implementação grande)

```
Vamos trabalhar no Cofre, na issue #<N> (fase docs/plan/<PLANO>/<FASE>.md).

1. Leia o CLAUDE.md, docs/plan/processo.md, o README do plano e o arquivo da fase, inclusive o Handoff das fases de que ela depende. Leia a issue #<N> e o épico dela, e os ADRs citados na fase.
2. Confira o estado real: git status, branch atual, último CI na main, PRs abertos, o estado da issue. Se algo divergir do que o plano diz, me avise antes de seguir.
3. Entre em plan mode e me apresente o plano da sessão: o que vai fazer, em que ordem, quais arquivos vai criar ou alterar, a lista inicial de comportamentos que vai guiar o TDD e como vai verificar cada item do critério de pronto. Liste antes tudo o que for transversal.
4. Depois que eu aprovar: crie a branch da fase, implemente em TDD no domínio (teste antes, vermelho → verde → refatorar) e com testes de fluxo via HTTP e SQLite dedicado onde a fase pede; rode `mvn install` localmente e mantenha o checklist da fase atualizado.
5. Antes do PR, rode /code-review e corrija o que for relevante.
6. Antes de me pedir o merge, preencha o Handoff da fase (feito, pendente, decisões, pegadinhas, pendências descobertas, cada uma com o destino: issue nova, resolvida ou descartada), atualize o cabeçalho e a tabela de status do plano e crie ADR se alguma decisão de arquitetura mudou, tudo no mesmo PR.
7. Abra o PR (título em Conventional Commits, em português, com a fase entre parênteses; corpo com "Closes #<N>"), acompanhe o CI até ficar verde e só então me diga que pode mergear. O que ficar de fora do merge vira na hora um PR `docs:` à parte.

Regras: siga o CLAUDE.md à risca; não expanda o escopo além da fase sem me perguntar (o que aparecer vira issue); se travar numa decisão que é minha, pergunte; se a sessão ficar longa demais, pare num ponto estável, faça o Handoff e me diga para abrir uma sessão nova.
```

## Issue pequena (bug, ajuste, melhoria)

```
Vamos trabalhar no Cofre, na issue #<N>. Leia o CLAUDE.md, docs/plan/processo.md e a issue.
Plan mode primeiro. Depois: branch com o prefixo do tipo e o número (ex.: fix/<N>-descricao), teste que reproduz o problema ou descreve o comportamento novo, implementação, `mvn install`, /code-review e PR com "Closes #<N>". Docs só no que o código mudou. O que aparecer fora do escopo vira issue nova, não entra no PR.
```

## Variações

**Fases em paralelo**: acrescente
`Trabalhe num git worktree próprio (EnterWorktree). Não altere arquivos fora do seu contexto além do Handoff da sua fase; mudança necessária em outro contexto vira pendência para combinar.`
