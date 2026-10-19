---
status: substituido-em-parte
substituido-por: [20, 27]
---

# ADR-0011: Base visual do front, esconder valores, movimento e a tela Conta

## Status
Aceito (2026-10-02). Os itens 1 a 3 continuam valendo; o item 4 (a Conta) e o "A fazer" da casca
mudaram com o app novo (ADR-0020). Registra decisões tomadas em rodadas curtas, uma por commit
(`574a265` a `d1139dd`), depois da sidebar nova (`docs/prototipos/3/`, revisão no ADR-0008).

**Depois da navegação nova (2026-10-19):** A tela Conta do item 4 virou o Início (`/inicio`, com `/conta` levando a ele), que abre com o ciclo da última sincronização e depois mostra o que a Conta mostrava ([ADR-0027](0027-navegacao-historia-e-vocabulario.md), item 3).

## Contexto
Depois de dez ADRs sobre o domínio, o front tinha crescido tela por tela: filtros, etiquetas,
estados vazios e listas copiados de uma tela para outra, com tamanhos e cores diferentes, e
111 cores escritas à mão fora da paleta. Sem movimento nenhum, sem como esconder valores em
público e sem resposta para "quanto eu tenho" — o app só respondia "para onde foi".

## Decisões

### 1. Uma base visual: tokens, classes globais e componentes
- **Tokens** em `front/src/styles/tokens.css`: cores (com nomes para cada uso: anotação,
  linha pendente, extraordinário…), sombras, camadas, tempos de animação e as 7 cores do
  gráfico. Cor nova entra aqui, nunca solta numa tela.
- **Classes globais** (`styles/controls.css`, `styles/content.css`) para o que é só
  aparência: botões, ações em texto, campos, alternâncias, lista e linha de lista
  (`.list`, `.list-row`), avisos (`.alert-*`).
- **Componentes** (`app/shared/ui/`) para o que tem estrutura: cabeçalho de tela, filtros
  (`app-chips`), opções lado a lado (`app-segmented`, `soft` troca a visão, `solid` muda o
  que será salvo), etiqueta (`app-tag`, 9 tons com significado fixo), valor
  (`app-money`), estado vazio, busca, dica, esqueleto de carregamento.
- **Catálogo** em `/componentes` (fora do menu): tela nova usa o que está lá; o que faltar
  entra lá primeiro.
- Classes de variante no host dos componentes têm prefixo (`tone-`, `money-`, `seg-`…):
  sem prefixo, colidiam com classes das telas (`.category`, `.note`, `.big`).

### 2. Esconder valores
- Um olho no menu (e no topo da revisão) troca **todo** valor em reais por "••••".
  Percentuais e barras continuam: mostram proporção, não quanto.
- Fica num lugar só: `formatMoney`/`formatBrl` leem o sinal `valuesHidden`
  (`shared/privacy.ts`), e `app-money` usa `formatMoney`. Textos prontos do backend
  (resumos do histórico, extrato original) passam por `maskAmounts`.
- Campos editáveis e a busca usam `formatMoneyRaw` (o número de verdade); com os valores
  escondidos, campos de valor ficam desfocados até o foco.
- A escolha fica no `localStorage` (é deste navegador, não do banco).

### 3. Movimento curto, que obedece ao sistema
- `animate.enter`/`animate.leave` do Angular com classes de `styles/motion.css`
  (120–320 ms): sidebar desliza, janelas e listas suspensas aparecem e somem, blocos que
  abrem descem, barras crescem, a próxima transação da revisão entra pela direita; troca
  de tela com View Transitions.
- Com `prefers-reduced-motion: reduce`, nada se mexe. No Windows isso vem de
  "Efeitos de animação" (Acessibilidade › Efeitos visuais): desligado, o app fica parado
  — foi o que aconteceu no primeiro teste do usuário.

### 4. Conta: o estoque, e a página inicial
- `GET /api/account` monta a conta **sem tabela nova**: o saldo final do último extrato
  (com a data — o app não fala com o banco), o livro mês a mês (saldo inicial, entradas,
  saídas, saldo final, buracos), o saldo no fim de cada dia (saldo inicial + transações em
  ordem; a importação já conferiu que bate) e os destaques (entradas e extraordinários).
- Só a conta corrente: a aplicação automática fica de fora (o usuário não mexe nela).
- **"Saldo" é só da Conta.** No Mês, entradas − gastos virou "Sobrou no dia a dia" e
  "Sobrou com extraordinários": é o fluxo do mês, não o dinheiro na conta.
- A Conta é a página inicial (`/`), primeira no menu e destino do logo; dela, "Para onde
  foi em agosto →" leva ao Mês.

### 5. Mês mais limpo
- O gasto do dia a dia em destaque; embaixo, extraordinários (mesmo zerados) e o total.
- Cada categoria tem uma cor fixa no mês (pela ordem do gasto do dia a dia), a mesma na
  faixa do gasto e nas barras "Por categoria", com ou sem extraordinários.

## Consequências
- Tela nova sai mais rápido e igual às outras; mudar a cara de algo (altura da linha,
  sombra) é mudar um lugar só.
- Esconder valores depende de todo valor passar por `formatMoney`/`app-money`; valor
  formatado à mão escapa. Os testes de `format.spec.ts` e a checagem por tela (nenhum
  "0,00" visível com o modo ligado) cobrem isso.
- O saldo da Conta só anda quando um extrato é importado; a tela diz a data e o próximo
  mês a importar.
- As regras da sidebar ficaram em funções puras (`transaction/correction.ts`) com testes;
  o front passou a ter testes (Vitest), que rodam no `mvn install`.
