---
status: substituido
substituido-por: [14, 15]
---

# ADR-0001: Arquitetura, fonte de dados e organização por agregado

## Status
Aceito (2026-09-29).

**Depois do corte (v1.0.0, 2026-10-12):** Substituído pelo ADR-0014 e pelo ADR-0015: a fonte é o Pluggy, não o PDF, e os pacotes são por contexto (com as camadas e os sub-pacotes por agregado deste ADR dentro de cada um). O leitor do Santander saiu na v1.0.0 (ADR-0022).

## Contexto
App pessoal, de um único usuário, para responder "para onde foi o meu dinheiro" com o
mínimo de trabalho. Tentativas anteriores (planilha; os repositórios `controle-gastos` e
`financas-pessoais`) morreram porque registrar e categorizar dava trabalho, ou porque o
projeto não passou da infraestrutura.

Os gastos saem da conta Santander por Pix, débito e boleto. O Santander não tem mais
internet banking: a única exportação é o PDF mensal "Extrato Consolidado Inteligente",
emitido só com o mês fechado, e que não traz a mensagem dos Pix.

## Decisões
1. **Stack igual à do drum-coach:** Spring Boot 4.1 (Java 25), SQLite com Spring Data
   JDBC e Flyway, Angular 21 empacotado no jar e um `.bat` para subir. A diferença é que
   há um único entry point, então o jar é o repackaged clássico (`java -jar`). Porta 8081,
   para rodar ao lado do drum-coach.
2. **A fonte é o extrato, não o lançamento manual.** Nada é digitado gasto a gasto: o
   usuário importa o PDF do mês e o sistema categoriza. Como a mensagem do Pix se perde,
   a próxima etapa aceita "anotações rápidas" coladas no import (valor + texto).
3. **Conferência de saldos obrigatória.** Um extrato só é gravado se saldo inicial +
   movimentações = saldo final, conferindo também o saldo impresso ao fim de cada dia.
   Entre extratos, o saldo final de um mês precisa ser o inicial do seguinte; se não for,
   o import acontece, mas com aviso de mês faltando ou de saldo que não encadeia. Isso
   substitui a detecção de buraco por datas, que dá falso positivo em dias sem
   movimentação.
4. **Idempotência por (conta, mês).** Reimportar o mesmo mês não grava nada nem duplica.
5. **Pacotes por aggregate root em todas as camadas** (pedido explícito do usuário,
   diferente do drum-coach, que deixa tudo solto em cada camada):
   `domain.statement`, `domain.transaction`, `application.statement`, ...,
   `infra.statement`, `presentation.web.statement`. No front vale o mesmo: `app/statement`,
   `app/transaction`, `app/review`, com o compartilhado em `app/shared`.
6. **O formato de cada banco fica em `infra`.** O domínio conhece `ParsedStatement` e
   `TransactionKind`; o texto do Santander ("PIX ENVIADO OPEN FINANCE", "DEBITO VISA
   ELECTRON BRASIL"...) só existe em `infra.statement.SantanderStatementParser`.
7. **Dados pessoais fora do repositório.** O banco fica em `~/.financas/financas.db`, e
   extratos reais ficam em `amostras/` (no `.gitignore`). Os testes do parser usam um
   extrato fictício; o teste com os PDFs reais só roda quando `amostras/` existe.

## Consequências
- Outro banco, ou o OFX, é um novo adapter de `StatementReader` em `infra`, sem mexer
  no domínio.
- Dinheiro é `BigDecimal` no domínio e `TEXT` decimal no SQLite, para não passar por
  ponto flutuante.
- O mês corrente não aparece até o extrato fechar. É uma limitação do banco, mitigada
  pelas anotações rápidas.
