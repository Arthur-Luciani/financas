# Plano: o Cofre no celular (PWA)

Usar o Cofre no celular como o Stemma já é usado: instalado como app pela tela inicial, falando com o
jar que roda no PC pelo Tailscale, em HTTPS. As decisões estão no
[ADR-0023](../../adr/0023-cofre-no-celular-pwa-pelo-tailscale.md) (proposto). O processo e os testes
são os da reescrita ([ADR-0015](../../adr/0015-reescrita-lado-a-lado-testes-e-processo.md)), em
menor escala: quatro fases, cada uma numa sessão.

## Status

| Fase | Arquivo | Depende de | Status |
|---|---|---|---|
| M1 Acesso seguro e PWA instalável | [M1-acesso-e-pwa.md](M1-acesso-e-pwa.md) | — | ⬜ |
| M2 Sempre no ar no PC | [M2-sempre-no-ar.md](M2-sempre-no-ar.md) | M1 | ⬜ |
| M3 Celular: casca e telas do dia a dia | [M3-celular-dia-a-dia.md](M3-celular-dia-a-dia.md) | M1 | ⬜ |
| M4 Celular: Revisar, Tendências, Recorrentes e Ajustes | [M4-celular-demais-telas.md](M4-celular-demais-telas.md) | M3 | ⬜ |

Legenda: ⬜ não iniciada · 🟡 em andamento · ✅ concluída · ⛔ bloqueada

## Dependências

```mermaid
flowchart LR
    M1[M1 Acesso e PWA] --> M2[M2 Sempre no ar]
    M1 --> M3[M3 Celular: dia a dia] --> M4[M4 Celular: demais telas]
```

Depois da M1, **M2 e M3 podem rodar em paralelo** (a M2 mexe em scripts, `cofre.yml` e
`docs/operacao.md`; a M3, só no `front/`). A M4 pode esperar o uso mostrar que faz falta: o pedido
original do servidor caseiro era "ao menos Mês e Transações", que é a M3.

## O que é necessário e o que é opcional

| Para… | Precisa | Fase |
|---|---|---|
| Abrir o Cofre no celular e instalar como app | Tailscale no PC (já tem, por causa do Stemma) e no celular; `tailscale serve` na 8443; service worker e manifest; PC ligado com o Cofre aberto (o `subir-financas.bat` basta) | M1 |
| Não precisar lembrar de abrir o Cofre no PC | tarefa agendada que sobe o jar sozinho; jar fora do `back/target` | M2 |
| Usar sem brigar com a tela | casca com barra de navegação embaixo, Mês, Transações, sidebar de correção, Conta | M3 |
| Revisar e ajustar o cadastro pelo celular | Revisar sem teclado, Tendências, Recorrentes, Ajustes | M4 |
| Usar com o PC desligado | servidor caseiro (notebook com Ubuntu), **em espera**; nada deste plano o impede | depois |

**Não é preciso:** servidor caseiro, rede local aberta, porta no roteador, certificado próprio, login,
instalador, serviço do Windows. **O PC precisa estar ligado e acordado** enquanto o celular usa o Cofre
(como no Stemma).

## Reaproveitado do Stemma e diferenças

| Assunto | Stemma | Cofre |
|---|---|---|
| Acesso | `127.0.0.1:<porta>` + `tailscale serve --https=443` | o mesmo, na **8443** (a 443 é do Stemma); bind em `127.0.0.1` é novo (hoje o Spring escuta em todas as interfaces) |
| Service worker | `vite-plugin-pwa` (Workbox), `registerType: 'prompt'` | `@angular/service-worker` (`ngsw`), `SwUpdate` com aviso; nenhum `dataGroup` |
| Cache | só a casca; API e stems nunca | só a casca; API nunca e com `no-store` |
| Ícones | gerados de SVG por `sharp`, PNGs commitados | o mesmo, da fechadura do `favicon.svg` |
| Aviso de versão nova | toast persistente "Nova versão disponível · Recarregar" | o mesmo; o `ToastStore` de hoje some sozinho e precisa de um modo persistente (o Stemma teve o mesmo problema) |
| Modo app | sem seleção ao segurar, sem pinça, só instalado | o mesmo (pergunta em aberto 4) |
| Cabeçalhos | `index.html`, `sw.js`, manifest `no-cache`; assets `immutable` | `SpaNoCacheFilter` estendido aos arquivos do `ngsw` e ao manifest |
| Rodar no PC | serviço WinSW (LocalSystem), instalador `.exe`, bandeja | tarefa agendada do usuário e um script; sem instalador (ADR-0023, item 4) |
| Segurança sem login | só o tailnet | o tailnet + filtro de `Host` (anti DNS rebinding) + `no-store` |
| Telas | mobile-first desde o começo, com desenho no Claude Design | desktop-first; o celular é adaptação (M3, M4), sem desenho novo (pergunta em aberto 3) |
| Atualizar pelo app | F5c (tarefa SYSTEM + instalador silencioso) | fora |

Pegadinhas do Stemma que valem aqui: o PWA instalado abre mesmo com o Tailscale do celular desligado
(a casca vem do service worker) e aí dá erro de conexão; o servidor de dev (`npm start`) não serve
service worker, então "instalar" por ele cria só um atalho; cada origem é um app diferente (instalar
pelo `:8443`, não por outro endereço).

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
- Item fora do escopo descoberto → "Pendências descobertas" do handoff, não implementar.
- Ao terminar a M1: `docs/operacao.md` (novo) entra na tabela "Onde está cada coisa" do `CLAUDE.md`, e
  este plano entra no `docs/plan/README.md` da raiz (este PR não mexe nos dois, para não conflitar com
  outro PR aberto).

## Riscos acompanhados

| Risco | Onde é tratado |
|---|---|
| Dados financeiros sem login expostos na rede local (hoje o Spring escuta em todas as interfaces) | M1: `server.address: 127.0.0.1`, conferido com outro aparelho da Wi-Fi |
| Página maliciosa no PC lendo a API por DNS rebinding | M1: filtro de `Host` com teste de fluxo |
| Service worker servindo versão velha ou guardando dado da API | M1: só casca, sem `dataGroup`, `no-store` na API, `no-cache` nos arquivos do `ngsw`; aviso de versão nova |
| O `Host` que chega pelo `tailscale serve` não ser o `*.ts.net` esperado | M1, primeiro item (verificar antes de escrever o filtro) |
| A 443 do tailnet ser do Stemma | M1: `--https=8443`; conferir `tailscale serve status` antes |
| PC dormindo ou reiniciado sem login: o celular não alcança o Cofre | M2: tarefa agendada (S4U na inicialização, verificada primeiro); energia documentada |
| `mvn clean install` falhar com o jar em uso travado no Windows | M2: jar em uso copiado para `~/.financas/app/` |
| Duas instâncias no mesmo `cofre.db` (a sempre no ar e a de desenvolvimento) sincronizando juntas | M2: documentar parar a tarefa no desenvolvimento do back (pergunta em aberto 6) |
| Sidebar de correção cortada pelo teclado virtual | M3: corpo que rola, `100dvh`, `interactive-widget=resizes-content` |
| Revisão depender de atalhos de teclado | M4: toda ação com alvo de toque |
| Desktop mudar sem querer | M3 e M4: capturas antes e depois em 1280 px |
| Celular perdido | ADR-0023: nada de dado no aparelho; remover o aparelho no painel do Tailscale |

## Perguntas em aberto

Cada uma com a opção recomendada, que o plano assume até o usuário dizer o contrário.

1. **Porta HTTPS no tailnet.** A 443 é do Stemma. **Recomendado: 8443**
   (`https://<pc>.<tailnet>.ts.net:8443`). Alternativa: trocar com o Stemma (não vale a pena: o PWA do
   Stemma já instalado teria de ser reinstalado).
2. **Como o Cofre fica no ar no PC.** **Recomendado: tarefa agendada com a conta do usuário, na
   inicialização sem login (S4U)**, verificada no início da M2; se não funcionar, no logon. Alternativas:
   continuar só com o `subir-financas.bat` (o celular depende de o Cofre estar aberto) ou serviço do
   Windows como o Stemma (pede administrador e caminhos explícitos).
3. **Desenho das telas do celular.** Não há tela de celular no protótipo "Cofre v3" do Claude Design.
   **Recomendado: adaptar com os tokens e componentes que existem, sem desenho novo**, e mostrar as
   capturas no PR. Alternativa: desenhar antes no Claude Design (mais uma sessão antes da M3).
4. **"Modo app" (sem seleção ao segurar, sem zoom de pinça) quando instalado.** **Recomendado: igual ao
   Stemma**, com os campos de texto normais. Alternativa: deixar a seleção (para copiar um valor ou uma
   descrição).
5. **Esconder valores no celular.** **Recomendado: manter como é, uma escolha por aparelho** (o
   `localStorage` já separa), começando visível. Alternativa: o app instalado abrir sempre com os valores
   escondidos.
6. **Desenvolvimento com o Cofre sempre no ar.** **Recomendado: o front em dev (`npm start`) continua
   falando com o da 8081; para mexer no back, parar a tarefa** (`schtasks /end`), como está documentado
   na M2. Alternativa: o dev do back em outra porta com uma cópia do banco.
7. **Backup diário.** Hoje só há o backup antes de cada migração, no mesmo disco. **Recomendado: item
   opcional da M2** (uma cópia por dia com o `DatabaseBackup` que já existe, guardando 7, numa pasta
   configurável que pode ficar numa pasta sincronizada com a nuvem). Alternativa: deixar para o servidor
   caseiro.
8. **Fontes.** **Recomendado: servir pelo próprio app** (arquivos OFL em `front/public/fonts`), no lugar
   do Google Fonts. Alternativa: manter o Google Fonts e só cachear pelo service worker.
9. **Navegação de baixo no celular.** **Recomendado: Conta · Mês · Transações · A fazer (com o número) ·
   Mais**; Tendências e Recorrentes ficam em "Mais", junto com os Ajustes. Alternativa: Tendências no
   lugar de Conta.
10. **Celular.** O plano assume **Android com Chrome**, como no Stemma; para iPhone vão as metas e o
    ícone `apple-touch-icon`, sem conferência em aparelho.

## Depois deste plano

- Servidor caseiro (notebook com Ubuntu e systemd): tira a dependência do PC ligado. Troca a tarefa da
  M2 por um serviço; o resto (bind, `tailscale serve`, PWA, telas) vale igual.
- Atualizar o Cofre de dentro do app, como a F5c do Stemma.
- Identidade do Tailscale (`Tailscale-User-Login`) ou ACL no tailnet, se outras pessoas entrarem nele.
- Webhook do Pluggy (precisa de URL pública, fora do tailnet).
