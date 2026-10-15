---
status: substituido
substituido-por: [14]
---

# ADR-0005: Identificar o extrato pelo conteúdo e o banco na conta

## Status
Aceito (2026-09-29). Complementa o ADR-0001.

**Depois do corte (v1.0.0, 2026-10-12):** Substituído pelo ADR-0014 (item 9): o PDF deixou de ser fonte, e o leitor saiu na v1.0.0 (ADR-0022).

## Contexto
O leitor entregava todo arquivo ao parser do Santander. Ele só recusava algo por falha
indireta (o texto não tinha "SALDO EM dd/mm") ou pela conferência de saldos. Além disso, a
conta era identificada só por agência/número ("0938/01.027295-4"): uma conta de outro banco
com o mesmo número colidiria, e o import diria "já importado".

Os metadados do PDF (`Producer`, `Creator`, `Title`) foram descartados como forma de
identificação: são opcionais, vêm da ferramenta que gerou o arquivo (não do banco) e se
perdem ao reexportar.

## Decisões
1. **Tipo do arquivo pelos bytes**, nunca pelo nome ou extensão: PDF pelo cabeçalho
   `%PDF-`; OFX por `OFXHEADER`/`<OFX>`, reconhecido mas recusado com mensagem clara até
   ser suportado; qualquer outra coisa é "não é um PDF de extrato".
2. **Formato pelo conteúdo:** cada formato implementa `StatementFormat`
   (`recognizes(texto)`, `parse(texto)`, `description()`). O Santander mensal é reconhecido
   por marcas do próprio extrato: "EXTRATO CONSOLIDADO INTELIGENTE" e o código de layout
   "Extrato_PF_A4_Inteligente". PDF que nenhum formato reconhece recebe a lista de
   formatos suportados.
3. **O banco faz parte da identificação da conta:** `santander:0938/01.027295-4`. A migração
   V4 prefixa os extratos já importados (até então só havia o Santander).
4. A conferência de saldos continua sendo a garantia final de que a leitura está completa.

## Consequências
- Suportar outro banco (ou o OFX) é um novo bean `StatementFormat` em
  `infra.statement`, sem mexer no domínio nem no caso de uso de import.
