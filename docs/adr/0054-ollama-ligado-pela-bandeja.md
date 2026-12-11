---
status: aceito
---

# ADR-0054: O Ollama ligado pela bandeja do Cofre, e a bandeja com um programa companheiro

## Status
Aceito (2026-12-10). Origem: [#554](https://github.com/Arthur-Luciani/financas/issues/554), decidido com o usuário no
comentário de 2026-12-05. Completa o [ADR-0044](0044-pedidos-pelo-modelo-local-e-configuracao-pela-tela.md) (o Ollama
continua fora do instalador e opcional; agora há como ligá-lo) e o [ADR-0025](0025-servico-instalador-e-atualizacao.md)
(item 7, a bandeja: o menu ganha o programa companheiro do app). O item 5 (a porta do endereço de Sistema) veio da
[#620](https://github.com/Arthur-Luciani/financas/issues/620).

## Contexto
Depois que o PC reinicia, o Ollama não sobe sozinho: a busca dos pedidos do email falha com "o Ollama não está no ar" e
espera, no recuo (ADR-0045), até alguém abrir o Ollama. Abrir o app dele também abre a janela de chat, e o que se quer é só
o servidor no ar.

O Cofre roda como serviço (`NT SERVICE\cofre`): não enxerga o perfil do usuário (`%USERPROFILE%\.ollama\models`, a GPU e
o programa em `%LOCALAPPDATA%`) nem abre processo na sessão de ninguém. Quem já roda na conta do usuário, no login, é a
bandeja (tarefa do grupo Usuários, ADR-0025, item 7).

## Decisão

### 1. Quem liga é a bandeja; o serviço guarda o pedido e a opção
- A bandeja sobe `ollama serve` **escondido** (sem janela, sem o ícone do Ollama, o que um `ollama.exe` console dá), na conta
  de quem entrou no Windows, com os modelos e a GPU do perfil. Nunca o fecha.
- O serviço **não liga nada**. Ele mede se o Ollama responde (o `GET /api/tags` que o teste de Sistema já faz), guarda o
  **pedido de ligar** (na memória: ele vale 90 s e a bandeja o vê em até 5 s) e a **opção** de ligar sozinho.
- A conversa é uma consulta que a bandeja já faz de 5 em 5 s, agora também ao app: `POST /api/orders/ollama/tray` com
  `{installed, launching}` (se achou o programa e se acabou de subir o servidor) e a resposta
  `{running, startRequested, startOnLogin, address}` (o `address` é o item 5). O pedido é entregue em toda consulta **até a bandeja contar que subiu o
  servidor** (`launching`), e não ao ser entregue: uma resposta perdida (a consulta do serviço ao Ollama pode demorar mais
  que o prazo da bandeja) não perde o pedido, e ela não sobe o servidor duas vezes. Se o Ollama responde antes, o pedido
  acaba; se a bandeja falha ao subir, ela só tenta de novo depois de 90 s.
- Só a bandeja sabe se o Ollama está **instalado** (o serviço não vê o perfil), então o estado do serviço sai do que ela
  contou: sem fala dela há 30 s, o estado é `NO_TRAY` e o cartão diz "não dá para ligar agora" (ninguém entrou no Windows,
  ou ela foi fechada). Os estados são `RUNNING`, `STARTING`, `STOPPED`, `NOT_INSTALLED` e `NO_TRAY`, derivados dos fatos e do
  relógio (`OllamaServer`, no domínio), nunca guardados.

### 2. A opção de ligar sozinho: no login, desligada, só em Sistema
- **Ligar o Ollama quando o PC ligar** fica só em Sistema, no cartão do modelo local, e **começa desligada**. É a chave
  `ligarOllama=true` do `email.properties`, ao lado do `ollama` e do `modelo`; a bandeja só lê o valor, pela resposta da consulta.
- É **no login, não no boot**: a bandeja já abre na conta do usuário, então não precisa de tarefa S4U nova. Se o PC reinicia e
  ninguém entra no Windows, o Ollama fica fora até alguém entrar.
- Vale **uma vez por bandeja**, na primeira resposta depois de 15 s (o app do Ollama, se ele mesmo sobe no login, ganha esse
  tempo para trazer o servidor): se o servidor já estava no ar, ou se a pessoa o desligou depois, a bandeja não o liga de novo.
  Ligar de novo é o item do menu ou o **Ligar agora**.
- O servidor que a bandeja sobe escuta no endereço de Sistema, não só na porta padrão (11434): veja o item 5.

### 3. A bandeja continua genérica: o `app.json` declara o companheiro
O código comum (`installer/tray/DomusTray.cs`) não cita o Ollama. O manifesto ganha um campo opcional:

```json
"companheiro": {
  "nome": "Ollama",
  "api": "/api/orders/ollama/tray",
  "executaveis": ["%LOCALAPPDATA%\\Programs\\Ollama\\ollama.exe", "%ProgramFiles%\\Ollama\\ollama.exe"],
  "argumentos": "serve",
  "ambiente": "OLLAMA_HOST"
}
```

O instalador o copia para o registro do app (`ProgramData\Domus\apps\<id>.json`, como o `atalhos` e a `atualizacao`), com a
`api` já na porta do app. A bandeja procura o programa no primeiro caminho que existe (variáveis do Windows valem), conta o
que achou à `api`, mostra "Ollama · no ar / fora do ar / ligando… / não instalado" e **Ligar o Ollama** no menu, e sobe o
programa com os `argumentos` e, se o registro declara o `ambiente`, a variável de ambiente do item 5. O contrato da `api` é o do
item 1; um app que declare um companheiro o implementa. O `ambiente` é opcional e só pode ser o nome de uma variável
(`[A-Za-z_][A-Za-z0-9_]*`); o motor recusa o manifesto que declara outra coisa.

### 4. O que não muda
- O Ollama continua **opcional e fora do instalador** (ADR-0044): sem ele instalado, a bandeja não tenta ligar nada, e o
  menu e o cartão dizem "não instalado".
- O endereço continua só na própria máquina (ADR-0044, item 1).
- Quando o Ollama passa de fora para no ar (visto pela consulta da bandeja ou pela tela), as buscas do pedido que esperavam a
  fonte são reenviadas na hora (`OrderSearchWaits.sourceIsBack`, a mesma retomada do "Tentar de novo", #550), sem esperar o
  recuo.
- Teste nenhum chama o Windows nem o Ollama: os fluxos usam o `FakeOllama` e fazem a consulta da bandeja; o Pester cobre o
  manifesto e o registro com `Mock`. O que só roda no Windows (compilar a bandeja, subir o servidor de verdade) se confere à
  mão no PC (`docs/operacao.md`).

### 5. O servidor sobe no endereço de Sistema (#620)
O endereço que vale para o Cofre é o `ollama` de Sistema (`email.properties`), que pode ter outra porta (por exemplo
`http://127.0.0.1:11500`). O `ollama serve` sem nada escuta na 11434, e o servidor que a bandeja subisse ali não responderia
no endereço configurado: o estado voltaria a "fora do ar" depois de uns 45 s, o **Ligar agora** continuaria oferecido e cada
tentativa subiria mais um servidor. Por isso:
- O serviço diz à bandeja o **`host:porta`** do endereço que vale agora, no campo `address` da resposta da consulta (a porta do
  endereço; sem porta, a do esquema, 80 ou 443, que é onde o cliente do Cofre conecta). É a mesma leitura do arquivo que o resto
  do Cofre faz, a cada consulta, então mudar o endereço em Sistema vale na tentativa seguinte, sem reiniciar nada.
- O manifesto diz **como** passá-lo: o `ambiente` do companheiro é o nome da variável de ambiente (`OLLAMA_HOST`, que o
  `ollama serve` lê). A bandeja a define no processo que sobe, com o valor do `address`; não cita o Ollama. Sem `ambiente`, sem
  `address` ou com um `address` que não seja da própria máquina, ela não define nada e o programa sobe com o padrão dele.
- **O endereço continua só na própria máquina** (ADR-0044, item 1), em duas camadas: o serviço só devolve `address` quando o
  endereço é `localhost`, `127.0.0.1` ou `::1` (`OllamaAddress.hostAndPort`; o arquivo editado à mão com um endereço de fora
  vale o padrão, como no resto do Cofre), e a bandeja confere de novo e ignora o que não for desse formato.
- Uma variável `OLLAMA_HOST` que a pessoa tenha no Windows não vale para o servidor que a bandeja liga, desde que ela receba
  o `address` e o registro declare o `ambiente`: vale o endereço de Sistema, que é onde o Cofre procura. Sem um dos dois (um
  serviço antigo, por exemplo), o servidor herda a variável da pessoa, como qualquer processo dela.
- Ligar **a pedido** (o item do menu) confere o endereço na hora, com uma consulta nova, em vez de usar a da última rodada de 5 s:
  quem acabou de mudar a porta em Sistema não sobe o servidor na antiga.

## Consequências
- O menu da bandeja e o cartão de Sistema mostram o mesmo estado, que sai do mesmo cálculo.
- Com a bandeja fora (ninguém logado), o cartão não promete ligar: o `POST /api/orders/ollama/start` responde 409 com o motivo.
- O serviço e a bandeja ganham uma dependência de contrato (a `api` do companheiro); o manifesto a declara num lugar só.
- Um segundo app do Domus com companheiro reaproveita a bandeja sem mexer no código dela.

## Fora
Ligar o Ollama antes do login (tarefa S4U, GPU e modelos do perfil não funcionam como serviço), instalar ou atualizar o
Ollama pelo Cofre, baixar o modelo pela tela, o ícone do Ollama na bandeja, desligar o Ollama pelo Cofre.
