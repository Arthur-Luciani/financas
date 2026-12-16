# Planos

Todo trabalho começa numa issue, e o estado oficial é o dela ([ADR-0026](../adr/0026-issues-como-origem-do-trabalho.md),
[ADR-0028](../adr/0028-processo-simples.md)). Trabalho grande é uma issue com as etapas num checklist;
ganha um plano aqui só quando precisa de várias sessões com handoff entre elas: um arquivo
`<nome>.md`, sem cabeçalho nem tabela de status. Como trabalhar: [processo.md](processo.md). Prompt das
sessões: [prompt-de-sessao.md](prompt-de-sessao.md).

## Planos

| Plano | Issue | Onde |
|---|---|---|
| Reescrita: livro em partida dobrada (R0 a R7, v1.0.0) | — (antes das issues) | [reescrita/](reescrita/README.md) |
| O Cofre instalado: serviço, instalador, bandeja e atualização pelo app (ADR-0025) | [#22](https://github.com/Arthur-Luciani/financas/issues/22) | [instalacao/](instalacao/README.md) |
| O Cofre no celular: PWA pelo Tailscale (ADR-0023); substituído pelo `celular.md` | [#23](https://github.com/Arthur-Luciani/financas/issues/23) | [mobile/](mobile/README.md) |
| Modo demonstração (ADR-0024) | [#24](https://github.com/Arthur-Luciani/financas/issues/24) | [demo/](demo/README.md) |
| Navegação por tipos de tela, a história do Cofre e o vocabulário (ADR-0027) | [#83](https://github.com/Arthur-Luciani/financas/issues/83) | [navegacao/](navegacao/README.md) |
| Revisão e classificação previsível (ADR-0033) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | [revisao.md](revisao.md) |
| Fluxo autônomo: o Piloto, contrato por etapa e branch de entrega (ADR-0037) | [#299](https://github.com/Arthur-Luciani/financas/issues/299) | [fluxo-autonomo.md](fluxo-autonomo.md) |
| Regras por especificidade: a categoria padrão e o "sou eu" viram regras (ADR-0036) | [#293](https://github.com/Arthur-Luciani/financas/issues/293) | [regras-por-especificidade.md](regras-por-especificidade.md) |
| Um card de regra só, em todas as telas (ADR-0038) | [#295](https://github.com/Arthur-Luciani/financas/issues/295) | [card-de-regra.md](card-de-regra.md) |
| Card de regra: layout em seções, favorecido com busca e categoria compacta | [#345](https://github.com/Arthur-Luciani/financas/issues/345) | [card-de-regra-layout.md](card-de-regra-layout.md) |
| Favorecidos que pedem uma regra, na revisão e em O que o Cofre aprendeu (ADR-0039) | [#291](https://github.com/Arthur-Luciani/financas/issues/291) | [pede-regra.md](pede-regra.md) |
| A regra nasce no diálogo: a revisão grava só esta, sem o Lembrar (ADR-0033) | [#376](https://github.com/Arthur-Luciani/financas/issues/376) | [regra-no-dialogo.md](regra-no-dialogo.md) |
| Consulta de CNPJ do favorecido: nome, palpite pelo ramo e filiais (ADR-0041) | [#95](https://github.com/Arthur-Luciani/financas/issues/95) | [consulta-cnpj.md](consulta-cnpj.md) |
| Pedidos do email dão nome aos gastos: busca pelo valor, tradutores e layouts (ADR-0042) | [#404](https://github.com/Arthur-Luciani/financas/issues/404) | [pedidos-do-email.md](pedidos-do-email.md) |
| Pedidos do email pelo modelo local, e a configuração de Pluggy, email e modelo pela tela Sistema (ADR-0044) | [#422](https://github.com/Arthur-Luciani/financas/issues/422) | [pedidos-pelo-modelo.md](pedidos-pelo-modelo.md) |
| Eventos de domínio: o CNPJ e os pedidos do email por evento, sem varredura (ADR-0045) | [#421](https://github.com/Arthur-Luciani/financas/issues/421) | [eventos-de-dominio.md](eventos-de-dominio.md) |
| Um nome mostrado por dado: o favorecido, a transação, o painel do favorecido e a regra no diálogo (ADR-0046) | [#408](https://github.com/Arthur-Luciani/financas/issues/408) | [nomes.md](nomes.md) |
| Racha: dividir uma conta e acompanhar quem te deve, com contas a receber (ADR-0048) | [#483](https://github.com/Arthur-Luciani/financas/issues/483) | [racha.md](racha.md) |
| Piloto mais legível: o estado num arquivo, eventos da sessão, um App na issue e comandos (ADR-0049) | [#514](https://github.com/Arthur-Luciani/financas/issues/514) | [piloto-legivel.md](piloto-legivel.md) |
| O Piloto ensina antes de decidir: simulator, discovery, artefatos na issue, debrief e invariantes (ADR-0051) | [#537](https://github.com/Arthur-Luciani/financas/issues/537) | [piloto-ensina.md](piloto-ensina.md) |
| Sensores do acesso ao banco nos testes: leitura completa, comando repetido, plano e escala, primeiro avisando (ADR-0052) | [#556](https://github.com/Arthur-Luciani/financas/issues/556) | [sensores-do-banco.md](sensores-do-banco.md) |
| Leituras do banco: nenhuma lista sem limite, e os sensores em falha (ADR-0052) | [#558](https://github.com/Arthur-Luciani/financas/issues/558) | [leituras-do-banco.md](leituras-do-banco.md) |
| Comando repetido nas gravações: uma leitura por operação e o sensor em falha (ADR-0052) | [#565](https://github.com/Arthur-Luciani/financas/issues/565) | [comando-repetido.md](comando-repetido.md) |
| O Cofre no celular: abas Mês, Revisar e Explorar, folha de correção e app instalável (ADR-0023 revisto) | [#627](https://github.com/Arthur-Luciani/financas/issues/627) | [celular.md](celular.md) |
| Lista de Favorecidos por página: a identidade no banco, a lista no SQL e o "Juntar?" por consulta (ADR-0052) | [#574](https://github.com/Arthur-Luciani/financas/issues/574) | [lista-de-favorecidos.md](lista-de-favorecidos.md) |

Os planos em pastas são do processo anterior (uma pasta por plano, uma fase por arquivo, com cabeçalhos
YAML) e ficam como registro; todos estão encerrados. Os de arquivo único seguem o
[processo](processo.md) atual: o estado é o checklist da issue.

```mermaid
flowchart LR
    R[Reescrita R0–R7] --> I[Instalação I1–I3]
    I --> M[Celular M1–M4]
    I --> D[Demonstração D1–D2]
    N[Navegação N1–N4] --> M
```

O resto do backlog (bugs, melhorias, ideias) está só nas
[issues abertas](https://github.com/Arthur-Luciani/financas/issues).
