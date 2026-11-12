---
status: aceito
---

# ADR-0051: Entender antes de decidir, com mapa, prova e debrief no Piloto

## Status
Aceito (2026-11-12), com a [#537](https://github.com/Arthur-Luciani/financas/issues/537), que o aplica pelo plano
[`docs/plan/piloto-ensina.md`](../plan/piloto-ensina.md). Proposto em 2026-11-11 e decidido com o usuário na ideia
[#531](https://github.com/Arthur-Luciani/financas/issues/531)
([comentário das decisões](https://github.com/Arthur-Luciani/financas/issues/531#issuecomment-6809896312)). Complementa o
[ADR-0037](0037-fluxo-autonomo.md) e o [ADR-0049](0049-piloto-legivel.md): acrescenta pontos de contato ao Piloto, sem
mudar os três momentos do usuário, o contrato por etapa nem os portões. O `preparar` do ADR-0037 passa a se chamar
`piloto-discovery`.

## Contexto
Com o Piloto, um dia entrega o que levaria um mês, e o entendimento do modelo, do lado do usuário, não acompanha: o
`preparar` resolve decisões, mas não constrói entendimento. É o que Peter Naur chamou de teoria do programa
(*Programming as Theory Building*, 1985) e o que hoje se chama de *comprehension debt*: a distância entre o código
entregue e o código entendido. O agente tem o mesmo problema: cada sessão reconstrói a teoria do zero.

A foto do histórico em 11/11 (205 issues: 50 bugs, 76 melhorias, 64 manutenções, 15 ideias), contada na #531:

- 31 dos 50 bugs (62%) citam uma issue ou PR de até 14 dias antes, e a mediana para fechar um bug é de cerca de 2 horas
  e meia: o erro custa pouco e não ensina.
- O livro, com modelo explícito (ADR-0014, soma zero, invariantes no jqwik), teve 7 bugs, todos entre 15 e 19/10, e
  nenhum depois.
- A classificação, com modelo implícito, teve cerca de 28 issues em 18 dias e foi redesenhada várias vezes (o
  "Lembrar", a sugestão de regra, a política de nomes). Na #372, "não é simples entender **por que** o Cofre sugere uma
  regra"; na #379, "a sugestão adivinha mais do que sabe".

A hipótese: o retrabalho vem de **decidir antes de entender**, não de construir rápido. A trava útil fica nos pontos de
decisão das áreas em que o modelo ainda está mole, não na construção.

## Decisão

### 1. Três ferramentas: mapa, prova e debrief
Uma skill, **`piloto-simulator`**, com três comandos:

- **`map <área>`**: a área como ela é hoje, tirada do código e não da proposta: as palavras, o caminho da entrada à
  tela, o que os testes garantem e o que nenhum teste afirma, as heurísticas e os ADRs da área, e onde ela é
  contraintuitiva. Tudo cita `arquivo:linha` num commit; a leitura própria da sessão vem marcada como tal.
- **`quiz <área>`**: de 3 a 5 perguntas de previsão ("o que acontece se…"), com a resposta certa conferida no código ou
  num teste. Cada resposta leva o "por quê", com as palavras do usuário, e a certeza (chute, acho, sei).
- **`debrief <PR>`**: o que a entrega mudou no modelo (antes e depois, as palavras que entraram e saíram), um caso
  concreto, o tour de leitura em ordem (decisão, caso de uso, domínio, testes, tela, com os prints do `comprovar-pr`) e
  uma prova sobre o modelo novo.

O ensaio, uma simulação interativa da área, é opcional: só onde a área tem cálculo, porque copia o motor e pode
divergir dele.

### 2. O discovery ensina antes de decidir
O `preparar` vira **`piloto-discovery`**. Antes do "Em aberto", ele mostra o mapa, pede ao usuário que reexplique a
área com as próprias palavras e aplica a prova; só então vêm as decisões. Proposta vaga ganha um protótipo descartável
na demonstração antes do contrato. O discovery também fatia as etapas por conceito do modelo (uma ideia nova por
etapa) e avisa quando outra issue aberta mexe no mesmo conceito.

### 3. A trava só na área quente
Na **área quente**, mapa, reexplicação e prova são **obrigatórios** antes das decisões; fora dela, o discovery os
oferece. Quem cobra é a skill, não um portão novo no `piloto.yml`. Um script conta as issues por pacote do back ou pasta
do front e **sugere** a área quente; a decisão é do usuário, no discovery.

### 4. A teoria mora onde não envelhece
- **As invariantes** moram nos testes, com nome e Javadoc legíveis: o build garante que continuam verdade. Uma lista
  delas, extraída dos testes, é o que a skill e o `conferir-contrato` leem.
- **O porquê** mora nos ADRs, que são registro e não precisam acompanhar o código.
- **O mapa** é gerado do código na hora e descartado; não há doc nova para manter.
- O `docs/dominio.md` encolhe para o vocabulário e os conceitos, sem a narração da implementação, que é a parte que
  envelhece.

### 5. Os artifacts: um por entrega, num caderno
Mapa, prova e debrief são páginas HTML publicadas como artifacts, uma por entrega, descartáveis. O visual é um só, de
caderno: papel creme, pauta azul, margem vermelha, letra de livro no texto e letra de mão só nos títulos, nas notas e
na correção, e o texto encaixado na pauta. O esqueleto e o CSS ficam fixos dentro da skill: a sessão preenche o
conteúdo, não inventa o visual. As respostas da prova ficam guardadas no artifact.

### 6. Tudo do Piloto sai com o nome do App
A sessão não comenta na issue (ADR-0049, item 2): ela manda o que precisa por `repository_dispatch`, e o `piloto.yml`
escreve como o App.

- **`artefato`** (o link do mapa ou do debrief): vai para uma seção "Artefatos" no painel, que é editado no lugar e
  não notifica. Vale também antes do `/piloto iniciar`: o discovery acontece antes, e o evento cria o painel.
- **`prova`** (o texto do resultado): vira um comentário do App, o registro que fica, já que o artifact é descartável.
  Cada pergunta aparece resumida em uma linha, com a resposta em palavras e a certeza; na errada, a resposta certa, o
  "por quê" e o destino. "Sei e errou" ganha destaque.
- **O destino de uma resposta errada**: "eu não sabia" (a explicação vai no comentário, ou na conversa, quando a sessão
  é interativa) ou "o sistema está estranho", e aí o App abre uma issue `ideia` com o rascunho.

### 7. O debrief nasce ao final da entrega
Depois que a última etapa entra na entrega, o Piloto dispara uma sessão de debrief, como dispara as etapas, antes de
abrir o PR final. Ela compara a entrega com a `main`, publica o artifact e manda o link. O PR final abre com o link no
corpo, e o painel o mostra. Se a sessão de debrief falhar, o PR final abre sem o link: o debrief não trava a entrega.

Depois de responder à prova do debrief, o usuário comenta **`/piloto prova`**. O Piloto dispara uma sessão curta, que
lê as respostas e manda o texto, e o App o posta. A prova **não trava** o merge do PR final; o painel mostra "prova do
debrief: pendente".

### 8. Quando há prova
No discovery (obrigatória na área quente), depois de um bug que cita uma mudança recente (o `curta` a oferece), no
debrief do PR final e avulsa, por comando.

### 9. A primeira frente
A classificação, com a [#512](https://github.com/Arthur-Luciani/financas/issues/512) como primeiro uso real do mapa e
da prova. As invariantes da classificação no jqwik ficam com ela: são decisão do projeto, não do processo.

### 10. Nomes
`piloto-discovery` e `piloto-simulator`, com o prefixo pensado para o Piloto virar plugin. Os comandos ficam em inglês
(`map`, `quiz`, `debrief`) e o texto das skills em português. O comando da issue fica em português, como os outros
(`/piloto prova`). A skill `etapa` continua e é renomeada só junto com o plugin.

## Alternativas consideradas
- **Whiteboard (o tipo de quadro do claude.ai) para o mapa:** tem traço de marcador e deixa o usuário mexer no quadro,
  mas o visual não é controlável, a prova fica numa caixa com fonte do sistema e não há animação. O caderno em HTML
  ganhou na comparação das amostras.
- **Um artifact vivo ("Cofre: Modelo"):** é a doc que envelhece, fora do repositório.
- **Um mapa por área em `docs/`:** mais espaço por área, mas duas fontes da verdade e mais doc para manter em dia.
- **Portão no `piloto.yml`** (o `/piloto iniciar` recusa a área quente sem a prova): pediria um marcador que a máquina
  leia e tornaria a prova burocracia; a skill cobra no discovery, que é onde o usuário está.
- **A sessão comentando com o nome do usuário:** é ruído com o nome de quem não escreveu; o ADR-0049 já pôs o que é do
  Piloto na voz do App.
- **O debrief pedido por comando na revisão:** mais simples, mas o usuário esperaria a geração; nascendo sozinho, ele
  está pronto quando o PR final abre.
- **Um índice de retrabalho acompanhado:** ainda não há indicador bem definido; as análises cruzando dados seguem sob
  demanda, como a #475 e a #531.
- **Briefing, reconhecimento, checkride, instrução** como nomes: briefing e reconhecimento cobriam o discovery, mas o
  usuário preferiu "discovery"; checkride e instrução eram estreitos ou ambíguos.

## Consequências
- O discovery fica mais longo na área quente; é o preço que a hipótese diz que se paga uma vez em vez de várias, em
  retrabalho.
- Toda entrega gera um debrief, com o custo de uma sessão a mais; ele não trava nada.
- O `piloto.yml` ganha os eventos `artefato` e `prova`, o comando `/piloto prova`, a sessão de debrief antes do PR final
  e a seção "Artefatos" do painel.
- O `preparar` é renomeado em todo lugar que o cita (skills, `CLAUDE.md`, `docs/plan/processo.md`,
  `docs/operacao.md`).
- O `dominio.md` encolhe, e a #511 (a seção do modelo de dados) entra nesse trabalho.
- Para saber se a hipótese se confirma, uma análise sob demanda daqui a um ou dois meses compara com a foto de 11/11.
