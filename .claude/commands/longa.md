---
description: Etapa de um trabalho grande. Uso: /longa <número da issue> <etapa> [plano em arquivo]
argument-hint: <issue> <etapa> [docs/plan/<nome>.md]
---
(Conduz uma etapa à mão. No Piloto, a sessão da etapa é a skill `etapa`.)

Vamos trabalhar no Cofre. Argumentos: `$ARGUMENTS` (primeiro o número da issue, depois o nome da etapa e, se houver, o arquivo do plano em docs/plan/). Se faltar a etapa, me pergunte.

1. Leia o CLAUDE.md, docs/plan/processo.md, a issue com os comentários e, se houver, o plano, inclusive o Handoff das etapas anteriores e os ADRs citados.
2. Confira o estado real: git status, branch atual, último CI na main, PRs abertos, o checklist da issue. Se algo divergir, me avise antes de seguir.
3. Entre em plan mode e me apresente o plano da sessão: o que vai fazer, em que ordem, quais arquivos vai criar ou alterar, os comportamentos que vão guiar o TDD e como vai verificar o critério de pronto. Liste antes tudo o que for transversal e o que de `shared/` vai usar e criar (front/CLAUDE.md); num bug, onde mais a mesma regra aparece (processo, item 3).
4. Depois que eu aprovar: crie a branch (na nuvem, a `ccr-…` da sessão não serve: crie a do tipo a partir dela e suba essa), implemente em TDD no domínio e com testes de fluxo via HTTP e SQLite dedicado onde a etapa pede; rode `mvn install`.
5. Antes do PR, rode /code-review e corrija o que for relevante.
6. Se houver plano em arquivo, preencha o Handoff da etapa (feito, pendente, decisões, pegadinhas, pendências descobertas com o destino) no mesmo PR; crie ADR se alguma decisão de arquitetura mudou.
7. Abra o PR (título em Conventional Commits, em português; corpo com "Refs #<issue>", ou "Closes #<issue>" na última etapa), acompanhe o CI até ficar verde e só então me diga que pode mergear. Depois do merge, marque a etapa no corpo da issue.

Regras: siga o CLAUDE.md à risca; não expanda o escopo além da etapa sem me perguntar (correção pequena achada no caminho entra no PR; o resto vira issue); se travar numa decisão que é minha, pergunte; se a sessão ficar longa demais, pare num ponto estável, faça o Handoff e me diga para abrir uma sessão nova.
