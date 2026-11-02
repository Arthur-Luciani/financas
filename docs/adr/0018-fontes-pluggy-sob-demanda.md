---
status: substituido-em-parte
substituido-por: [21]
---

# ADR-0018: Fontes: o Pluggy sob demanda, conciliação por janela

## Status
Aceito (2026-10-10). Implementado na R4. Detalha o ADR-0014 (item 8, fontes separadas do domínio;
item 10, pendente → efetivado) para o Pluggy, e usa o histórico do ADR-0016 e a classificação ao fim
do lote do ADR-0017. A primeira sincronização pode começar num início escolhido pelo usuário (ADR-0021).
O `pluggy.properties` agora também se grava pela seção Configuração da tela Sistema ([ADR-0044](0044-pedidos-pelo-modelo-local-e-configuracao-pela-tela.md)); o arquivo continua sendo a fonte e a decisão não muda.

## Contexto
O Cofre roda local, sem URL pública: o webhook do Pluggy (o caminho que a documentação recomenda
para criar, atualizar e apagar transações) não chega. O uso é pessoal, pelo **Meu Pluggy**: gratuito,
até 5 conexões, o item é atualizado pelo Pluggy uma vez por dia e **não aceita atualização pedida**
(`PATCH /items` não vale). Os dados reais do Santander (12 meses, 460 transações) mostraram que o Meu
Pluggy não manda `providerId`, nem `balance` por transação, nem pendentes naquele retrato, e que o
nome da contraparte muitas vezes só está na descrição.

Faltava decidir: quando sincronizar, como saber que algo sumiu sem o aviso do webhook, como casar o
pendente que volta efetivado com outro id, que dia vale o saldo do retrato, e se o que chega da fonte
entra no histórico.

## Decisões

### 1. Sincronizar sob demanda, com uma verificação leve
- Na **subida** do app, no **"Sincronizar agora"** (`POST /api/connections/{id}/sync`) e, com o app
  ligado, a cada **1 h** (`cofre.pluggy.sync.interval`). Escolha do usuário.
- A verificação periódica lê só o item: as transações são buscadas quando o `lastUpdatedAt` dele
  avançou desde a última leitura (`Connection.hasNewData`). Nunca enquanto o Pluggy está atualizando.
  O botão lê mesmo sem novidade.
- O Cofre nunca escreve no Pluggy. Webhook fica para o servidor caseiro, quando houver URL pública.

### 2. Lê fora da transação de banco, aplica num lote `SYNC`
- A leitura da fonte (HTTP) vem antes; a aplicação é uma transação de banco e **um lote** com a causa
  nova `ChangeCause.SYNC`, que fica no histórico e **não se desfaz** (fato, como a âncora).
- A criação das transações **entra no lote** (no v0 o import não entrava): é o que faz o
  `ClassifyOnBatchClose` (ADR-0017) classificar o que chegou, sem as Fontes dependerem da
  Classificação. A revisão de fato e a remoção também ficam no lote, e a linha do tempo da transação
  as mostra.
- Uma sincronização por vez (a segunda recebe 409).

### 3. Conciliação pura, por janela
`Reconciliation` (domínio de `sources`) recebe os fatos já vinculados à conexão, o que veio e a
janela consultada, e decide para cada um: novo, revisão, o mesmo de antes ou removido. O casamento:
1. pelo id da fonte; 2. pelo `providerId`; 3. o **pendente que sumiu** com a transação nova mais
parecida: mesma direção, valor até 1% ou R$ 1 de diferença, data até 5 dias e contraparte que não
se contradiz (documento, senão nome normalizado; o que falta não conta). É o caminho que vale para o
Meu Pluggy, que não manda `providerId`.
- **Janela:** a primeira leitura de uma conta pede 12 meses; as seguintes, 30 dias ou desde a
  véspera do pendente mais antigo ainda aberto. O que já foi visto **dentro da janela** (sem o
  primeiro dia, por causa do fuso) e não veio é marcado `REMOVED`; volta por revisão se reaparecer.
  Remover de uma transação juntada é avisado (`removedFromJoined`).
- **Enquanto o Pluggy atualiza o item, nada é lido** (nem pelo botão, que responde 409): o que ele tem
  pode estar pela metade, e a ausência viraria remoção. A transação que o Cofre não entende fica de
  fora (registro guardado, aviso no log), sem parar as outras.
- Propriedade jqwik: o mesmo retrato duas vezes não muda nada, e nenhum fato some.

### 4. A fonte não muda a data da operação
A revisão muda o lançamento de fato (valor, data na conta, status, meio, descrição, contraparte); a
data da operação da transação fica a do primeiro registro (a da compra, no pendente).

### 5. A âncora do retrato é o fim do dia anterior
O saldo que o Pluggy informa é o do momento do retrato, e o dia do retrato ainda pode receber
lançamentos. A âncora é gravada no **fim do dia anterior**, com o saldo menos o que a fonte efetivou
no dia do retrato ou depois. Sem isso, a âncora de "hoje" viraria divergência na leitura seguinte. A
abertura é recalculada pela âncora mais antiga a cada sincronização (o que resolve o lançamento que
chega antes da primeira âncora). O `balance` por transação não é usado (o Meu Pluggy não manda).

### 6. Registro de origem só de inclusão
`source_record` guarda o JSON como chegou, com o digest. A mesma versão (conexão, tipo, id, digest)
não entra duas vezes; a versão nova é outra linha; o banco recusa `UPDATE` e `DELETE`. O vínculo com o
lançamento de fato é gravado junto (o mesmo id da fonte sempre aponta para o mesmo lançamento).

### 7. O mapa de contas
A conta corrente vira uma conta do Livro na primeira leitura (nome do banco, ou o da fonte, único
sem caixa); os outros tipos ficam no mapa como ignorados (cartão, nesta fase). Um vínculo não muda.

### 8. Credenciais fora do repositório e do banco
`PLUGGY_CLIENT_ID`/`PLUGGY_CLIENT_SECRET`, ou `~/.financas/pluggy.properties` (`clientId`,
`clientSecret` e o `itemId`, que a subida conecta sozinha). O arquivo é relido a cada pedido. A
`apiKey` fica só em memória (renovada antes das 2 h; recusada, autentica de novo uma vez). Os testes
nunca leem as credenciais da máquina nem chamam o Pluggy (o `FlowTest` desliga tudo; as Fontes usam o
Pluggy falso).

## Consequências
- O Mês fica no máximo um dia atrás do banco (o ritmo do Meu Pluggy), e o app não precisa estar
  ligado na hora em que o Pluggy atualiza.
- O lote `SYNC` não se desfaz e, pelo conflito por estado (ADR-0016), uma decisão tomada numa
  transação que depois foi revisada pela fonte também deixa de poder ser desfeita.
- Remover um lançamento anterior à âncora mais antiga muda o saldo de abertura, não o saldo
  conferido: a âncora é fato da fonte.
- Um lançamento que some fora da janela de 30 dias não é percebido.

## Referências
- Pluggy: Meu Pluggy (uso pessoal), ciclo de vida do item, `GET /v2/transactions` (cursor),
  transações (pendente → efetivado, ids que mudam, remoções que voltam).
- ADR-0014, ADR-0016, ADR-0017; `docs/plan/reescrita/R4-fontes-pluggy.md` (handoff, com o contrato da API).
