---
status: proposto
---

# ADR-0028: A demonstração como componente do app, ligada e desligada pela bandeja

## Status
Proposto (2026-10-19). Origem: o ensaio da #120 e a conversa depois da D2. Plano em
[docs/plan/demo-componente/](../plan/demo-componente/README.md) (épico #133). Muda a forma de abrir e de instalar a
demonstração do [ADR-0024](0024-modo-demonstracao.md) (item 1: o atalho e o item da bandeja que rodam o `demo.ps1`)
e acrescenta a noção de componente opcional ao [ADR-0025](0025-servico-instalador-e-atualizacao.md). Não muda o
perfil `demo`, o isolamento nem os dados fictícios.

## Contexto
A demonstração abre por um atalho do Menu Iniciar e por um item da bandeja que rodam o `demo.ps1` numa janela de
console. Isso deixou três problemas à mostra no ensaio:
- fechar a janela é o único jeito de parar a demo, e a bandeja não sabe se ela está no ar;
- o `demo.ps1` abre o navegador quando o `/api/health` diz `demo: true`, mas o servidor web abre a porta antes de o
  `ApplicationRunner` terminar a semeadura: a janela pode abrir com a Revisão e a Atividade vazias por um ou dois
  segundos;
- toda instalação, inclusive a das releases, traz o atalho, o item da bandeja e a porta 7321 reservada de uma coisa
  que quem usa o Cofre no dia a dia não precisa.

## Decisões

### 1. A bandeja liga e desliga a demonstração
O mesmo ícone da bandeja ganha o item "Iniciar demonstração", que vira "Parar demonstração (ligada, 7321)". A demo
sobe sem janela de console (o processo é da bandeja, que guarda o PID), o erro aparece na própria bandeja e sair da
bandeja encerra a demo. O atalho do Menu Iniciar continua, mas liga a demo pela bandeja.

### 2. O navegador só abre depois da semeadura
A semeadura passa a rodar antes de o servidor aceitar conexões (um `SmartLifecycle` de fase baixa no lugar do
`ApplicationRunner`). Assim `demo: true` no health já quer dizer "semeada", e quem espera o health (o script, a
bandeja, um teste) nunca vê a demo vazia.

### 3. Um jar, dois sabores de instalador
O jar continua um só, com o perfil `demo` dentro: a isolação é provada por teste, e uma segunda build para manter não
paga o que economiza. O que muda é o que o instalador instala e registra: a demonstração vira um **componente
opcional** declarado no manifesto do app (`deploy/app.json`: id, nome, portas e atalhos). Sem ele (o padrão, o sabor
**normal**, o das releases) não entram o `demo.ps1`, o atalho, o item da bandeja nem a reserva da 7321. Com ele (o
sabor **dev**, `/COMPONENTS=demo` ou a caixa na janela) entram os quatro. É o mesmo `.exe`: o CI anexa à release o
normal e deixa o dev como artefato do PR.

### 4. O componente é registrado e a atualização o preserva
O `install.json` guarda a lista de componentes instalados. A atualização pelo app (ADR-0025, item 8) e a volta
automática na falha chamam o instalador da release com o mesmo `/COMPONENTS`, para quem tem o sabor dev não perder a
demo ao atualizar por uma release normal. Um componente que a release nova não conhece é dispensado com um aviso,
nunca falha a atualização. O motor do Domus continua sem saber o que é uma demo: ele só sabe de componentes.

### 5. Rede local depois
A D3 (demo no celular pela rede local, #32) deixa de ser um atalho próprio e passa a ser uma opção do item da bandeja
que liga a demo, a retomar depois da B1 se o uso pedir.

## Alternativas consideradas
- **Dois instaladores por release** (normal e dev): dobra os artefatos e as verificações para o mesmo resultado de um
  componente opcional.
- **Tirar o código da demo do jar normal** (perfil do Maven): duas builds, e o isolamento da demo deixa de ser
  provado no jar que o usuário roda.
- **Deixar tudo como está** e só consertar a corrida: resolve o navegador vazio, mas não a janela de console, o estado
  na bandeja nem a instalação do que não é do dia a dia.

## Consequências
- O manifesto troca `portasExtras` e `atalhosExtras` por componentes; o motor, o `domus.iss`, o `setup.ps1`, a
  bandeja e o registro `apps\<id>.json` mudam (fases B1 a B3).
- A semeadura antes de abrir a porta alonga a subida da demo em ~2 s antes do health, sem efeito para o usuário.
- Quem tem a demo hoje (instalação feita antes) continua com o atalho até atualizar para a release com a B2.
- O ADR-0024 ganha uma nota apontando para este; o ADR-0025 ganha a noção de componente.

## Referências
- `docs/plan/demo-componente/` (plano e fases B1 a B3), `docs/plan/demo/README.md`.
- ADR-0024, ADR-0025.
