# Planos

Todo trabalho começa numa issue ([ADR-0026](../adr/0026-issues-como-origem-do-trabalho.md)). Tarefa
pequena se resolve na própria issue; implementação grande vira um **épico** (rótulo `plano`) com um
plano aqui, uma pasta por plano e uma sub-issue por fase. O estado oficial é o da issue; os cabeçalhos
dos arquivos e as tabelas apontam para ela. Como trabalhar: [processo.md](processo.md). Prompt das
sessões: [prompt-de-sessao.md](prompt-de-sessao.md).

## Planos

| Plano | Épico | Pasta | Depende de | Status |
|---|---|---|---|---|
| Reescrita: livro em partida dobrada (R0 a R7, v1.0.0) | — (antes das issues) | [reescrita/](reescrita/README.md) | — | ✅ |
| O Cofre instalado: serviço, instalador, bandeja e atualização pelo app (ADR-0025) | [#22](https://github.com/Arthur-Luciani/financas/issues/22) | [instalacao/](instalacao/README.md) | — | ✅ I1 ✅, I2 ✅, I3 ⬜ |
| O Cofre no celular: PWA pelo Tailscale (ADR-0023) | [#23](https://github.com/Arthur-Luciani/financas/issues/23) | [mobile/](mobile/README.md) | instalação (I1, I2) | ⬜ |
| Modo demonstração (ADR-0024) | [#24](https://github.com/Arthur-Luciani/financas/issues/24) | [demo/](demo/README.md) | instalação (I2) | ⬜ |
| Navegação por tipos de tela, a história do Cofre e o vocabulário (ADR-0027) | [#83](https://github.com/Arthur-Luciani/financas/issues/83) | [navegacao/](navegacao/README.md) | — | ✅ |
| A demonstração como componente, ligada e desligada pela bandeja (ADR-0028) | [#133](https://github.com/Arthur-Luciani/financas/issues/133) | [demo-componente/](demo-componente/README.md) | demonstração (D2), instalação | ⬜ |

Legenda: ⬜ não iniciado · 🟡 em andamento · ✅ concluído · ⛔ bloqueado

```mermaid
flowchart LR
    R[Reescrita R0–R7] --> I[Instalação I1–I3]
    I --> M[Celular M1–M4]
    I --> D[Demonstração D1–D3]
    N[Navegação N1–N4] --> M
    D --> B[Demo como componente B1–B3]
```

O resto do backlog (bugs, melhorias, ideias) está só nas
[issues abertas](https://github.com/Arthur-Luciani/financas/issues), sem plano.
