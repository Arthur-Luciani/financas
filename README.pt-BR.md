<div align="center">

# Cofre

**Saber para onde vai o dinheiro.** Um app de finanças pessoais sobre um livro em partida dobrada,
alimentado pelo Open Finance, que aprende com as suas correções e roda no seu próprio PC.

[![CI](https://github.com/Arthur-Luciani/financas/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Arthur-Luciani/financas/actions/workflows/ci.yml)
[![Harness score](https://github.com/Arthur-Luciani/financas/raw/badges/harness-score.svg)](https://github.com/Arthur-Luciani/financas/actions/workflows/harness-score.yml)
![Java 25](https://img.shields.io/badge/Java-25-b07219?logo=openjdk&logoColor=white)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4-6db33f?logo=springboot&logoColor=white)
![Angular 22](https://img.shields.io/badge/Angular-22-dd0031?logo=angular&logoColor=white)
![SQLite](https://img.shields.io/badge/SQLite-local-003b57?logo=sqlite&logoColor=white)
[![Licença: só para ver](https://img.shields.io/badge/licen%C3%A7a-s%C3%B3%20para%20ver-lightgrey)](LICENSE)

[English](README.md) · Português

<img src=".github/readme/mes.png" alt="A tela do Mês: gasto por categoria, entradas, o que sobrou e o que fugiu do normal" width="860">

<sub>Todos os prints vêm do modo demonstração: pessoa, banco e lojas inventados.</sub>

</div>

## O que faz

O Cofre lê as contas e os lançamentos do banco pelo [Pluggy](https://pluggy.ai) (Open Finance), registra
cada um num **livro em partida dobrada** e coloca cada lançamento numa categoria. O que ele não consegue
decidir vai para a **revisão** do mês, onde uma tecla aceita o palpite, e cada escolha sua ensina algo
para a próxima vez.

Em cima do livro ficam as leituras: o **Mês** (para onde foi, o que entrou, o que sobrou), a conta e a
curva do saldo, as **Tendências** entre meses, os **Recorrentes** e um "A fazer" curto.

| Revisão: o palpite com o motivo | Contas: o saldo, conferido com o banco |
|---|---|
| <img src=".github/readme/revisao.png" alt="Tela da Revisão com o palpite de categoria e o motivo"> | <img src=".github/readme/inicio.png" alt="Tela das Contas com o saldo de hoje e a curva dia a dia"> |

## Por que é diferente

- **Um livro de verdade, não uma planilha.** Toda transação tem dois ou mais lançamentos que somam
  zero. Categorias são contas, então uma transferência entre contas suas ou um reembolso nunca passa por
  gasto, e o saldo é sempre a soma dos lançamentos, conferida com o que o banco informa.
- **Fato e decisão não se misturam.** O que o banco mandou fica guardado como veio e só muda quando o
  banco revisa. As suas decisões (categoria, nome, anotação, "fora da rotina") ficam por cima.
- **Tudo se desfaz.** Cada decisão é uma alteração com o antes e o depois, e o Histórico desfaz qualquer uma.
- **Classificação previsível.** Regras ordenadas pela especificidade, favorecidos que lembram e a prévia
  do que uma regra muda antes de salvar. Uma regra só é sugerida depois de três escolhas à mão que
  concordam.
- **Os dados ficam em casa.** Um jar com um arquivo SQLite, instalado como serviço do Windows e preso ao
  `127.0.0.1`. O celular abre como PWA pela sua rede privada do [Tailscale](https://tailscale.com), sem
  conta na nuvem no meio. Os emails de pedido são lidos por um modelo local ([Ollama](https://ollama.com)).

## Como as peças se encaixam

### O que acontece com uma transação

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/vida-de-uma-transacao-escuro.svg">
  <img src=".github/readme/vida-de-uma-transacao-claro.svg" width="960" alt="A vida de uma transação em seis passos numerados: chega do banco pelo Open Finance e pelo Pluggy; as fontes conciliam; o livro grava dois lançamentos que somam zero e confere o saldo com o banco; a classificação, por uma regra do favorecido ou por você, troca a contrapartida por uma categoria; o histórico guarda a decisão numa alteração que se desfaz; as leituras a somam ao mês.">
</picture>

1. **Chega** do seu banco, pelo Open Finance e pelo Pluggy.
2. **É conciliada** em `sources` com o que o Cofre já conhece, para nada contar duas vezes.
3. **É gravada** no `ledger` como dois lançamentos que somam zero. O saldo é conferido com o do banco.
4. **É classificada**: uma regra do favorecido escolhe a categoria, ou você escolhe, com uma tecla, na revisão do mês.
5. **Fica guardada** em `history` numa alteração que se desfaz.
6. **Entra na conta** de `insights`: o mês, as tendências e os recorrentes.

Mais em [`docs/dominio.md`](docs/dominio.md).

### Por dentro do código

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/por-dentro-do-codigo-pt-BR-escuro.svg">
  <img src=".github/readme/por-dentro-do-codigo-pt-BR-claro.svg" width="960" alt="Por dentro do código: os contextos e as dependências (o ledger no centro; classification, sources e insights dependem dele; insights também de classification; todos usam o history; o boot monta tudo) e um contexto aberto em anéis: o domain em Java puro no centro, o application com os casos de uso e os ports, o web e o infra por fora. Todo build confere as setas com o ArchUnit, que toda transação soma zero com o jqwik e os tipos do front contra o contrato OpenAPI.">
</picture>

Um app Spring Boot, dividido em contextos que só podem depender uns dos outros do jeito que as setas mostram.
Dentro de cada um, as regras ficam num `domain` em Java puro, e o mundo de fora entra pelos ports. Mais em
[`docs/dominio.md`](docs/dominio.md#2-contextos-e-pacotes) e no [ADR-0015](docs/adr/0015-reescrita-lado-a-lado-testes-e-processo.md).

### Onde roda, e o que sai do seu PC

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/o-cofre-e-o-mundo-escuro.svg">
  <img src=".github/readme/o-cofre-e-o-mundo-claro.svg" width="960" alt="O PC com Windows guarda o serviço do Cofre em 127.0.0.1:7320, o arquivo SQLite e o modelo local do Ollama. O Pluggy entrega contas e lançamentos, o Gmail recebe a busca com o valor e as datas de um gasto e devolve os emails de pedido, só para leitura, as GitHub Releases avisam das versões novas, a BrasilAPI recebe só o CNPJ e devolve os dados da empresa, e o celular abre o Cofre pelo Tailscale.">
</picture>

O serviço, o arquivo SQLite e o modelo do Ollama que lê os emails de pedido ficam dentro da moldura tracejada.

- **Entra:** contas, lançamentos e saldos do Pluggy (a cada hora, e quando você pede); emails de pedido do
  Gmail, só lidos, nunca alterados; versões novas das GitHub Releases (a cada 6 horas).
- **Sai:** o CNPJ do favorecido, para a BrasilAPI, que responde com o nome e a atividade principal da empresa.
  E, com os pedidos do email ligados, o valor e as datas de um gasto, como busca na sua própria conta do Gmail.
  Mais nada.
- **Alcança o Cofre de fora:** só o seu celular, pela sua rede do Tailscale. O serviço escuta só em
  `127.0.0.1`.

## Experimentar

- **Instalar:** baixe o `Cofre-Setup-vX.Y.Z.exe` da última
  [release](https://github.com/Arthur-Luciani/financas/releases) e abra. O mesmo instalador atualiza, e
  o próprio app avisa das versões novas. Tudo sobre o Cofre instalado (portas, pastas, logs, voltar
  versão) está em [`docs/operacao.md`](docs/operacao.md).
- **Demonstração:** o mesmo jar tem o perfil `demo`, com sete meses de uma vida inventada, isolado dos
  dados reais. O roteiro do que mostrar está em [`docs/desenvolvimento.md`](docs/desenvolvimento.md#demonstração).

## Desenvolver

```bash
cd back && mvn clean install        # front + back, todos os testes (JDK 25; o Maven baixa o Node)
java -jar target/financas.jar       # http://localhost:8081, dados em ~/.financas
```

Ambiente, front em modo dev, testes e o caminho até a release: [`docs/desenvolvimento.md`](docs/desenvolvimento.md).
As rotas da API: [`docs/api.md`](docs/api.md); o contrato formal é o
[`contrato/openapi.json`](contrato/openapi.json), gerado do back, e os tipos do front são gerados dele.

## Como é construído

O Cofre é escrito quase todo por agentes de IA ([Claude Code](https://claude.com/claude-code)), dentro de
um processo escrito e rígido. As docs são o contrato com que os agentes trabalham, por isso ficam curtas,
em dia e conferidas por um script.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/o-piloto-pt-BR-escuro.svg">
  <img src=".github/readme/o-piloto-pt-BR-claro.svg" width="960" alt="O Piloto em três faixas: você, o GitHub e a nuvem. Você desce o contrato das etapas para a issue; o piloto.yml manda cada etapa para uma sessão do Claude Code na nuvem; o agente trabalha e o PR sobe para o GitHub; o CI e o conferir-contrato aprovam, ele vira um commit na entrega/N e a issue ganha o [x]. Quando uma etapa para, a pergunta sobe até você e a resposta desce. No fim, o PR final vai para a main, e o merge é seu.">
</picture>

Trabalho grande anda sozinho, uma etapa por vez (o *Piloto*):

1. **Você prepara** a issue: um contrato por etapa (o que fazer, quando parar, quando está pronto).
2. **O `piloto.yml` manda** a próxima etapa para uma sessão nova do Claude Code na nuvem.
3. **O agente trabalha** e abre o PR da etapa.
4. **O CI e o conferir-contrato aprovam**: vira um commit na `entrega/N`, a issue ganha o `[x]` e a próxima
   etapa começa.
5. **Você faz o merge** do PR final na `main`.

Quando a etapa bate em algo que o contrato não cobre, o agente pergunta na issue (o **?**) e espera.
Mais em [`docs/plan/fluxo-autonomo.md`](docs/plan/fluxo-autonomo.md).

- **Todo trabalho começa numa issue** com um rótulo de tipo, e todo PR precisa do CI verde (build e
  testes, o verificador das docs, as jornadas ponta a ponta). As releases saem do release-please, e o app se
  atualiza a partir delas com um toque ([`docs/operacao.md`](docs/operacao.md#atualizar-pelo-app)).
- **45 registros de decisão de arquitetura** em [`docs/adr/`](docs/adr/README.md), com uma ordem de
  leitura curta para os que importam.
- **Testes como trilho:** TDD no domínio; testes de propriedade com jqwik (toda transação soma zero,
  desfazer volta ao estado anterior, regras são idempotentes); fluxos via HTTP sobre um SQLite de
  verdade; ArchUnit; Error Prone; teste de mutação semanal com o PIT; jornadas no Playwright com o axe
  conferindo a acessibilidade.
- **Os lugares onde o código adivinha** (heurísticas) estão em [`docs/heuristicas.md`](docs/heuristicas.md),
  cada um com o seu ADR.

## Referências

O modelo saiu de um estudo de como sistemas contábeis e apps de finanças pessoais resolvem os mesmos
problemas ([`docs/estudos/redesign/03-referencias.md`](docs/estudos/redesign/03-referencias.md)). As
principais fontes:

- Martin Fowler, [*Accounting Patterns*](https://martinfowler.com/apsupp/accounting.pdf) e
  *Analysis Patterns*: contas, lançamentos, regras de lançamento, dado de origem separado do processamento.
- David Ellerman, [*On Double-Entry Bookkeeping: The Mathematical Treatment*](https://arxiv.org/abs/1407.1898).
- Eric Evans, *Domain-Driven Design*, e Vaughn Vernon, *Implementing Domain-Driven Design*: contextos delimitados.
- [Beancount](https://beancount.github.io/docs/) e a contabilidade em texto puro: a conferência de saldo
  (as "âncoras" daqui) e a transferência que não é gasto.
- [TigerBeetle](https://docs.tigerbeetle.com/coding/data-modeling/) e
  [Modern Treasury](https://docs.moderntreasury.com/docs/transaction-status-and-balances): pendente e
  efetivado, fatos imutáveis.
- Firefly III, Actual Budget, YNAB e Maybe: como os apps de finanças pessoais tratam transferência,
  reembolso e cartão de crédito.
- [Open Finance Brasil](https://github.com/OpenBanking-Brasil/areadesenvolvedor) e a
  [documentação do Pluggy](https://docs.pluggy.ai/docs/transactions).

## Docs

| | |
|---|---|
| [`docs/README.md`](docs/README.md) | o mapa das docs: o que é vivo e o que é registro |
| [`docs/dominio.md`](docs/dominio.md) | como o Cofre funciona: domínio, contextos, tabelas |
| [`docs/desenvolvimento.md`](docs/desenvolvimento.md) | montar, rodar, testar, demonstração, release |
| [`docs/operacao.md`](docs/operacao.md) | o Cofre instalado, o CI e o ambiente dos agentes |
| [`docs/adr/`](docs/adr/README.md) | as decisões de arquitetura e o porquê |
| [`CLAUDE.md`](CLAUDE.md) | as regras que toda mudança segue (escritas para os agentes, lidas por gente também) |

## Licença

Todos os direitos reservados. O código é publicado **só para leitura**: pode ler, mas não usar, copiar,
modificar nem distribuir. Veja o [`LICENSE`](LICENSE).
