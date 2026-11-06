// O roteiro de o-cofre-e-o-mundo.svg (tools/diagramas/animacao.mjs). Um serviço de cada vez, todos na mesma
// velocidade e com a mesma pausa entre os trechos; a velocidade não quer dizer nada sobre o tempo de cada serviço.
import { animacao } from './animacao.mjs';

const NOS = {
  pluggy: [110, 100, 30, 30], gmail: [110, 200, 30, 30], phone: [110, 330, 30, 30],
  brasil: [850, 100, 30, 30], gh: [850, 200, 30, 30],
  svc: [480, 145, 80, 75], db: [430, 298, 22, 27], ollama: [530, 298, 26, 26],
};
const RAIOS = { dPluggy: 9, dDb: 5, dCnpj: 13, dCo: 13, dAsk: 11, dMail: 10, dOllama: 5, dGh: 10, dPhone: 5, dBack: 5 };
const PAUSA = 0.45;

export default function roteiro() {
  const c = animacao({ velocidade: 170, nos: NOS, raios: RAIOS, inicio: 0.2 });
  const { ponta } = c;
  const dentro = (el) => RAIOS[el] + 2; // quanto a ponta entra no serviço, que é uma caixa grande

  // cada trecho: o caminho, o que acende enquanto ele anda e o que acende quando ele chega
  const trechos = [
    ['dPluggy', [ponta('pluggy', [400, 100], 9), [400 + dentro('dPluggy'), 100]], ['gPluggy'], ['gSvc']],
    ['dDb', [[430, 220 - dentro('dDb')], ponta('db', [430, 220], 5)], [], []],
    ['dCnpj', [[560 - dentro('dCnpj'), 100], ponta('brasil', [560, 100], 13)], [], ['gCnpj']],
    ['dCo', [ponta('brasil', [560, 100], 13), [560 - dentro('dCo'), 100]], ['gCnpj'], ['gSvc']],
    ['dAsk', [[400 + dentro('dAsk'), 200], ponta('gmail', [400, 200], 11)], [], ['gMail']],
    ['dMail', [ponta('gmail', [400, 200], 10), [400 + dentro('dMail'), 200]], ['gMail'], ['gSvc']],
    ['dOllama', [[530, 220 - dentro('dOllama')], ponta('ollama', [530, 220], 5)], [], ['gOllama']],
    ['dOllama', [ponta('ollama', [530, 220], 5), [530, 220 - dentro('dOllama')]], ['gOllama'], []],
    ['dGh', [ponta('gh', [560, 200], 10), [560 - dentro('dGh'), 200]], ['gGh'], ['gSvc']],
    ['dPhone', [ponta('phone', [360, 330], 5), [360, 330], [360, 200], [400 + dentro('dPhone'), 200]], ['gPhone'], ['gSvc']],
    ['dBack', [[400 + dentro('dBack'), 200], [360, 200], [360, 330], ponta('phone', [360, 330], 5)], ['gPhone'], []],
  ];
  for (const [el, caminho, durante, chegada] of trechos) {
    const de = c.t;
    c.mv(el, caminho);
    for (const g of durante) c.acende(g, de, c.t);
    for (const g of chegada) c.acende(g, c.t, c.t + 0.6);
    c.espera(PAUSA);
  }
  return c.css({ folga: 1.2 - PAUSA });
}
