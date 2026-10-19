---
fase: N4
issue: 87
status: nao-iniciada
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
- [ ] API atual conferida (ou leitura nova, se precisar)
- [ ] tela nova com a linha por favorecido e o editor embaixo
- [ ] regras do favorecido em QUANDO/ENTÃO, com ligar, desligar, editar e "sem uso"
- [ ] grupo "Regras gerais"
- [ ] visão "Todas as regras, na ordem em que valem"
- [ ] menu e redirecionamentos de `/favorecidos` e `/regras`
- [ ] links internos
- [ ] testes do front
- [ ] capturas em 1280×800 e 412×915
- [ ] ADR-0027 para `aceito`; notas de substituição em parte no ADR-0004, ADR-0011 e ADR-0012 (a última
  fase do plano)

## Critério de pronto
- Tudo o que se fazia em Favorecidos e em Regras continua possível na tela nova: renomear, categoria
  padrão, juntar, separar, "sou eu", criar, editar com prévia, reordenar, ligar, desligar, ver "sem uso".
- Um favorecido aberto mostra todas as regras que dependem dele; as regras sem favorecido aparecem.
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
