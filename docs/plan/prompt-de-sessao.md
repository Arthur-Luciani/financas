# Prompt padrão de sessão

Cole no início de **toda** sessão nova do Claude Code neste repositório. Troque `<FASE>` pelo
arquivo da fase (ex.: `R1-livro-dominio`).

---

```
Vamos trabalhar no Cofre (reescrita lado a lado, ADR-0014 e ADR-0015).

1. Leia o CLAUDE.md, docs/plan/README.md e docs/plan/<FASE>.md, inclusive o Handoff das fases de que ela depende. Leia também os ADRs citados na fase e o trecho de docs/plan/referencia-v1.md que é dela.
2. Confira o estado real: git status, branch atual, último CI na main, PRs abertos. Se algo divergir do que o plano diz, me avise antes de seguir.
3. Entre em plan mode e me apresente o plano da sessão: o que vai fazer, em que ordem, quais arquivos vai criar ou alterar, a lista inicial de comportamentos que vai guiar o TDD e como vai verificar cada item do critério de pronto. Liste antes tudo o que for transversal.
4. Depois que eu aprovar: crie a branch da fase, implemente em TDD no domínio (teste antes, vermelho → verde → refatorar) e com testes de fluxo via HTTP e SQLite dedicado onde a fase pede; rode `mvn install` localmente e mantenha o checklist da fase atualizado.
5. Antes do PR, rode /code-review e corrija o que for relevante.
6. Antes de me pedir o merge, preencha o Handoff da fase (feito, pendente, decisões, pegadinhas, pendências descobertas), atualize a tabela de status em docs/plan/README.md e crie ADR se alguma decisão de arquitetura mudou, tudo no mesmo PR.
7. Abra o PR (título em Conventional Commits, em português, com a fase entre parênteses), acompanhe o CI até ficar verde e só então me diga que pode mergear. O que ficar de fora do merge vira na hora um PR `docs:` à parte.

Regras: siga o CLAUDE.md à risca; não importe nada do código antigo (porte a lógica); não expanda o escopo além da fase sem me perguntar; se travar numa decisão que é minha, pergunte; se a sessão ficar longa demais, pare num ponto estável, faça o Handoff e me diga para abrir uma sessão nova.
```

---

## Variações

**Fases em paralelo (R3 e R4)**: acrescente
`Trabalhe num git worktree próprio (EnterWorktree). Não altere arquivos fora do seu contexto (classification/ ou sources/) além do Handoff da sua fase; mudança necessária no ledger vira pendência para combinar.`

**Sessão curta de correção**:
```
Leia o CLAUDE.md. Tarefa: <descrição>. Plan mode primeiro, depois branch + teste que reproduz o problema + correção + PR.
```
