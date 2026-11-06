// O roteiro de eventos-de-dominio.svg (tools/diagramas/animacao.mjs). Um rollback, depois um commit e os três
// desfechos da publicação, um de cada vez: fonte fora, erro do item até parar, e por fim deu certo.
import { animacao } from './animacao.mjs';

const NOS = {
  ent: [177, 104, 90, 24], repo: [177, 184, 90, 24], reg: [177, 288, 130, 34], gate: [372, 288, 18, 18],
  lis: [470, 288, 52, 26], uc: [620, 288, 62, 26],
  C: [830, 288, 90, 18], E: [830, 288, 90, 18], F: [764, 288, 52, 18], S: [888, 288, 48, 18], Y: [650, 340, 16, 16],
};

export default function roteiro() {
  const c = animacao({ velocidade: 300, nos: NOS, raios: { evt: 12 } });
  const { cam, ponta } = c;

  // 1 a 3: a entidade levanta o evento, o repositório publica, o registro grava; e o commit (ou o rollback)
  const nasce = () => {
    let a = c.t; c.acende('gEnt', a, a + 0.5); c.espera(0.4);
    c.mv('evt', cam('evt', 'ent', [], 'repo')); a = c.t; c.acende('gRepo', a - 0.1, a + 0.4); c.espera(0.25);
    c.mv('evt', cam('evt', 'repo', [], 'reg')); const r = c.t; c.acende('gReg', r - 0.1, r + 0.5); c.espera(0.5);
    const g = c.t; c.espera(0.6);
    return [r, g];
  };
  // a pílula em que a publicação está fica acesa, e o selo da linha da event_publication mostra o estado
  const acesa = { nome: null, desde: 0 };
  const pilula = (nome) => { if (acesa.nome) c.acende(`l${acesa.nome}`, acesa.desde, c.t); acesa.nome = nome; acesa.desde = c.t; };
  const selo = { nome: null, desde: 0 };
  const estado = (nome) => { if (selo.nome) c.acende(`m${selo.nome}`, selo.desde, c.t); selo.nome = nome; selo.desde = c.t; };
  // 4: a publicação vai ao listener, que chama o caso de uso
  const chegadas = [];
  const ateOCasoDeUso = (deOnde) => {
    c.mv('evt', [...deOnde, ponta('lis', [400, 288], 12)]); let a = c.t; chegadas.push(c.t); c.acende('gLis', a - 0.1, a + 0.4); c.espera(0.2);
    c.mv('evt', cam('evt', 'lis', [], 'uc')); a = c.t; c.acende('gUc', a - 0.1, a + 0.6); c.espera(0.3);
  };

  // primeira vez: rollback
  const [rA, gA] = nasce();
  c.acende('envErr', gA, gA + 1.0); c.acende('gateErr', gA, gA + 1.4); c.acende('rbTxt', gA, gA + 1.4); c.acende('rowA', rA, gA + 0.5);
  c.espera(1.4);
  // segunda vez: commit; a publicação fica pendente na tabela
  const [rB, gB] = nasce();
  c.acende('envOk', gB, gB + 0.8); c.acende('gateOk', gB, 1e6); c.acende('rowB', rB, 1e6);
  estado('P'); c.espera(0.4);

  // fonte fora: esperando, e de novo
  const h1 = c.t;
  ateOCasoDeUso([ponta('reg', [372, 288], 12), [372, 288]]); let x = c.t; c.acende('rFonte', x, x + 0.6); c.acende('bE', x, x + 0.9);
  c.mv('evt', cam('evt', 'uc', [], 'E')); estado('E'); pilula('E'); let a = c.t;
  for (let k = 0; k < 5; k++) c.acende(`w${k}`, a + 0.3 * k, a + 0.3 * k + 0.45);
  c.espera(1.7); pilula(null);
  estado('P');
  ateOCasoDeUso([ponta('E', [830, 340], 12), [830, 340], [400, 340], [400, 288]]); x = c.t; c.acende('rErro', x, x + 0.6); c.acende('bF', x, x + 0.9);
  // erro do item: falhou, conta, e para na 5ª
  c.mv('evt', cam('evt', 'uc', [], 'F')); estado('F'); pilula('F'); a = c.t;
  for (let k = 0; k < 4; k++) c.acende(`n${k + 1}`, a + 0.4 * k, a + 0.4 * k + 0.4);
  c.espera(1.6);
  c.mv('evt', cam('evt', 'F', [], 'S')); estado('S'); pilula('S'); c.espera(0.8); pilula(null);
  const y = c.t; c.acende('gYou', y, y + 1.4);
  c.mv('evt', [ponta('S', [888, 340], 12), [888, 340], ponta('Y', [888, 340], 12)]); c.espera(0.3);
  estado('P');
  ateOCasoDeUso([ponta('Y', [400, 340], 12), [400, 340], [400, 288]]); x = c.t; c.acende('rOk', x, x + 0.6); c.acende('bC', x, x + 0.9);
  // deu certo: concluída
  c.mv('evt', cam('evt', 'uc', [], 'C')); estado('C'); pilula('C'); c.espera(2.4);
  const T = Math.round((c.t + 0.4) * 10) / 10;
  estado(null); pilula(null);
  // só o desfecho em curso aparece, e o cartão dele acende
  for (const [k, [de, ate]] of Object.entries({ E: [h1 - 0.1, chegadas[1]], F: [chegadas[1], chegadas[2]], C: [chegadas[2], T - 0.3] })) {
    c.acende(`c${k}`, de, ate); c.acende(`k${k}`, de, ate);
  }
  return c.css({ folga: 0.4 });
}
