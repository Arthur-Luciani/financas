# D3 — Celular na rede local (opcional)

## Objetivo
O amigo abre a demo no próprio celular, no mesmo Wi-Fi, sem que o Cofre real fique alcançável pela
rede. Fase opcional: a D2 já basta para mostrar na máquina.

Decisões no [ADR-0024](../../adr/0024-modo-demonstracao.md), item 6. Riscos no [README](README.md),
seções 2.2, 4 (itens 6 e 12) e 5.

## Pré-requisito (fora desta fase)
Um PR `fix:` à parte que faz o **Cofre real** escutar só em `127.0.0.1` (`server.address` no
`cofre.yml`). Hoje o Spring sobe em todas as interfaces, e o firewall do Windows libera por programa
(`java.exe`), não por porta: liberar a demo liberaria a 8081, que não tem login. Combinar antes com
o plano do PWA (ADR-0023), que pode precisar da 8081 pela rede (o `tailscale serve` apontando para o
`localhost` resolve os dois).

## Escopo
- `demo-cofre.bat rede` (argumento): sobe a demo com `--server.address=0.0.0.0`, descobre o IP da
  máquina na rede local e mostra o endereço (`http://<ip>:8082/`) e um QR code em texto no console (ou
  uma página `/demo/qr`, o que for mais simples), e avisa que a demo fica aberta a quem estiver no
  mesmo Wi-Fi enquanto a janela estiver aberta.
- O `DemoEnvironment` só aceita `server.address` diferente de `127.0.0.1` com o perfil `demo` e
  `cofre.demo.rede=true` (o argumento do `.bat`); o Cofre real nunca.
- Regra de firewall: instrução no README para liberar só a **porta 8082 em redes privadas**
  (`New-NetFirewallRule -LocalPort 8082 -Profile Private`), em vez de liberar o `java.exe` inteiro, e
  para remover a regra depois. O `.bat` não mexe no firewall sozinho.
- Front no celular: conferir a demo numa tela estreita (as telas já são responsivas o bastante?
  anotar o que não for, sem corrigir aqui se for grande). Se o PWA (ADR-0023) já existir: a demo não
  se oferece para instalar como "Cofre" (manifesto com outro nome, ou sem service worker no perfil
  `demo`) e o service worker não guarda `/api`.
- README: seção "Mostrar no celular" (o `.bat rede`, a regra de firewall, o aviso de que qualquer um no
  Wi-Fi vê a demo, e que o Cofre real continua só no `localhost`).

**Testes**
- `DemoEnvironmentTest`: `server.address` de rede só com o perfil `demo` e `cofre.demo.rede=true`.
- Teste de fluxo do Cofre real: o `server.address` efetivo é `127.0.0.1` (depende do `fix`).
- Se houver PWA: o manifesto e o service worker no perfil `demo` (Vitest ou fluxo).

## Fora do escopo
Hospedar publicamente; túnel (Tailscale Funnel, Cloudflare Tunnel); login ou senha na demo; ajustes
grandes de layout para celular (viram pendência do plano do PWA).

## Checklist
- [ ] `fix` do `127.0.0.1` mergeado (pré-requisito)
- [ ] `demo-cofre.bat rede` + `cofre.demo.rede` + endereço e QR
- [ ] instrução da regra de firewall só da 8082 (privada) e de como removê-la
- [ ] conferência no celular; PWA, se existir
- [ ] testes
- [ ] README
- [ ] handoff e tabela de status de `docs/plan/demo/README.md`

## Critério de pronto
- Com o Cofre real e a demo abertos, um celular no mesmo Wi-Fi abre a demo pelo QR e **não**
  alcança `http://<ip>:8081/` (conexão recusada).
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
