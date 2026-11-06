<div align="center">

# Cofre

**Saber para onde vai o dinheiro.** Um app de finanças pessoais sobre um livro em partida dobrada,
alimentado pelo Open Finance, que aprende com as suas correções e roda no seu próprio PC.

[![CI](https://github.com/Arthur-Luciani/financas/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Arthur-Luciani/financas/actions/workflows/ci.yml)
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

| Revisão: o palpite com o motivo | Início: o saldo, conferido com o banco |
|---|---|
| <img src=".github/readme/revisao.png" alt="Tela da Revisão com o palpite de categoria e o motivo"> | <img src=".github/readme/inicio.png" alt="Tela do Início com o saldo de hoje e a curva dia a dia"> |

## Por que é diferente

- **Um livro de verdade, não uma planilha.** Toda transação tem dois ou mais lançamentos que somam
  zero. Categorias são contas, então uma transferência entre contas suas ou um reembolso nunca passa por
  gasto, e o saldo é sempre a soma dos lançamentos, conferida com o que o banco informa.
- **Fato e decisão não se misturam.** O que o banco mandou fica guardado como veio e só muda quando o
  banco revisa. As suas decisões (categoria, nome, anotação, "fora da rotina") ficam por cima.
- **Tudo se desfaz.** Cada decisão é um lote com o antes e o depois, e o Histórico desfaz qualquer um.
- **Classificação previsível.** Regras ordenadas pela especificidade, favorecidos que lembram e a prévia
  do que uma regra muda antes de salvar. Uma regra só é sugerida depois de três escolhas à mão que
  concordam.
- **Os dados ficam em casa.** Um jar com um arquivo SQLite, instalado como serviço do Windows e preso ao
  `127.0.0.1`. O celular abre como PWA pela sua rede privada do [Tailscale](https://tailscale.com), sem
  conta na nuvem no meio. Os emails de pedido são lidos por um modelo local ([Ollama](https://ollama.com)).

## Como as peças se encaixam

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/vida-de-uma-transacao-escuro.svg">
  <img src=".github/readme/vida-de-uma-transacao-claro.svg" width="960" alt="A vida de uma transação: chega do banco pelo Open Finance e pelo Pluggy, as fontes conciliam, o livro grava dois lançamentos que somam zero (a conta corrente e a contrapartida a classificar), a classificação troca a contrapartida por uma categoria, o histórico guarda a decisão num lote que se desfaz e as leituras a somam ao mês.">
</picture>

A vida de uma transação, da esquerda para a direita: chega do banco pelo Open Finance e pelo Pluggy;
`sources` (as Fontes) concilia com o que já conhece; o `ledger` (o Livro) grava dois lançamentos que somam
zero, a conta corrente e a contrapartida ainda *a classificar* (hachurada); `classification` troca essa
contrapartida por uma categoria, por uma regra, um favorecido ou a sua revisão; `history` guarda a decisão
num lote que se desfaz; e `insights` (as leituras) a soma ao mês.

O back é um app Spring Boot dividido em contextos (`ledger`, `classification`, `sources`, `insights`,
`history`), cada um com as camadas `domain`, `application`, `infra` e `web`. O domínio é Java puro, com
entidades imutáveis e invariantes conferidas no construtor. O ArchUnit mantém as dependências no sentido
certo. O mapa completo, com as tabelas, está em [`docs/dominio.md`](docs/dominio.md).

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/o-cofre-e-o-mundo-escuro.svg">
  <img src=".github/readme/o-cofre-e-o-mundo-claro.svg" width="960" alt="O PC com Windows guarda o serviço do Cofre em 127.0.0.1:7320, o arquivo SQLite e o modelo local do Ollama. O Pluggy entrega contas e lançamentos, o Gmail entrega os emails de pedido só para leitura, as GitHub Releases avisam das versões novas, a BrasilAPI recebe só o CNPJ e o celular abre o Cofre pelo Tailscale.">
</picture>

Tudo o que está dentro da moldura tracejada fica no PC: o serviço, o arquivo SQLite e o modelo do Ollama que lê os
emails de pedido. O que cruza a moldura: o Pluggy entrega contas e lançamentos (a cada hora e quando você pede), o
Gmail é lido por IMAP e nunca alterado, só o CNPJ do favorecido vai para a BrasilAPI, as GitHub Releases avisam das
versões novas e o celular chega ao serviço pela sua rede do Tailscale.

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
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/o-piloto-escuro.svg">
  <img src=".github/readme/o-piloto-claro.svg" width="960" alt="Uma issue preparada com um contrato por etapa; o piloto.yml dispara uma sessão do agente por etapa; cada sessão abre um PR que o CI e o conferir-contrato precisam aprovar antes do squash na entrega/N e do [x]; uma condição de parada faz a sessão perguntar à pessoa e esperar; com tudo marcado, o PR final vai para a main e o merge é da pessoa.">
</picture>

Trabalho grande anda sozinho (o *Piloto*): você prepara a issue com um contrato por etapa; o `piloto.yml` dispara
uma sessão nova do agente para cada etapa; a sessão abre o PR, e só com o CI e o `conferir-contrato` aprovando ele
entra por squash na branch de entrega e a etapa ganha o `[x]`. Quando a etapa bate num "Parar se", a sessão
pergunta na issue e espera. Com tudo marcado, o PR final vai para a `main`, e esse merge é sempre seu.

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
