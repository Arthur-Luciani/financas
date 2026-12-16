# Decisões de arquitetura (ADRs)

Cada ADR registra uma decisão e o porquê. O status atual fica no cabeçalho YAML do arquivo
(`status` e, quando houver, `substituido-por`); a seção "Status" de cada um conta a história.

## Por onde começar

Os 45 ADRs contam a história inteira; para entender o Cofre de hoje, bastam estes, nesta ordem:

1. [0014](0014-livro-em-partida-dobrada.md): o livro em partida dobrada e as fontes separadas do domínio (o coração do modelo).
2. [0016](0016-historico-generico-por-fotografia.md): toda decisão é uma alteração do histórico, e se desfaz.
3. [0017](0017-classificacao-no-livro.md), [0033](0033-classificacao-previsivel.md) e [0036](0036-regras-por-especificidade.md): como a classificação decide, e por que ela é previsível.
4. [0018](0018-fontes-pluggy-sob-demanda.md): o Pluggy e a conciliação.
5. [0015](0015-reescrita-lado-a-lado-testes-e-processo.md): a estratégia de testes e as regras de arquitetura.
6. [0025](0025-servico-instalador-e-atualizacao.md): o Cofre como serviço do Windows, com instalador e atualização.
7. [0027](0027-navegacao-historia-e-vocabulario.md): a navegação e o vocabulário da interface.
8. [0028](0028-processo-simples.md), [0037](0037-fluxo-autonomo.md), [0049](0049-piloto-legivel.md) e [0051](0051-entender-antes-de-decidir.md): o processo, com as issues e o Piloto.

## Status

| Status | Quando |
|---|---|
| `proposto` | decidido no papel, ainda não aplicado |
| `aceito` | vale |
| `substituido-em-parte` | parte das decisões foi trocada por outro ADR; o resto vale |
| `substituido` | não vale mais; ler o que o substituiu |

ADR novo: o próximo número, o cabeçalho com o status, e esta tabela atualizada no mesmo PR.

| ADR | Decisão | Status |
|---|---|---|
| [0001](0001-arquitetura-e-fonte-de-dados.md) | Arquitetura, fonte de dados e organização por agregado | Substituído por ADR-0014, ADR-0015 |
| [0002](0002-categorizacao-e-regras.md) | Categorização automática, regras aprendidas e revisão | Substituído em parte por ADR-0014, ADR-0017, ADR-0033 |
| [0003](0003-subcategorias.md) | Subcategorias, gerenciamento de categorias e "mensalidade" como recorrência | Aceito |
| [0004](0004-cofre-e-arquitetura-da-informacao.md) | "Cofre" e a arquitetura da informação de app de gastos | Substituído em parte por ADR-0027 |
| [0005](0005-formato-pelo-conteudo.md) | Identificar o extrato pelo conteúdo e o banco na conta | Substituído por ADR-0014 |
| [0006](0006-anotacoes-rapidas.md) | Anotações rápidas associadas pelo valor | Substituído por ADR-0020 |
| [0007](0007-recorrentes.md) | Recorrentes detectados sozinhos | Aceito |
| [0008](0008-favorecidos-e-nomes.md) | Favorecidos, regras com condição e o nome da transação | Substituído em parte por ADR-0014, ADR-0017, ADR-0033 |
| [0009](0009-sinal-backup-e-migracoes.md) | Valor com sinal, backup antes de migrar e migrações em duas fases | Substituído em parte por ADR-0014 |
| [0010](0010-fatos-e-decisoes.md) | Separar fatos de decisões — extrato guardado e histórico de decisões | Substituído em parte por ADR-0014, ADR-0016 |
| [0011](0011-base-visual-e-conta.md) | Base visual do front, esconder valores, movimento e a tela Conta | Substituído em parte por ADR-0020, ADR-0027 |
| [0012](0012-motor-de-regras.md) | Motor de regras — regra como entidade, prévia, tela Regras e sugestões | Substituído em parte por ADR-0027, ADR-0033, ADR-0036, ADR-0040 |
| [0013](0013-tendencias.md) | Tendências — o gasto entre meses | Substituído em parte por ADR-0019 |
| [0014](0014-livro-em-partida-dobrada.md) | Livro em partida dobrada, fontes separadas do domínio | Substituído em parte por ADR-0036 |
| [0015](0015-reescrita-lado-a-lado-testes-e-processo.md) | Reescrita lado a lado, estratégia de testes e processo de trabalho | Aceito |
| [0016](0016-historico-generico-por-fotografia.md) | Histórico genérico por fotografia | Aceito |
| [0017](0017-classificacao-no-livro.md) | A classificação no Livro | Substituído em parte por ADR-0033 |
| [0018](0018-fontes-pluggy-sob-demanda.md) | Fontes: o Pluggy sob demanda, conciliação por janela | Substituído em parte por ADR-0021 |
| [0019](0019-leituras-sobre-o-livro.md) | Leituras sobre o Livro: cobertura, médias e o que fica de fora | Aceito |
| [0020](0020-front-no-app-novo.md) | O front passa a ser do app novo | Substituído em parte por ADR-0032 |
| [0021](0021-inicio-do-historico.md) | Início do histórico escolhido pelo usuário | Aceito |
| [0022](0022-corte-e-migracao-do-app-antigo.md) | Corte para o Cofre e migração do cadastro do app antigo | Aceito |
| [0023](0023-cofre-no-celular-pwa-pelo-tailscale.md) | O Cofre no celular: PWA pelo Tailscale, sem login | Proposto |
| [0024](0024-modo-demonstracao.md) | Modo demonstração, isolado e com dados fictícios | Aceito |
| [0025](0025-servico-instalador-e-atualizacao.md) | O Cofre como serviço do Windows, com instalador, bandeja e atualização pelo app | Aceito |
| [0026](0026-issues-como-origem-do-trabalho.md) | Issues como origem do trabalho, planos como detalhe | Substituído em parte por ADR-0028, ADR-0034 |
| [0027](0027-navegacao-historia-e-vocabulario.md) | Navegação por tipos de tela, a história do Cofre e o vocabulário da interface | Substituído em parte por ADR-0029 |
| [0028](0028-processo-simples.md) | Processo simples: um rótulo de tipo, sem sub-issues | Aceito |
| [0029](0029-inicio-so-com-a-conta.md) | O Início mostra só a conta | Aceito |
| [0030](0030-nomes-do-banco-em-caixa-normal.md) | Nomes que o banco manda em maiúsculas: escrita única, apelido gravado com prévia | Substituído em parte por ADR-0046 |
| [0031](0031-agente-da-madrugada.md) | O agente da madrugada: issues do milestone viram PR em rascunho | Substituído por ADR-0037 |
| [0032](0032-contrato-gerado-do-openapi.md) | O contrato da API nasce do back: OpenAPI gerado e tipos do front gerados dele | Aceito |
| [0033](0033-classificacao-previsivel.md) | Classificação previsível: o Lembrar só lembra a categoria, e o já classificado não muda sozinho | Substituído em parte por ADR-0036 |
| [0034](0034-correcao-pequena-no-proprio-pr.md) | Correção pequena achada no caminho entra no próprio PR | Aceito |
| [0035](0035-heuristica-nova-so-com-adr.md) | Heurística nova só com ADR: mapa em `docs/heuristicas.md`, ligação cobrada pelo verificador | Aceito |
| [0036](0036-regras-por-especificidade.md) | Regras por especificidade: a categoria padrão do favorecido e o "sou eu" viram regras | Aceito |
| [0037](0037-fluxo-autonomo.md) | Trabalho grande anda sozinho: contrato por etapa, branch de entrega e merge automático das etapas | Substituído em parte por ADR-0049 |
| [0038](0038-card-de-regra.md) | Um card de regra só, na lista ou num diálogo, sobre um formato só de regra | Substituído em parte por ADR-0046 |
| [0039](0039-favorecidos-que-pedem-regra.md) | Favorecidos que pedem uma regra | Substituído em parte por ADR-0040 |
| [0040](0040-sugestao-de-regra-so-com-base.md) | Sugestão de regra só com base: 3 escolhas à mão unânimes, sem nome parecido | Aceito |
| [0041](0041-consulta-de-cnpj.md) | Consulta de CNPJ do favorecido: nome, palpite pelo ramo e filiais | Substituído em parte por ADR-0043, ADR-0045 e ADR-0046 |
| [0042](0042-pedidos-do-email.md) | Pedidos do email: a busca parte do gasto, tradutores por loja e layouts que se acumulam | Substituído em parte por ADR-0044 e ADR-0045 |
| [0043](0043-trabalho-em-segundo-plano-por-evento.md) | Trabalho em segundo plano acordado por evento | Substituído por ADR-0045 |
| [0044](0044-pedidos-pelo-modelo-local-e-configuracao-pela-tela.md) | Pedidos do email lidos por um modelo local, e a configuração de Pluggy, email e modelo pela tela Sistema | Substituído em parte por ADR-0045 |
| [0045](0045-eventos-de-dominio.md) | Eventos de domínio com dados, publicados pelo repositório e entregues depois do commit | Aceito |
| [0046](0046-um-nome-mostrado-por-dado.md) | Um nome mostrado por dado: o favorecido e a transação, cada um uma vez | Aceito |
| [0047](0047-fronteiras-do-front.md) | Fronteiras do front verificadas como o ArchUnit no back: dependency-cruiser, ESLint e o que existe congelado | Aceito |
| [0048](0048-contas-a-receber.md) | Contas a receber para o racha: tipo `RECEIVABLE`, uma conta por devedor e a regra do Pix | Aceito |
| [0049](0049-piloto-legivel.md) | O Piloto com o estado num arquivo, sinais por evento e um App que fala na issue | Aceito |
| [0050](0050-alteracao-e-change-set.md) | "Alteração" na tela e "change set" no código, na API e no banco | Aceito |
| [0051](0051-entender-antes-de-decidir.md) | Entender antes de decidir: mapa, prova e debrief no Piloto, num caderno | Aceito |
| [0052](0052-sensores-do-acesso-ao-banco.md) | Sensores do acesso ao banco nos testes (leitura completa, comando repetido, plano, escala), primeiro avisando | Aceito |
| [0053](0053-leituras-da-transacao-do-banco.md) | O que a transação do banco já leu não se relê nela: uma peça presa à transação, esquecida a cada gravação do tipo | Aceito |
| [0054](0054-ollama-ligado-pela-bandeja.md) | O Ollama ligado pela bandeja do Cofre, e a bandeja com um programa companheiro | Aceito |
| [0055](0055-modelo-de-leitura-do-favorecido.md) | O modelo de leitura do favorecido: a identidade da contraparte na resolução gravada, o "Juntar?" por consulta e as funções do Java na conexão do SQLite | Aceito |
