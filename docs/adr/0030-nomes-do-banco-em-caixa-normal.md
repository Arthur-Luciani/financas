---
status: substituido-em-parte
substituido-por: [46]
---

# ADR-0030: Nomes que o banco manda em maiúsculas

## Status
Aceito (2026-10-20). Não substitui nenhum ADR; complementa o [ADR-0008](0008-favorecidos-e-nomes.md)
(item 3, a origem do nome) e o [ADR-0012](0012-motor-de-regras.md) (item 9, a resolução gravada).
Origem: #145.

**Depois do ADR-0046:** o item 2 (o "Padronizar nomes" propõe também o nome do CNPJ) foi substituído; ele propõe só o nome do banco escrito direito, e o nome do CNPJ vale sem ser gravado. Pelo mesmo motivo (o apelido esconderia o nome do CNPJ), o último período do item 2 também caiu (#464): o favorecido nasce **sem** apelido, e gravar o nome do banco escrito direito é só pelo "Padronizar nomes".

## Contexto
O banco manda os nomes em maiúsculas ("MERCADO BOM PRECO") e as telas os mostravam assim. A primeira
proposta só mostrava o nome formatado, sem gravar nada. Para o dono do Cofre o nome escrito direito
deveria ser **o nome**, não só a exibição, sem apagar o que ele já configurou.

## Decisão
1. **A escrita fica num lugar só**, em Java puro: `DisplayNames` (`classification.domain.payee`). Só
   formata o que vem **todo em maiúsculas**: primeira letra de cada palavra em maiúscula, conectivos em
   minúscula (menos na primeira palavra), siglas curtas sem vogal e sufixos societários como são (`XP`,
   `S A`, `Ltda`). O que já tem alguma minúscula ("iFood") fica como veio. A chave de comparação
   (`CounterpartyNames.key`) não muda.
2. **Favorecidos: o apelido é gravado.** "Padronizar nomes" (em O que o Cofre aprendeu) grava o nome
   escrito direito como apelido, **só** nos favorecidos com apelido vazio, num lote do histórico
   (`PAYEES`, "Padronizar nomes") que se desfaz, depois de uma prévia ("MERCADO → Mercado"). Quem já tem
   apelido não é lido nem escrito. Um favorecido que nasce de um nome em maiúsculas já nasce com o apelido.
3. **Sem favorecido: a resolução grava o nome.** O `Classifier.resolve` formata o nome vindo da fonte
   (ramo `REPORTED`) e a `Resolution` gravada leva o nome formatado. A resolução não é decisão: a subida a
   regrava (só o que mudou), então a escrita muda sem lote nem migração.
4. O que é seu continua exatamente como você escreveu: o título da transação, o nome de uma regra e o
   apelido nunca passam pelo formatador. A correção que reenvia o nome mostrado ("Mercado") não o grava
   como apelido nem como título de regra: ele vale como "o nome da fonte".
5. O original continua em "como aparece no banco" (favorecido) e no registro da fonte (sidebar).

## Alternativas consideradas
- **Só mostrar, sem gravar:** nenhum risco, mas o nome não vira "nome" de nada e a escrita muda junto com
  a regra de formatação sem decisão.
- **Gravar o apelido de todos os favorecidos sem prévia:** mais rápido, mas mexe em nomes às cegas.
- **Migração SQL:** o formatador mora no Java; duas implementações divergiriam.

## Consequências
- Cobre os dois mundos: favorecidos (apelido de verdade, com desfazer) e transações sem favorecido
  (que são a maioria, já que favorecido só nasce quando o usuário configura algo).
- Mudar a regra de escrita muda só o que não é decisão: os apelidos já gravados ficam como foram gravados.
