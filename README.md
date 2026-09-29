# financas: "Para onde foi"

Controle pessoal de gastos a partir do extrato do banco. Uma vez por mês você importa o
PDF do extrato; o sistema confere os saldos, guarda as transações e, nas próximas etapas,
categoriza sozinho, aprendendo com as suas correções.

As decisões de arquitetura estão em `docs/adr/`; leia antes de mexer na estrutura.
O protótipo das telas está no Claude Design (projeto "Financas").

## Estrutura

```
financas/
├── back/    # Spring Boot (Java 25): domain / application / infra / presentation.web,
│            # cada camada com sub-pacotes por agregado (statement, transaction, ...)
├── front/   # Angular 21: app/statement, app/transaction, app/review, app/shared
├── docs/adr/
└── amostras/  # extratos reais (NO .gitignore, nunca commitar)
```

## Estado atual

- Importação do PDF mensal do Santander ("Extrato Consolidado Inteligente") com
  conferência de saldos, inclusive do saldo de cada dia. Extrato que não confere não é
  gravado.
- Reimportar o mesmo mês não duplica nada. Há aviso quando falta um mês entre os
  extratos importados ou quando os saldos de meses vizinhos não encadeiam.
- Tela **Importar** funcional; tela **Mês** com totais (gasto e entradas) e a lista de
  transações.
- **Próximo:** categorias, fila de revisão com regras aprendidas, visão por categoria
  com e sem extraordinários, anotações rápidas e correção de categoria.

## API

| Método | Rota | O que faz |
|---|---|---|
| `POST` | `/api/statements` (multipart `file`) | Importa um extrato; `status` = `IMPORTED` \| `ALREADY_IMPORTED` \| `BALANCE_MISMATCH` |
| `GET` | `/api/transactions?period=2026-08` | Transações do mês |
| `GET` | `/api/health` | Health check |

## Pré-requisitos

- **JDK 25.** O `java` do PATH nesta máquina é o 23; o `.bat` usa o caminho completo
  (`C:\Users\Dell\.jdks\temurin-25.0.2`). O `mvn` já usa o JDK certo via `JAVA_HOME`.
- Maven. Node e npm são baixados pelo próprio build (`frontend-maven-plugin`).

## Como rodar

```powershell
cd back
mvn clean install                                   # builda front + back e roda os testes
mvn install -Dskip.installnodenpm -Dskip.npm        # só o back (mais rápido)
```

Depois, dê dois cliques em `subir-financas.bat`, que sobe o jar e abre
http://localhost:8081.

Os dados ficam em `%USERPROFILE%\.financas\financas.db`. Para usar outro arquivo:
`-Dfinancas.data.db-path=...`.

### Front em modo dev

```powershell
cd front
npm install
npm start          # http://localhost:4200, com proxy de /api para :8081
```

## Testes

- `SantanderStatementParserTest`: parser contra um extrato fictício (`SantanderFixture`).
- `RealSampleStatementTest`: lê todo PDF em `amostras/` e exige saldos conferindo ao
  centavo; é pulado se a pasta não existir.
- `StatementApiIntegrationTest`: ponta a ponta via HTTP com SQLite temporário.
