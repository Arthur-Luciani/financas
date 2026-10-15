---
fase: M4
issue: 29
status: nao-iniciada
depende: [M3]
---

# M4 — Celular: Revisar, Tendências, Recorrentes e Ajustes

## Objetivo
O resto do Cofre usável no celular: revisar um mês inteiro só no toque, ver as Tendências e os
Recorrentes, e mexer no cadastro (Categorias, Favorecidos, Regras, Conexões, Atividade) sem precisar do
PC. Pode esperar o uso da M3 mostrar que faz falta. Decisão:
[ADR-0023](../../adr/0023-cofre-no-celular-pwa-pelo-tailscale.md), item 5.

## O que quebra hoje (análise pelo código)

| Tela | Arquivo | Problema no celular |
|---|---|---|
| Revisar | `review/review-page.*` | Feita para o teclado: categorias com atalhos 1–9, 0, `-`; "Nova categoria" `N`; "Lembrar" `L`, "Dar um nome" `T`, "Extraordinário" `E`, "Desfazer" `Z`, "Voltar" `Esc` (`document:keydown`). Os botões existem e já respondem ao clique, mas o `kbd` ocupa espaço, os chips em 2 colunas (760 px) ficam pequenos com nomes longos, o cabeçalho é `sticky` sem margem segura e a barra de progresso some (`.bar { display: none }`). `min-height: 100vh` (barra de endereço do Chrome). |
| Tendências | `trend/trends-page.*` | A grade de meses já rola dentro do cartão em 760 px e a tabela de categorias perde a média; falta conferir o toque na coluna (leva ao mês), os rótulos `nowrap` e a tabela de favorecidos. |
| Recorrentes | `recurring/recurring-page.*` | Já vira uma coluna em 760 px; a lista (`1fr 110px 110px 190px 130px` no desktop) passa a `1fr auto`; conferir "ignorar" e o "provável" (dica no `title`, que não existe no toque). |
| Categorias | `category/categories-page.*` | As ações aparecem no toque (`@media (hover: none)`); "↑"/"↓" com `title` e alvos pequenos; edição em linha com `autofocus` (o teclado cobre a linha). |
| Favorecidos | `payee/payees-page.*` | Já vira uma coluna em 760 px; conferir o formulário de identificadores e a conta padrão (`width: 180px`). |
| Regras | `rule/rules-page.*` | O editor tem campos com `min-width: 180px` e nomes de condição de 84 px fixos; em 640 px já empilha; a prévia (`pv-row`) precisa de conferência com regras reais. |
| Conexões, Atividade | `connection/`, `history/` | Já têm ajustes (760 e 700 px); conferir "Sincronizar agora", "Desfazer"/"Refazer" e o texto dos lotes. |
| Componentes | `shared/ui/components-page.*` | Fora: é catálogo de referência, sem link no menu. |

## Escopo
- **Revisar no toque**: sem `kbd` no celular; chips com altura de toque e nome que quebra em duas
  linhas; "Desfazer" sempre visível no topo; cabeçalho com margem segura e `100dvh`; progresso do mês
  numa linha fina no lugar da barra; "Voltar" pelo botão do Android (a rota já é `/revisar/:period`);
  o campo de nome e a nova categoria com o teclado aberto sem esconder os botões.
- **Tendências**: conferir e acertar a grade e as tabelas em 360 e 412 px; toque na coluna leva ao mês.
- **Recorrentes**: conferir; o "provável" com explicação visível (a dica "?" da M3) no lugar do
  `title`.
- **Categorias, Favorecidos, Regras**: formulários em coluna, alvos de toque nos "↑"/"↓" e nas ações,
  editor de regra e prévia sem rolagem horizontal da página.
- **Conexões e Atividade**: conferir e acertar o que sobrar.

**Testes**
- Vitest: o que virar lógica (por exemplo, a Revisão escolhendo o layout pelo `isMobile`); os specs
  de hoje (`rules-page.spec.ts`, `rule-form.spec.ts`, `join.spec.ts`, `trends.spec.ts`) verdes.
- Conferência visual em 360×800, 412×915 e 1280×800 (Chrome headless), antes e depois, fora do
  repositório.
- Celular de verdade: revisar um mês com pendências só no toque, criando uma categoria e desfazendo.

## Fora do escopo
Gestos (deslizar para classificar), redesenho das telas, modo escuro, telas novas.

## Checklist
- [ ] Revisar no toque
- [ ] Tendências
- [ ] Recorrentes
- [ ] Categorias, Favorecidos, Regras
- [ ] Conexões e Atividade
- [ ] desktop igual (capturas em 1280 px)
- [ ] testes do front

## Critério de pronto
- Todas as rotas do menu abrem no app instalado sem nada cortado e sem rolagem horizontal da página.
- Revisar um mês inteiro no celular, só no toque: classificar, entrar numa subcategoria, criar uma
  categoria, marcar extraordinário, "Lembrar", "Desfazer".
- Criar e editar uma regra pelo celular, com a prévia.
- O desktop em 1280 px igual ao de antes.
- `npm test`, `mvn clean install` e CI verdes.

## Handoff

**Feito**
- 

**Critério de pronto, verificado**
- 

**Decisões**
- 

**Pegadinhas**
- 

**Pendências descobertas**
- 
