---
fase: N2
issue: 85
status: nao-iniciada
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
- [ ] fora da rotina
- [ ] categoria padrão
- [ ] nome genérico, com a dica
- [ ] automática, com a dica
- [ ] Você tem hoje
- [ ] sidebar: Lembrar, Sempre para, QUANDO/ENTÃO, linha de efeito
- [ ] QUANDO/ENTÃO na tela Regras
- [ ] leads de uma frase e as dicas que substituem os parágrafos
- [ ] resumos de lote do back
- [ ] catálogo `/componentes`
- [ ] busca final sem as palavras antigas
- [ ] testes do front e do back

## Critério de pronto
- Nenhuma das palavras antigas aparece na interface (busca no código e uma volta pelas telas).
- Nenhuma página tem lead com mais de uma frase.
- A sidebar diz "Lembrar: Só esta | Sempre para …", e a regra lê como uma frase.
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
