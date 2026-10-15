---
status: substituido
substituido-por: [20]
---

# ADR-0006: Anotações rápidas associadas pelo valor

## Status
Aceito (2026-09-29).

**Depois do corte (v1.0.0, 2026-10-12):** Substituído: as anotações coladas no import saíram com o PDF (ADR-0020, item 6). A anotação é editada na sidebar.

## Contexto
O extrato do Santander só sai com o mês fechado e não traz a mensagem do Pix. Um mês
depois, "Pix · Pessoa B · R$ 390" vira um mistério. O usuário já anota os gastos onde
costuma escrever (bloco de notas, WhatsApp para si mesmo).

## Decisões
1. **A anotação é um comentário da transação** (`bank_transaction.note`). Ela não
   categoriza sozinha: aparece em destaque na revisão, que é onde o usuário precisa
   lembrar o que foi, e também nas Transações, no Mês e na gaveta.
2. **Formato livre, uma linha por gasto:** valor e o que foi, com data opcional:
   `390 aula de bateria`, `576,84 pedal`, `R$ 55 - racha pizza`, `18/08 1.234,50 conserto`.
   Linhas que não dá para entender voltam listadas.
3. **Associação pelo valor** (e pela data, se houver, que pode ser a do lançamento ou a da
   compra no débito), com as saídas preferidas às entradas:
   - uma candidata: associa;
   - mais de uma: **o usuário escolhe entre as candidatas**; nada é adivinhado;
   - nenhuma: volta listada para conferir.
4. **Colar de novo não duplica:** a transação que já tem aquele texto conta como associada.
5. O modal de import associa as anotações depois de gravar o mês, tanto num import novo
   quanto num "já importado". Dá para anotar um mês antigo reenviando o PDF com as notas.

## Consequências
- `POST /api/notes/{mês}` associa; `PUT /api/transactions/{id}/note` define ou remove
  (escolha entre candidatas). Desde 2026-09-29 a gaveta só mostra a anotação, sem
  editar: o campo pesava na gaveta, que precisa caber na tela sem scroll.
