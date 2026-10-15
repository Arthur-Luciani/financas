---
fase: D3
issue: 32
status: nao-iniciada
depende: [D2]
---

# D3 — Celular na rede local (opcional)

## Objetivo
O amigo abre a demo no próprio celular, no mesmo Wi-Fi, sem que o Cofre real fique alcançável pela
rede. Fase opcional: a D2 já basta para mostrar na máquina.

Decisões no [ADR-0024](../../adr/0024-modo-demonstracao.md), item 6. Riscos no [README](README.md),
seções 2.2, 4 (itens 6 e 12) e 5.

## Pré-requisito (fora desta fase)
O Cofre real só em `127.0.0.1`, feito na I1 do [plano de instalação](../instalacao/README.md). Ele
continua só no `localhost` e chega ao celular do usuário pelo `tailscale serve` (7320). A demo é a
**única exceção** ao contrato do app do Domus (só `127.0.0.1`), e só com o argumento explícito.

## Escopo
- `demo.ps1 -Rede` (e um segundo atalho "Cofre · Demonstração na rede"): sobe a demo com
  `--server.address=0.0.0.0`, descobre o IP da máquina na rede local e abre uma página da própria demo
  com o endereço (`http://<ip>:7321/`) e o QR (a mesma biblioteca da página `/celular` da I2), e avisa que a demo fica aberta a quem estiver no
  mesmo Wi-Fi enquanto a janela estiver aberta.
- O `DemoEnvironment` só aceita `server.address` diferente de `127.0.0.1` com o perfil `demo` e
  `cofre.demo.rede=true` (o `-Rede` do script); o Cofre real nunca.
- Regra de firewall: instrução no `docs/operacao.md` para liberar só a **porta 7321 em redes privadas**
  (`New-NetFirewallRule -LocalPort 7321 -Profile Private`), em vez de liberar o `java.exe` inteiro, e
  para remover a regra depois. O script não mexe no firewall sozinho (pediria administrador).
- Front no celular: conferir a demo numa tela estreita (as telas já são responsivas o bastante?
  anotar o que não for, sem corrigir aqui se for grande). Se o PWA (ADR-0023) já existir: a demo não
  se oferece para instalar como "Cofre" (manifesto com outro nome, ou sem service worker no perfil
  `demo`) e o service worker não guarda `/api`.
- `docs/operacao.md`: seção "Mostrar no celular" (o atalho na rede, a regra de firewall, o aviso de que qualquer um no
  Wi-Fi vê a demo, e que o Cofre real continua só no `localhost`).

**Testes**
- `DemoEnvironmentTest`: `server.address` de rede só com o perfil `demo` e `cofre.demo.rede=true`.
- O teste de fluxo do Cofre real que confere o `127.0.0.1` já existe (I1); conferir que continua verde.
- Se houver PWA: o manifesto e o service worker no perfil `demo` (Vitest ou fluxo).

## Fora do escopo
Hospedar publicamente; túnel (Tailscale Funnel, Cloudflare Tunnel); login ou senha na demo; ajustes
grandes de layout para celular (viram pendência do plano do PWA).

## Checklist
- [ ] `demo.ps1 -Rede` + atalho + `cofre.demo.rede` + página com endereço e QR
- [ ] instrução da regra de firewall só da 7321 (privada) e de como removê-la
- [ ] conferência no celular; PWA, se existir
- [ ] testes
- [ ] `docs/operacao.md`
- [ ] handoff e tabela de status de `docs/plan/demo/README.md`

## Critério de pronto
- Com o Cofre real e a demo abertos, um celular no mesmo Wi-Fi abre a demo pelo QR e **não**
  alcança `http://<ip>:7320/` (conexão recusada).
- Fechada a demo, nada mais escuta na rede.
- CI verde; PR mergeado por squash.

## Handoff

**Feito**
- 

**Critério de pronto, verificado**
- 

**Decisões**
- 

**Pegadinhas**
- 

**Revisão (/code-review)**
- 

**Pendências descobertas**
- 
