// Testes do comprovar-pr.mjs: node --test tools/*.test.mjs
// Nada aqui chama o GitHub, o Git remoto, o Maven nem o Playwright de verdade: o que fala com eles é dublê.
import assert from 'node:assert/strict';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, test } from 'node:test';
import {
  ambienteDaDemo, argumentosDaDemo, atrasos, checarAmbiente, comentario, descartarEstadoMorto, esperarDemo, pidVivo, esperarSemeadura, limpar, naBranchDeAnexos, nomeSeguro, principal,
  publicar, reduzir, urlDaImagem,
} from './comprovar-pr.mjs';

const pastas = [];
const pastaTemporaria = () => { const p = mkdtempSync(join(tmpdir(), 'comprovar-teste-')); pastas.push(p); return p; };
afterEach(() => { while (pastas.length) rmSync(pastas.pop(), { recursive: true, force: true }); });

/** Um `exec` de mentira: guarda cada chamada; `respostas` devolve a saída por comando e subcomando. */
function dubleExec(respostas = {}) {
  const chamadas = [];
  const exec = (comando, args, opcoes = {}) => {
    chamadas.push({ comando, args, cwd: opcoes.cwd });
    const chave = `${comando} ${args[0]}`;
    const resposta = respostas[chave];
    if (resposta instanceof Error) throw resposta;
    return resposta ?? (chave === 'git status' ? '?? 1/x.png\n' : '');
  };
  return { exec, chamadas, comandos: () => chamadas.map((c) => `${c.comando} ${c.args.join(' ')}`) };
}

describe('a demonstração', () => {
  test('os argumentos isolam a demo e batem com o deploy/demo.ps1', () => {
    const args = argumentosDaDemo({ porta: 7321, pasta: 'PASTA' });
    const ps1 = readFileSync(join(dirname(fileURLToPath(import.meta.url)), '..', 'deploy', 'demo.ps1'), 'utf8');
    for (const arg of args) {
      // o que depende da pasta ou da porta confere só pelo começo (`--chave=`)
      const fixo = arg.includes('=') && /PASTA|7321/.test(arg) ? arg.slice(0, arg.indexOf('=') + 1) : arg;
      assert.ok(ps1.includes(fixo), `${fixo} não está no demo.ps1: as duas listas divergiram`);
    }
    assert.ok(args.includes('--spring.profiles.active=demo'));
    assert.ok(args.includes('--cofre.pluggy.sync.enabled=false'));
    assert.ok(args.includes('--cofre.update.enabled=false'));
    assert.ok(args.some((a) => a.startsWith('--cofre.data.db-path=') && a.includes('demo')));
  });

  test('o ambiente da demo perde as variáveis do Pluggy e do Cofre', () => {
    const limpo = ambienteDaDemo({ PATH: '/bin', PLUGGY_CLIENT_ID: 'x', pluggy_client_secret: 'y', COFRE_DATA_DBPATH: '/real.db', JAVA_HOME: '/jdk' });
    assert.deepEqual(limpo, { PATH: '/bin', JAVA_HOME: '/jdk' });
  });

  test('espera o health e devolve quando é a demonstração', async () => {
    let tentativas = 0;
    const resposta = await esperarDemo(1, { consultar: async () => (++tentativas < 3 ? null : { status: 'ok', demo: true }), limiteMs: 5000 });
    assert.equal(resposta.demo, true);
    assert.equal(tentativas, 3);
  });

  test('recusa uma porta que responde sem ser a demonstração', async () => {
    await assert.rejects(esperarDemo(1, { consultar: async () => ({ status: 'ok', demo: false }), limiteMs: 5000 }), /não é a demonstração/);
  });

  test('desiste quando o processo terminou ou o tempo acabou', async () => {
    await assert.rejects(esperarDemo(1, { consultar: async () => null, vivo: () => false }), /terminou antes/);
    await assert.rejects(esperarDemo(1, { consultar: async () => null, limiteMs: 50 }), /não respondeu/);
  });

  test('espera a semeadura: os meses aparecerem e desiste no limite', async () => {
    let chamadas = 0;
    const consultar = async () => {
      chamadas++;
      if (chamadas === 1) throw new Error('ainda subindo');
      return { months: chamadas < 3 ? [] : [{ period: '2026-10' }], toReview: chamadas < 4 ? [] : [{ period: '2026-10' }] };
    };
    const visao = await esperarSemeadura('http://x', { consultar, limiteMs: 5000 });
    assert.equal(visao.months.length, 1);
    assert.equal(chamadas, 4);
    await assert.rejects(esperarSemeadura('http://x', { consultar: async () => ({ months: [], toReview: [] }), limiteMs: 50 }), /não terminou de semear/);
    await assert.rejects(esperarSemeadura('http://x', { consultar: async () => { throw new Error('caiu'); }, vivo: () => false }), /terminou antes de semear/);
  });
});

describe('o estado de uma subida anterior (#553)', () => {
  /** Os dublês do PID, da porta e da limpeza; nada sobe nem é apagado de verdade. */
  function dubles({ vivo = false, health = null } = {}) {
    const apagados = [];
    const pids = [];
    const portas = [];
    return {
      apagados, pids, portas,
      opcoes: {
        vivo: (pid) => { pids.push(pid); return vivo; },
        consultar: async (porta) => { portas.push(porta); return health; },
        apagar: (estado) => apagados.push(estado),
      },
    };
  }
  const velho = { pid: 424242, porta: 7321, pasta: '/tmp/comprovar-pr/demo-x' };

  test('sem estado, segue sem olhar PID nem porta', async () => {
    const d = dubles();
    assert.equal(await descartarEstadoMorto({ ...d.opcoes, estado: null }), false);
    assert.deepEqual(d.pids, []);
    assert.deepEqual(d.portas, []);
    assert.deepEqual(d.apagados, []);
  });

  test('com o PID morto e a porta sem a demonstração, descarta o estado e segue', async () => {
    for (const health of [null, { status: 'ok', demo: false }]) {
      const d = dubles({ vivo: false, health });
      assert.equal(await descartarEstadoMorto({ ...d.opcoes, estado: velho }), true);
      assert.deepEqual(d.pids, [424242]);
      assert.deepEqual(d.portas, [7321]);
      assert.deepEqual(d.apagados, [velho]);
    }
  });

  test('com o PID vivo, recusa como hoje e não apaga nada', async () => {
    const d = dubles({ vivo: true });
    await assert.rejects(descartarEstadoMorto({ ...d.opcoes, estado: velho }), /rode `encerrar` antes/);
    assert.deepEqual(d.apagados, []);
  });

  test('o PID vivo é o de um processo que existe; 0, ausente ou inexistente não é', () => {
    assert.equal(pidVivo(process.pid), true);
    assert.equal(pidVivo(0), false);
    assert.equal(pidVivo(undefined), false);
    assert.equal(pidVivo('123'), false);
    assert.equal(pidVivo(2 ** 30), false);
  });

  test('com o PID morto mas a porta respondendo como demonstração, também recusa', async () => {
    const d = dubles({ vivo: false, health: { status: 'ok', demo: true } });
    await assert.rejects(descartarEstadoMorto({ ...d.opcoes, estado: velho }), /rode `encerrar` antes/);
    assert.deepEqual(d.apagados, []);
  });
});

describe('as imagens', () => {
  test('nome seguro: sem acento, espaço nem símbolo', () => {
    assert.equal(nomeSeguro('Lista de favorecidos'), 'lista-de-favorecidos');
    assert.equal(nomeSeguro('Ação — Padronização (2)'), 'acao-padronizacao-2');
    assert.equal(nomeSeguro('???'), 'imagem');
  });

  test('o atraso de cada quadro é o tempo até o próximo, e o último fica parado', () => {
    assert.deepEqual(atrasos([1000, 1160, 1330, 1900], 800), [160, 170, 570, 800]);
    assert.deepEqual(atrasos([1000, 1001], 500), [20, 500]);
    assert.deepEqual(atrasos([1000], 500), [500]);
  });

  test('reduzir mantém a proporção e deixa quadros pequenos como estão', () => {
    const quadro = (width, height) => ({ data: new Uint8Array(width * height * 4).fill(7), width, height });
    const grande = reduzir(quadro(1440, 900), 960);
    assert.deepEqual([grande.width, grande.height, grande.data.length], [960, 600, 960 * 600 * 4]);
    // a média de uma área metade preta, metade branca é cinza (nada de pixel solto do vizinho mais próximo)
    const listrado = { data: new Uint8Array(4 * 2 * 4), width: 4, height: 2 };
    for (let i = 0; i < 8; i++) listrado.data.set(i % 2 ? [255, 255, 255, 255] : [0, 0, 0, 255], i * 4);
    assert.deepEqual([...reduzir(listrado, 2).data.slice(0, 4)], [128, 128, 128, 255]);
    assert.equal(grande.data[0], 7);
    const pequeno = quadro(390, 844);
    assert.deepEqual(reduzir(pequeno, 960), pequeno);
  });

  test('o comentário traz uma imagem por legenda, o link pelo commit e o rodapé', () => {
    const texto = comentario({
      repositorio: 'dono/repo', commit: 'abc1234def', pr: '162', rodape: 'rodapé',
      legendas: [{ arquivo: 'lista.png', legenda: 'A lista' }, { arquivo: 'fluxo.gif', legenda: 'O fluxo' }],
    });
    assert.match(texto, /\*\*A lista\*\*/);
    assert.ok(texto.includes(`![A lista](${urlDaImagem('dono/repo', 'abc1234def', '162', 'lista.png')})`));
    // pelo commit, não pela ponta da pr-assets: o link sobrevive à limpeza do merge
    assert.ok(texto.includes('https://github.com/dono/repo/blob/abc1234def/162/fluxo.gif?raw=true'));
    assert.ok(!texto.includes('blob/pr-assets/'));
    assert.match(texto, /no commit `abc1234`/);
    assert.ok(texto.trimEnd().endsWith('rodapé'));
  });
});

describe('a branch de anexos', () => {
  test('com a branch no remoto: worktree sobre ela, commit e push, e limpa o worktree', () => {
    const { exec, comandos } = dubleExec({ 'git rev-parse': 'novo123\n' });
    const mexeu = naBranchDeAnexos(() => 'chore: algo', { exec, raiz: pastaTemporaria() });
    const lista = comandos();
    assert.deepEqual(mexeu, { mudou: true, commit: 'novo123' });
    // o commit é lido depois do commit e antes do push
    assert.ok(lista.findIndex((c) => c.startsWith('git rev-parse')) > lista.findIndex((c) => c.startsWith('git commit')));
    assert.ok(lista.findIndex((c) => c.startsWith('git rev-parse')) < lista.findIndex((c) => c.startsWith('git push')));
    assert.match(lista[0], /^git fetch origin pr-assets$/);
    assert.match(lista[1], /^git worktree add -q -B pr-assets-tmp-\d+ .+ origin\/pr-assets$/);
    assert.ok(lista.some((c) => c.startsWith('git commit -q -m chore: algo')));
    assert.ok(lista.some((c) => /^git push -q origin pr-assets-tmp-\d+:pr-assets$/.test(c)));
    assert.ok(lista.some((c) => c.startsWith('git worktree remove --force')));
    assert.ok(lista.some((c) => c.startsWith('git branch -D pr-assets-tmp-')));
  });

  test('sem a branch no remoto: nasce órfã, sem herdar o histórico', () => {
    const { exec, comandos } = dubleExec({ 'git fetch': new Error('couldn\'t find remote ref pr-assets') });
    naBranchDeAnexos(() => 'chore: algo', { exec, raiz: pastaTemporaria() });
    const lista = comandos();
    assert.ok(lista.some((c) => /^git worktree add -q --detach /.test(c)));
    assert.ok(lista.some((c) => /^git checkout -q --orphan pr-assets-tmp-\d+$/.test(c)));
    assert.ok(lista.some((c) => c.startsWith('git rm -rq -f .')));
    assert.ok(lista.some((c) => c.includes(':pr-assets')));
  });

  test('sem mudança não faz commit nem push, devolve a ponta de antes e ainda limpa', () => {
    const { exec, comandos } = dubleExec({ 'git status': '', 'git rev-parse': 'ponta99\n' });
    assert.deepEqual(naBranchDeAnexos(() => 'chore: nada', { exec, raiz: pastaTemporaria() }), { mudou: false, commit: 'ponta99' });
    assert.ok(!comandos().some((c) => c.startsWith('git commit') || c.startsWith('git push')));
    assert.ok(comandos().some((c) => c.startsWith('git worktree remove --force')));
  });

  test('limpa o worktree mesmo quando o push falha', () => {
    const { exec, comandos } = dubleExec({ 'git push': new Error('sem permissão') });
    assert.throws(() => naBranchDeAnexos(() => 'chore: algo', { exec, raiz: pastaTemporaria() }), /sem permissão/);
    assert.ok(comandos().some((c) => c.startsWith('git worktree remove --force')));
  });
});

describe('publicar e limpar', () => {
  function saidaComImagens() {
    const saida = pastaTemporaria();
    writeFileSync(join(saida, 'lista.png'), 'png');
    writeFileSync(join(saida, 'legendas.json'), JSON.stringify([{ arquivo: 'lista.png', legenda: 'A lista' }]));
    return saida;
  }

  test('copia as imagens para a pasta do PR, comenta e devolve o link', () => {
    const saida = saidaComImagens();
    const copiado = [];
    const { exec, comandos } = dubleExec({
      'gh api': 'dono/repo\n',
      'git rev-parse': 'abc1234def\n',
    });
    // o `mexer` roda com o worktree de verdade (uma pasta temporária): confere o que foi copiado
    const execComCopia = (comando, args, opcoes) => {
      if (comando === 'git' && args[0] === 'add' && opcoes.cwd) copiado.push(existsSync(join(opcoes.cwd, '162', 'lista.png')));
      const saida = exec(comando, args, opcoes);
      return comando === 'gh' && args[1].endsWith('/comments') ? 'https://github.com/dono/repo/pull/162#issuecomment-1\n' : saida;
    };
    const url = publicar('162', { saida, rodape: 'rodapé', exec: execComCopia, raiz: pastaTemporaria() });
    assert.equal(url, 'https://github.com/dono/repo/pull/162#issuecomment-1');
    assert.deepEqual(copiado, [true]);
    const gh = comandos().filter((c) => c.startsWith('gh '));
    assert.equal(gh[0], 'gh api repos/{owner}/{repo} --jq .full_name');
    assert.match(gh[1], /^gh api repos\/\{owner\}\/\{repo\}\/issues\/162\/comments -F body=@.*comentario\.md --jq \.html_url$/);
    assert.ok(gh.every((c) => !/^gh (repo|pr) /.test(c)), 'sem GraphQL');
    assert.match(readFileSync(join(saida, 'comentario.md'), 'utf8'), /blob\/abc1234def\/162\/lista\.png\?raw=true/);
  });

  test('republicar as mesmas imagens, sem commit novo, ainda linka pelo commit que já as tem', () => {
    const saida = saidaComImagens();
    const { exec, comandos } = dubleExec({ 'gh api': 'dono/repo\n', 'git status': '', 'git rev-parse': 'ponta99\n' });
    publicar('162', { saida, exec, raiz: pastaTemporaria() });
    assert.ok(!comandos().some((c) => c.startsWith('git commit')));
    assert.match(readFileSync(join(saida, 'comentario.md'), 'utf8'), /blob\/ponta99\/162\/lista\.png\?raw=true/);
  });

  test('sem capturar antes, diz o que fazer', () => {
    assert.throws(() => publicar('162', { saida: pastaTemporaria(), exec: dubleExec().exec }), /rode `capturar` antes/);
  });

  test('limpar sem a pasta do PR não faz commit; sem a branch, não falha', () => {
    const { exec, comandos } = dubleExec();
    assert.equal(limpar('162', { exec, raiz: pastaTemporaria() }), false);
    assert.ok(!comandos().some((c) => c.startsWith('git commit')));
    const semBranch = dubleExec({ 'git worktree': Object.assign(new Error('x'), { stderr: 'fatal: invalid reference: origin/pr-assets' }) });
    assert.equal(limpar('162', { exec: semBranch.exec, raiz: pastaTemporaria() }), false);
  });
});

describe('o ambiente e a linha de comando', () => {
  const tenta = (respostas) => (comando, args) => respostas[comando] ?? respostas[`${comando} ${args[0]}`] ?? null;

  test('diz o que falta e como corrigir', () => {
    const itens = checarAmbiente({ tenta: tenta({}), existe: () => false, ambiente: {}, node: '22.1.0' });
    const faltando = itens.filter((i) => !i.ok).map((i) => i.nome);
    assert.ok(faltando.some((n) => n.startsWith('JDK 25')));
    assert.ok(faltando.some((n) => n.startsWith('Maven')));
    assert.ok(faltando.some((n) => n.startsWith('Dependências')));
    assert.ok(itens.filter((i) => !i.ok).every((i) => i.correcao));
    assert.ok(itens.find((i) => i.nome.startsWith('Node')).ok);
  });

  test('tudo certo quando o ambiente tem o que precisa', () => {
    const java = process.platform === 'win32' ? 'java' : 'java';
    const itens = checarAmbiente({
      tenta: tenta({ [java]: 'openjdk version "25.0.2" 2026-01-20', 'mvn -v': 'Apache Maven 3.9.9\n', mvn: 'Apache Maven 3.9.9\n', 'mvn.cmd': 'Apache Maven 3.9.9\n',
        git: 'git version 2.45\n', gh: 'ok' }),
      existe: () => true, ambiente: {}, node: '22.1.0',
    });
    assert.deepEqual(itens.filter((i) => !i.ok), []);
  });

  test('comando desconhecido devolve 2; publicar e limpar exigem o número do PR', async () => {
    assert.equal(await principal(['nada']), 2);
    await assert.rejects(principal(['publicar']), /número do PR/);
    await assert.rejects(principal(['limpar', 'abc']), /número do PR/);
    await assert.rejects(principal(['capturar']), /Informe o roteiro/);
  });
});
