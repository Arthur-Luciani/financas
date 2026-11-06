// O motor das animações dos diagramas (#454). Um roteiro (tools/diagramas/<nome>.roteiro.mjs) descreve a cena como
// uma lista de passos, e este módulo calcula os tempos e escreve o CSS (as regras e os @keyframes):
//
//   - mv(el, pontos): o elemento anda pelo caminho a uma velocidade fixa (px/s), igual para todos os pontos;
//   - espera(s): o relógio da cena anda sem ninguém se mexer;
//   - acende(classe, de, ate): a classe fica visível nesse intervalo (vários intervalos se juntam);
//   - aparece(classe): a classe aparece agora e fica até o fim do loop;
//   - parado(el, ponto, de, ate): o elemento fica parado e visível num ponto;
//   - cam(el, de, meio, para): o caminho de um ícone a outro. As pontas entram no ícone só o bastante para o ponto
//     sumir atrás dele (a borda, mais o raio do ponto + 2 px): no modelo, o que viaja vem antes dos ícones.
//
// Os tempos não se ajustam à mão: mudou um caminho ou uma espera, o resto da cena anda junto.

const fmt = (n) => (Number.isInteger(n) ? String(n) : String(Math.round(n * 10) / 10));
const pct = (s, T) => `${(s / T * 100).toFixed(2).replace(/0+$/, '').replace(/\.$/, '')}%`;
const tr = ([x, y]) => `transform: translate(${fmt(x)}px,${fmt(y)}px);`;

/**
 * @param {{velocidade: number, raios?: Record<string, number>, nos?: Record<string, [number, number, number, number]>,
 *          inicio?: number}} opcoes  nos: centro x, centro y, meia largura e meia altura de cada ícone.
 */
export function animacao({ velocidade, raios = {}, nos = {}, inicio = 0.3 }) {
  let t = inicio;
  const trechos = new Map();
  const intervalos = new Map();
  const aparicoes = new Map();

  const cena = {
    get t() { return t; },

    /** O ponto em que o caminho entra no ícone `no`, vindo de `viz`, só o bastante para um ponto de raio `r` sumir. */
    ponta(no, viz, r) {
      const [cx, cy, hw, hh] = nos[no];
      const dx = viz[0] - cx, dy = viz[1] - cy;
      const k = Math.min(dx ? hw / Math.abs(dx) : 1e9, dy ? hh / Math.abs(dy) : 1e9);
      const L = Math.hypot(dx, dy);
      return [Math.round((cx + dx * k - dx / L * (r + 2)) * 10) / 10, Math.round((cy + dy * k - dy / L * (r + 2)) * 10) / 10];
    },

    /** De um ícone a outro, pelos pontos do meio (que podem faltar). */
    cam(el, de, meio, para) {
      const r = raios[el] ?? 6;
      const alvo1 = meio.length ? meio[0] : nos[para].slice(0, 2);
      const alvo2 = meio.length ? meio[meio.length - 1] : nos[de].slice(0, 2);
      return [cena.ponta(de, alvo1, r), ...meio, cena.ponta(para, alvo2, r)];
    },

    mv(el, pontos) {
      const marcas = [[t, pontos[0]]];
      for (let i = 1; i < pontos.length; i++) {
        t += Math.hypot(pontos[i][0] - pontos[i - 1][0], pontos[i][1] - pontos[i - 1][1]) / velocidade;
        marcas.push([t, pontos[i]]);
      }
      if (!trechos.has(el)) trechos.set(el, []);
      trechos.get(el).push(marcas);
    },

    parado(el, ponto, de, ate) {
      if (!trechos.has(el)) trechos.set(el, []);
      trechos.get(el).push([[de, ponto], [ate, ponto]]);
    },

    espera(s) { t += s; },

    acende(classe, de, ate) {
      if (!intervalos.has(classe)) intervalos.set(classe, []);
      intervalos.get(classe).push([de, ate]);
    },

    /** Aparece em `quando` e fica até o fim; com `primeira`, uma segunda chamada não muda a hora. */
    aparece(classe, { quando = t, primeira = false } = {}) {
      if (primeira && aparicoes.has(classe)) return;
      aparicoes.set(classe, quando);
    },

    /** O CSS da cena: `T` é a duração do loop (o fim, mais `folga` segundos). */
    css({ folga = 0.4 } = {}) {
      const T = Math.round((t + folga) * 10) / 10;
      const regras = [];
      const quadros = [];
      const regra = (nome) => regras.push(`.anim .${nome} { animation: ${nome} ${fmt(T)}s linear infinite; }`);

      for (const [el, pernas] of trechos) {
        regra(el);
        const L = [`  0% { opacity: 0; ${tr(pernas[0][0][1])} }`];
        pernas.forEach((m, i) => {
          const [t0, p0] = m[0];
          const anterior = i ? pernas[i - 1][pernas[i - 1].length - 1] : null;
          if (!(anterior && t0 - anterior[0] < 1.0)) L.push(`  ${pct(Math.max(t0 - 0.05, 0.01), T)} { opacity: 0; ${tr(p0)} }`);
          for (const [s, p] of m) L.push(`  ${pct(s, T)} { opacity: 1; ${tr(p)} }`);
          const [tf, pf] = m[m.length - 1];
          const seguinte = i + 1 < pernas.length ? pernas[i + 1][0][0] : null;
          if (!(seguinte !== null && seguinte - tf < 1.0)) L.push(`  ${pct(tf + 0.08, T)} { opacity: 0; ${tr(pf)} }`);
        });
        const ultima = pernas[pernas.length - 1];
        L.push(`  100% { opacity: 0; ${tr(ultima[ultima.length - 1][1])} }`);
        quadros.push(`@keyframes ${el} {\n${L.join('\n')}\n}`);
      }

      for (const [classe, lista] of intervalos) {
        const juntos = [];
        for (const [a, b] of [...lista].sort((x, y) => x[0] - y[0] || x[1] - y[1])) {
          const ultimo = juntos[juntos.length - 1];
          if (ultimo && a <= ultimo[1] + 0.1) ultimo[1] = Math.max(b, ultimo[1]);
          else juntos.push([a, b]);
        }
        regra(classe);
        const L = ['  0% { opacity: 0; }'];
        for (const [a, b] of juntos) {
          L.push(`  ${pct(Math.max(a - 0.15, 0.01), T)} { opacity: 0; }`, `  ${pct(Math.max(a, 0.02), T)} { opacity: 1; }`,
            `  ${pct(Math.min(b, T - 0.3), T)} { opacity: 1; }`, `  ${pct(Math.min(b + 0.25, T - 0.05), T)} { opacity: 0; }`);
        }
        L.push('  100% { opacity: 0; }');
        quadros.push(`@keyframes ${classe} {\n${L.join('\n')}\n}`);
      }

      for (const [classe, s] of aparicoes) {
        regra(classe);
        quadros.push(`@keyframes ${classe} { 0%, ${pct(Math.max(s - 0.05, 0.01), T)} { opacity: 0; } ${pct(s + 0.15, T)}, ${pct(T - 0.4, T)} { opacity: 1; } 100% { opacity: 0; } }`);
      }
      return { T, css: `${regras.join('\n')}\n\n${quadros.join('\n')}` };
    },
  };
  return cena;
}

/** Os pontos de uma curva de Bézier cúbica, para um ponto seguir uma branch curva. */
export function bezier(p0, p1, p2, p3, n = 10) {
  return Array.from({ length: n + 1 }, (_, k) => {
    const s = k / n;
    return [0, 1].map((i) => Math.round(((1 - s) ** 3 * p0[i] + 3 * (1 - s) ** 2 * s * p1[i] + 3 * (1 - s) * s * s * p2[i] + s ** 3 * p3[i]) * 10) / 10);
  });
}
