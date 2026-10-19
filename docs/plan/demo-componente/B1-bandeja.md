---
fase: B1
issue: 134
status: nao-iniciada
depende: []
---

# B1 — Bandeja que liga e desliga a demonstração

## Objetivo
No mesmo ícone da bandeja, um item **"Iniciar demonstração"** que vira **"Parar demonstração (ligada, 7321)"**. A
demo sobe sem janela de console, e o navegador (Edge InPrivate) só abre depois do health **e** da semeadura. Parar
a demo, sair da bandeja ou fechar a sessão encerra o processo. Decisões no
[ADR-0028](../../adr/0028-demonstracao-como-componente.md).

## Antes de começar
1. Ler o `DomusTray.cs` (menu, `Shell.RunScript`, estado do serviço), o `demo.ps1` (porta, limpeza do ambiente,
   health, Edge) e os testes de Pester do motor.
2. Decidir com o usuário, no plano da sessão, **quem sobe o processo**: a bandeja (C#) direto ou o `demo.ps1` sem
   janela. Recomendado: a bandeja guarda o PID e chama o `demo.ps1` em modo sem janela, para a lógica de
   isolamento (variáveis limpas, propriedades na linha de comando, recusa pelo health) continuar num lugar só.

## Escopo

**Back** (`boot`)
- A semeadura roda **antes** de o servidor aceitar conexões (um `SmartLifecycle` de fase baixa no lugar do
  `ApplicationRunner` do `DemoSeeder`), de modo que o `/api/health` com `demo: true` já significa "semeada". Teste:
  um cliente que consulta o health em laço nunca vê a Revisão vazia depois de `demo: true`.

**Script e bandeja**
- `demo.ps1`: modo sem janela (o Java sem console), espera o health, abre o Edge e devolve o PID; o erro vai para um
  arquivo de log da demo e a bandeja o mostra (balão), no lugar da janela esperando uma tecla. A 7321 ocupada
  continua dizendo quem a usa.
- Bandeja: o item alterna entre iniciar e parar pelo estado real (processo vivo e health), aparece certo se a
  bandeja reiniciar com a demo no ar, e ao sair mata a demo. Parar deixa o banco descartável para a limpeza da
  próxima subida.
- O atalho "Cofre · Demonstração" do Menu Iniciar continua, mas passa a chamar a bandeja (liga e abre), sem janela.

**Testes**
- Pester para o que for do script e do manifesto; teste de fluxo do back para a ordem semeadura/porta aberta.
- A bandeja compila com o `csc` (como na D1).

## Fora do escopo
Instalador com o componente (B2); atualização (B3); rede local (D3).

## Checklist
- [ ] Semeadura antes de abrir a porta (back + teste)
- [ ] `demo.ps1` sem janela, com log e PID
- [ ] Item da bandeja que liga e desliga, com o estado certo ao reiniciar a bandeja
- [ ] Atalho do Menu Iniciar passa pela bandeja
- [ ] Docs: `docs/operacao.md`, README (roteiro), ADR-0028 aceito
- [ ] handoff e tabela de status de `docs/plan/demo-componente/README.md`

## Critério de pronto
- `mvn clean install` e `Invoke-Pester deploy/tests` verdes; `node tools/verificar.mjs` limpo.
- Ensaio no PC com o `.exe` do CI no ensaio paralelo (o critério da #120): liga e desliga pelo ícone, 7321, janela
  InPrivate com a faixa "Demonstração", **sem janela de console**, abrindo já com os dados; fechar e abrir de novo
  dá banco novo; `C:\ProgramData\Domus` e `~/.financas` não mudam.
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
