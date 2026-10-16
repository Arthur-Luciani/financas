# Brief 3 para o Claude Design: a sidebar de correção de transação

Cole o texto abaixo (a partir do `---`) no **mesmo projeto "Financas"** do Claude Design e
anexe os 9 prints das telas. Os prints 08 e 09 tinham **categorias a mais, inventadas**, para
mostrar o que acontece quando a lista cresce.

Os prints que iam anexados (do app real, com dados de agosto/2026) saíram do repositório por
mostrarem dados reais (#47); as citações "print N" abaixo ficam como registro do que foi enviado.
Prints novos virão da demonstração (#31).

---

O Cofre (o app que nasceu do protótipo "Cofre v3") está em uso. Esta rodada é só sobre
**um componente**: a **sidebar de correção**, o painel que abre à direita quando se clica
numa transação (no Mês, nas Transações e nos Recorrentes). Ela cresceu a cada versão e
ficou confusa. Quero propostas para reorganizá-la, **mantendo a identidade visual** do
Cofre v3: papel timbrado creme (`#f6f2ea` / superfície `#fffdf8`), tinta `#241c19`, couro
vinho `#6e2a27` para a ação principal, latão `#b8914a`, verde luminária `#2f5a44` para "ok"
e links, cantos quase retos (3px), Hanken Grotesk no texto e Libre Caslon Text nos
números grandes.

## Quem usa e como

- Uma pessoa, no computador (notebook; a altura útil pode ser só **600px**).
- Abre a sidebar para **corrigir uma transação**: dar um nome ("Futebol" em vez de "Pessoa
  A"), escolher a categoria e, às vezes, ensinar o app a repetir isso nos próximos meses.
- Corrige várias seguidas; precisa ser rápido e claro, sem virar um formulário.

## O que a sidebar faz hoje (tudo isso precisa continuar existindo)

1. **Cabeçalho:** data · tipo (Débito, Pix, TED) · o favorecido como veio do extrato; o
   **nome** da transação, editável no próprio título (print 01); o valor em destaque.
2. **Categoria** em dois níveis: categoria e, opcionalmente, subcategoria (Hobbies ›
   Aula de bateria, Futebol, Equipamentos). Escolher só a categoria de cima vale como
   "Geral". Uma transação fica em **um** lugar.
3. **Aplicar a** (o escopo), três opções (prints 02 e 03):
   - **Só esta** — nome e categoria valem só para esta transação;
   - **Sempre para Pessoa A** — vira o apelido e a categoria padrão do favorecido, e muda
     as outras transações dele (a tela diz quantas);
   - **Quando for R$ 55,00** — cria uma regra com condição: valor exato ou **faixa** (de
     __ a __), opcionalmente "só com esta descrição do extrato" (ex.: "PIX ENVIADO OPEN
     FINANCE"). Serve para "R$ 55 para a Pessoa A é Futebol, outro valor não". Para
     salário, a faixa (de 3.500 a 4.500) cobre a variação dos descontos.
4. **Extraordinário:** marca um gasto fora da rotina (ex.: comprar uma bateria). Continua
   na categoria, mas fica fora do "gasto do dia a dia" e dos recorrentes. Tem uma dica
   explicando isso (print 04).
5. **Texto original do extrato:** as linhas do PDF como vieram (print 05), para conferir.
6. **Histórico da transação** (print 06): o que mudou, quando e por quê ("02/10 · Correção
   · Nome: Pessoa A → Futebol"). Cada mudança pode ser desfeita (o desfazer fica no aviso
   e numa tela Atividade; não precisa estar na sidebar).
7. **Anotação** (só leitura): o texto que o usuário colou no import ("aula de bateria").
8. **Variante "entrada automática"** (print 07): salário, rendimento e estorno têm a
   categoria decidida pelo sistema; a sidebar só explica e deixa **dar nome** (com o mesmo
   escopo: só esta / sempre para / quando for).
9. **Salvar / Cancelar**. Esc fecha. Enter no nome salva.

## O que está ruim (pedido do usuário, ver prints)

1. **A seleção de categorias não escala.** Hoje é uma grade de botões em duas colunas com
   todas as categorias. Com 11 cabe; com 21 (prints 08 e 09) a grade toma a sidebar, e em
   600px de altura **os botões Salvar e Cancelar somem** (não há rolagem). O usuário vai
   criar mais categorias.
2. **As subcategorias aparecem soltas embaixo da grade** (print 02): ao clicar em Hobbies,
   "Geral · Aula de bateria · Futebol · Equipamentos" surgem depois da última categoria e
   **parecem mais categorias**, não filhas de Hobbies.
3. **"Aplicar a" parece simples demais**, mas sem querer algo complexo. Hoje são três
   chips iguais e uma frase cinza embaixo (prints 02 e 03). Não fica claro que as opções
   são de **alcance crescente** (esta → todas da pessoa → só quando o valor bate), nem o
   efeito de cada uma. O editor de faixa ("Saída de __ a __ ☐ só PIX ENVIADO…") é apertado
   e o nome da descrição é cortado.
4. **A dica do "Extraordinário"** (print 04): o usuário prefere a dica **presa no canto
   superior direito da própria caixa** do Extraordinário, e não um balão fora dela; e
   **sem** o cursor de ajuda (`?`) ao passar o mouse.
5. **O ícone de relógio para o histórico é feio** (prints 01 e 06), e o 📄 do texto
   original também não comunica bem. Os dois ficam soltos ao lado do valor.

## O que eu (o desenvolvedor) observei também

6. **Clicar de novo na categoria de cima apaga a subcategoria** sem aviso: a transação
   estava em Hobbies › Futebol; clicar em "Hobbies" para ver as subcategorias marcou
   "Geral" (print 02).
7. **O nome editável não parece editável** até passar o mouse (só aparece um sublinhado).
   Quem não sabe não descobre que dá para renomear.
8. **O favorecido do extrato é cortado** no cabeçalho quando o nome é longo ("FULANO D…",
   print 07), e é justamente a informação para conferir.
9. **Os chips do escopo quebram linha** com nomes longos ("Sempre para FULANO DE TAL",
   print 07) e a terceira opção cai sozinha embaixo.
10. **"Salvar" desabilitado** (sem mudança) é cinza claro e parece quebrado (print 05).
11. **O histórico substitui a correção inteira**; para voltar é preciso achar o "← Voltar"
    no canto. Talvez caiba como seção recolhida, aba ou algo mais leve.

## Restrições

- **Sem rolagem na sidebar** a partir de 600px de altura: Salvar e Cancelar sempre
  visíveis. Se a lista de categorias for longa, ela pode rolar **dentro** de um
  componente (uma lista, um seletor), nunca a sidebar inteira.
- Largura atual: 440px (pode mudar um pouco se ajudar).
- Precisa funcionar só com mouse, mas atalhos de teclado são bem-vindos (a tela de
  revisão já usa 1–9, 0, - para categorias).
- Nada de modal por cima da sidebar.

## Dados para os exemplos

- Categorias hoje (ordem do usuário): Mercado · Restaurantes e lanches · Transporte ›
  Combustível, Estacionamento · Lazer › Cinema · Moradia e contas · Hobbies › Aula de
  bateria, Futebol, Equipamentos Áudio/Eletrônicos · Compras · Saúde · Pessoas · Outros ·
  Não é gasto.
- Para o cenário "cresceu": + Educação · Pets · Viagem · Presentes · Assinaturas ·
  Impostos e taxas · Beleza · Doações · Filhos · Casa › Manutenção, Móveis, Limpeza; e
  subcategorias em Mercado (Feira, Açougue), Restaurantes (Delivery, Café), Moradia (Luz,
  Água, Internet), Saúde (Farmácia, Consultas).
- Transações: "Futebol" (Pix · Pessoa A · −R$ 55,00 · Hobbies › Futebol, por regra
  "quando for R$ 55"); "Primor" (Débito · PRIMOR SUPERMERCA · −R$ 9,90 · Mercado);
  "Salário" (TED · FULANO DE TAL · +R$ 3.500,00 · entrada automática).

## Entregáveis

1. **Seletor de categoria** que escale (dezenas de categorias) e deixe claro o que é
   subcategoria de quê. Mostre 2 ou 3 caminhos (ex.: lista com busca e níveis recuados;
   categorias recentes/frequentes primeiro; seletor em duas colunas categoria → sub), com
   a recomendação.
2. **"Aplicar a"** mais claro sem virar formulário: as três opções, o efeito de cada uma
   ("muda 4 transações"), e o editor de valor/faixa/descrição da terceira.
3. **Extraordinário** com a dica presa no canto superior direito da caixa, sem cursor de
   ajuda.
4. **Acesso ao histórico e ao texto original** sem os ícones atuais.
5. A sidebar inteira em **dois estados**: transação de gasto (editável) e entrada
   automática (só nome), em 1366×768 e em 1280×600, com a lista de categorias grande.
