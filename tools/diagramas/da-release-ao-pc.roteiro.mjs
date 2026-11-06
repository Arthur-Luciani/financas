// O roteiro de da-release-ao-pc.svg (tools/diagramas/animacao.mjs). Duas tentativas da mesma versão: a primeira
// falha e o backup põe a v1.16.0 de volta no ar; a segunda põe a v1.17.0.
import { animacao } from './animacao.mjs';

const NOS = {
  merge: [110, 104, 24, 24], rp: [260, 104, 38, 24], tag: [400, 104, 40, 14], rel: [710, 104, 110, 34],
  cofre: [110, 320, 36, 36], notice: [250, 320, 52, 15], you: [380, 320, 28, 28], task: [510, 320, 58, 28],
  dl: [640, 320, 30, 30], inst: [770, 320, 40, 26], live: [895, 320, 42, 22],
};

export default function roteiro() {
  const c = animacao({ velocidade: 260, nos: NOS, raios: { ver: 7, ask: 6, dot: 6, pkg: 11, back: 10 } });
  const { cam, ponta } = c;

  // 1. o merge na main vira uma release
  let a = c.t; c.espera(0.3); c.acende('gMerge', a, c.t + 0.3);
  c.mv('ver', cam('ver', 'merge', [], 'rp')); a = c.t; c.espera(0.4); c.acende('gRp', a - 0.1, c.t + 0.2);
  c.mv('ver', cam('ver', 'rp', [], 'tag')); a = c.t; c.espera(0.3); c.acende('gTag', a - 0.1, c.t + 0.2);
  c.mv('ver', cam('ver', 'tag', [], 'rel')); a = c.t; c.acende('gRel', a, a + 2.0);
  c.espera(0.6); const assets = c.t; c.espera(0.4); // o job do instalador anexa o .exe e o .sha256

  // 2. o Cofre pergunta e fica sabendo
  a = c.t; c.mv('ask', cam('ask', 'cofre', [[110, 160], [710, 160]], 'rel')); c.acende('gSvc', a - 0.3, a + 0.2);
  c.mv('ask', cam('ask', 'rel', [[710, 160], [110, 160]], 'cofre')); const notice = c.t; c.acende('gSvc', c.t - 0.1, c.t + 0.4); c.espera(0.6);
  c.mv('dot', cam('dot', 'cofre', [], 'you')); c.espera(0.5);

  // 3. você toca em Atualizar
  a = c.t; c.acende('gYou', a - 0.3, a + 0.6); c.espera(0.2);
  c.mv('dot', cam('dot', 'you', [], 'task')); a = c.t; c.acende('gTask', a - 0.1, a + 0.8); c.espera(0.4);

  const tentativa = (falha) => {
    // 4. a tarefa baixa o instalador dessa versão e confere o SHA256
    c.aparece('railDl', { primeira: true });
    c.mv('pkg', [[760, 125], [760, 250], [640, 250], ponta('dl', [640, 250], 11)]);
    let b = c.t; c.espera(0.5); const sha = c.t; c.acende('gDl', b - 0.1, c.t + 0.3); c.espera(0.3);
    // 5. o instalador faz o backup e para o serviço: o "no ar" apaga
    c.mv('pkg', cam('pkg', 'dl', [], 'inst')); const ini = c.t; c.acende('gInst', ini - 0.1, ini + 1.4);
    c.espera(0.4); const bkp = c.t; c.espera(0.8);
    if (falha) {
      const err = c.t; c.espera(0.6);
      c.aparece('railFail');
      c.mv('back', cam('back', 'inst', [[770, 392], [895, 392]], 'live')); const volta = c.t; c.espera(0.2);
      return { sha, ini, bkp, err, volta };
    }
    c.mv('pkg', cam('pkg', 'inst', [], 'live')); const fim = c.t; c.espera(0.2);
    return { sha, ini, bkp, fim };
  };

  // a primeira tentativa falha, e o backup põe a anterior de volta
  const A = tentativa(true);
  c.espera(1.6);
  // você tenta de novo, e dá certo
  const retry = c.t;
  c.mv('dot', cam('dot', 'you', [], 'task')); a = c.t; c.acende('gYou', a - 1.0, a - 0.4); c.acende('gTask', a - 0.1, a + 0.8); c.espera(0.4);
  const B = tentativa(false);
  c.espera(1.8);
  const T = Math.round((c.t + 0.4) * 10) / 10;

  c.acende('assets', assets, T - 0.3);
  c.acende('notice', notice, T - 0.3);
  c.acende('sha', A.sha, retry); c.acende('sha', B.sha, T - 0.3);
  c.acende('backup', A.bkp, A.err + 0.6); c.acende('backup', B.bkp, B.fim);
  c.acende('err', A.err, retry);
  c.acende('oldv', 0.01, A.ini); c.acende('oldv', A.volta, B.ini); // a v1.16.0 no ar
  c.acende('down', A.ini, A.volta); c.acende('down', B.ini, B.fim); // o serviço parado durante a instalação
  c.acende('restore', A.volta, B.ini); // o ↺: voltou a anterior
  c.acende('newv', B.fim, T - 0.3); // a v1.17.0 no ar
  return c.css({ folga: 0.4 });
}
