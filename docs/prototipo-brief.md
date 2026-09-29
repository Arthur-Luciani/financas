# Brief para protótipo no Claude Design

Cole o texto abaixo no Claude Design.

---

Quero um protótipo clicável (desktop, português do Brasil) de um app pessoal de controle de gastos. Sou o único usuário. Não quero lançar gasto por gasto: uma vez por mês eu importo o extrato do banco em PDF e o app categoriza sozinho, aprendendo com as minhas correções. O objetivo é **saber para onde meu dinheiro vai** com o mínimo de trabalho. O visual deve ser limpo, calmo e sem cara de planilha.

## Fluxo de fechamento do mês (3 telas)

### 1. Importar
- Área para arrastar o PDF do extrato mensal do banco.
- Campo opcional "Anotações do mês": texto colado do meu bloco de notas, uma linha por gasto, com o valor e a descrição. Exemplo:
  ```
  390 aula de bateria
  576,84 pedal e baqueta
  55 racha pizza
  ```
- Resultado depois do import: "Agosto/2026: 41 transações · saldos conferidos ✓ (inicial 28.477,60 → final 22.399,95) · 3 anotações associadas · 9 para revisar".
- Estado de erro: "Saldos não batem: faltou ler alguma transação" e "Falta o extrato de julho (o saldo inicial não bate com o final anterior)".

### 2. Revisar (a tela mais importante: precisa ser rápida)
- Fila só com o que o app não soube categorizar sozinho.
- Cada item mostra data, descrição, valor e, se houver, a anotação associada (ex.: "📝 aula de bateria").
- Categorizar com **um clique** (botões/chips de categoria, com atalhos de teclado).
- Depois do clique, um feedback: "Aprendi: GIASSI SUPERMERCADOS → Mercado". Transações iguais saem da fila juntas.
- Para favorecidos genéricos (ex.: "PIX Marketplace", Pix para pessoa física) o app **não** cria regra automática; categoriza só aquele item.
- Opção de marcar como **"extraordinário"** (gasto grande e pontual).
- Barra de progresso: "6 de 9 revisados".

### 3. Mês
- Seletor de mês.
- Total gasto no mês, **com e sem extraordinários** (ex.: R$ 12.293 no total, R$ 2.834 sem a bateria).
- Gastos por categoria (barras horizontais ordenadas por valor). Clicar numa categoria abre a lista das transações dela.
- Entradas (salário) aparecem separadas, e não misturadas com os gastos.

## Categorias
Mercado · Restaurantes e lanches · Transporte · Moradia e contas · Lazer · Hobbies/Música · Compras · Saúde · Pessoas · Outros · Não é gasto

## Dados de exemplo (agosto/2026)
| Data | Descrição | Valor | Categoria sugerida |
|---|---|---|---|
| 03/08 | Débito · GIASSI SUPERMERCADOS | -9,90 | Mercado |
| 04/08 | Pix · PIX Marketplace | -132,44 | (revisar) |
| 06/08 | TED salário | +3.986,29 | Não é gasto (entrada) |
| 08/08 | Débito · NordenBlumenau (4x) | -36,00 / -28,00 / -22,00 / -12,00 | (revisar) |
| 08/08 | Pix · UBER DO BRASIL | -8,58 | Transporte |
| 10/08 | Pix · Pessoa A | -55,00 | (revisar) · 📝 racha pizza |
| 12/08 | Pix · INGRESSO COM LTDA | -30,00 | Lazer |
| 13/08 | Débito · Cloudpark | -8,00 | Transporte |
| 13/08 | Débito · REFEICOES M M LTDA | -31,46 | Restaurantes e lanches |
| 13/08 | Pix · REK PARKING | -25,00 | Transporte |
| 15/08 | Débito · REDE DE POSTOS R LTDA | -315,22 | Transporte |
| 16/08 | Débito · NOSSA COZINHA E BAR | -126,50 | Restaurantes e lanches |
| 18/08 | Pix · PIX Marketplace | -576,84 | (revisar) · 📝 pedal e baqueta |
| 18/08 | Pix · PIX Marketplace | -645,05 | (revisar) |
| 18/08 | Pix · Pessoa B | -390,00 | (revisar) · 📝 aula de bateria |
| 19/08 | Pix · PIX Marketplace | -22,57 | estornado em 26/08 |
| 20/08 | Pix · Pessoa C | -31,75 | (revisar) |
| 21/08 | TED salário | +2.201,00 | Não é gasto (entrada) |
| 21/08 | Débito · MILKY LOVER LTDA | -28,00 | Restaurantes e lanches |
| 24/08 | Pix · ZAMP S A | -55,90 | Restaurantes e lanches |
| 27/08 | Pix · Pessoa D | -24,00 | (revisar) |
| 31/08 | Pix · Pessoa E | -9.459,00 | Hobbies/Música · extraordinário (bateria) |
