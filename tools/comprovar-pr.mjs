#!/usr/bin/env node
// Comprovar um PR com a demonstração (#164): sobe a demo da branch, captura prints e GIFs com o
// Playwright, publica as imagens na branch `pr-assets` e comenta no PR. Roda em Windows, Linux e CI.
//
//   node tools/comprovar-pr.mjs checar                      # o que falta no ambiente
//   node tools/comprovar-pr.mjs subir [--jar caminho] [--sem-build] [--porta 7321]
//   node tools/comprovar-pr.mjs capturar <roteiro.mjs> [--celular] [--saida pasta]
//   node tools/comprovar-pr.mjs publicar <PR> [--saida pasta] [--rodape texto]
//   node tools/comprovar-pr.mjs encerrar
//   node tools/comprovar-pr.mjs limpar <PR>                 # tira as imagens do PR da pr-assets
//   node tools/comprovar-pr.mjs tudo <PR> <roteiro.mjs>     # subir, capturar, publicar e encerrar
//
// Roteiro: um módulo ES cujo `export default async ({ page, base, foto, gif }) => {}` navega pela
// demonstração; `foto(nome, legenda)` salva um PNG e `gif(nome, legenda)` devolve { quadro(), gravar(fn), fim() }:
// `quadro()` tira um quadro, `gravar(async () => { ...ações... }, { fps: 6 })` filma as ações em FPS fixo.
// O roteiro de cada PR vive com o PR (o repositório não guarda roteiros). Dependências (Playwright,
// GIF) ficam em tools/package.json: `npm ci --prefix tools`. Só a demonstração é fotografada: o
// health tem de dizer `demo: true`, senão nada é capturado.

import { execFileSync, spawn, spawnSync } from 'node:child_process';
import {
  closeSync, copyFileSync, existsSync, mkdirSync, mkdtempSync, openSync, readFileSync, realpathSync, rmSync, writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, dirname, join, normalize, resolve, sep } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

export const PORTA_PADRAO = 7321;
export const BRANCH_ANEXOS = 'pr-assets';
export const VIEWPORT_PC = { width: 1440, height: 900 };
export const VIEWPORT_CELULAR = { width: 390, height: 844 };
const LARGURA_MAXIMA_GIF = 1200;
const RAIZ = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const PASTA_TRABALHO = join(tmpdir(), 'comprovar-pr');
const ESTADO = join(PASTA_TRABALHO, 'estado.json');

const falha = (mensagem) => Object.assign(new Error(mensagem), { amigavel: true });
const dormir = (ms) => new Promise((ok) => setTimeout(ok, ms));
const windows = process.platform === 'win32';

// ---------- a demonstração ----------

/**
 * Os argumentos do app na demonstração: a mesma lista do `Get-DemoArguments` do deploy/demo.ps1
 * (o teste confere que as duas não divergem). Banco e credenciais ficam na pasta descartável, sem
 * sincronização, sem Pluggy, sem atualização: nenhum caminho até os dados reais.
 */
export function argumentosDaDemo({ porta, pasta }) {
  return [
    '--spring.profiles.active=demo',
    `--server.port=${porta}`,
    `--cofre.demo.dir=${pasta}`,
    `--cofre.data.db-path=${join(pasta, 'sem-perfil-demo.db')}`,
    '--cofre.pluggy.sync.enabled=false',
    '--cofre.pluggy.client-id=',
    '--cofre.pluggy.client-secret=',
    `--cofre.pluggy.credentials-file=${join(pasta, 'sem-credenciais', 'pluggy.properties')}`,
    '--cofre.pluggy.base-url=http://127.0.0.1:9',
    '--cofre.update.enabled=false',
    '--cofre.backup.daily.enabled=false',
  ];
}

/** O ambiente do processo da demo, sem as variáveis que levariam aos dados reais. */
export function ambienteDaDemo(ambiente) {
  return Object.fromEntries(Object.entries(ambiente).filter(([nome]) => !/^(PLUGGY_|COFRE_)/i.test(nome)));
}

const javaDoAmbiente = (ambiente = process.env) =>
  ambiente.JAVA_HOME ? join(ambiente.JAVA_HOME, 'bin', windows ? 'java.exe' : 'java') : 'java';

async function health(porta) {
  try {
    const resposta = await fetch(`http://127.0.0.1:${porta}/api/health`, { signal: AbortSignal.timeout(2000) });
    return resposta.ok ? await resposta.json() : null;
  } catch {
    return null;
  }
}

export async function esperarDemo(porta, { limiteMs = 120_000, vivo = () => true, consultar = health } = {}) {
  const fim = Date.now() + limiteMs;
  while (Date.now() < fim) {
    if (!vivo()) throw falha('A demonstração terminou antes de responder: veja o log em ' + join(PASTA_TRABALHO, 'demo.log'));
    const resposta = await consultar(porta);
    if (resposta) {
      if (resposta.demo !== true) throw falha(`A porta ${porta} responde, mas não é a demonstração (demo: ${resposta.demo}): nada será capturado.`);
      return resposta;
    }
    await dormir(500);
  }
  throw falha(`A demonstração não respondeu em ${limiteMs / 1000}s.`);
}

/**
 * O health responde antes de a semeadura da demonstração terminar: só depois dela as Contas têm meses. Os meses vêm
 * do sync e a fila de revisão, do cadastro que a semeadura grava depois dele (#233).
 */
export async function esperarSemeadura(base, { limiteMs = 60_000, vivo = () => true, consultar = (url) => fetch(url, { signal: AbortSignal.timeout(2000) }).then((r) => r.json()) } = {}) {
  const fim = Date.now() + limiteMs;
  while (Date.now() < fim) {
    if (!vivo()) throw falha('A demonstração terminou antes de semear: veja o log em ' + join(PASTA_TRABALHO, 'demo.log'));
    try {
      const visao = await consultar(`${base}/api/overview`);
      if (visao.months?.length > 0 && visao.toReview?.length > 0) return visao;
    } catch { /* ainda subindo */ }
    await dormir(500);
  }
  throw falha(`A demonstração não terminou de semear em ${limiteMs / 1000}s.`);
}

function lerEstado() {
  try { return JSON.parse(readFileSync(ESTADO, 'utf8')); } catch { return null; }
}

/**
 * O processo existe? O `EPERM` é de um processo vivo de outro usuário: conta como vivo, para não apagar o que é de
 * alguém. PID que não é inteiro positivo (estado cortado ao meio; o 0 seria o grupo de processos) não é processo.
 */
export function pidVivo(pid) {
  if (!Number.isInteger(pid) || pid <= 0) return false;
  try { process.kill(pid, 0); return true; } catch (erro) { return erro.code === 'EPERM'; }
}

/** Apaga o `estado.json` e a pasta da demo dele, só se ela estiver dentro da pasta de trabalho do script. */
function apagarEstado(estado) {
  rmSync(ESTADO, { force: true });
  if (typeof estado.pasta === 'string' && resolve(estado.pasta).startsWith(PASTA_TRABALHO + sep)) {
    try {
      rmSync(estado.pasta, { recursive: true, force: true, maxRetries: 10, retryDelay: 300 });
    } catch (erro) {
      console.warn(`Aviso: a pasta ${estado.pasta} da demonstração antiga não saiu (${erro.code ?? erro.message}); o resto segue sem ela.`);
    }
  }
}

/**
 * O `estado.json` de uma subida anterior (#553). Um job morto no meio (o `cancel-in-progress` do CI no runner local)
 * não roda o `encerrar()` e deixa o arquivo para trás: com o PID morto e a porta sem responder como demonstração,
 * ele é resto, e é descartado com um aviso (devolve `true`). Com o PID vivo, ou a porta respondendo, a recusa é a
 * de sempre. Sem estado, devolve `false`.
 */
export async function descartarEstadoMorto({ estado = lerEstado(), vivo = pidVivo, consultar = health, apagar = apagarEstado } = {}) {
  if (!estado) return false;
  if (vivo(estado.pid) || (await consultar(estado.porta))?.demo === true) {
    throw falha('Já há uma demonstração subida por este script: rode `encerrar` antes.');
  }
  console.warn(`Aviso: descartado o estado de uma demonstração que já terminou (PID ${estado.pid}, porta ${estado.porta}): o encerrar dela não rodou.`);
  apagar(estado);
  return true;
}

export async function subir({ jar, semBuild = false, porta = PORTA_PADRAO, raiz = RAIZ } = {}) {
  await descartarEstadoMorto();
  if (await health(porta)) throw falha(`A porta ${porta} já está em uso (talvez a demonstração do atalho ou outra execução): feche e tente de novo.`);
  const caminhoJar = resolve(jar ?? join(raiz, 'back', 'target', 'financas.jar'));
  if (!semBuild && !jar) {
    console.log('Montando o jar da branch (mvn package -DskipTests; inclui o front)…');
    execFileSync(windows ? 'mvn.cmd' : 'mvn', ['-B', '-q', 'package', '-DskipTests'], { cwd: join(raiz, 'back'), stdio: 'inherit', shell: windows });
  }
  if (!existsSync(caminhoJar)) throw falha(`O jar ${caminhoJar} não existe: monte com \`mvn package -DskipTests\` em back/ ou passe --jar.`);

  mkdirSync(PASTA_TRABALHO, { recursive: true });
  const pasta = mkdtempSync(join(PASTA_TRABALHO, 'demo-'));
  const log = openSync(join(PASTA_TRABALHO, 'demo.log'), 'w');
  const processo = spawn(
    javaDoAmbiente(),
    ['-Xmx192m', '-XX:+UseSerialGC', '-Duser.language=pt', '-Duser.country=BR', '--enable-native-access=ALL-UNNAMED', '-jar', caminhoJar,
      ...argumentosDaDemo({ porta, pasta })],
    { env: ambienteDaDemo(process.env), detached: true, stdio: ['ignore', log, log] },
  );
  closeSync(log);
  processo.unref();
  let terminou = false;
  processo.on('exit', () => { terminou = true; });
  writeFileSync(ESTADO, JSON.stringify({ pid: processo.pid, porta, pasta }));
  try {
    await esperarDemo(porta, { vivo: () => !terminou });
    await esperarSemeadura(`http://127.0.0.1:${porta}`, { vivo: () => !terminou });
  } catch (erro) {
    encerrar();
    throw erro;
  }
  console.log(`Demonstração no ar: http://127.0.0.1:${porta}/ (PID ${processo.pid}).`);
  return { pid: processo.pid, porta, pasta };
}

export function encerrar() {
  const estado = lerEstado();
  if (!estado) { console.log('Nenhuma demonstração subida por este script.'); return false; }
  try { process.kill(estado.pid); } catch { /* já terminou */ }
  rmSync(ESTADO, { force: true });
  // o Windows segura o banco por um instante depois do processo sair
  setTimeout(() => rmSync(estado.pasta, { recursive: true, force: true, maxRetries: 10, retryDelay: 300 }), 0);
  console.log('Demonstração encerrada.');
  return true;
}

// ---------- captura ----------

/** Nome de arquivo seguro, sem acento nem espaço. */
export const nomeSeguro = (nome) =>
  nome.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '') || 'imagem';

/** O atraso de cada quadro: o tempo até o próximo (mínimo 20 ms); o último fica parado `finalMs`. */
export function atrasos(tempos, finalMs = 800) {
  return tempos.map((t, i) => (i < tempos.length - 1 ? Math.max(20, tempos[i + 1] - t) : finalMs));
}

/** Reduz um quadro RGBA à largura máxima pela média da área de cada pixel (texto nítido, sem serrilhado). */
export function reduzir({ data, width, height }, larguraMaxima = LARGURA_MAXIMA_GIF) {
  if (width <= larguraMaxima) return { data, width, height };
  const w = larguraMaxima;
  const h = Math.round((height * w) / width);
  const saida = new Uint8Array(w * h * 4);
  const passoX = width / w;
  const passoY = height / h;
  for (let y = 0; y < h; y++) {
    const y0 = Math.floor(y * passoY);
    const y1 = Math.max(y0 + 1, Math.min(height, Math.ceil((y + 1) * passoY)));
    for (let x = 0; x < w; x++) {
      const x0 = Math.floor(x * passoX);
      const x1 = Math.max(x0 + 1, Math.min(width, Math.ceil((x + 1) * passoX)));
      let r = 0, g = 0, b = 0, n = 0;
      for (let yy = y0; yy < y1; yy++) {
        for (let xx = x0; xx < x1; xx++) {
          const de = (yy * width + xx) * 4;
          r += data[de]; g += data[de + 1]; b += data[de + 2]; n++;
        }
      }
      const para = (y * w + x) * 4;
      saida[para] = Math.round(r / n); saida[para + 1] = Math.round(g / n); saida[para + 2] = Math.round(b / n); saida[para + 3] = 255;
    }
  }
  return { data: saida, width: w, height: h };
}

async function carregarDependencias() {
  try {
    const playwright = await import('playwright');
    const { GIFEncoder, quantize, applyPalette } = (await import('gifenc')).default ?? (await import('gifenc'));
    const { PNG } = (await import('pngjs')).default ?? (await import('pngjs'));
    return { playwright, GIFEncoder, quantize, applyPalette, PNG };
  } catch (erro) {
    throw falha(`Faltam as dependências da captura (${erro.code ?? erro.message}). Rode: npm ci --prefix tools && npx --prefix tools playwright install chromium`);
  }
}

export async function capturar(roteiro, { celular = false, saida = join(PASTA_TRABALHO, 'saida'), porta } = {}) {
  const estado = lerEstado();
  const alvo = porta ?? estado?.porta ?? PORTA_PADRAO;
  const base = `http://127.0.0.1:${alvo}`;
  const resposta = await health(alvo);
  if (!resposta) throw falha(`Nada responde em ${base}: rode \`subir\` antes.`);
  if (resposta.demo !== true) throw falha(`${base} não é a demonstração (health sem demo: true): nada será capturado.`);

  const modulo = await import(pathToFileURL(resolve(roteiro)).href);
  if (typeof modulo.default !== 'function') throw falha(`O roteiro ${roteiro} precisa de \`export default async ({ page, base, foto, gif }) => {}\`.`);
  const { playwright, GIFEncoder, quantize, applyPalette, PNG } = await carregarDependencias();

  rmSync(saida, { recursive: true, force: true });
  mkdirSync(saida, { recursive: true });
  const legendas = [];
  let navegador;
  try {
    navegador = await playwright.chromium.launch();
  } catch (erro) {
    throw falha(`Não abri o Chromium do Playwright (${String(erro.message).split('\n')[0]}). Rode: npx --prefix tools playwright install chromium`);
  }
  try {
    const viewport = celular ? VIEWPORT_CELULAR : VIEWPORT_PC;
    // sem o service worker do app instalável: o print mostra a casca do jar da branch, não uma guardada
    const contexto = await navegador.newContext({ viewport, locale: 'pt-BR', isMobile: celular, hasTouch: celular, serviceWorkers: 'block' });
    // só a demonstração: nada de rede de fora (fontes, rastreadores) nas capturas
    await contexto.route((url) => url.origin !== base, (rota) => rota.abort());
    const page = await contexto.newPage();
    await page.goto(base);
    // antes de cada imagem: rede quieta, sem esqueleto de carregamento e sem animação em curso
    const assentar = async () => {
      await page.waitForLoadState('networkidle', { timeout: 5000 }).catch(() => {});
      await page.locator('app-skeleton').first().waitFor({ state: 'detached', timeout: 5000 }).catch(() => {});
      await page.waitForTimeout(400);
    };
    const foto = async (nome, legenda) => {
      const arquivo = `${nomeSeguro(nome)}.png`;
      await assentar();
      await page.screenshot({ path: join(saida, arquivo), animations: 'disabled', caret: 'hide' });
      legendas.push({ arquivo, legenda });
      return arquivo;
    };
    // Um GIF junta quadros: `quadro()` tira um (atraso fixo, para passos), `gravar(fn)` tira quadros em FPS
    // fixo enquanto `fn` age na página (para ver o movimento) e dá a cada um o tempo real que durou.
    const gif = (nome, legenda, { atrasoMs = 700, fps = 6 } = {}) => {
      const quadros = []; // { png, atraso } (o atraso do último de uma gravação sai de `atrasos` no fim)
      const tirar = (animations) => page.screenshot({ type: 'png', animations, caret: 'hide' });
      return {
        async quadro() {
          await assentar();
          quadros.push({ png: await tirar('disabled'), atraso: atrasoMs });
        },
        async gravar(fn, { fps: quadrosPorSegundo = fps, maximo = 90, finalMs = 800 } = {}) {
          await assentar();
          const intervalo = 1000 / quadrosPorSegundo;
          let terminou = false;
          const acao = fn().finally(() => { terminou = true; });
          const tempos = [];
          const fotos = [];
          while (!terminou && fotos.length < maximo) {
            const inicio = Date.now();
            fotos.push(await tirar('allow'));
            tempos.push(Date.now());
            const resto = intervalo - (Date.now() - inicio);
            if (resto > 0) await dormir(resto);
          }
          await acao;
          await page.waitForTimeout(150);
          fotos.push(await tirar('allow'));
          tempos.push(Date.now());
          atrasos(tempos, finalMs).forEach((atraso, i) => quadros.push({ png: fotos[i], atraso }));
        },
        async fim() {
          const codificador = GIFEncoder();
          for (const { png, atraso } of quadros) {
            const lido = PNG.sync.read(png);
            const { data, width, height } = reduzir({ data: lido.data, width: lido.width, height: lido.height });
            const paleta = quantize(data, 256);
            codificador.writeFrame(applyPalette(data, paleta), width, height, { palette: paleta, delay: atraso });
          }
          codificador.finish();
          const arquivo = `${nomeSeguro(nome)}.gif`;
          writeFileSync(join(saida, arquivo), codificador.bytes());
          legendas.push({ arquivo, legenda });
          return arquivo;
        },
      };
    };
    await modulo.default({ page, base, foto, gif, viewport });
  } finally {
    await navegador.close();
  }
  writeFileSync(join(saida, 'legendas.json'), JSON.stringify(legendas, null, 2));
  console.log(`${legendas.length} imagem(ns) em ${saida}.`);
  return legendas;
}

// ---------- publicação ----------

/**
 * O link pelo commit que publicou a imagem, não pelo nome da branch: o `Anexos do PR` tira a pasta da
 * ponta da branch no merge, e o commit continua no histórico dela.
 */
export const urlDaImagem = (repositorio, commit, pr, arquivo) =>
  `https://github.com/${repositorio}/blob/${commit}/${pr}/${arquivo}?raw=true`;

/** O comentário do PR: uma imagem por legenda. */
export function comentario({ repositorio, commit, pr, legendas, rodape = '' }) {
  const linhas = ['## Prints da demonstração (jar desta branch, perfil demo, dados fictícios)', ''];
  for (const { arquivo, legenda } of legendas) linhas.push(`**${legenda}**`, '', `![${legenda}](${urlDaImagem(repositorio, commit, pr, arquivo)})`, '');
  linhas.push(`As imagens ficam na branch \`${BRANCH_ANEXOS}\` (só para anexos de PR, sem relação com a \`main\`), no commit \`${commit.slice(0, 7)}\`.`);
  if (rodape) linhas.push('', rodape);
  return linhas.join('\n');
}

const executar = (comando, args, opcoes = {}) =>
  execFileSync(comando, args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], ...opcoes });

/** Roda e devolve stdout + stderr (o `java -version` escreve no stderr); nulo se não roda ou sai com erro. */
const consultar = (comando, args) => {
  const r = spawnSync(comando, args, { encoding: 'utf8', shell: windows && comando.endsWith('.cmd') });
  return r.error || r.status !== 0 ? null : `${r.stdout}${r.stderr}`;
};

/**
 * Altera a branch de anexos por um worktree temporário (a branch atual não é tocada): `mexer(pasta)`
 * escreve na árvore e devolve a mensagem do commit (ou nulo se nada mudou). Devolve se mudou e o commit
 * em que a árvore ficou (a ponta de antes, se nada mudou; nulo numa branch que ainda não nasceu).
 */
export function naBranchDeAnexos(mexer, { exec = executar, raiz = RAIZ } = {}) {
  const git = (...args) => exec('git', args, { cwd: raiz });
  const pasta = mkdtempSync(join(tmpdir(), 'pr-assets-'));
  const local = 'pr-assets-tmp-' + process.pid;
  let remota = true;
  try { git('fetch', 'origin', BRANCH_ANEXOS); } catch { remota = false; }
  try {
    if (remota) git('worktree', 'add', '-q', '-B', local, pasta, `origin/${BRANCH_ANEXOS}`);
    else {
      git('worktree', 'add', '-q', '--detach', pasta);
      exec('git', ['checkout', '-q', '--orphan', local], { cwd: pasta });
      exec('git', ['rm', '-rq', '-f', '.'], { cwd: pasta });
    }
    const ponta = () => exec('git', ['rev-parse', 'HEAD'], { cwd: pasta }).trim();
    const semMudanca = () => ({ mudou: false, commit: remota ? ponta() : null });
    const mensagem = mexer(pasta);
    if (!mensagem) return semMudanca();
    exec('git', ['add', '-A'], { cwd: pasta });
    if (!exec('git', ['status', '--porcelain'], { cwd: pasta }).trim()) return semMudanca();
    exec('git', ['commit', '-q', '-m', mensagem], { cwd: pasta });
    const commit = ponta();
    exec('git', ['push', '-q', 'origin', `${local}:${BRANCH_ANEXOS}`], { cwd: pasta });
    return { mudou: true, commit };
  } finally {
    try { git('worktree', 'remove', '--force', pasta); } catch { rmSync(pasta, { recursive: true, force: true }); }
    try { git('branch', '-D', local); } catch { /* não chegou a existir */ }
  }
}

// REST (`gh api`), nunca `gh repo view` nem `gh pr comment`: usam GraphQL, que as sessões da nuvem não alcançam (403).
export function publicar(pr, { saida = join(PASTA_TRABALHO, 'saida'), rodape = '', exec = executar, raiz = RAIZ } = {}) {
  const arquivoLegendas = join(saida, 'legendas.json');
  if (!existsSync(arquivoLegendas)) throw falha(`Sem imagens em ${saida}: rode \`capturar\` antes.`);
  const legendas = JSON.parse(readFileSync(arquivoLegendas, 'utf8'));
  const repositorio = exec('gh', ['api', 'repos/{owner}/{repo}', '--jq', '.full_name'], { cwd: raiz }).trim();
  const { commit } = naBranchDeAnexos((arvore) => {
    rmSync(join(arvore, String(pr)), { recursive: true, force: true });
    mkdirSync(join(arvore, String(pr)), { recursive: true });
    for (const { arquivo } of legendas) copyFileSync(join(saida, arquivo), join(arvore, String(pr), basename(arquivo)));
    return `chore: prints do PR #${pr}`;
  }, { exec, raiz });
  const corpo = join(saida, 'comentario.md');
  writeFileSync(corpo, comentario({ repositorio, commit, pr, legendas, rodape }));
  const url = exec('gh', ['api', `repos/{owner}/{repo}/issues/${pr}/comments`, '-F', `body=@${corpo}`, '--jq', '.html_url'], { cwd: raiz }).trim();
  console.log(`Comentário publicado: ${url}`);
  return url;
}

export function limpar(pr, { exec = executar, raiz = RAIZ } = {}) {
  let mudou = false;
  try {
    ({ mudou } = naBranchDeAnexos((arvore) => {
      if (!existsSync(join(arvore, String(pr)))) return null;
      rmSync(join(arvore, String(pr)), { recursive: true, force: true });
      return `chore: remove os prints do PR #${pr}`;
    }, { exec, raiz }));
  } catch (erro) {
    // sem a branch de anexos (nunca houve print): não há o que limpar
    if (!/pr-assets|couldn't find remote ref|invalid reference/i.test(String(erro.stderr ?? erro.message))) throw erro;
  }
  console.log(mudou ? `Imagens do PR #${pr} removidas da ${BRANCH_ANEXOS}.` : `Nada do PR #${pr} na ${BRANCH_ANEXOS}.`);
  return mudou;
}

// ---------- o ambiente ----------

/** Cada verificação: { nome, ok, detalhe, correcao }. */
export function checarAmbiente({ tenta = consultar, existe = existsSync, ambiente = process.env, node = process.versions.node } = {}) {
  const itens = [];
  const nodeMaior = Number(node.split('.')[0]);
  itens.push({ nome: 'Node 20 ou mais', ok: nodeMaior >= 20, detalhe: `v${node}`, correcao: 'instale o Node 22' });

  const saidaJava = tenta(javaDoAmbiente(ambiente), ['-version']) ?? '';
  const versaoJava = /version "(\d+)/.exec(saidaJava)?.[1];
  itens.push({ nome: 'JDK 25 (JAVA_HOME ou PATH)', ok: Number(versaoJava) >= 25, detalhe: versaoJava ? `Java ${versaoJava}` : 'não encontrado',
    correcao: 'instale o JDK 25 e aponte o JAVA_HOME' });

  const mvn = tenta(windows ? 'mvn.cmd' : 'mvn', ['-v']);
  itens.push({ nome: 'Maven (para montar o jar)', ok: mvn !== null, detalhe: mvn ? mvn.split('\n')[0] : 'não encontrado',
    correcao: 'instale o Maven ou passe --jar com um jar pronto' });

  const git = tenta('git', ['--version']);
  itens.push({ nome: 'Git', ok: git !== null, detalhe: git?.trim() ?? 'não encontrado', correcao: 'instale o Git' });

  const gh = tenta('gh', ['auth', 'status']);
  itens.push({ nome: 'GitHub CLI autenticado (comentar e publicar)', ok: gh !== null || Boolean(ambiente.GH_TOKEN),
    detalhe: gh !== null ? 'autenticado' : (ambiente.GH_TOKEN ? 'GH_TOKEN' : 'sem login'), correcao: 'rode `gh auth login` (ou defina GH_TOKEN com escrita no repositório)' });

  const pacote = existe(join(RAIZ, 'tools', 'node_modules', 'playwright'));
  itens.push({ nome: 'Dependências da captura (Playwright, GIF)', ok: pacote, detalhe: pacote ? 'instaladas' : 'ausentes', correcao: 'npm ci --prefix tools' });
  return itens;
}

export async function chromiumInstalado() {
  try {
    const { chromium } = await import('playwright');
    return existsSync(chromium.executablePath());
  } catch { return false; }
}

// ---------- linha de comando ----------

function opcoesDe(argv) {
  const posicionais = [];
  const opcoes = {};
  for (let i = 0; i < argv.length; i++) {
    if (!argv[i].startsWith('--')) { posicionais.push(argv[i]); continue; }
    const nome = argv[i].slice(2);
    if (['sem-build', 'celular'].includes(nome)) opcoes[nome] = true;
    else opcoes[nome] = argv[++i];
  }
  return { posicionais, opcoes };
}

export async function principal(argv) {
  const [comando, ...resto] = argv;
  const { posicionais, opcoes } = opcoesDe(resto);
  const porta = opcoes.porta ? Number(opcoes.porta) : undefined;
  const numeroPr = () => {
    if (!/^\d+$/.test(posicionais[0] ?? '')) throw falha(`Informe o número do PR: comprovar-pr.mjs ${comando} <PR>`);
    return posicionais[0];
  };
  switch (comando) {
    case 'checar': {
      const itens = checarAmbiente();
      const chromium = await chromiumInstalado();
      itens.push({ nome: 'Chromium do Playwright', ok: chromium, detalhe: chromium ? 'instalado' : 'ausente', correcao: 'npx --prefix tools playwright install chromium' });
      for (const i of itens) console.log(`${i.ok ? 'ok   ' : 'FALTA'} ${i.nome}: ${i.detalhe}${i.ok ? '' : ` → ${i.correcao}`}`);
      return itens.every((i) => i.ok) ? 0 : 1;
    }
    case 'subir': await subir({ jar: opcoes.jar, semBuild: opcoes['sem-build'], porta }); return 0;
    case 'capturar':
      if (!posicionais[0]) throw falha('Informe o roteiro: comprovar-pr.mjs capturar <roteiro.mjs>');
      await capturar(posicionais[0], { celular: opcoes.celular, saida: opcoes.saida, porta });
      return 0;
    case 'publicar': publicar(numeroPr(), { saida: opcoes.saida, rodape: opcoes.rodape }); return 0;
    case 'encerrar': encerrar(); return 0;
    case 'limpar': limpar(numeroPr()); return 0;
    case 'tudo': {
      const pr = numeroPr();
      if (!posicionais[1]) throw falha('Informe o roteiro: comprovar-pr.mjs tudo <PR> <roteiro.mjs>');
      try {
        await subir({ jar: opcoes.jar, semBuild: opcoes['sem-build'], porta });
        await capturar(posicionais[1], { celular: opcoes.celular, saida: opcoes.saida, porta });
        publicar(pr, { saida: opcoes.saida, rodape: opcoes.rodape });
      } finally {
        encerrar();
      }
      return 0;
    }
    default:
      console.log('Uso: node tools/comprovar-pr.mjs <checar|subir|capturar|publicar|encerrar|limpar|tudo> (veja o cabeçalho do arquivo)');
      return comando ? 2 : 0;
  }
}

const caminhoReal = (c) => { try { return realpathSync.native(c).toLowerCase(); } catch { return normalize(c).toLowerCase(); } };
if (process.argv[1] && caminhoReal(process.argv[1]) === caminhoReal(fileURLToPath(import.meta.url))) {
  principal(process.argv.slice(2)).then(
    (codigo) => { process.exitCode = codigo; },
    (erro) => { console.error(erro.amigavel ? `Erro: ${erro.message}` : erro); process.exitCode = 1; },
  );
}
