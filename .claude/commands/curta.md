---
description: Sessão curta numa issue (bug, melhoria, manutenção). Uso: /curta <número da issue>
argument-hint: <número da issue>
---
Vamos trabalhar no Cofre, na issue #$ARGUMENTS. Leia o CLAUDE.md, docs/plan/processo.md e a issue com os comentários (pelo MCP do GitHub, ou `gh issue view $ARGUMENTS --comments` se houver `gh`).
Se a issue tiver algo "Em aberto", me pergunte antes de planejar. Confira se o que ela cita ainda existe.
Plan mode primeiro. Depois: branch com o prefixo do tipo e o número (ex.: fix/$ARGUMENTS-descricao); na nuvem, a branch `ccr-…` da sessão não serve: crie a do tipo a partir dela e suba essa, teste que reproduz o problema ou descreve o comportamento novo (TDD no domínio), implementação, `mvn install`, /code-review e PR com "Closes #$ARGUMENTS". Docs só no que o código mudou. Correção pequena achada no caminho entra no PR; o resto fora do escopo vira issue nova (processo, item 5). No plano, liste o que de `shared/` vai usar e o que vai criar nele (front/CLAUDE.md); num bug, procure a mesma regra em outros caminhos (grep pela função, pela mensagem, pelo seletor) e dê no PR o destino de cada um (processo, item 3).
