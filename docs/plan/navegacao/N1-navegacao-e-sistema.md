---
fase: N1
issue: 84
status: nao-iniciada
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
- [ ] menu com Visões, Cadastros e a engrenagem no rodapé
- [ ] página `/sistema` com as quatro seções e as âncoras
- [ ] redirecionamentos de `/conexoes`, `/celular`, `/sobre` e `/atividade`
- [ ] links internos apontando para o Sistema
- [ ] `SpaFlowTest` com `/sistema`
- [ ] testes do front
- [ ] capturas antes e depois em 1280×800 e 412×915
- [ ] Cofre — Fundamentos atualizado se algum componente mudou

## Critério de pronto
- O menu tem cinco Visões e o grupo Cadastros; "Ajustes" não existe mais.
- Toda rota antiga abre o mesmo conteúdo dentro do Sistema, inclusive `/celular` pela bandeja do Cofre
  instalado.
- Sincronizar, conectar um item, verificar atualizações e desfazer um lote funcionam de dentro do
  Sistema.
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
