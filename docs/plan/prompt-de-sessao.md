# Prompt padrão de sessão

Cole no início de **toda** sessão nova do Claude Code neste repositório numa issue pequena, trocando `<N>` pelo
número da issue.

---

**Atalho**: o prompt abaixo existe como comando em `.claude/commands/`: `/curta <N>` o roda. Mudou o prompt, mude o
comando.

Trabalho grande anda sempre pelo Piloto (ADR-0037 e ADR-0049; `processo.md`, item 7): o contrato se escreve com a
skill `piloto-discovery`, numa sessão com o usuário, e cada etapa é uma sessão da skill `etapa`, disparada pelo `piloto.yml`.

---

## Issue (bug, melhoria, manutenção)

```
Vamos trabalhar no Cofre, na issue #<N>. Leia o CLAUDE.md, docs/plan/processo.md e a issue com os comentários (pelo MCP do GitHub, ou `gh issue view <N> --comments` se houver `gh`).
Se a issue tiver algo "Em aberto", me pergunte antes de planejar. Confira se o que ela cita ainda existe.
Plan mode primeiro. Depois: branch com o prefixo do tipo e o número (ex.: fix/<N>-descricao); na nuvem, a branch `ccr-…` da sessão não serve: crie a do tipo a partir dela e suba essa, teste que reproduz o problema ou descreve o comportamento novo (TDD no domínio), implementação, `mvn install`, /code-review e PR com "Closes #<N>". Docs só no que o código mudou. Correção pequena achada no caminho entra no PR; o resto fora do escopo vira issue nova (processo, item 5). No plano, liste o que de `shared/` vai usar e o que vai criar nele (front/CLAUDE.md); num bug, procure a mesma regra em outros caminhos (grep pela função, pela mensagem, pelo seletor) e dê no PR o destino de cada um (processo, item 3). Num bug cujo corpo cita uma issue ou PR fechado nos 14 dias anteriores, me ofereça a prova da área que o bug toca antes de planejar (`piloto-simulator quiz <área>`, ADR-0051): é oferta, não trava; se eu aceitar, o resultado vai ao Piloto pelo evento `prova` com `origem: bug`.
```
