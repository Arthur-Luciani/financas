---
fase: N2
issue: 85
status: concluida
pr: 94
depende: [N1]
---

# N2 — Vocabulário da interface e leads de uma frase

## Objetivo
Aplicar o vocabulário do ADR-0027, item 5: a interface deixa de usar palavras que só fazem sentido para
quem conhece o modelo, e cada página abre com um lead de uma frase. É uma fase de texto: o código, o
banco e a API não mudam de nome.

## Antes de começar
- A seção **Vocabulário** do Cofre — Fundamentos tem a tabela completa e os exemplos.
- Inventário de partida (busca no `front/src/app`, sem os specs):
  - "extraordinário": cerca de 25 arquivos (Mês, Transações, Tendências, Conta, gráfico de saldo,
    Revisar, sidebar, Regras, `tag.ts`, `segmented.ts`, o catálogo `/componentes`);
  - "conta padrão": Favorecidos, Revisar, sidebar (`correction.ts`, `transaction-drawer.ts`);
  - "genérico": Favorecidos, Revisar, Regras, sidebar, `tag.ts`;
  - "do sistema": Categorias;
  - "Patrimônio": Conta (`account-page`), `ledger/accounts.ts`;
  - "SE … ENTÃO": sidebar e Regras.
- No back, os resumos dos lotes do histórico também são texto para a pessoa (por exemplo,
  `EditTransactionUseCase` escreve "extraordinária"). Eles aparecem no Histórico e entram nesta fase.

## Escopo
- **As trocas** (só texto de tela, títulos, `title`, `aria-label`, dicas, avisos e os resumos de lote do
  back):
  - extraordinário → **fora da rotina** (inclusive "Com extraordinários" → "Com fora da rotina" e o total
    do Mês);
  - conta padrão → **categoria padrão**;
  - genérico → **nome genérico**, com a dica `?` "não aprendo por este nome";
  - do sistema → **automática**, com a dica "eu classifico sozinho";
  - Patrimônio hoje → **Você tem hoje**;
  - Atividade → **Histórico** (o que a N1 não tiver trocado).
- **Sidebar da transação:** o rótulo "Regra" vira **Lembrar**; as opções, "Só esta" e **"Sempre para
  <favorecido>"**; a regra aberta é escrita como **QUANDO … ENTÃO …**; a linha de efeito embaixo diz o
  que muda ("Muda também N já importadas"). O mesmo QUANDO/ENTÃO na tela Regras.
- **Leads de uma frase:** Recorrentes, Categorias, Favorecidos, Regras, Conta e Sistema. O que sobrar da
  explicação vai para uma dica `?` no ponto em que importa (por exemplo, "provável" em Recorrentes) ou
  para o estado vazio. O texto longo embaixo de Recorrentes e do mês a mês da Conta fica com uma frase.
- **Catálogo `/componentes`:** os exemplos com as palavras novas.

**Testes**
- Vitest: os specs que procuram texto (`transaction-drawer.spec.ts`, `rules-page.spec.ts`,
  `recurring-page.spec.ts` e o que mais aparecer) mudam junto, sem perder o que testam.
- Back: os testes de fluxo e de caso de uso que conferem o resumo do lote mudam junto.
- Uma busca no código ao fim (registrada no handoff) não acha as palavras antigas em texto de tela.

## Fora do escopo
Renomear identificadores, colunas ou campos da API (`extraordinary`, `counterAccountId`, `ChangeCause`):
ADR-0027, item 5. O aviso "Aprendi: …" e o Início (N3). A tela O que o Cofre aprendeu (N4).

## Checklist
- [x] fora da rotina
- [x] categoria padrão
- [x] nome genérico, com a dica
- [x] automática, com a dica
- [x] Você tem hoje
- [x] sidebar: Lembrar, Sempre para, QUANDO/ENTÃO, linha de efeito
- [x] QUANDO/ENTÃO na tela Regras
- [x] leads de uma frase e as dicas que substituem os parágrafos
- [x] resumos de lote do back
- [x] catálogo `/componentes`
- [x] busca final sem as palavras antigas
- [x] testes do front e do back

## Critério de pronto
- Nenhuma das palavras antigas aparece na interface (busca no código e uma volta pelas telas).
- Nenhuma página tem lead com mais de uma frase.
- A sidebar diz "Lembrar: Só esta | Sempre para …", e a regra lê como uma frase.
- `npm test`, `mvn clean install` e CI verdes.

## Handoff

**Feito**
- **Fora da rotina** no lugar de extraordinário: o total e o "Sobrou com o fora da rotina" do Mês, "Dia a dia | Com
  fora da rotina" (Mês e Tendências), o "Gasto com o fora da rotina" das Tendências, a etiqueta (Mês, Transações), o
  chip de Transações, a legenda do saldo da Conta, o botão da Revisar (o atalho continua `E`), o rodapé da sidebar
  (com a dica `?` do protótipo), o editor de Regras e as linhas da prévia ("passa a ser fora da rotina").
- **Categoria padrão** (Favorecidos), **nome genérico** (etiqueta com o `title` "Não aprendo por este nome" na lista e
  a dica `?` no painel aberto; Revisar; a opção "(nome genérico)" de Regras), **automática** com a dica "Eu classifico
  sozinho: as entradas do banco vêm para cá." (Categorias) e **Você tem hoje** (Conta).
- **Sidebar:** o rótulo **Lembrar**, as opções **Só esta | Sempre para <favorecido>**, a regra em **QUANDO … ENTÃO …**
  e a linha de efeito `effectText` (`correction.ts`): "Muda também N já importadas" quando esta muda, "Muda N já
  importadas" quando esta já está assim, "Muda só esta" e os "Nada muda…". O título da prévia continua "Muda N
  transações". O Segmented sólido corta um nome longo com reticências.
- **Regras:** o editor com QUANDO/ENTÃO e cada linha da lista lida como frase (`ruleSentence` em `rule-form.ts`,
  sobre o rótulo do back).
- **Leads de uma frase:** Recorrentes ("O que se repete todo mês."), Categorias, Favorecidos, Regras, Revisar e as
  seções Conexão e Histórico do Sistema; a Conta e o Sistema já tinham uma. O resto foi para dicas e hints de uma
  frase: o critério dos recorrentes e o "não soma de novo" na dica de "Comprometido todo mês", os atalhos 1–9 e as
  subcategorias em Categorias, "Para ensinar, abra uma transação dele" em Favorecidos, "Vale a primeira que bater" em
  Regras, o mês a mês da Conta numa frase e o histórico por transação no estado vazio do Histórico.
- **Back:** os resumos de lote ("Editar: … fora da rotina", "Regra criada: … → … · fora da rotina") e as recusas que
  chegam à tela (`Payee`, `Rule`, `EditRulesUseCase`, `EditPayeesUseCase`, `CorrectTransactionUseCase` e o relatório
  da migração) com o vocabulário novo. Domínio em TDD (`PayeeTest`, `RuleTest`) e fluxos (`ClassifyFlowTest`,
  `CorrectionFlowTest` com um teste novo, `RuleFlowTest`, `PayeesFlowTest`, `MigrateFromV0FlowTest`).
- **Tip:** o balão fechado sai do layout (`display: none`, com `@starting-style` para a animação), porque as dicas
  novas perto da borda alargavam a página no celular.
- Catálogo `/componentes` com as palavras novas (cor, etiquetas, Segmented, Toggle, lead de uma frase).
- **Cofre — Fundamentos:** sai a nota do Tag de que o app ainda escrevia "extraordinário"; o Tip (balão fechado fora do
  layout) e o Segmented sólido (reticências) copiados do código para o `bundle.css`, o README e o preview do Tip.

**Critério de pronto, verificado**
- Palavras antigas: `LC_ALL=C.UTF-8 grep -rnE "xtraordinári|xtraordinari[oa]s?\b" front/src/app` (sem specs e
  comentários) não acha nada; `grep -rnE "[Cc]onta padrão|genéric|do sistema|Patrimônio|\bSE\b|Atividade"` só acha
  "nome genérico"; no back, as strings com "extraordinári", "conta padrão", "Favorecido genérico", "do sistema" ou
  "Patrimônio" só aparecem em comentários. Volta pelas telas no jar de dev (banco vazio com dados fictícios pela API),
  em 1280×800 e 412×915: Conta, Mês, Transações, Recorrentes, Tendências, Categorias, Favorecidos, Regras, Revisar,
  Sistema, `/componentes` e a sidebar nos dois modos. As capturas ficam fora do repositório.
- Leads: um script lê todo `<p class="lead">` do front e conta as frases; nenhum tem mais de uma.
- A sidebar diz "Lembrar: Só esta | Sempre para Pessoa A" e a regra lê "QUANDO Favorecido é Pessoa A, Valor é igual
  a 55,00 ENTÃO Nome → …, Categoria → …": `transaction-drawer.spec.ts` e as capturas.
- `npm test` (161), `mvn clean install` (822 no back) e CI verdes.

**Decisões**
- "Sempre para <favorecido>" vale também quando a regra tem condição (valor, descrição), como no protótipo; a linha de
  efeito e o QUANDO dizem o alcance.
- "Com fora da rotina" e "Sobrou com o fora da rotina": a troca literal do ADR; o atalho da Revisar continua `E`.
- A lista de Regras escreve QUANDO/ENTÃO a partir do rótulo do back (`… → …`), sem mudar a API; a seta que o usuário
  digitar numa condição quebraria a frase, caso que não vale o código.
- Dicas `?` não ficam dentro de botões (linha de Favorecidos, nome de Recorrentes): ali a etiqueta leva o `title`, e a
  dica vai para fora (painel aberto, título do cartão).
- O relatório da migração do app antigo também mudou ("sem categoria padrão"): a frase misturava os dois termos.
- "Você tem hoje" fica mesmo com o patrimônio negativo, como decidido no ADR-0027.

**Pegadinhas**
- `grep "[aá]"` sem locale UTF-8 não acha "extraordinário" (o `á` tem dois bytes): a primeira busca deixou passar o chip
  de Transações, que a captura achou. Use `LC_ALL=C.UTF-8`.
- O `visibility: hidden` do balão do Tip ainda conta para a largura rolável da página.
- As visões só mostram meses com cobertura: no jar de dev, uma âncora de saldo (`POST /api/accounts/{id}/anchors`) faz
  os meses aparecerem sem conexão.
- `pkill -f financas.jar` no mesmo comando do Bash mata o próprio shell; use `pgrep -f '[j]ava …'`.
- O `origin/main` local estava parado num commit antigo e o primeiro `/code-review` revisou o diff errado: `git fetch`
  antes.

**Pendências descobertas**
- O vocabulário do Fundamentos também troca "apelido" por "nome", fora da lista da fase →
  [#92](https://github.com/Arthur-Luciani/financas/issues/92)
- Em 412 px, as ações das linhas de Categorias passam da borda e a página rola para o lado (já era assim) →
  [#93](https://github.com/Arthur-Luciani/financas/issues/93)
