---
status: substituido-em-parte
substituido-por: [29]
---

# ADR-0027: Navegação por tipos de tela, a história do Cofre e o vocabulário da interface

## Status
Aceito (2026-10-19), com as fases N1 a N4 aplicadas; substituído em parte pelo
[ADR-0029](0029-inicio-so-com-a-conta.md) em 2026-10-20 (item 3: o Início deixa de abrir com o ciclo). Origem: #82; plano em
[docs/plan/navegacao/](../plan/navegacao/README.md) (épico #83). Não muda o domínio. Substitui em parte o
[ADR-0004](0004-cofre-e-arquitetura-da-informacao.md) (a casca e o "A fazer" continuam; o menu e a página
inicial mudam), o [ADR-0011](0011-base-visual-e-conta.md) (a tela Conta vira o Início) e o
[ADR-0012](0012-motor-de-regras.md), item 6 (a tela Regras entra em O que o Cofre aprendeu). A barra de
abas do celular continua no [ADR-0023](0023-cofre-no-celular-pwa-pelo-tailscale.md) (M3), agora com a
navegação daqui. Em 2026-12-14 (#627), o ADR-0023 revisto (item 5) trocou o "no celular" da coluna "Onde" do item 2. Em 2026-12-15 (#646), o Início passou a se chamar **Contas**
(`/contas`; `/inicio` e `/conta` redirecionam), no menu, no título e no cartão do Explorar: o app no celular abre no
Mês, e "Início" não descrevia a tela. Onde este ADR diz Início, leia Contas.
No celular, só o Mês e a Revisar são abas. As outras Visões, os Cadastros e o Sistema ficam no **Explorar** (o antigo
"Mais"), um painel com um cartão por tela.

## Contexto
Depois da v1.0.0, o menu tinha cinco atalhos e um grupo "Ajustes" com sete telas de naturezas
diferentes: o que o Cofre aprendeu (Categorias, Favorecidos, Regras), o histórico (Atividade) e o
programa (Conexões, Abrir no celular, Sobre). Não havia regra para decidir onde entra uma tela nova, então
a lista só crescia. No celular, abaixo de 760 px, a barra lateral vira um bloco em cima do conteúdo.

A interface também pedia que se entendesse o modelo. A categoria é uma conta por dentro (ADR-0014), e a
tela dizia "conta padrão". Cada tela de Ajustes abria com um parágrafo explicando o mecanismo (a ordem das
regras, quando a regra vale). Havia três jeitos de ensinar a mesma coisa: o "Só esta | Regra" da sidebar,
os Favorecidos e as Regras. O próprio usuário tinha dificuldade em entender partes do sistema.

O diagnóstico foi que o problema não era o front estar longe do modelo, mas haver **conceitos demais sem
uma história que os ligue**. O trabalho do Cofre (o que chegou do banco, o que ele classificou sozinho, o
que aprendeu) era invisível; a pessoa via só o resultado (o Mês) e o pedido de ajuda (Revisar).

O protótipo foi refeito no Claude, já que o Claude Design avulso fecha em 2026-12-14. O projeto antigo
("Financas", `Cofre v3`) tinha só 4 das 14 telas e várias versões do mesmo app. Agora são artifacts
privados do dono:

- **Cofre — Fundamentos** (design system): tokens e componentes copiados do código
  (`front/src/styles`, `front/src/app/shared/ui`) e as diretrizes deste ADR.
  <https://claude.ai/artifact/EEiGTdQvBY7BVtUiPzq3x6>
- **Cofre — App** (design): as telas na navegação nova, em computador e celular, com dados fictícios.
  <https://claude.ai/artifact/A1odyeBjAopdfj54MLrqWz>
- **Cofre — Celular** (design, #625): propostas para o celular (casca, correção, Mês, Revisar, Mais e
  estados), com dados fictícios; a escolha entre elas fica na #625.
  <https://claude.ai/artifact/YLnfxWmHkRvPVWjeBTR4FX>

## Decisões

### 1. A história do Cofre
O Cofre é **alguém que trabalha para a pessoa**, e a interface conta esse trabalho em cinco capítulos,
sempre nesta ordem:

| # | Capítulo | Quem age |
|---|---|---|
| 1 | Chegou do banco | o banco |
| 2 | Eu classifiquei | o Cofre |
| 3 | Você confere | a pessoa |
| 4 | Eu aprendi | o Cofre |
| 5 | Para onde foi | a pessoa lê |

- Toda tela ou bloco novo diz de qual capítulo é. Se não é de nenhum, vai para o Sistema ou não existe.
- O Cofre fala do próprio trabalho em primeira pessoa ("Classifiquei 7 sozinho") e trata a pessoa por
  você.
- Os números do ciclo fecham: chegaram = classifiquei sozinho + ficaram para você. O que a tela destaca
  é quantas ainda faltam entre as que ficaram; com zero, o ciclo está em dia.
- Quando a pessoa responde, o aviso diz o que o Cofre aprendeu ("Aprendi: as próximas da Pessoa A de
  R$ 55,00 são Futebol") ou que não aprendeu ("Só desta vez").
- A primeira vez (o estado vazio) conta a história inteira uma vez; nenhuma tela a repete depois.

### 2. Três tipos de tela
Toda tela é de um tipo, e o tipo diz onde ela fica e como se comporta.

| Tipo | Telas | Onde | Como |
|---|---|---|---|
| **Visão** | Início, Mês, Transações, Recorrentes, Tendências | menu principal; no celular, o Mês é aba e as outras ficam no Explorar (ADR-0023, item 5) | responde uma pergunta; seletor de período quando a pergunta depende do tempo; só edita abrindo a transação |
| **Cadastro** | Categorias, O que o Cofre aprendeu | grupo "Cadastros" do menu; no celular, no Explorar | lista para conferir e consertar; o detalhe do item abre no painel lateral (#392; editar só o nome, como em Categorias, fica na linha); ensinar continua sendo pela transação |
| **Sistema** | uma página só: Conexão com o banco, Abrir no celular, Versão, Histórico | engrenagem no rodapé da barra lateral, fora do menu | pode falar de programa (Pluggy, Tailscale, versão); infraestrutura nova vira seção, nunca tela |

A Revisar continua imersiva (ADR-0004, item 4). O "A fazer" continua na barra lateral.

A **sidebar da transação é um painel, não um diálogo** (#327): sem véu, a lista ao lado continua clicável (clicar
noutra linha troca a transação aberta, e a aberta fica marcada), e ↑ e ↓ (fora de campo de texto) trocam para a
anterior e a próxima na ordem da lista de onde ela foi aberta, com "n de m". O conteúdo da página encolhe para ela
não cobrir a lista, no computador; no celular ela segue ocupando a tela. Com alteração não salva, trocar pergunta
"Salvar e ir" ou "Descartar". Nos diálogos de verdade (a regra, ADR-0038), o diálogo abre por cima do painel.

**O detalhe de um item de lista abre no painel lateral** (#392), o mesmo da transação: à direita, sem véu, a lista
continua clicável e a linha aberta fica marcada; Esc ou × fecha e o foco volta à linha. Vale em qualquer tela: a
transação, o favorecido e as regras gerais em O que o Cofre aprendeu, e o que vier. Não é detalhe, e fica na linha, o
que só desdobra a própria lista (as transações de uma categoria no Mês e em Tendências) ou edita um campo dela
(renomear uma categoria). O painel é um componente só, o `app-side-panel` (`shared/ui`): posição, largura
(`--panel-width`), sombra, a animação de entrada e saída, o cabeçalho e o recuo do conteúdo, no mesmo ritmo do painel. O
recuo (#458) não anima a largura: a página assume o layout final de uma vez (a linha de filtros que passa a duas linhas
é calculada uma vez) e as View Transitions do navegador deslizam da posição antiga para a nova (`shared/panel-transition.ts`)
só o que muda de lugar ou de tamanho, previsto medindo o layout final: o cartão que reflui anda como peça única, e os
botões de uma linha que quebra deslizam um a um, com o painel na frente; sem a API, com pouco movimento pedido ou abaixo de
1100 px, a mudança é aplicada seca, e o `padding-right` com transição fica só como o recuo de quem não chama a
transição. Com `modal` ele vira diálogo (o painel da atualização). Com um diálogo modal
aberto (`aria-modal`), a página de baixo não rola (#393). O diálogo no meio da tela (a regra, a categoria nova) também é
um componente só, o `app-dialog` (#394): véu, caixa, cabeçalho com × (no celular, "‹" e tela cheia), corpo que rola,
botões no pé, a camada acima do painel, o foco ao abrir e o Tab preso dentro.

### 3. O Início
A tela Conta vira o **Início** (`/inicio`; `/conta` redireciona). Ela abre com o ciclo da última
sincronização (capítulos 1 a 4: quantas chegaram, quantas o Cofre classificou, quantas faltam e o que
aprendeu na semana) e depois mostra "Para onde foi": quanto há, o mês, o saldo dia a dia e o mês a mês. O
ciclo é uma leitura nova em `insights` sobre os lotes do histórico (a sincronização já grava num lote só
o que chegou e a classificação que o fim do lote faz; ADR-0016, `ChangeCause.SYNC`).

### 4. O que o Cofre aprendeu
Favorecidos e Regras viram **uma tela** organizada por favorecido: nome, categoria padrão, como ele
aparece no banco e as regras dele, na ordem em que valem. As regras sem favorecido ficam num grupo próprio
no topo. O motor de regras não muda (ADR-0012); muda só onde a pessoa o vê. A tela fica em `/aprendido`
(`?favorecido=` abre um); a lista inteira, na ordem em que valem, fica em `/aprendido/regras`, onde se
reordena entre favorecidos diferentes. `/favorecidos` e `/regras` redirecionam para a tela nova
(`/regras?favorecido=` abre o favorecido).

### 5. O vocabulário da interface
A interface não usa palavras que só fazem sentido para quem conhece o modelo:

| Antes | Agora |
|---|---|
| Conta (página inicial) | Início (Contas desde #646) |
| Patrimônio hoje | Você tem hoje |
| Conta padrão | Categoria padrão |
| Extraordinário | Fora da rotina |
| genérico | nome genérico, com a dica "não aprendo por este nome" |
| do sistema | automática |
| Regra: Só esta \| Regra de … | Lembrar: Só esta \| Sempre para … |
| SE … ENTÃO … | QUANDO … ENTÃO … |
| Atividade | Histórico (seção do Sistema) |

O código, o banco e a API não mudam de nome (`extraordinary`, `counterAccountId`, `ChangeCause`
continuam): a troca é só no texto da tela. O lead de uma página tem uma frase; a explicação vai para o
momento da ação, uma dica `?` ou o estado vazio.

### 6. O protótipo como referência
O "Cofre — Fundamentos" é a referência visual e de diretrizes, e o código continua sendo a fonte dos
tokens e componentes. Quando o código mudar um token ou componente, o Fundamentos é atualizado a partir
dele, não o contrário. O "Cofre — App" tem só a versão atual de cada tela. Uma exploração nova vira uma
rodada com o seu brief em `docs/prototipos/`, e o que for decidido sobe para o App.

## Alternativas descartadas
- **Menu que recolhe para ícones no computador.** Com o menu enxuto (cinco visões e dois cadastros), não
  faz falta; o problema real era o celular, resolvido pelas abas (M3).
- **Explicar mais** (tutoriais, dicas em toda tela). Aumenta o texto sem reduzir os conceitos; a regra
  passa a ser explicar no momento da ação.
- **Manter Favorecidos e Regras separados**, com links entre eles. São o mesmo conhecimento visto por
  dois lados; separados, pedem que a pessoa entenda a ordem das regras para saber o que vale.
- **Renomear também o código e a API** (`extraordinary` → `outOfRoutine`). Mexe no banco e nas migrações
  sem ganho para a pessoa; a interface é o lugar do vocabulário.

## Consequências
- Toda tela nova passa por duas perguntas: de que capítulo é e de que tipo é.
- O menu deixa de crescer com infraestrutura: backup, logs e o que vier entram como seções do Sistema.
- A M3 passa a depender da N1: as abas do celular usam as Visões e o "Mais" usa Cadastros e Sistema.
  As perguntas em aberto 3 (desenho das telas do celular) e 9 (itens da navegação de baixo) do plano do
  celular ficam respondidas pelo protótipo.
- A N3 é a única fase com back: uma leitura nova sobre o histórico, sem mudança de schema.
- Os artifacts do protótipo são privados; para mostrar a alguém, é preciso compartilhar pelo claude.ai.
