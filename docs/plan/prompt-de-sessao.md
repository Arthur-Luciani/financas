# Prompt padrão de sessão

Cole no início de **toda** sessão nova do Claude Code neste repositório, na variante da tarefa. Troque
`<N>` pelo número da issue e, na etapa com plano em arquivo, `<PLANO>` pelo arquivo
(ex.: `docs/plan/anotar-no-celular.md`).

---

**Atalhos**: os dois prompts abaixo existem como comandos em `.claude/commands/`. `/curta <N>` roda a variante
da issue e `/longa <N> <etapa> [plano]` roda a da etapa de trabalho grande. Mudou o prompt, mude o comando.

No Piloto (ADR-0037) a sessão da etapa é a skill `etapa`, disparada pelo `piloto.yml`; o `/longa` serve para conduzir uma etapa à mão.

---

## Issue (bug, melhoria, manutenção)

```
Vamos trabalhar no Cofre, na issue #<N>. Leia o CLAUDE.md, docs/plan/processo.md e a issue com os comentários (gh issue view <N> --comments).
Se a issue tiver algo "Em aberto", me pergunte antes de planejar. Confira se o que ela cita ainda existe.
Plan mode primeiro. Depois: branch com o prefixo do tipo e o número (ex.: fix/<N>-descricao); na nuvem, a branch `ccr-…` da sessão não serve: crie a do tipo a partir dela e suba essa, teste que reproduz o problema ou descreve o comportamento novo (TDD no domínio), implementação, `mvn install`, /code-review e PR com "Closes #<N>". Docs só no que o código mudou. Correção pequena achada no caminho entra no PR; o resto fora do escopo vira issue nova (processo, item 5). No plano, liste o que de `shared/` vai usar e o que vai criar nele (front/CLAUDE.md); num bug, procure a mesma regra em outros caminhos (grep pela função, pela mensagem, pelo seletor) e dê no PR o destino de cada um (processo, item 3).
```

## Etapa de um trabalho grande

```
Vamos trabalhar no Cofre, na issue #<N>, etapa "<ETAPA>" (plano em <PLANO>, se houver).

1. Leia o CLAUDE.md, docs/plan/processo.md, a issue com os comentários e, se houver, o plano, inclusive o Handoff das etapas anteriores e os ADRs citados.
2. Confira o estado real: git status, branch atual, último CI na main, PRs abertos, o checklist da issue. Se algo divergir, me avise antes de seguir.
3. Entre em plan mode e me apresente o plano da sessão: o que vai fazer, em que ordem, quais arquivos vai criar ou alterar, os comportamentos que vão guiar o TDD e como vai verificar o critério de pronto. Liste antes tudo o que for transversal e o que de `shared/` vai usar e criar (front/CLAUDE.md); num bug, onde mais a mesma regra aparece (processo, item 3).
4. Depois que eu aprovar: crie a branch (na nuvem, a `ccr-…` da sessão não serve: crie a do tipo a partir dela e suba essa), implemente em TDD no domínio e com testes de fluxo via HTTP e SQLite dedicado onde a etapa pede; rode `mvn install`.
5. Antes do PR, rode /code-review e corrija o que for relevante.
6. Se houver plano em arquivo, preencha o Handoff da etapa (feito, pendente, decisões, pegadinhas, pendências descobertas com o destino) no mesmo PR; crie ADR se alguma decisão de arquitetura mudou.
7. Abra o PR (título em Conventional Commits, em português; corpo com "Refs #<N>", ou "Closes #<N>" na última etapa), acompanhe o CI até ficar verde e só então me diga que pode mergear. Depois do merge, marque a etapa no corpo da issue.

Regras: siga o CLAUDE.md à risca; não expanda o escopo além da etapa sem me perguntar (correção pequena achada no caminho entra no PR; o resto vira issue); se travar numa decisão que é minha, pergunte; se a sessão ficar longa demais, pare num ponto estável, faça o Handoff e me diga para abrir uma sessão nova.
```

## Variações

**Etapas em paralelo**: acrescente
`Trabalhe num git worktree próprio (EnterWorktree). Não altere arquivos fora do seu contexto além do Handoff da sua etapa; mudança necessária em outro contexto vira pendência para combinar.`
