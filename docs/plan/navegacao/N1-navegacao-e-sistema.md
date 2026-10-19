---
fase: N1
issue: 84
status: concluida
pr: 90
depende: []
---

# N1 — Navegação por tipos de tela e o Sistema numa página

## Objetivo
Trocar o grupo "Ajustes" pelo desenho do ADR-0027, item 2: o menu com as **Visões** e o grupo
**Cadastros**, e uma página **Sistema** que junta Conexões, Abrir no celular, Sobre e Atividade, aberta
por uma engrenagem no rodapé da barra lateral. Nenhuma tela some: as rotas antigas levam ao lugar novo.

## Antes de começar
- Abrir o protótipo **Cofre — App** (pranchetas "Menu lateral" e "Sistema"); os links estão no
  ADR-0027.
- Hoje: `app.html` (menu com o grupo "Ajustes"), `app.ts` (`nav`), `app.routes.ts`, e as páginas
  `connection/connections-page`, `system/phone-page`, `system/about-page` e `history/activity-page`.

## Escopo
- **Menu** (`app.html`, `app.ts`, `app.css`):
  - Visões: Conta, Mês, Transações, Recorrentes, Tendências (a Conta vira Início só na N3);
  - grupo **Cadastros**: Categorias, Favorecidos, Regras (viram uma tela só na N4);
  - "A fazer" como está;
  - rodapé: Sincronizar agora, a última sincronização e a engrenagem **Sistema** (`nav-item` com o ícone
    de traço fino, `aria-label`), ativa em `/sistema`.
- **Página Sistema** (`/sistema`, nova, em `system/`), do tipo Sistema (ADR-0027): título e lead de uma
  frase; atalhos para as seções no topo; seções empilhadas, cada uma com âncora:
  - `#conexao`: o conteúdo de Conexões (status, sincronizar, contas no banco, conectar um item);
  - `#celular`: o conteúdo de Abrir no celular (QR e endereço);
  - `#versao`: o conteúdo de Sobre (versão, verificar atualizações, onde ficam os dados);
  - `#historico`: o conteúdo de Atividade (a lista de lotes, com desfazer).
  O conteúdo de cada página vira um componente de seção, reaproveitado sem reescrever a lógica
  (`ConnectionsSection`, `PhoneSection`, `AboutSection`, `HistorySection`, ou o nome que a sessão
  escolher).
- **Rotas antigas** redirecionam para a seção: `/conexoes` → `/sistema#conexao`, `/celular` →
  `/sistema#celular` (a bandeja abre esse endereço), `/sobre` → `/sistema#versao`, `/atividade` →
  `/sistema#historico`. Ao chegar com fragmento, a página rola até a seção.
- **Links internos** passam a apontar direto para o lugar novo: o "A fazer" da conexão
  (`overview/todo.ts`), os "Ver conexões" dos estados vazios (Mês, Tendências, Recorrentes, Conta), o
  atalho da Conta para a conexão e o "tela Atividade" do Histórico da sidebar, que vira "o Histórico, em
  Sistema".
- Abaixo de 760 px nada muda além do que já existe: as abas do celular são da M3, que passa a usar este
  menu.

**Testes**
- Vitest: os itens do menu (Visões e Cadastros) e a engrenagem; as quatro rotas antigas redirecionam
  para `/sistema` com o fragmento certo; a página Sistema mostra as quatro seções; o `todo.ts` leva a
  conexão parada para `/sistema#conexao` (o `todo.spec.ts` muda junto). Os specs de Conexões, Celular,
  Sobre e Atividade continuam verdes, agora sobre as seções.
- `SpaFlowTest`: `/sistema` serve a SPA.

## Fora do escopo
Renomear a Conta para Início e o bloco do ciclo (N3); trocar os termos (N2); juntar Favorecidos e Regras
(N4); as abas do celular (M3).

## Checklist
- [x] menu com Visões, Cadastros e a engrenagem no rodapé
- [x] página `/sistema` com as quatro seções e as âncoras
- [x] redirecionamentos de `/conexoes`, `/celular`, `/sobre` e `/atividade`
- [x] links internos apontando para o Sistema
- [x] `SpaFlowTest` com `/sistema`
- [x] testes do front
- [x] capturas antes e depois em 1280×800 e 412×915
- [x] Cofre — Fundamentos atualizado se algum componente mudou

## Critério de pronto
- O menu tem cinco Visões e o grupo Cadastros; "Ajustes" não existe mais.
- Toda rota antiga abre o mesmo conteúdo dentro do Sistema, inclusive `/celular` pela bandeja do Cofre
  instalado.
- Sincronizar, conectar um item, verificar atualizações e desfazer um lote funcionam de dentro do
  Sistema.
- `npm test`, `mvn clean install` e CI verdes.

## Handoff

**Feito**
- Menu (`app.html`, `app.ts`, `navigation.ts`): as Visões na ordem do protótipo (Conta, Mês, Transações,
  Recorrentes, Tendências) e o grupo **Cadastros** (Categorias, Favorecidos, Regras); "Ajustes" saiu. No
  pé da barra lateral, depois de Sincronizar e da linha da atualização, a engrenagem `nav-item system`
  (ícone de traço fino, `aria-label="Sistema"`), acesa em qualquer seção de `/sistema`.
- Página **Sistema** (`system/system-page.*`, carregada sob demanda): título, lead de uma frase, atalhos
  Conexão · Celular · Versão · Histórico e as quatro seções com âncora (`#conexao`, `#celular`, `#versao`,
  `#historico`), geradas da lista `SYSTEM_SECTIONS`.
- As páginas viraram seções com `git mv`, sem reescrever a lógica: `ConnectionsSection`, `PhoneSection`,
  `AboutSection` e `HistorySection`. Do cabeçalho de página antigo ficou só o lead, como parágrafo da seção.
- `/conexoes`, `/celular`, `/sobre` e `/atividade` redirecionam para `/sistema#…` (`toSystem` em
  `app.routes.ts`). Chegando com fragmento, a página rola até a seção. O atalho da seção em que já se está
  rola de novo, e a engrenagem, de dentro de uma seção, volta ao topo.
- Os links internos vão direto para o lugar novo: o "A fazer" da conexão (`TodoItem.fragment`), os
  "Ver conexões" do Mês, das Tendências, dos Recorrentes e da Conta, o atalho da Conta para a conexão e
  o pé do Histórico da sidebar ("o Histórico, em Sistema").
- `SpaFlowTest` com `/sistema` e `/celular`. Comentários e docs (`README.md`, `operacao.md`, `dominio.md`)
  sem "Ajustes", "Sobre" e "Atividade" como telas.
- Testes do front: `navigation.spec`, `app.spec` (a casca), `app.routes.spec` (os quatro redirects),
  `system-page.spec`, `todo.spec`, e `phone-section.spec` e `update.spec` agora sobre as seções.
- Cofre — Fundamentos: o NavItem ganhou a engrenagem (README, preview e o `.nav-item.system` no
  `bundle.css`).

**Critério de pronto, verificado**
- Cinco Visões e o grupo Cadastros, sem "Ajustes": `app.spec.ts`, e as capturas de 1280×800 e 412×915
  (antes e depois, com o jar de dev sobre um banco vazio; ficam fora do repositório).
- Toda rota antiga abre o mesmo conteúdo no Sistema: `app.routes.spec.ts` para as quatro rotas,
  `SpaFlowTest` para `/celular` (o que a bandeja abre) e, no jar, `/celular` cai em `/sistema#celular` com
  a seção no topo. A bandeja (`DomusTray.cs`) não mudou. Falta conferir no Cofre instalado depois da
  release.
- Ações de dentro do Sistema, no jar de dev via Playwright: **conectar um item** grava a conexão (sem
  credencial, aparece o aviso), **desfazer** um lote no Histórico vira "Refazer" e marca o original como
  desfeito, e o **Sincronizar** aparece com a conexão (desabilitado sem credencial, como antes). Sincronizar
  de verdade e **Verificar atualizações** (desligado no dev) ficaram sem teste no jar. Estão cobertos pelos
  specs (`update.spec`) e pela lógica, que não mudou. Confira no PC.
- `npm test` (153), `mvn clean install` (821 no back) e CI verdes.

**Decisões**
- Os títulos das seções seguem o protótipo (Conexão com o banco, Abrir no celular, Versão, Histórico). Os
  leads longos das páginas antigas continuam como parágrafo da seção, porque encurtá-los é da N2.
- Sem o `anchorScrolling` global do roteador: a página rola sozinha depois do render. Seções que crescem
  acima da âncora ao carregar não tiram a seção de vista: o scroll anchoring do navegador a segura. Medi
  com a API atrasada em 1,2 s, e `#celular` ficou a 24 px do topo.
- As quatro seções carregam juntas ao abrir `/sistema` (inclusive os 200 lotes do Histórico). É local e
  barato. Um `@defer` atrapalharia rolar até `#historico`.
- As listas do menu ficam em `navigation.ts`, para a M3 montar as abas com elas.

**Pegadinhas**
- O `redirectTo` com fragmento precisa de função que devolva `UrlTree`, porque a string não leva `#`. O tipo
  `SystemSection` vem com `import type`, para não puxar a página lazy para o bundle principal.
- Navegar para a mesma URL com o mesmo fragmento não emite nada (o roteador ignora), por isso o atalho
  também rola no `(click)`.
- O jsdom não tem `scrollIntoView`: o spec o define em `Element.prototype`.
- Neste container o JDK 25 veio do apt (`openjdk-25-jdk-headless`). A Adoptium está bloqueada pelo proxy.

**Pendências descobertas**
- A seção Versão não mostra a pasta dos dados (o escopo previa, mas a API não informa), e o aviso "sem
  credencial" da Conexão cita `~/.financas/pluggy.properties` mesmo no Cofre instalado →
  [#89](https://github.com/Arthur-Luciani/financas/issues/89)
