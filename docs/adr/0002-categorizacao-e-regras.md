---
status: substituido-em-parte
substituido-por: [14, 17, 33]
---

# ADR-0002: Categorização automática, regras aprendidas e revisão

## Status
Aceito (2026-09-29).

**Depois do corte (v1.0.0, 2026-10-12):** Substituído em parte pelo ADR-0014: a categoria é uma conta de despesa ou de receita e o "Não é gasto" saiu (virou natureza). A cascata de classificação está no ADR-0017; `AUTO`, `RULE` e `MANUAL` continuam.

**Sem favorecido genérico (2026-10-23):** Substituído em parte pelo [ADR-0033](0033-classificacao-previsivel.md), item 1: o favorecido genérico (PIX Marketplace) deixou de existir (#257). O padrão do "Lembrar" só olha a heurística de pessoa, e qualquer favorecido pode ter categoria padrão.

**Sem a heurística de pessoa (2026-10-25):** o `looksLikePerson` saiu (#287): o tipo vem só da fonte, e sem ele a contraparte conta como pessoa. Veja `docs/heuristicas.md`.

## Contexto
Categorizar à mão foi um dos motivos de o usuário abandonar as planilhas. O app precisa
aprender com as decisões do usuário, mas sem aprender errado nos casos em que o mesmo
favorecido significa coisas diferentes (Pix para pessoas, compras via Mercado Pago).

## Decisões
1. **Três origens de categoria** (`CategorySource`):
   - `AUTO`: decidida pelo sistema pela natureza da transação. Entradas (salário, Pix/TED
     recebido, rendimento) e o par estorno + Pix original vão para "Não é gasto".
   - `RULE`: vem de uma regra aprendida (favorecido → categoria).
   - `MANUAL`: escolhida pelo usuário para esta transação. Nenhuma regra a sobrescreve.
2. **A regra é por favorecido normalizado** (`Counterparty.key`: maiúsculas, sem acento,
   sem pontuação). Não depende do tipo (débito ou Pix) nem do valor.
3. **"Lembrar" é uma escolha explícita na revisão** (opção (b) escolhida pelo usuário).
   Por padrão fica marcado para estabelecimentos e desmarcado para Pix/TED que parece ir
   para uma pessoa (heurística `Counterparty.looksLikePerson`) e para favorecidos
   genéricos (PIX Marketplace). A heurística só define o padrão, e o usuário sempre pode
   inverter (tecla `L`).
4. **Com "lembrar", a regra vale na hora:** as outras pendentes do mesmo favorecido são
   categorizadas junto e "saem da fila". O desfazer reverte exatamente o que a decisão
   mudou (as transações e a regra criada).
5. **A correção no Mês tem dois escopos:** "só esta" (vira `MANUAL`) ou "sempre para este
   favorecido" (atualiza ou cria a regra e muda junto todas as transações `RULE` e as
   pendentes do favorecido, de qualquer mês; as `MANUAL` são preservadas).
6. **"Extraordinário" é um marcador da transação, não uma categoria.** A bateria continua
   em Hobbies/Música, mas fica fora do total "dia a dia".
7. **A categorização automática também roda na subida do app.** Só mexe em pendentes e é
   idempotente, então extratos importados antes desta versão são categorizados sem
   precisar reimportar.

## Consequências
- Uma regra ruim se corrige de um lugar só (o Mês), e o efeito é retroativo para o que
  seguia a regra.
- A chave do favorecido não é gravada no banco: é calculada em Java. Com o volume de um
  usuário (dezenas de transações por mês) isso não pesa, e dispensa migração de dados
  quando a normalização mudar.
