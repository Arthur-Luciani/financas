---
fase: B2
issue: 135
status: nao-iniciada
depende: [B1]
---

# B2 — Instalador com o componente Demonstração

## Objetivo
O mesmo `Cofre-Setup-vX.Y.Z.exe` instala o app e, **só se o componente "Demonstração" estiver marcado**, também a
demo: o `demo.ps1`, o atalho do Menu Iniciar, o item da bandeja e a porta 7321 reservada. Desmarcado (o padrão) é o
sabor normal, o das releases; marcado (ou `/COMPONENTS=demo` no silencioso) é o sabor dev. Decisões no
[ADR-0028](../../adr/0028-demonstracao-como-componente.md).

## Escopo
- `deploy/app.json`: `portasExtras` e `atalhosExtras` saem do manifesto fixo e passam a pertencer a um
  **componente** declarado (`componentes: [{ "id": "demo", "nome": "Demonstração", "portas": [7321], "atalhos": [...] }]`);
  o motor valida e aplica só os componentes escolhidos, sem saber o que é uma demo.
- `installer/domus.iss`: seção `[Components]` com o item opcional, vindo do manifesto; os arquivos, o atalho e os
  defines de hoje (`AppShortcutName`/`AppShortcutScript`) passam a depender do componente; `/COMPONENTS` repassado
  ao `setup.ps1`.
- `setup.ps1` e o motor: o registro (`apps\<id>.json`, de onde a bandeja monta o menu) só traz os atalhos dos
  componentes instalados; o `install.json` guarda a lista `componentes`. Desinstalar tira o que o componente pôs.
- A janela do instalador explica o componente em uma frase ("para mostrar o Cofre sem dados reais").
- CI: o `.exe` do artefato do PR é o dev (com `/COMPONENTS=demo` no smoke), a release anexa o normal; um teste de
  Pester e o `smoke-test.ps1` cobrem os dois sabores.

## Fora do escopo
Atualização pelo app (B3).

## Checklist
- [ ] Manifesto com componentes, validação e testes de Pester
- [ ] `domus.iss` com `[Components]` e o repasse ao `setup.ps1`
- [ ] `install.json` com os componentes; desinstalação limpa
- [ ] Smoke dos dois sabores no CI
- [ ] Docs (`docs/operacao.md`) e ADR-0025 (nota sobre componentes)
- [ ] handoff e tabela de status do plano

## Critério de pronto
- `Invoke-Pester deploy/tests` e `mvn clean install` verdes; `node tools/verificar.mjs` limpo.
- Ensaio paralelo: instalar o normal (sem atalho, sem item na bandeja, 7321 livre) e o dev (com os três); desinstalar
  cada um sem deixar rastro do componente.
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
