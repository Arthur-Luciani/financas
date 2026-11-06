// O roteiro de o-piloto.svg (tools/diagramas/animacao.mjs). Duas etapas; a segunda para e pergunta. No fim, o PR
// final segue a curva até a main e espera; o seu merge desce no mesmo ponto.
import { animacao, bezier } from './animacao.mjs';

const NOS = {
  you1: [195, 66, 24, 24], chat: [440, 66, 24, 24], you3: [890, 66, 24, 24],
  issue: [195, 206, 65, 56], gear: [330, 205, 26, 26], ses: [440, 445, 30, 30],
  pr: [560, 205, 26, 26], ci: [680, 205, 24, 24], ct: [790, 205, 24, 24],
};
const COMMITS = [[640, 300], [720, 300]];

export default function roteiro() {
  const c = animacao({ velocidade: 240, nos: NOS, raios: { doc: 10, disp: 6, tok: 13, ask: 12, reply: 12, merge: 7 } });
  const { cam, ponta } = c;

  // 1. você prepara: o contrato desce para a issue
  let a = c.t; c.mv('doc', cam('doc', 'you1', [], 'issue')); c.acende('gYou1', a, c.t); c.aparece('rows'); c.espera(0.4);
  for (let k = 0; k < 2; k++) {
    // 2. o piloto.yml dispara a sessão
    a = c.t; c.acende('gGear', a, a + 0.6); c.espera(0.3);
    c.mv('disp', cam('disp', 'gear', [[330, 445]], 'ses'));
    // 3. o agente trabalha
    a = c.t; c.espera(k !== 1 ? 1.0 : 0.6); c.acende('gSes', a, c.t); c.acende('work', a, c.t);
    if (k === 1) {
      // Parar se: pergunta a você e espera
      a = c.t; c.mv('ask', cam('ask', 'ses', [], 'chat')); c.acende('gSes', a, c.t);
      a = c.t; c.espera(0.7); c.acende('gYou2', a - 0.2, c.t + 0.2);
      const b = c.t; c.mv('reply', cam('reply', 'chat', [], 'ses')); c.acende('gYou2', b, b + 0.3);
      a = c.t; c.espera(0.6); c.acende('gSes', a, c.t); c.acende('work', a, c.t);
    }
    // o PR sobe para o GitHub
    c.mv('tok', cam('tok', 'ses', [[560, 445]], 'pr')); a = c.t; c.espera(0.25); c.acende('gPR', a - 0.1, c.t + 0.2);
    // 4. os portões
    c.mv('tok', cam('tok', 'pr', [], 'ci')); a = c.t; c.espera(0.35); c.acende('gCI', a, c.t + 0.3);
    c.mv('tok', cam('tok', 'ci', [], 'ct')); a = c.t; c.espera(0.35); c.acende('gCT', a, c.t + 0.3);
    c.aparece(`rail${k + 1}`);
    c.mv('tok', [ponta('ct', [790, 262], 13), [790, 262], COMMITS[k]]); c.aparece(`c${k + 1}`); c.aparece(`tick${k + 1}`); c.espera(0.5);
  }
  // 5. o PR final segue a curva até a main e espera; o seu merge desce no mesmo ponto
  a = c.t; c.mv('tok', [[780, 300], [800, 300], ...bezier([800, 300], [830, 300], [860, 345], [890, 345]).slice(1)]);
  c.acende('gFinal', a, c.t + 0.2);
  const fimPr = c.t; c.espera(0.5);
  c.aparece('railM');
  a = c.t;
  const desce = [ponta('you3', [890, 331], 7), [890, 331]];
  const fimMerge = a + Math.hypot(desce[1][0] - desce[0][0], desce[1][1] - desce[0][1]) / 240;
  c.parado('tok', [890, 345], fimPr, fimMerge);
  c.acende('gWait', fimPr, fimMerge);
  c.acende('gYou3', a - 0.4, fimMerge + 0.4);
  c.mv('merge', desce); c.aparece('mainc'); c.espera(1.8);
  return c.css({ folga: 0.6 });
}
