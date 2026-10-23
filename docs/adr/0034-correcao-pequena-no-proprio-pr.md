---
status: aceito
---

# ADR-0034: Correção pequena achada no caminho entra no próprio PR

## Status
Aceito (2026-10-23). Substitui em parte o [ADR-0026](0026-issues-como-origem-do-trabalho.md): o item 5
(pendência descoberta vira issue na hora) passa a valer só para o que não é pequeno. Origem: #267.

## Contexto
Pelo ADR-0026, item 5, todo item fora do escopo descoberto durante o trabalho virava issue na hora, sem
implementar. Para o que é grande ou pede decisão, isso protege o escopo do PR. Para o que é pequeno (um
texto, um espaço, um caso esquecido no mesmo trecho), só gera issue e PR a mais: no #265, a #264 e a #266
nasceram no meio do trabalho e acabaram corrigidas no mesmo PR, a pedido do usuário.

## Decisões

### 1. A correção pequena entra no PR
Uma correção achada no caminho entra no próprio PR quando:

- cabe nele (poucas linhas, no código ou na tela que o PR já mexe ou ao lado);
- não pede decisão do usuário;
- não adianta trabalho de outra etapa planejada nem muda o escopo de outra issue.

Ela leva teste ou print como o resto do PR, e o corpo do PR (e o handoff, se houver) a lista com o
destino `→ resolvida aqui`.

### 2. O resto continua virando issue na hora
O que é grande, pede decisão, mexe em outra área ou é de outra etapa vira issue na hora, como no ADR-0026,
e termina no handoff ou no PR com `→ #N`. Na dúvida se é pequeno, é issue.

## Alternativas consideradas
- **Manter a regra como estava:** cada achado pequeno custa uma issue, um PR e uma rodada de CI.
- **Tudo o que aparecer entra no PR:** o PR deixa de ter um escopo só e fica difícil de revisar.

## Consequências
- Menos issues e PRs para correções de poucas linhas; o PR conta o que corrigiu além da issue.
- O agente da madrugada segue a mesma regra, com os limites dele (sem `deploy/` e `installer/`, sem
  decisão de arquitetura).
