# API do Cofre

As rotas da API, com o que cada uma faz. O contrato formal (tipos, campos, nulidade) é o
[`contrato/openapi.json`](../contrato/openapi.json), gerado do back pelo `OpenApiContratoTest`
([ADR-0032](adr/0032-contrato-gerado-do-openapi.md)); os tipos do front saem dele
(`front/src/app/api/schema.d.ts`). Esta página é o resumo para gente: muda quando uma rota muda.


Valores no sinal do livro, como número JSON; toda escrita devolve o `changeSetId` (para o "Desfazer");
erros no formato `{code, message}`.

| Método | Rota | O que faz |
|---|---|---|
| `GET` `POST` | `/api/accounts` | Uma página de contas e categorias (`klass`, `type`, `ids` (até 100, com as mães), `parentId`, `children`, `tracked`, `includeArchived`, `limit` até 200, `offset`); cria. Nunca o plano inteiro (#558) |
| `GET` | `/api/accounts/options/tops` · `/children` · `/own` · `/search` | O seletor sob demanda: as de topo de uma classe com a contagem de filhas · as filhas de umas mães (`parent`) · as suas contas · a busca pelo caminho (`q`, `direction`) |
| `GET` | `/api/accounts/tree` | A tela Categorias em páginas de linhas (`klass`, `offset`, `limit`): a árvore das ativas, com o lugar entre as irmãs, e depois as arquivadas |
| `PATCH` | `/api/accounts/{id}` | Renomeia, arquiva, restaura |
| `POST` | `/api/accounts/{id}/move` · `/close` | Reordena · encerra |
| `GET` | `/api/accounts/{id}/balance` | Saldo numa data (efetivado ou com pendentes) |
| `GET` `POST` | `/api/accounts/{id}/anchors` | Âncoras, conferência e cobertura · grava uma âncora |
| `GET` `POST` | `/api/transactions` | Transações de um período ou conta · lança à mão |
| `GET` `PATCH` | `/api/transactions/{id}` | Uma transação · nome, anotação, extraordinário |
| `POST` | `/api/transactions/{id}/classify` · `/split` · `/join` · `/separate` | Classificar, dividir, juntar, separar |
| `POST` | `/api/transactions/{id}/split-bill` | Racha: a minha parte numa categoria e uma conta a receber por devedor (ADR-0048) |
| `GET` | `/api/transactions/{id}/history` | A linha do tempo da transação |
| `GET` | `/api/transactions/search` | A busca da tela Transações (sem período, só com `payeeId` ou `categoryId`: de qualquer data, uma página por vez, com `offset`, `limit` e o `total`; `provisional=true`: só as ainda pendentes no banco, as do `provisionalCount` do Mês) |
| `GET` | `/api/transactions/{id}/resolution` | Favorecido, nome e regras que valem para ela |
| `GET` | `/api/transactions/{id}/guesses` | Os palpites de categoria de uma transação, classificada ou não: os mesmos da revisão, até três, só com base |
| `POST` | `/api/transactions/{id}/correction` · `/preview` | A correção da sidebar (escopo só esta, favorecido, regra; "aplicar também" em `adopt`) e a prévia, com as já classificadas à parte |
| `GET` · `POST` | `/api/review` · `/api/review/{id}` | O mês na revisão (pendentes e revisadas; `month` é obrigatório) · classificar na revisão |
| `POST` | `/api/review/{id}/edit` · `/api/review/{id}/edit/preview` | Mudar uma revisada na própria revisão · o que a mudança faz |
| `GET` `POST` | `/api/payees` | Uma página dos favorecidos (`limit`, `offset`, `q`, `filter` = `ALL`/`WITH_RULE`/`NO_RULE`/`MERGE`, `focus` = a página que tem esse favorecido), cada um com o movimento, a ficha da empresa, as contagens por identificador, as sugestões de juntar (sem as dispensadas) e as regras dele; com o total, quantos da lista inteira têm juntar? (o chip, sem o filtro e a busca) e as primeiras regras gerais · cadastra |
| `GET` | `/api/payees/options` | O seletor de favorecido: sem nada, os mais usados (`limit`, até 50); com `q`, os que casam por parte do nome ou do apelido; com `ids` (até 100), esses; cada um com o nome, o outro nome e quantas transações tem, e o total do cadastro |
| `PUT` | `/api/payees/{id}` | Apelido e a conta do favorecido (a regra dele) |
| `POST` | `/api/payees/{id}/merge` · `/separate` | Junta · separa um identificador |
| `POST` | `/api/payees/merge-suggestions/dismissed` | "São diferentes": dispensa a sugestão de juntar pela assinatura |
| `POST` | `/api/payees/standardize` | "Padronizar nomes": grava como apelido o nome do banco escrito direito dos favorecidos sem apelido que não mostram o nome da empresa |
| `GET` | `/api/payees/{id}/history` | A linha do tempo do favorecido |
| `GET` `POST` | `/api/rules` | Uma página das regras na ordem em que valem (`limit`, `offset`, `q`, `filter` = `ALL`/`ON`/`OFF`/`IDLE`), em prosa, com quantas seguem e o lugar de cada uma, o total e as contagens dos filtros (e `recent`, as criadas nos últimos 7 dias) · cria no topo |
| `GET` | `/api/rules/{id}` | Uma regra, com o uso e o lugar dela |
| `PUT` | `/api/rules/{id}/move` | Sobe (`delta` -1) ou desce (1) a regra entre as do escopo (`ALL`, `PAYEE`, `GENERAL`), sem mandar a ordem inteira |
| `PUT` `DELETE` | `/api/rules/{id}` | Edita no lugar · exclui |
| `PUT` | `/api/rules/order` | Nova ordem (todas as regras; a tela já não usa) |
| `POST` | `/api/rules/preview` | Prévia de criar, editar ou excluir |
| `GET` · `POST` | `/api/rules/suggestions` · `/dismiss` | Sugestões de regra · "Não sugerir" |
| `GET` · `POST` | `/api/join-suggestions` · `/dismiss` | Sugestões de junção · "Não é a mesma coisa" |
| `GET` `POST` | `/api/connections` | Conexões com o Pluggy (`limit`, `offset`, como o Histórico) · conecta um item |
| `POST` | `/api/connections/{id}/sync` | Sincronizar agora |
| `GET` `PUT` · `POST` | `/api/connections/settings` · `/test` | A configuração do Pluggy (`clientId`, `itemId`, `since`; o `clientSecret` só de escrita) · testa o que está gravado (ADR-0044) |
| `GET` · `POST` | `/api/orders/{transactionId}` · `/search` | O resultado da busca do pedido do gasto; sem resultado, `NOT_SEARCHED` ou `WAITING` (com o motivo); 404 se não é gasto ou é anterior ao "desde" · "Buscar agora/de novo", síncrono (409 já achado, sem email ou antes do "desde"; 422 não é gasto; 503 fonte fora) |
| `GET` `PUT` · `POST` | `/api/orders/settings` · `/test/{gmail\|ollama\|modelo}` | A configuração do email e do modelo local (a `senhaDeApp` só de escrita) · testa cada parte (ADR-0044) |
| `GET` · `POST` · `PUT` | `/api/orders/ollama` · `/start` · `/startup` | O estado do servidor do Ollama (`RUNNING`, `STARTING`, `STOPPED`, `NOT_INSTALLED`, `NO_TRAY`) e a opção de ligar ao entrar no Windows · pede para a bandeja ligá-lo (409 sem a bandeja ou sem o Ollama instalado) · liga ou desliga a opção (ADR-0054) |
| `POST` | `/api/orders/ollama/tray` | A consulta da bandeja do Cofre a cada 5 s: conta `{installed, launching}` e recebe `{running, startRequested, startOnLogin, address}` (o `host:porta` do endereço de Sistema, só da própria máquina, que a bandeja passa ao servidor pela variável do `ambiente` do manifesto); o pedido de ligar volta em toda consulta até a bandeja contar que subiu o servidor (ADR-0054) |
| `GET` · `POST` | `/api/background` · `/retry` | "Em segundo plano": as publicações que falharam · reenvia na hora as paradas e as que esperam a fonte (ADR-0045) |
| `GET` | `/api/entries/{id}/source-records` | Como veio do banco (o JSON de cada versão) |
| `GET` | `/api/month/{period}` | O Mês |
| `GET` | `/api/trends` | Tendências |
| `GET` · `POST` | `/api/recurring` · `/dismiss` `/restore` | Recorrentes · "Não é recorrente" |
| `GET` | `/api/net-worth` · `/api/accounts/{id}/activity` | Patrimônio · a conta das Contas |
| `GET` | `/api/overview` | O "A fazer" e os meses com a cobertura |
| `GET` | `/api/receivables` | A receber: cada devedor com saldo em aberto, o maior primeiro, e o total (ADR-0048) |
| `GET` · `POST` | `/api/history` · `/api/history/{id}/undo` | Histórico (Sistema; `limit`, `offset` e `upTo`, devolve `{total, newest, changeSets}`) · desfazer (409 com as alterações a desfazer antes) |
| `GET` | `/api/health` | `{status, version, db, memoryMb}` |
| `GET` | `/api/sistema/acesso` | O endereço do Cofre no Tailscale (`tailnetUrl`, ou `null`), para a seção Abrir no celular do Sistema (`/sistema#celular`) |
| `GET` | `/api/sistema/atualizacao` | Versão no ar, a nova (`available`) com as notas, como foi a consulta ao GitHub (`check`) e quando (`checkedAt`), e o estado de uma atualização pedida (`state`, `reason`, `last`) |
| `POST` | `/api/sistema/atualizacao/verificar` | Sem corpo: consulta o GitHub sem esperar o cache de 6 h (no máximo uma vez por minuto) e devolve o mesmo do `GET` |
| `POST` | `/api/sistema/atualizacao` | `{version}`: atualiza para a versão nova que o app mostrou (202; 409 sem a tarefa, com uma em andamento ou com outra versão) |

