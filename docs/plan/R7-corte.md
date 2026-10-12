# R7 — Corte (v1.0.0)

## Objetivo
O app novo vira o Cofre. O jar passa a subir o `CofreApplication`, o que vale do banco antigo é
migrado, e o código antigo sai. A release desta fase é a **v1.0.0**.

## Escopo
- **Migração do `financas.db`** (ferramenta de uma vez, rodada pelo usuário, com backup antes):
  categorias → contas de despesa (hierarquia, ordem, arquivadas); favorecidos (nomes, apelido,
  categoria padrão → conta padrão, "sou eu"); regras (condições e ações, tipo → meio); recorrentes
  ignorados. Decisões de transações antigas (categoria, nome, anotação, extraordinário) só se
  casarem com lançamentos do Pluggy (mesma conta, data, valor, contraparte); o que não casar fica
  listado num relatório.
  *(Mudou na sessão, escolha do usuário; ADR-0022)* Nenhuma decisão das transações do PDF migra:
  valem só as do Pluggy, reclassificadas pelo cadastro migrado. O casamento PDF × Pluggy (valor
  exato, data até 3 dias, porque as datas diferem até 2 dias) serve só para ensinar ao favorecido o
  nome que o Pluggy usa; o que não casa fica no relatório.
- `mainClass` do jar → `dev.financas.boot.CofreApplication`; `subir-financas.bat` aponta para o
  app novo (porta 8081 de volta, se quiser manter a de sempre). *(Escolha do usuário: 8081.)*
- Apagar os pacotes antigos (`domain`, `application`, `infra`, `presentation`), as migrações
  `db/migration`, os testes antigos e o que o front deixou de usar.
- Remover do ArchUnit a regra "nada depende do antigo" (não há mais antigo).
- `docs/dominio.md` reescrito para o modelo novo; `README.md` atualizado; ADRs antigos ganham uma
  nota "substituído pelo ADR-0014" onde couber.
- O `financas.db` antigo fica guardado (não é apagado).

**Testes**
- Migração testada com um `financas.db` de teste montado pelas migrações antigas (antes de
  apagá-las, gerar e guardar o banco de teste como fixture).
- Todos os testes do app novo verdes sem os pacotes antigos.

## Fora do escopo
Funcionalidades novas; cartão; servidor caseiro.

## Checklist
- [x] ferramenta de migração + relatório + teste
- [ ] migração rodada nos dados reais (pelo usuário) e conferida
- [x] jar e `.bat` no app novo
- [x] código, migrações e testes antigos removidos
- [x] ArchUnit ajustado
- [x] `docs/dominio.md`, `README.md`, notas nos ADRs
- [ ] release v1.0.0

## Critério de pronto
O usuário usa o Cofre v1.0.0 com os dados do Pluggy e as categorias, favorecidos e regras
migrados; nenhum código antigo no repositório; CI verde; GitHub Release v1.0.0 com o jar.

## Handoff
_(preencher ao terminar a fase)_
