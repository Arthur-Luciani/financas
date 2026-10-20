// Roteiro de fumaça do comprovar-pr.mjs (usado pelo CI em Linux): sobe a demonstração, tira um print e um GIF.
// Não é o roteiro de nenhum PR: esses vivem com o PR.
export default async ({ page, base, foto, gif }) => {
  await page.goto(`${base}/aprendido`);
  await page.getByRole('heading', { name: 'O que o Cofre aprendeu' }).waitFor();
  await foto('Lista', 'A lista de O que o Cofre aprendeu');
  const fluxo = gif('Fluxo', 'Abrir e fechar um favorecido');
  await fluxo.quadro();
  await page.locator('.list-row').nth(2).click();
  await fluxo.quadro();
  await fluxo.fim();
};
