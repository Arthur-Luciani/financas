---
issue: 23
status: nao-iniciada
---

# Plano: o Cofre no celular (PWA)

> **Substituído** pelo [`celular.md`](../celular.md) (#627), que segue o protótipo Cofre — Celular (#625) e o
> ADR-0023 revisto. Fica como registro: o detalhe do PWA na M1 e a lista do que quebra no celular na M3 servem de
> consulta.

Épico: [#23](https://github.com/Arthur-Luciani/financas/issues/23) (as fases são sub-issues dele).

Usar o Cofre no celular como o Stemma já é usado: instalado como app pela tela inicial, falando com o
jar que roda no PC pelo Tailscale, em HTTPS. As decisões estão no
[ADR-0023](../../adr/0023-cofre-no-celular-pwa-pelo-tailscale.md) (proposto). O processo e os testes
são os da reescrita ([ADR-0015](../../adr/0015-reescrita-lado-a-lado-testes-e-processo.md)), em
menor escala: três fases (M1, M3, M4), cada uma numa sessão.

**Depende do plano de instalação** ([ADR-0025](../../adr/0025-servico-instalador-e-atualizacao.md),
[docs/plan/instalacao/](../instalacao/README.md)), que é executado antes. Ele faz o Cofre ficar sempre
no ar como serviço do Windows, na **7320** (faixa do Domus), só em `127.0.0.1`, com o filtro de `Host`,
e o instalador liga o `tailscale serve` no mesmo número. A antiga M2 ("sempre no ar no PC") saiu deste
plano, e a M1 ficou só com o PWA.

## Status

| Fase | Arquivo | Issue | Depende de | Status |
|---|---|---|---|---|
| M1 PWA instalável | [M1-acesso-e-pwa.md](M1-acesso-e-pwa.md) | [#27](https://github.com/Arthur-Luciani/financas/issues/27) | I1 e I2 do plano de instalação | ⬜ |
| ~~M2 Sempre no ar no PC~~ | substituída pelo [plano de instalação](../instalacao/README.md) (I1, I2) | — | — | — |
| M3 Celular: casca e telas do dia a dia | [M3-celular-dia-a-dia.md](M3-celular-dia-a-dia.md) | [#28](https://github.com/Arthur-Luciani/financas/issues/28) | M1, N1 ([navegação](../navegacao/README.md)) | ⬜ |
| M4 Celular: Revisar, Tendências, Recorrentes e Ajustes | [M4-celular-demais-telas.md](M4-celular-demais-telas.md) | [#29](https://github.com/Arthur-Luciani/financas/issues/29) | M3 | ⬜ |

Legenda: ⬜ não iniciada · 🟡 em andamento · ✅ concluída · ⛔ bloqueada

## Dependências

```mermaid
flowchart LR
    I1[I1 Serviço] --> I2[I2 Instalador e bandeja] --> M1[M1 PWA]
    M1 --> M3[M3 Celular: dia a dia] --> M4[M4 Celular: demais telas]
    N1[N1 Navegação] --> M3
```

A M1 pode começar depois da I1 (o serviço, o bind e o filtro de `Host`), mas só se confere no celular
de verdade com o `tailscale serve` da I2 (ou ligado à mão, no ensaio). A M4 pode esperar o uso mostrar
que faz falta: o pedido original do servidor caseiro era "ao menos Mês e Transações", que é a M3.

## O que é necessário e o que é opcional

| Para… | Precisa | Fase |
|---|---|---|
| Cofre sempre no ar no PC, só em `127.0.0.1`, com o `tailscale serve` na 7320 | o Cofre instalado (serviço, instalador que garante o Tailscale) | I1, I2 (plano de instalação) |
| Abrir o Cofre no celular e instalar como app | Tailscale no celular; service worker e manifest | M1 |
| Usar sem brigar com a tela | casca com barra de navegação embaixo, Mês, Transações, sidebar de correção, Conta | M3 |
| Revisar e ajustar o cadastro pelo celular | Revisar sem teclado, Tendências, Recorrentes, Ajustes | M4 |
| Usar com o PC desligado | servidor caseiro (notebook com Ubuntu), **em espera**; nada deste plano o impede | depois |

**Não é preciso:** servidor caseiro, rede local aberta, porta no roteador, certificado próprio, login. **O PC precisa estar ligado e acordado** enquanto o celular usa o Cofre
(como no Stemma).

## Reaproveitado do Stemma e diferenças

| Assunto | Stemma | Cofre |
|---|---|---|
| Acesso | `127.0.0.1:<porta>` + `tailscale serve --https=443` | o mesmo, na **7320** (o mesmo número no PC e no tailnet, regra do Domus); bind e `serve` vêm do plano de instalação |
| Service worker | `vite-plugin-pwa` (Workbox), `registerType: 'prompt'` | `@angular/service-worker` (`ngsw`), `SwUpdate` com aviso; nenhum `dataGroup` |
| Cache | só a casca; API e stems nunca | só a casca; API nunca e com `no-store` |
| Ícones | gerados de SVG por `sharp`, PNGs commitados | o mesmo, da fechadura do `favicon.svg` |
| Aviso de versão nova | toast persistente "Nova versão disponível · Recarregar" | o mesmo; o `ToastStore` de hoje some sozinho e precisa de um modo persistente (o Stemma teve o mesmo problema) |
| Modo app | sem seleção ao segurar, sem pinça, só instalado | o mesmo (pergunta em aberto 4) |
| Cabeçalhos | `index.html`, `sw.js`, manifest `no-cache`; assets `immutable` | `SpaNoCacheFilter` estendido aos arquivos do `ngsw` e ao manifest |
| Rodar no PC | serviço WinSW (LocalSystem), instalador `.exe`, bandeja | serviço WinSW (conta virtual), instalador e bandeja do Domus (ADR-0025) |
| Segurança sem login | só o tailnet | o tailnet + filtro de `Host` (anti DNS rebinding, ADR-0025) + `no-store` (M1) |
| Telas | mobile-first desde o começo, com desenho no Claude Design | desktop-first; o celular é adaptação (M3, M4), sem desenho novo (pergunta em aberto 3) |
| Atualizar pelo app | F5c (tarefa SYSTEM + instalador silencioso) | I3 do plano de instalação; o "Nova versão disponível · Recarregar" da M1 aparece depois |

Pegadinhas do Stemma que valem aqui: o PWA instalado abre mesmo com o Tailscale do celular desligado
(a casca vem do service worker) e aí dá erro de conexão; o servidor de dev (`npm start`) não serve
service worker, então "instalar" por ele cria só um atalho; cada origem é um app diferente (instalar
pelo `:7320`, não por outro endereço).

## Convenções de todas as fases

- O [prompt padrão](../prompt-de-sessao.md) vale com o caminho `docs/plan/mobile/<FASE>.md`; a tabela
  de status a atualizar é a **deste** README.
- Uma branch por fase (`feat/m1-acesso-e-pwa`), PR com squash merge, título em Conventional Commits
  com a fase entre parênteses (`feat: Cofre instalável no celular pelo Tailscale (M1)`).
- Testes (ADR-0015, item 3): Vitest nas funções puras e nos componentes com lógica do front; o back
  com testes de fluxo (`FlowTest`, SQLite dedicado). Nenhum teste chama o Tailscale nem o Pluggy.
- **Conferência no celular de verdade** em toda fase, registrada no handoff. Capturas de tela com
  dados reais não entram no repositório.
- Conferência de layout no PC: Chrome headless pelo protocolo DevTools (como na R6), em 360×800 e
  412×915, e em 1280×800 para ver que o desktop não mudou.
- O desktop não pode piorar: toda mudança de layout fica atrás do ponto de quebra (760 px).
- Toda fase termina com: checklist marcado, critério de pronto verificado, CI verde, **handoff**
  preenchido e esta tabela atualizada, tudo no PR da fase.
- Item fora do escopo descoberto → issue nova e o destino nas "Pendências descobertas" do handoff
  ([`processo.md`](../processo.md)), não implementar.
- Este plano já está no `docs/plan/README.md` da raiz (reorganização das docs, #45): cada fase
  atualiza o status lá. O `docs/operacao.md` já entra no `CLAUDE.md` na I2 do plano de instalação.

## Riscos acompanhados

| Risco | Onde é tratado |
|---|---|
| Dados financeiros sem login expostos na rede local (hoje o Spring escuta em todas as interfaces) | I1 do plano de instalação: `127.0.0.1`; a M1 confere com outro aparelho da Wi-Fi |
| Página maliciosa no PC lendo a API por DNS rebinding | I1 do plano de instalação: filtro de `Host` com teste de fluxo |
| Service worker servindo versão velha ou guardando dado da API | M1: só casca, sem `dataGroup`, `no-store` na API, `no-cache` nos arquivos do `ngsw`; aviso de versão nova |
| O `Host` que chega pelo `tailscale serve` não ser o `*.ts.net` esperado | M1, primeiro item: conferir que o filtro da I1 aceita o que chega |
| PC dormindo ou reiniciado sem login: o celular não alcança o Cofre | plano de instalação: serviço que sobe sem login; energia no `docs/operacao.md` da I2 |
| Sidebar de correção cortada pelo teclado virtual | M3: corpo que rola, `100dvh`, `interactive-widget=resizes-content` |
| Revisão depender de atalhos de teclado | M4: toda ação com alvo de toque |
| Desktop mudar sem querer | M3 e M4: capturas antes e depois em 1280 px |
| Celular perdido | ADR-0023: nada de dado no aparelho; remover o aparelho no painel do Tailscale |

## Perguntas em aberto

Cada uma com a opção recomendada, que o plano assume até o usuário dizer o contrário.

1. **Porta HTTPS no tailnet.** *Resolvida pelo ADR-0025*: **7320**, o mesmo número do PC
   (`https://<pc>.<tailnet>.ts.net:7320`), ligada pelo instalador.
2. **Como o Cofre fica no ar no PC.** *Resolvida pelo ADR-0025*: serviço do Windows com instalador e
   bandeja.
3. **Desenho das telas do celular.** *Resolvida pelo [ADR-0027](../../adr/0027-navegacao-historia-e-vocabulario.md)*:
   o protótipo "Cofre — App" tem as telas do celular (Início, Mês, transação aberta e Mais), com os
   tokens e componentes do "Cofre — Fundamentos".
4. **"Modo app" (sem seleção ao segurar, sem zoom de pinça) quando instalado.** **Recomendado: igual ao
   Stemma**, com os campos de texto normais. Alternativa: deixar a seleção (para copiar um valor ou uma
   descrição).
5. **Esconder valores no celular.** **Recomendado: manter como é, uma escolha por aparelho** (o
   `localStorage` já separa), começando visível. Alternativa: o app instalado abrir sempre com os valores
   escondidos.
6. **Desenvolvimento com o Cofre sempre no ar.** *Resolvida pelo ADR-0025*: o instalado fica na 7320
   com os dados de `ProgramData`; o desenvolvimento continua na 8081 com `~/.financas`, e o
   `npm start` continua com proxy para ela.
7. **Backup diário.** *Resolvida pelo ADR-0025*: opcional na I1 do plano de instalação.
8. **Fontes.** **Recomendado: servir pelo próprio app** (arquivos OFL em `front/public/fonts`), no lugar
   do Google Fonts. Alternativa: manter o Google Fonts e só cachear pelo service worker.
9. **Navegação de baixo no celular.** *Resolvida pelo ADR-0027*: **Início · Mês (com o número do "A
   fazer") · Transações · Mais**; o "A fazer", Recorrentes, Tendências, os Cadastros e o Sistema ficam em
   "Mais". A M3 depende da N1 do [plano de navegação](../navegacao/README.md).
10. **Celular.** O plano assume **Android com Chrome**, como no Stemma; para iPhone vão as metas e o
    ícone `apple-touch-icon`, sem conferência em aparelho.

## Depois deste plano

- Servidor caseiro (notebook com Ubuntu e systemd): tira a dependência do PC ligado. Troca o serviço
  do Windows por um do systemd; o resto (bind, `tailscale serve`, PWA, telas) vale igual. Está na
  tabela "Mapeado, com gatilho" do plano de instalação.
- Identidade do Tailscale (`Tailscale-User-Login`) ou ACL no tailnet, se outras pessoas entrarem nele.
- Webhook do Pluggy (precisa de URL pública, fora do tailnet).
