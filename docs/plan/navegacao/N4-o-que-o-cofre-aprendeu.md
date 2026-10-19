---
fase: N4
issue: 87
status: concluida
pr: 107
depende: [N2]
---

# N4 — O que o Cofre aprendeu

## Objetivo
Juntar Favorecidos e Regras numa tela só, organizada por favorecido (ADR-0027, item 4): o que o Cofre
sabe de cada um (nome, categoria padrão, como aparece no banco e as regras dele) num lugar. O motor de
regras não muda (ADR-0012); muda só onde a pessoa o vê.

## Antes de começar
- Prancheta "O que o Cofre aprendeu" do **Cofre — App**.
- Hoje: `payee/payees-page` (apelido, conta padrão, nomes e documentos, juntar e separar, "sou eu",
  sugestões de juntar, quantas transações) e `rule/rules-page` (a lista global em ordem, reordenar,
  ligar e desligar, "sem uso", editar com prévia, criar, filtrar por favorecido). As regras são uma
  lista global e ordenada (ADR-0012), e uma regra pode não ter favorecido.
- Ver se a API atual basta (a lista de favorecidos já traz `ruleIds`; as regras trazem a condição de
  favorecido). **Recomendado:** só front, compondo as duas leituras; uma leitura nova só se a tela
  ficar lenta com os dados reais.

## Escopo
- **Tela nova** (`/aprendido`, ou o nome que a sessão escolher), do tipo Cadastro (ADR-0027, item 2):
  - lead de uma frase; busca; filtros (Todos, Com regra, Sem categoria padrão, Juntar?);
  - uma linha por favorecido: nome, o nome do banco, etiquetas (nome genérico, sou eu, juntar?, N
    regras, sem uso), categoria padrão, quantas transações e o total;
  - a linha abre embaixo com: nome, categoria padrão, como aparece no banco (com juntar e separar), e
    **as regras dele em QUANDO … ENTÃO …**, na ordem em que valem, com ligar, desligar, editar (o
    editor da tela Regras, com a prévia) e "sem uso";
  - **as regras sem favorecido** num grupo próprio no topo ("Regras gerais"), com o mesmo editor;
  - **a ordem global** continua existindo: reordenar entre regras de um favorecido muda a posição
    global como hoje; o reordenamento entre favorecidos diferentes fica numa visão "Todas as regras, na
    ordem em que valem", aberta por um link no topo (a tela Regras de hoje, como visão dentro da tela
    nova).
- **Menu:** o grupo Cadastros fica com Categorias e **O que o Cofre aprendeu**; `/favorecidos` e
  `/regras` (com o `?favorecido=`) redirecionam para a tela nova, no favorecido certo.
- **Links internos:** a sidebar e a Revisar ("Ver em Regras", "Regras de …") apontam para o favorecido
  na tela nova; o "aprendi na semana" do Início (N3) também.

**Testes**
- Vitest: agrupar as regras por favorecido e as sem favorecido no topo, mantendo a ordem global (função
  pura); filtros; os redirecionamentos com e sem `?favorecido=`; abrir um favorecido mostra as regras
  dele. Os specs de Favorecidos e Regras migram para a tela nova sem perder o que testam.

## Fora do escopo
Mudar o motor de regras, a ordem de avaliação ou a API de regras; regras com várias ações; sugestões
novas.

## Checklist
- [x] API atual conferida (ou leitura nova, se precisar)
- [x] tela nova com a linha por favorecido e o editor embaixo
- [x] regras do favorecido em QUANDO/ENTÃO, com ligar, desligar, editar e "sem uso"
- [x] grupo "Regras gerais"
- [x] visão "Todas as regras, na ordem em que valem"
- [x] menu e redirecionamentos de `/favorecidos` e `/regras`
- [x] links internos
- [x] testes do front
- [x] capturas em 1280×800 e 412×915
- [x] ADR-0027 para `aceito`; notas de substituição em parte no ADR-0004, ADR-0011 e ADR-0012 (a última
  fase do plano)

## Critério de pronto
- Tudo o que se fazia em Favorecidos e em Regras continua possível na tela nova: renomear, categoria
  padrão, juntar, separar, "sou eu", criar, editar com prévia, reordenar, ligar, desligar, ver "sem uso".
- Um favorecido aberto mostra todas as regras que dependem dele; as regras sem favorecido aparecem.
- `npm test`, `mvn clean install` e CI verdes.

## Handoff

**Feito**
- **O que o Cofre aprendeu** (`learned/learned-page.*`, `/aprendido`, carregada sob demanda): título e lead do
  protótipo, busca (nome, nomes do banco e categoria padrão), filtros Todos · Com regra · Sem categoria padrão ·
  Juntar? e uma linha por favorecido com o nome do banco, as etiquetas (sou eu, nome genérico, N regras, sem uso,
  juntar?), a categoria padrão ("cada transação decide" no nome genérico), quantas transações e o total. A linha
  abre com o que era a tela Favorecidos (nome, categoria padrão, "sou eu", como aparece no banco com juntar e
  separar; o nome sem cadastro é cadastrado antes de salvar) e **as regras dele em QUANDO … ENTÃO …**, na ordem em
  que valem, com subir e descer, ligar e desligar, o editor com a prévia, excluir, "sem uso" e "+ Nova regra para
  <favorecido>" (já com a condição). `?favorecido=N` abre e rola até o favorecido.
- **Regras gerais**: as regras sem favorecido (`payeeId` nulo, inclusive "nome contém …") numa linha no topo, com
  a mesma lista, o editor e "+ Nova regra".
- **Todas as regras, na ordem em que valem** (`/aprendido/regras`, a tela Regras de antes como visão, com
  "← O que o Cofre aprendeu"), aberta pelo link no topo da tela nova; é onde se reordena entre favorecidos.
- Funções puras em `learned/learned.ts`: `groupRules` (gerais e por favorecido, na ordem global; a regra de um
  favorecido fora da lista vai para as gerais), `moveInGroup` (subir põe a regra logo antes da vizinha do grupo,
  descer logo depois; as outras não mudam de posição entre si), `matchesFilter`, `matchesQuery` e `payeeTags`.
- O editor e a lista de regras viraram componentes (`rule/rule-editor.*` e `rule/rule-list.*`), usados pela tela
  nova (por favorecido e nas gerais) e por Todas as regras. `isIdle` e `IDLE_MONTHS` foram para `rule-form.ts`.
- **Menu e rotas:** Cadastros com Categorias e O que o Cofre aprendeu; `/favorecidos` → `/aprendido`,
  `/regras?favorecido=N` → `/aprendido?favorecido=N`, `/regras` → `/aprendido/regras`. A tela Favorecidos
  (`payee/`) saiu.
- **Links internos:** o "Eu aprendi" do Início vai para `/aprendido`.
- `SpaFlowTest` com `/aprendido`, `/aprendido/regras` e `/favorecidos`. `README.md` (Cadastros) e ADRs: o
  ADR-0027 virou `aceito` (com as rotas no item 4); o ADR-0004, o ADR-0011 e o ADR-0012 ganharam a nota e o
  cabeçalho de substituído em parte; a tabela do `docs/adr/README.md` acompanha.
- Vitest: `learned.spec` (agrupar, reordenar no grupo, filtros, busca, etiquetas), `learned-page.spec` (a lista,
  as gerais no topo, o favorecido aberto com as regras dele, `?favorecido=`, salvar nome/categoria/sou eu,
  cadastrar o nome sem cadastro, juntar, separar, ligar e desligar sem fechar o favorecido, subir no grupo, editar
  com prévia, criar com o favorecido, o link para Todas as regras), `rules-page.spec` (sem mudar o que testa),
  `app.routes.spec` (os três redirecionamentos), `navigation`, `app` e `account-page` (o link do Início).

**Critério de pronto, verificado**
- Tudo o que se fazia continua possível: cada ação tem teste no `learned-page.spec` ou no `rules-page.spec`, e uma
  volta no jar de dev (banco vazio na 8091, dados fictícios pela API, Playwright conferindo a API depois de cada
  clique) fez de verdade: juntar e separar um nome cortado, renomear com categoria padrão, "sou eu" (com categoria o
  back recusa e a tela mostra o aviso, como antes; sem categoria grava), desligar e ligar sem fechar o favorecido,
  descer uma regra do favorecido (`5,4,3,2,1` → `4,3,5,2,1`), criar com o favorecido (com a prévia), editar com a
  prévia, excluir com a prévia e reordenar em Todas as regras.
- Favorecido aberto com todas as regras dele e as gerais à mostra: `learned.spec`, `learned-page.spec` e as
  capturas.
- Redirecionamentos: `app.routes.spec` e, no jar, `/favorecidos`, `/regras` e `/regras?favorecido=1`.
- Capturas em 1280×800 e 412×915 (lista, Regras gerais, favorecido aberto, editor, Todas as regras), sem rolagem
  lateral; fora do repositório.
- `npm test` (232), `mvn clean install` (862 no back) e CI verdes.

**Decisões**
- Só front, compondo `GET /api/payees` e `GET /api/rules` (a recomendada): a lista de favorecidos traz todos os
  cadastrados, mesmo sem transação, e os `ruleIds` vêm da mesma condição (`payeeId`).
- Rota `/aprendido`; a visão da ordem global em `/aprendido/regras`, e `/regras` sem `?favorecido=` leva a ela
  (quem ia para Regras queria a lista).
- Reordenar dentro do favorecido move só a regra (para antes ou depois da vizinha do grupo), sem trocar de lugar
  com ela: as regras de outros favorecidos entre as duas continuam na mesma ordem. Em Todas as regras o resultado é
  o de antes (troca com a vizinha).
- "Regra geral" é a sem `payeeId`, como o plano define, inclusive "nome contém AURORA".
- O filtro "Cadastrados" saiu (o plano pede Todos, Com regra, Sem categoria padrão e Juntar?); "Sem categoria
  padrão" deixa de fora o nome genérico e o "sou eu", que não têm padrão de propósito.
- Com uma regra aberta no editor (ou uma nova), ligar, desligar, subir, descer e "+ Nova regra" daquela lista
  esperam: antes, qualquer um deles descartava a edição sem aviso.
- Os links "Ver em Regras" e "Regras de …" da sidebar e da Revisar, citados no escopo, não existiam no código: só o
  do Início mudou (decidido com o usuário na sessão).
- No celular, o nome do favorecido e a frase da regra quebram linha em vez de cortar.
- O Fundamentos não muda: nenhum token nem componente de `shared/ui` mudou (só um comentário do `chips.ts`).
- Os rótulos de causa do Histórico ("Regras", "Favorecidos") ficam: são o tipo do lote, não telas.

**Pegadinhas**
- `.list-item + .list-item` precisa que os itens sejam irmãos: a lista de regras desenha os itens no próprio host.
- O formulário do editor é um `linkedSignal` da entrada: passar `formOf(e.rule)` direto no template recriaria o
  formulário a cada detecção de mudança. A lista guarda o formulário de quando abriu.
- A Playwright do cache do npx serve para as capturas no Windows (`PW=…/node_modules/playwright`).
- O jar de dev numa pasta temporária: `-Dcofre.data.db-path=…` e `--server.port=8091`, sem tocar no `~/.financas`.
- O nome cortado só vira sugestão de juntar com 20 letras ou mais (`CounterpartyNames.MIN_TRUNCATION`).
- O `/code-review` achou e esta fase corrigiu: o erro do nome sem cadastro que foi cadastrado mas não salvou sumia
  (a chave da linha muda de nome para id; vinha da tela antiga), ligar ou desligar outra regra e "+ Nova regra"
  descartavam a edição aberta, o filtro "Sem categoria padrão" listava o "sou eu", `moveInGroup` em `learned/`
  fazia `rule/` depender da tela, as etiquetas recalculadas a cada detecção de mudança (agora um `computed` por
  linha), a lista de favorecidos do editor escrita duas vezes (`payeeOptionsOf`), código morto, e a busca das
  Regras gerais que achava pelo valor escondido. Ficou como estava a lista de meses abreviados repetida em
  `rule-editor.ts` e `balance-chart.ts` (já era assim antes da fase).

**Pendências descobertas**
- O protótipo tem "Ver as N transações →" na linha aberta, mas Transações não filtra por favorecido →
  [#106](https://github.com/Arthur-Luciani/financas/issues/106)
