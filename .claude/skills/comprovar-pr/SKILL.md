---
name: comprovar-pr
description: Comprova um PR que muda o que se vê com prints ou GIF da demonstração (jar da branch, Playwright headless), publica as imagens na branch pr-assets e comenta no PR. Use quando o pedido for "prints", "vídeo", "comprovar", "evidência" ou "anexar imagens" num PR, em qualquer ambiente (Windows, Linux, sessão remota).
---

# Comprovar um PR com a demonstração

O procedimento completo está em `docs/plan/processo.md`, item 8 (issue #164). Resumo para executar:

1. `node tools/comprovar-pr.mjs checar`. O que faltar vem com o comando que corrige
   (`npm ci --prefix tools`, `npx --prefix tools playwright install chromium`, JDK 25, `gh auth login`).
   Instalar o Chromium baixa um navegador: diga ao usuário antes.
2. Escreva o roteiro (fora do repositório, p.ex. no diretório de rascunho da sessão):

   ```js
   export default async ({ page, base, foto, gif }) => {
     await page.goto(`${base}/aprendido`);
     await foto('Lista', 'O que a imagem prova, numa linha');
     const fluxo = gif('Fluxo', 'Abrir e salvar um favorecido');
     await fluxo.gravar(async () => {          // filma em ~6 FPS enquanto a ação roda
       await page.locator('.list-row').nth(2).click();
       await page.waitForTimeout(900);
     });
     await fluxo.fim();                          // (quadro() tira um quadro avulso, para passos)
   };
   ```

   Os dados são os da demonstração; mire no que o PR muda. Celular: `--celular`.
3. `node tools/comprovar-pr.mjs tudo <PR> roteiro.mjs --rodape "<atribuição do PR>"` (monta o jar, sobe a
   demo, captura, publica na `pr-assets`, comenta e encerra, mesmo em caso de erro). Por etapas:
   `subir`, `capturar`, `publicar`, `encerrar`.
4. **Olhe as imagens antes de publicar** (Read no PNG): print no meio do carregamento ou sem a mudança não
   prova nada. Publicar comenta no PR: só depois de conferir e com o pedido do usuário.
5. Repita o link do comentário na resposta e diga o que cada imagem mostra.

Regras: só dados da demonstração, nunca do Cofre real (o script recusa porta sem `demo: true`); PR que não
aparece na demo diz isso no corpo em vez de ter print; MP4 inline só arrastando para o comentário (manual);
a branch `pr-assets` é só de anexos e a pasta do PR sai quando ele é mergeado ou fechado (`limpar <PR>`).
