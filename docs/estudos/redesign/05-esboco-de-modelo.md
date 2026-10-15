# 5. Esboço de modelo

Um modelo pensado no domínio, seguindo as inclinações do documento 4 (sobretudo **D1**
contextos separados e **D3-C** lançamento + operação). É um esboço para discutir. Os nomes
em português são do vocabulário do README; no código seriam os de inglês.

## 5.1 Visão geral

```mermaid
classDiagram
    direction LR

    namespace Livro {
        class Conta {
            id
            nome
            instituicao
            identificacao  "agência/número, final do cartão"
            tipo  "CORRENTE | POUPANCA | PAGAMENTO | INVESTIMENTO | DINHEIRO | CARTAO_CREDITO"
            classe  "ATIVO | PASSIVO, vem do tipo"
            moeda
            noDiaADia  "bool"
            abertaEm
            encerradaEm
            detalhes  "por tipo, ex. termos do cartão"
        }
        class Lancamento {
            id
            contaId
            valor  "com sinal, na perspectiva da conta"
            dataLancamento
            dataOperacao  "compra, pode ser nula"
            status  "PENDENTE | EFETIVADO | REMOVIDO"
            meio  "PIX | TED | BOLETO | DEBITO | CREDITO | TARIFA | RENDIMENTO | ..."
            descricao
            contraparte  "como a fonte informou"
            parcela  "n de m, ou nula"
            operacaoId
        }
        class Operacao {
            id
            data  "a que define o mês, ver D8"
            natureza  "GASTO | RECEITA | TRANSFERENCIA | PAGAMENTO_FATURA | APLICACAO | RESGATE | ESTORNO | AJUSTE"
            origemNatureza  "AUTO | RULE | MANUAL"
            alocacoes  "categoria e valor, hoje sempre 1"
            origemCategoria  "AUTO | RULE | MANUAL"
            extraordinario
            nome
            anotacao
            resolucao
        }
        class AncoraDeSaldo {
            contaId
            data
            saldo
            fonte
        }
    }

    namespace Classificacao {
        class Categoria
        class Favorecido {
            identificadores  "documento, conta, nomes normalizados"
            apelido
            categoriaPadrao
        }
        class Regra
    }

    namespace Fontes {
        class Conexao {
            fonte  "PDF_SANTANDER | PLUGGY | MANUAL"
            idExterno  "item do Pluggy"
            contas  "conta da fonte → Conta"
        }
        class DocumentoDeOrigem {
            hash
            conteudo
        }
        class RegistroDeOrigem {
            conexaoId
            idExterno  "providerId, ou documento e linha"
            payload  "bruto: linha do PDF, JSON"
            recebidoEm
            lancamentoId
        }
    }

    Conta "1" -- "*" Lancamento
    Conta "1" -- "*" AncoraDeSaldo
    Operacao "1" -- "1..*" Lancamento
    Operacao "*" --> "*" Categoria : alocações
    Regra ..> Operacao : classifica
    Favorecido ..> Lancamento : resolve a contraparte
    Conexao "1" -- "*" RegistroDeOrigem
    DocumentoDeOrigem "1" -- "*" RegistroDeOrigem
    RegistroDeOrigem "*" --> "1" Lancamento : vínculo
    Conexao ..> AncoraDeSaldo : informa
```

**Fluxo:**

```mermaid
sequenceDiagram
    participant F as Fonte (PDF / Pluggy)
    participant T as Tradutor da fonte
    participant C as Conciliação
    participant L as Livro
    participant K as Classificação

    F->>T: dado bruto
    T->>C: registros de origem + âncoras
    alt registro novo
        C->>L: lançamento novo → operação nova (1 lançamento)
    else casa com um lançamento
        C->>L: revisão de fatos (status, valor, data), decisões ficam
    else sumiu da fonte
        C->>L: lançamento marcado como removido
    end
    L->>K: operações novas ou com fatos mudados
    K->>K: natureza (AUTO), agrupamento sugerido, categoria (RULE)
    K-->>L: resolução gravada (como a V16)
```

## 5.2 Onde cada comportamento atual vai parar

Os comportamentos do documento 1, no modelo novo.

| Hoje | No modelo | Muda o quê |
|---|---|---|
| E1 importar PDF | **Fontes**: conexão "PDF Santander", tradutor do PDF | Nada para o usuário |
| E2 formato pelo conteúdo | Fontes | Nada |
| E3 conferência de saldos | Tradutor do PDF gera **âncoras** (início, fim, fim de cada dia); a conciliação confere | Passa a valer para o Pluggy (saldo atual) |
| E4 não grava se não confere | Política da conexão PDF | Nada |
| E5 idempotência (conta, mês) | Fontes: id externo do registro (documento + linha; `providerId`) | Dedupe também entre fontes |
| E6 mês faltando, saldo que não encadeia | **Cobertura** da conta entre âncoras | Vale para qualquer fonte |
| E7 PDF e texto guardados | Documento de origem + registro de origem (payload) | O Pluggy guarda o JSON do mesmo jeito |
| E8 reenviar o mesmo PDF | Conciliação | Nada |
| E9 reler o extrato | Reprocessar registros de origem de um documento; revisão de fatos | Igual, mas por registro e não por posição no lançamento |
| E10 anotações coladas | Classificação: anotação da **operação**; o casamento por valor/data continua | Pode usar `paymentData.reason` do Pluggy como anotação automática |
| T1 valor com sinal | Por conta; classe da conta define o sinal do saldo | Cartão passa a funcionar |
| T2 tipo | **Meio** (lançamento) + **natureza** (operação); direção pelo sinal | Ver D4 |
| T3 duas datas | `dataLancamento`, `dataOperacao` no lançamento; `data` na operação | Datas do cartão cabem |
| T4 descrição, favorecido, documento | `descricao` + `contraparte` como a fonte informou (com documento e conta quando há) | Identidade forte |
| T5 nome original | Derivado da contraparte informada, do meio e da natureza | Sem caso especial do Santander |
| T7 fatos × decisões | **Lançamento × operação** | Vira estrutura, não só disciplina |
| C1 `AUTO`/`RULE`/`MANUAL` | Na operação, para categoria **e** natureza | Natureza ganha a mesma proveniência |
| C2 entradas → "Não é gasto" | Natureza RECEITA (`AUTO`) para entrada externa | Sai da categoria |
| C3 estorno Pix | Operação ESTORNO agrupando compra + devolução (`AUTO`, sugerido) | Qualquer meio |
| C4 "sou eu" | Natureza TRANSFERENCIA, deduzida por documento/conta ou pelo cadastro | Sai da categoria |
| C5 favorecido | `Favorecido` com identificadores | Documento antes do nome |
| C6 juntar nomes cortados | Continua para fontes sem documento (PDF) | Raro com o Pluggy |
| C7 genérico | Contraparte informada × real (merchant) | Menos genéricos |
| C8 parece pessoa | `contraparte.tipoPessoa` quando há; heurística como plano B | |
| C9–C13 regras, resolução, prévia, sugestões, reaplicação | Iguais, sobre **operações**. Condições: meio, natureza, conta, contraparte, valor, dia | Novas condições: conta e natureza |
| C14 categorias | Iguais. "Não é gasto" vira **natureza**, não categoria | Ver questão 4 do documento 4 |
| C15–C16 extraordinário, nome, anotação | Na operação | Nada |
| H1–H4 histórico, desfazer, fatos | Iguais. Fatos são do **lançamento**; decisões, da **operação**. Agrupar e desagrupar também são decisões no histórico | Revisão de fato vira rotina (Pluggy) |
| H5–H6 revisão, sidebar | Sobre operações pendentes de classificação | Agrupamento sugerido entra na revisão ("isto é o pagamento da fatura?") |
| L1 Mês | Operações do mês (data D8) com natureza GASTO/RECEITA; transferências fora | Sem `PIX_RETURNED` especial |
| L3 Transações | Lista de operações (com as pernas quando há duas) | |
| L4 Conta | **Por conta**: saldo calculado, âncoras, curva, livro mês a mês | Várias contas; patrimônio = Σ ativos − Σ passivos |
| L5 Tendências | Cobertura no lugar de meses importados | |
| L6 Recorrentes | Operações GASTO; dia pela `dataOperacao` | |
| L7 Visão geral | Cobertura por conta + a revisar | "Importar" vira "conta sem dados desde…" |

## 5.3 Os casos reais no modelo

Valores ilustrativos.

**1. Débito no mercado.** Um registro (linha do PDF ou JSON do Pluggy) → lançamento na
corrente (−87,40, meio DEBITO, contraparte PRIMOR) → operação GASTO, categoria Mercado
(`RULE`, pela categoria padrão do favorecido).

**2. Futebol.** Lançamento na corrente (−55,00, PIX, contraparte Beltrano, CPF quando o
Pluggy trouxer) → operação GASTO; a regra "favorecido Beltrano · R$ 55" dá nome Futebol e
categoria Esporte. Igual a hoje.

**3. Salário.** Lançamento na corrente (+4.100, TED, contraparte o empregador ou você mesmo,
"TED CONTA SALARIO") → operação RECEITA (`AUTO`: entrada externa); a regra de descrição dá o
nome Salário.

**4. Pix para a sua conta em outro banco.**
- Se a outra conta **é acompanhada**: dois lançamentos (−500 na corrente, +500 na outra), uma
  operação TRANSFERENCIA. O agrupamento é **sugerido** pela conciliação (valores opostos,
  datas próximas, contraparte com o seu CPF ou conta de destino conhecida) e confirmado.
  Nenhuma categoria; não entra no Mês.
- Se **não é acompanhada**: um lançamento, operação TRANSFERENCIA (dinheiro saiu do
  patrimônio acompanhado, mas não foi gasto). É o "sou eu" de hoje, sem categoria.

**5. Compra no cartão, 3× de R$ 100, em 28/08.**
- Lançamentos na conta-cartão (passivo): três, um por fatura (é como o Open Finance entrega:
  `chargeIdentificator` 1/3, 2/3, 3/3), ou um de R$ 300 e as parcelas como compromissos.
- Operação: GASTO, categoria da compra. Pela inclinação de D8: data 28/08 (competência); o
  valor que conta no mês depende da escolha do parcelado (questão 2 do documento 4).

**6. Pagamento da fatura em 10/10.** Lançamento na corrente (−300, BOLETO ou débito
automático) e lançamento no cartão (−300 na dívida, `PAGAMENTO`). Operação
PAGAMENTO_FATURA agrupando os dois; soma zero entre as contas suas; **não é gasto**. É o caso
que hoje contaria duas vezes (A7).

**7. Rendimento e aplicação automática.**
- Sem conta de investimento: lançamento na corrente (+3,21, meio RENDIMENTO) → operação
  RECEITA, natureza rendimento.
- Com conta de investimento (questão 3): aplicações e resgates automáticos são
  TRANSFERENCIA corrente ↔ investimento; o rendimento é RECEITA **na conta de
  investimento**. O patrimônio passa a incluir o que está aplicado.

**8. Pix devolvido.** Compra (−22,57) e devolução (+22,57) → uma operação ESTORNO agrupando
os dois (`AUTO`), soma zero, fora do Mês. Igual ao par de hoje, mas como operação, e válido
para o `ESTORNO` do cartão.

**9. Agosto chegou pelo PDF e depois pelo Pluggy.** Os registros do Pluggy casam com os
lançamentos que vieram do PDF (conta, data, valor, contraparte; depois, o id). Cada
lançamento fica com **dois** registros de origem. Nenhuma decisão se perde; o Pluggy
acrescenta o que o PDF não tinha (documento da contraparte, mensagem do Pix).

**10. Pendente que vira efetivado.** Compra no cartão aparece `PENDING` (R$ 49,90); o usuário
categoriza; dois dias depois chega `POSTED` com outro id e R$ 49,99. A conciliação casa os
dois (mesma conta, valor próximo, data próxima, mesma contraparte), o lançamento muda de
status e valor (revisão de fato, no histórico), a operação mantém a categoria.

## 5.4 Invariantes

Do Livro:
1. Todo lançamento pertence a uma conta e a uma operação.
2. Toda operação tem ao menos um lançamento.
3. Operação de natureza interna (TRANSFERENCIA, PAGAMENTO_FATURA, APLICACAO, RESGATE): os
   lançamentos estão em contas suas e somam zero na mesma moeda.
4. Operação ESTORNO: os lançamentos somam zero (ou o estorno é parcial, e a diferença é o
   gasto que ficou).
5. O saldo de uma conta numa data é a soma dos lançamentos efetivados até a data mais o
   saldo de abertura. Uma âncora que não bate é uma divergência a mostrar, não um dado a
   corrigir em silêncio.
6. Lançamento removido pela fonte não conta em saldo nem em análise, mas não é apagado.

Da Classificação (vêm de hoje):
7. `MANUAL` nunca é sobrescrito por regra; vale para categoria e natureza.
8. Operação interna não tem categoria (ou tem só alocação "transferência").
9. Toda decisão passa por um lote do histórico.

De Fontes:
10. Registro de origem é imutável; versão nova é registro novo.
11. Cada registro de origem está vinculado a no máximo um lançamento.
12. Fato do lançamento só muda por revisão vinda de um registro de origem (ou por edição
    explícita de um lançamento digitado).

## 5.5 O que este esboço não resolve

- **Como agrupar** lançamentos em operações (transferência, fatura, estorno): heurística,
  sugestão e confirmação, como o Maybe faz com `Transfer` e `RejectedTransfer`. É o
  algoritmo novo mais importante e merece um estudo próprio.
- **Faturas do cartão** como entidade ou só como visão.
- **Investimentos** além do saldo (cotas, preço, rentabilidade).
- **Migração**: `statement` → conexão PDF + documentos + âncoras; `bank_transaction` →
  lançamento + operação (1:1 no começo); `NOT_SPENDING` → natureza. Seguindo o ADR-0009
  (expandir, depois contrair), dá para fazer em etapas, com o PDF continuando a funcionar.
- **Escolha entre C e B** (documento 4, D3). O esboço é C; B mudaria a seção 5.1 (pernas e
  contas de categoria) e manteria 5.3 quase igual, o que é um bom sinal de que os casos estão
  bem entendidos.

## 5.6 Próximos passos sugeridos

1. Responder as questões do fim do documento 4, principalmente 1, 2 e 4.
2. Um ADR "Livro, Fontes e Classificação" com D1, D2 e D3 decididos.
3. Um estudo curto do **agrupamento de lançamentos** (D3/5.5), com os dados reais: quantas
   transferências próprias, estornos e pagamentos de fatura existem nos meses importados.
4. Um protótipo da integração com o Pluggy **só no contexto de Fontes** (registros de origem
   guardados, nada no Livro), para ver os dados reais do Santander e de um cartão antes de
   fechar o modelo.
