---
issue: 133
status: nao-iniciada
---

# Plano: a demonstração como componente, ligada e desligada pela bandeja

Épico: [#133](https://github.com/Arthur-Luciani/financas/issues/133) (as fases são sub-issues dele).

Hoje a demonstração ([ADR-0024](../../adr/0024-modo-demonstracao.md)) abre por um atalho do Menu Iniciar e por um
item da bandeja que rodam o `demo.ps1` numa janela de console. Fechar a janela é o único jeito de parar a demo, a
bandeja não sabe se ela está no ar, e o navegador abre assim que o `/api/health` responde, antes de a semeadura
terminar (achado no ensaio da #120: `demo: true` com a Revisão ainda vazia). A decisão está no
[ADR-0028](../../adr/0028-demonstracao-como-componente.md) (proposto): a demo vira um **componente** do mesmo app,
controlado pelo ícone da bandeja, e o instalador tem dois sabores, o normal (das releases) sem a demo e o dev com
ela. Cada fase é executada numa **sessão nova** do Claude Code com o [prompt padrão](../prompt-de-sessao.md),
trocando `<FASE>` por `demo-componente/B1-bandeja` (e assim por diante).

**Depende** do plano de instalação ([ADR-0025](../../adr/0025-servico-instalador-e-atualizacao.md)) e da D2 do plano
da demonstração, ambos concluídos.

## Status

| Fase | Arquivo | Issue | Depende de | Status |
|---|---|---|---|---|
| B1 Bandeja que liga e desliga a demo | [B1-bandeja.md](B1-bandeja.md) | [#134](https://github.com/Arthur-Luciani/financas/issues/134) | — | ⬜ |
| B2 Instalador com o componente | [B2-instalador.md](B2-instalador.md) | [#135](https://github.com/Arthur-Luciani/financas/issues/135) | B1 | ⬜ |
| B3 Atualização que preserva o componente | [B3-atualizacao.md](B3-atualizacao.md) | [#136](https://github.com/Arthur-Luciani/financas/issues/136) | B2 | ⬜ |

Legenda: ⬜ não iniciada · 🟡 em andamento · ✅ concluída · ⛔ bloqueada

```mermaid
flowchart LR
    B1[B1 Bandeja liga e desliga] --> B2[B2 Instalador com o componente] --> B3[B3 Atualização preserva]
    B1 --> D3[D3 Demo na rede local, opcional]
```

## Relação com os outros planos
- **Demonstração (#24):** a D1 e a D2 ficam como estão (perfil `demo` isolado, dados fictícios). Muda só como a demo é
  aberta e instalada. A **D3** (rede local, #32) fica `esperando-uso` e passa a ser uma opção do item da bandeja,
  depois da B1.
- **Instalação (#22):** o manifesto (`deploy/app.json`), o motor, o instalador e a bandeja ganham o conceito de
  componente opcional; o motor continua sem saber o que é uma demo.
- A #120 (ensaio do atalho atual) foi encerrada como substituída: o critério dela vai para a B1.

## Convenções
As de [`docs/plan/processo.md`](../processo.md): uma branch por fase (`feat/b1-bandeja-demo`), PR com squash merge,
título com a fase entre parênteses, checklist, critério de pronto, handoff e a tabela de status **desta pasta**
atualizados no PR da fase. O ADR-0028 passa a "Aceito" no PR da B1 (com o que a sessão mudar).
