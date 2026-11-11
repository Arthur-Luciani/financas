#!/usr/bin/env node
// Verificador determinístico das docs e do processo (ADR-0026, issue #46; enxugado no ADR-0028).
// Confere estrutura e ligações, nunca o conteúdo. Sem dependências: só o Node (>= 20).
//
//   node tools/verificar.mjs                 # repositório (offline)
//   node tools/verificar.mjs --base origin/main   # + migrações Flyway publicadas não editadas
//   node tools/verificar.mjs --pr            # + o PR do evento do GitHub Actions (CI)
//   node tools/verificar.mjs --hook          # hook PreToolUse do Claude Code (lê o JSON do stdin)
//   --avisar                                 # relata, mas sai com 0 (só para rodar à mão)

import { execFileSync } from 'node:child_process';
import { existsSync, readdirSync, readFileSync, realpathSync, statSync } from 'node:fs';
import { dirname, join, normalize, relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

export const STATUS_ADR = ['proposto', 'aceito', 'substituido-em-parte', 'substituido'];
export const RAIZ_DOCS = ['README.md', 'dominio.md', 'heuristicas.md', 'operacao.md', 'desenvolvimento.md', 'api.md', 'adr', 'plan', 'estudos', 'prototipos'];
// Os mesmos tipos do job pr-title do ci.yml (que confere o título no CI; aqui, só no hook).
export const TIPOS_COMMIT = ['feat', 'fix', 'docs', 'refactor', 'test', 'chore', 'perf', 'build', 'ci'];
/** Branches de bots, isentas das regras de issue e prefixo do PR (nem sempre dá para pôr o corpo ou o nome). */
const BRANCHES_ISENTAS = ['release-please--', 'dependabot/'];
const PREFIXOS_BRANCH = ['feat/', 'fix/', 'docs/', 'refactor/', 'test/', 'chore/', 'perf/', 'build/', 'ci/', 'claude/', 'entrega/'];
const PASTAS_IGNORADAS = new Set(['.git', 'node_modules', 'target', 'build', 'dist', '.angular', 'amostras', 'worktrees']);
const MIGRACOES = 'back/src/main/resources/db/cofre';
const ARQUIVO_ADR = /^(\d{4})-.+\.md$/;

// ---------- utilidades ----------

const achado = (regra, arquivo, linha, mensagem) => ({ regra, arquivo, linha, mensagem });
const lerTexto = (caminho) => readFileSync(caminho, 'utf8').replace(/\r\n/g, '\n');
const posix = (caminho) => caminho.split(sep).join('/');

/** Cabeçalho YAML simples: `chave: valor`, inteiros e listas `[a, b]`. */
export function lerCabecalho(texto) {
  if (!texto.startsWith('---\n')) return null;
  const fim = texto.indexOf('\n---\n', 4);
  if (fim < 0) return null;
  const dados = {};
  for (const linha of texto.slice(4, fim).split('\n')) {
    const m = linha.match(/^([a-z][\w-]*):\s*(.*?)\s*(#.*)?$/);
    if (!m) continue;
    let valor = m[2];
    if (/^\[.*\]$/.test(valor)) {
      valor = valor.slice(1, -1).split(',').map((v) => v.trim()).filter(Boolean)
        .map((v) => (/^\d+$/.test(v) ? Number(v) : v));
    } else if (/^\d+$/.test(valor)) {
      valor = Number(valor);
    }
    dados[m[1]] = valor;
  }
  return { dados, linhas: texto.slice(0, fim + 5).split('\n').length - 1 };
}

/** Âncora no jeito do GitHub: minúsculas, sem pontuação, espaço vira hífen. */
export function ancora(titulo) {
  return titulo.trim().toLowerCase()
    .replace(/`/g, '')
    .replace(/[^\p{L}\p{N}\s_-]/gu, '')
    .replace(/\s/g, '-');
}

function ancorasDe(texto) {
  const vistas = new Map();
  const lista = new Set();
  let foraDeCodigo = true;
  for (const l of texto.split('\n')) {
    if (l.startsWith('```')) foraDeCodigo = !foraDeCodigo;
    const m = foraDeCodigo && l.match(/^#{1,6}\s+(.+?)\s*#*\s*$/);
    if (!m) continue;
    const base = ancora(m[1].replace(/\[([^\]]*)\]\([^)]*\)/g, '$1'));
    const n = vistas.get(base) ?? 0;
    lista.add(n === 0 ? base : `${base}-${n}`);
    vistas.set(base, n + 1);
  }
  return lista;
}

function arquivosMd(raiz, pasta = raiz) {
  const lista = [];
  for (const nome of readdirSync(pasta)) {
    if (PASTAS_IGNORADAS.has(nome)) continue;
    const caminho = join(pasta, nome);
    if (statSync(caminho).isDirectory()) lista.push(...arquivosMd(raiz, caminho));
    else if (nome.endsWith('.md')) lista.push(posix(relative(raiz, caminho)));
  }
  return lista.sort();
}

const celulasDe = (l) => l.trim().slice(1, -1).split('|').map((c) => c.trim());

/** Tabelas markdown: o cabeçalho (nomes das colunas) e as linhas, com as células já separadas. */
function tabelas(texto) {
  const lista = [];
  let atual = null;
  texto.split('\n').forEach((l, i) => {
    if (!/^\|.*\|\s*$/.test(l)) { atual = null; return; }
    if (!atual) { atual = { colunas: celulasDe(l), linhas: [] }; lista.push(atual); return; }
    if (/^\|[\s|:-]+\|\s*$/.test(l)) return;
    atual.linhas.push({ linha: i + 1, celulas: celulasDe(l), texto: l });
  });
  return lista;
}

/** As linhas de todas as tabelas que têm estas colunas. */
const linhasDeTabelasCom = (texto, ...colunas) => tabelas(texto)
  .filter((tb) => colunas.every((c) => tb.colunas.includes(c)))
  .flatMap((tb) => tb.linhas.map((l) => ({ ...l, coluna: (nome) => tb.colunas.indexOf(nome) })));

function decodificar(texto) {
  try { return decodeURIComponent(texto); } catch { return texto; }
}

// ---------- regras do repositório ----------

export function verificarRaizDocs(raiz) {
  const pasta = join(raiz, 'docs');
  if (!existsSync(pasta)) return [];
  return readdirSync(pasta).filter((n) => !RAIZ_DOCS.includes(n))
    .map((n) => achado('docs/raiz', `docs/${n}`, 1,
      `"${n}" solto na raiz de docs/; o lugar é uma das pastas (${RAIZ_DOCS.filter((r) => !r.includes('.')).join(', ')}) ou docs/README.md diz por quê`));
}

/** Marcadores de conflito de merge (`<<<<<<<` e `>>>>>>>` no começo da linha) esquecidos num .md, fora de blocos de código. */
export function verificarConflitos(raiz) {
  const achados = [];
  for (const arquivo of arquivosMd(raiz)) {
    let emCodigo = false;
    lerTexto(join(raiz, arquivo)).split('\n').forEach((linha, i) => {
      if (/^\s*(```|~~~)/.test(linha)) emCodigo = !emCodigo;
      else if (!emCodigo && /^(<{7}|>{7})( |$)/.test(linha)) {
        achados.push(achado('conflito', arquivo, i + 1, 'marcador de conflito de merge esquecido; resolva o conflito'));
      }
    });
  }
  return achados;
}

/**
 * Mensagem de `sequenceDiagram` do Mermaid com `;`: o Mermaid lê o `;` como fim de comando, e o GitHub mostra
 * "Unable to render" no lugar do diagrama inteiro. Troque por vírgula (ou `#59;`).
 */
export function verificarMermaid(raiz) {
  const achados = [];
  for (const arquivo of arquivosMd(raiz)) {
    let bloco = null;
    lerTexto(join(raiz, arquivo)).split('\n').forEach((linha, i) => {
      if (bloco === null && /^\s*```mermaid\s*$/.test(linha)) bloco = '';
      else if (bloco !== null && /^\s*```/.test(linha)) bloco = null;
      else if (bloco === '') bloco = linha.trim();
      if (bloco?.startsWith('sequenceDiagram') && /-[->x)]+[+-]?\s*[^:]+:.*;/.test(linha)) {
        achados.push(achado('mermaid', arquivo, i + 1, 'mensagem de sequenceDiagram com ";": o Mermaid corta a linha ali e o diagrama não renderiza; troque por vírgula'));
      }
    });
  }
  return achados;
}

export function verificarLinks(raiz) {
  const achados = [];
  const cacheAncoras = new Map();
  for (const arquivo of arquivosMd(raiz)) {
    const linhas = lerTexto(join(raiz, arquivo)).split('\n');
    let foraDeCodigo = true;
    linhas.forEach((original, i) => {
      if (original.startsWith('```')) { foraDeCodigo = !foraDeCodigo; return; }
      if (!foraDeCodigo) return;
      const l = original.replace(/`[^`]*`/g, '');
      for (const m of l.matchAll(/\]\(([^)\s]+)(?:\s+"[^"]*")?\)/g)) {
        const alvo = m[1];
        if (/^[a-z][\w+.-]*:/i.test(alvo)) continue; // http:, https:, mailto:
        const [caminho, frag] = alvo.split('#');
        const destino = caminho ? normalize(join(raiz, dirname(arquivo), decodificar(caminho))) : join(raiz, arquivo);
        if (!destino.startsWith(normalize(raiz))) continue;
        if (!existsSync(destino)) {
          achados.push(achado('links', arquivo, i + 1, `link para "${alvo}", que não existe`));
          continue;
        }
        if (frag && destino.endsWith('.md')) {
          if (!cacheAncoras.has(destino)) cacheAncoras.set(destino, ancorasDe(lerTexto(destino)));
          if (!cacheAncoras.get(destino).has(decodificar(frag))) {
            achados.push(achado('links', arquivo, i + 1, `link para "${alvo}": a âncora "#${frag}" não existe`));
          }
        }
      }
    });
  }
  return achados;
}

export function verificarAdrs(raiz) {
  const pasta = join(raiz, 'docs/adr');
  if (!existsSync(pasta)) return [];
  const achados = [];
  const adrs = readdirSync(pasta).filter((n) => ARQUIVO_ADR.test(n)).sort()
    .map((nome) => ({ nome, numero: Number(nome.slice(0, 4)), arquivo: `docs/adr/${nome}`, texto: lerTexto(join(pasta, nome)) }));
  const numeros = new Set(adrs.map((a) => a.numero));
  const vistos = new Set();
  for (const a of adrs) {
    if (vistos.has(a.numero)) achados.push(achado('adr/numeracao', a.arquivo, 1, `outro ADR já usa o número ${a.nome.slice(0, 4)}`));
    vistos.add(a.numero);
  }
  const maior = Math.max(0, ...numeros);
  for (let n = 1; n <= maior; n++) {
    if (!numeros.has(n)) achados.push(achado('adr/numeracao', 'docs/adr', 1, `falta o ADR ${String(n).padStart(4, '0')} (numeração sem buracos)`));
  }
  adrs.forEach((a) => {
    const cab = lerCabecalho(a.texto);
    if (!cab) { achados.push(achado('adr/cabecalho', a.arquivo, 1, 'sem cabeçalho YAML (status)')); return; }
    a.status = cab.dados.status;
    if (!STATUS_ADR.includes(a.status)) {
      achados.push(achado('adr/cabecalho', a.arquivo, 2, `status "${a.status ?? ''}" fora da lista (${STATUS_ADR.join(', ')})`));
    }
    const por = cab.dados['substituido-por'];
    if (String(a.status).startsWith('substituido') && !(Array.isArray(por) && por.length)) {
      achados.push(achado('adr/substituido', a.arquivo, 2, `status "${a.status}" pede "substituido-por: [N]"`));
    }
    if (por !== undefined && !String(a.status).startsWith('substituido')) {
      achados.push(achado('adr/substituido', a.arquivo, 2, `"substituido-por" só vale com status substituido ou substituido-em-parte`));
    }
    for (const n of Array.isArray(por) ? por : []) {
      if (!numeros.has(n) || n === a.numero) achados.push(achado('adr/substituido', a.arquivo, 2, `substituido-por aponta para o ADR ${n}, que não existe`));
    }
  });
  const indice = join(pasta, 'README.md');
  if (!existsSync(indice)) return [...achados, achado('adr/indice', 'docs/adr/README.md', 1, 'sem o índice dos ADRs')];
  const linhas = linhasDeTabelasCom(lerTexto(indice), 'ADR', 'Status');
  for (const a of adrs) {
    const linha = linhas.find((l) => l.texto.includes(`](${a.nome})`));
    if (!linha) { achados.push(achado('adr/indice', 'docs/adr/README.md', 1, `o ADR ${a.nome.slice(0, 4)} não está no índice`)); continue; }
    const rotulo = { aceito: 'Aceito', proposto: 'Proposto', 'substituido-em-parte': 'Substituído em parte', substituido: 'Substituído' }[a.status];
    const celula = linha.celulas[linha.coluna('Status')] ?? '';
    if (rotulo && !(celula === rotulo || celula.startsWith(`${rotulo} por`))) {
      achados.push(achado('adr/indice', 'docs/adr/README.md', linha.linha, `o índice diz "${celula}" para o ADR ${a.nome.slice(0, 4)}, mas o cabeçalho diz "${a.status}"`));
    }
  }
  return achados;
}

/** Quem decide por heurística avisa no Javadoc ("Heurística: … (docs/heuristicas.md)") e entra no mapa (ADR-0035). */
export function verificarHeuristicas(raiz) {
  const mapa = join(raiz, 'docs/heuristicas.md');
  const fonte = join(raiz, 'back/src/main/java');
  if (!existsSync(fonte)) return [];
  const texto = existsSync(mapa) ? lerTexto(mapa) : '';
  const achados = [];
  const varrer = (pasta) => {
    for (const nome of readdirSync(pasta)) {
      const caminho = join(pasta, nome);
      if (statSync(caminho).isDirectory()) varrer(caminho);
      else if (nome.endsWith('.java') && /Heurística:[^*]*\(docs\/heuristicas\.md\)/.test(lerTexto(caminho))) {
        const classe = nome.slice(0, -5);
        if (!new RegExp(`\\b${classe}\\b`).test(texto)) {
          achados.push(achado('heuristicas', posix(relative(raiz, caminho)), 1, `${classe} se diz heurística, mas docs/heuristicas.md não a cita`));
        }
      }
    }
  };
  varrer(fonte);
  return achados;
}

/**
 * O front escreve tamanho de letra e canto pelos tokens (`var(--text-*)`, `var(--radius*)`), nunca em px, rem ou em
 * (#397): a escala mora em `front/src/styles/tokens.css`, o único arquivo dispensado. Vale para os CSS e para os
 * `styles` dos componentes (.ts), fora os testes. `0`, porcentagem (o círculo) e o tamanho fluido (`min()`, `max()`,
 * `clamp()`, `calc()`, como o total do Mês, que acompanha a largura) passam.
 */
export function verificarTokensDoFront(raiz) {
  const pastas = ['front/src/app', 'front/src/styles'].map((p) => join(raiz, p)).filter(existsSync);
  const solto = /(font-size|border(?:-(?:top|bottom)-(?:left|right))?-radius):\s*([^;`]*?\d(?:\.\d+)?(?:px|rem|em)\b[^;`]*)/;
  const achados = [];
  const varrer = (pasta) => {
    for (const nome of readdirSync(pasta)) {
      const caminho = join(pasta, nome);
      if (statSync(caminho).isDirectory()) {
        if (!PASTAS_IGNORADAS.has(nome)) varrer(caminho);
      } else if ((nome.endsWith('.css') || (nome.endsWith('.ts') && !nome.endsWith('.spec.ts'))) && nome !== 'tokens.css') {
        lerTexto(caminho).split('\n').forEach((linha, i) => {
          const m = solto.exec(linha);
          if (m && !/\b(?:min|max|clamp|calc)\(/.test(m[2])) {
            achados.push(achado('front/tokens', posix(relative(raiz, caminho)), i + 1, `${m[1]}: ${m[2].trim()}; use o token (var(--text-*) ou var(--radius*), em styles/tokens.css)`));
          }
        });
      }
    }
  };
  pastas.forEach(varrer);
  return achados;
}

/**
 * O catálogo (`/componentes`, `shared/ui/components-page.html`) mostra todo componente de `shared/ui/` (#475,
 * ADR-0047): é o mapa que quem escreve uma tela consulta antes de criar a sua, então não pode ficar para trás.
 */
export function verificarCatalogoDoFront(raiz) {
  const pasta = join(raiz, 'front/src/app/shared/ui');
  const pagina = join(pasta, 'components-page.html');
  if (!existsSync(pasta)) return [];
  const catalogo = existsSync(pagina) ? lerTexto(pagina) : '';
  const achados = [];
  for (const nome of readdirSync(pasta).sort()) {
    if (!nome.endsWith('.ts') || nome.endsWith('.spec.ts') || nome === 'components-page.ts') continue;
    const caminho = join(pasta, nome);
    lerTexto(caminho).split('\n').forEach((linha, i) => {
      const m = /^\s*selector:\s*['"`]([^'"`]+)['"`]/.exec(linha);
      const elementos = m ? m[1].split(',').map((x) => x.trim()).filter((x) => /^app-[a-z0-9-]+$/.test(x)) : [];
      if (elementos.length && !elementos.some((e) => new RegExp(`<${e}[\\s/>]`).test(catalogo))) {
        achados.push(achado('front/catalogo', posix(relative(raiz, caminho)), i + 1,
          `<${elementos[0]}> não aparece no catálogo: acrescente uma seção em shared/ui/components-page.html (/componentes), que é onde quem escreve uma tela procura o que já existe (ADR-0047)`));
      }
    });
  }
  return achados;
}

/** Os workflows usam o JDK e o Node do back/pom.xml (`java.version` e `nodeVersion`), a fonte das versões (#216). */
export function verificarVersoesDosWorkflows(raiz) {
  const pom = join(raiz, 'back', 'pom.xml');
  const pastaWorkflows = join(raiz, '.github', 'workflows');
  if (!existsSync(pom) || !existsSync(pastaWorkflows)) return [];
  const textoPom = lerTexto(pom);
  const esperado = {
    'java-version': /<java\.version>([^<]+)<\/java\.version>/.exec(textoPom)?.[1],
    'node-version': /<nodeVersion>v?([^<]+)<\/nodeVersion>/.exec(textoPom)?.[1],
  };
  const achados = [];
  for (const nome of readdirSync(pastaWorkflows).filter((n) => /\.ya?ml$/.test(n)).sort()) {
    const arquivo = `.github/workflows/${nome}`;
    lerTexto(join(raiz, arquivo)).split('\n').forEach((linha, i) => {
      const m = linha.match(/^\s*(java-version|node-version):\s*['"]?([^'"#\s]+)/);
      // uma expressão (${{ matrix.node }}) não é versão escrita à mão
      if (!m || m[2].startsWith('$') || !esperado[m[1]] || m[2] === esperado[m[1]]) return;
      achados.push(achado('versoes', arquivo, i + 1,
        `${m[1]}: ${m[2]}, mas o back/pom.xml pede ${esperado[m[1]]}; use a versão do pom (${m[1] === 'java-version' ? 'java.version' : 'nodeVersion'})`));
    });
  }
  return achados;
}

/** Migração Flyway publicada não é editada: só arquivos novos em db/cofre em relação à base. */
export function verificarMigracoes(raiz, base) {
  let saida;
  try {
    saida = execFileSync('git', ['diff', '--name-status', `${base}...HEAD`, '--', MIGRACOES], { cwd: raiz, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] });
  } catch {
    return [{ ...achado('migracoes', MIGRACOES, 1, `não deu para comparar com "${base}" (git fetch da base?)`), aviso: true }];
  }
  return saida.split('\n').filter(Boolean).map((l) => l.split('\t'))
    .filter(([tipo]) => !tipo.startsWith('A'))
    .map(([tipo, ...arquivos]) => achado('migracoes', arquivos.at(-1), 1,
      `migração publicada ${tipo.startsWith('D') ? 'apagada' : tipo.startsWith('R') ? 'renomeada' : 'editada'}: mudança de schema é migração nova (CLAUDE.md)`));
}

// ---------- PR ----------

/** O PR diz de onde veio, o título segue Conventional Commits e a branch tem o prefixo do tipo. As branches de BRANCHES_ISENTAS (release-please, Dependabot) ficam fora. */
export function verificarPr({ titulo = '', corpo = '', branch = '', base = '' }, { conferirTitulo = true, conferirCorpo = true } = {}) {
  if (BRANCHES_ISENTAS.some((p) => branch.startsWith(p))) return [];
  const achados = [];
  const tipos = TIPOS_COMMIT.join('|');
  if (conferirTitulo && !new RegExp(`^(${tipos})(\\([^()]+\\))?!?: \\S`, 'u').test(titulo)) {
    achados.push(achado('pr/titulo', 'PR', 0, `título "${titulo}" fora de Conventional Commits (${TIPOS_COMMIT.join(', ')})`));
  }
  if (conferirCorpo && !issuesDoCorpo(corpo).length) {
    achados.push(achado('pr/issue', 'PR', 0, 'o corpo do PR não diz de que issue veio: "Closes #N" (ou "Refs #N" se só avança parte dela)'));
  }
  if (branch && !PREFIXOS_BRANCH.some((p) => branch.startsWith(p))) {
    achados.push(achado('pr/branch', 'PR', 0, `branch "${branch}" sem o prefixo do tipo (${PREFIXOS_BRANCH.join(', ')}); na nuvem, crie a branch do tipo a partir da ccr- e suba essa`));
  }
  if (conferirCorpo && base) achados.push(...verificarEntrega({ corpo, branch, base }));
  return achados;
}

/**
 * Quem fecha a issue de um trabalho grande é o PR final da entrega (ADR-0037): o PR de etapa (base `entrega/*`)
 * só a cita com `Refs`, e o PR de `entrega/<N>-…` para outra base leva `Closes #N`. Sem issue citada, quem acusa é o `pr/issue` de verificarPr.
 */
function verificarEntrega({ corpo, branch, base }) {
  const citacoes = citacoesDoCorpo(corpo);
  if (!citacoes.length) return [];
  if (base.startsWith('entrega/')) {
    const fechando = citacoes.filter((c) => c.fecha);
    return fechando.length
      ? [achado('pr/issue', 'PR', 0, `PR de etapa (base ${base}) cita a issue com "Refs #N", não "${fechando[0].palavra} #${fechando[0].numero}": quem fecha a issue é o PR final da entrega`)]
      : [];
  }
  const numero = /^entrega\/(\d+)-/.exec(branch)?.[1];
  if (numero && !citacoes.some((c) => c.fecha && c.numero === Number(numero))) {
    return [achado('pr/issue', 'PR', 0, `PR final da entrega (${branch}) precisa de "Closes #${numero}" no corpo`)];
  }
  return [];
}

/**
 * O PR de um `gh pr create` na linha do Bash: título, corpo e branch, quando dá para saber pela
 * própria linha. null se a linha não abre PR; cada campo, null se não dá para saber (sem `--head`, a
 * branch é a atual; sem `--base`, a padrão; `--fill`, título por variável, `--body-file -`). O corpo num heredoc dentro de
 * `"$(cat <<'EOF' … EOF)"` é lido; o de `--body-file arquivo`, pelo `lerArquivo`.
 */
export function lerGhPrCreate(comando, { lerArquivo = () => null } = {}) {
  const inicio = comando.search(/(?:^|[\s;&|(])gh\s+pr\s+create\b/);
  if (inicio < 0) return null;
  const palavras = palavrasDoShell(comando.slice(inicio).replace(/^[\s;&|(]/, ''));
  let titulo, corpo, branch, base;
  for (let k = 3; k < palavras.length; k++) {
    const palavra = palavras[k];
    if (palavra === null) continue;
    const igual = palavra.startsWith('--') ? palavra.indexOf('=') : -1;
    const opcao = igual > 0 ? palavra.slice(0, igual) : palavra;
    const valor = () => (igual > 0 ? palavra.slice(igual + 1) : palavras[++k] ?? null);
    if (opcao === '--title' || opcao === '-t') titulo = valor();
    else if (opcao === '--body' || opcao === '-b') corpo = valor();
    else if (opcao === '--body-file' || opcao === '-F') {
      const arquivo = valor();
      corpo = arquivo === null || arquivo === '-' ? null : lerArquivo(arquivo);
    } else if (opcao === '--head' || opcao === '-H') branch = valor();
    else if (opcao === '--base' || opcao === '-B') base = valor();
  }
  return { titulo: titulo ?? null, corpo: corpo ?? null, branch: branch ?? null, base: base ?? null };
}

/**
 * As palavras de um comando do shell até o fim dele (quebra de linha, `;`, `|`, `&` ou o começo de
 * um heredoc), com as aspas resolvidas; null na palavra que depende de variável ou de outro comando.
 * A exceção é `$(cat <<'EOF' … EOF)`, que vira o texto do heredoc.
 */
function palavrasDoShell(texto) {
  const palavras = [];
  let atual = '', tem = false, desconhecida = false, i = 0;
  const fechar = () => {
    if (tem) palavras.push(desconhecida ? null : atual);
    atual = ''; tem = false; desconhecida = false;
  };
  const substituir = () => {
    const s = substituicao(texto, i);
    if (s.texto === null) desconhecida = true; else atual += s.texto;
    i = s.fim;
  };
  while (i < texto.length) {
    const c = texto[i];
    if ('\n;|&'.includes(c) || texto.startsWith('<<', i)) break;
    if (c === ' ' || c === '\t') { fechar(); i++; continue; }
    tem = true;
    if (c === '\\') {
      if (texto[i + 1] !== '\n') atual += texto[i + 1] ?? '';
      i += 2;
    } else if (c === "'") {
      const fim = texto.indexOf("'", i + 1);
      if (fim < 0) { desconhecida = true; break; }
      atual += texto.slice(i + 1, fim);
      i = fim + 1;
    } else if (c === '"') {
      i++;
      while (i < texto.length && texto[i] !== '"') {
        if (texto[i] === '\\' && '"\\$`\n'.includes(texto[i + 1])) {
          if (texto[i + 1] !== '\n') atual += texto[i + 1];
          i += 2;
        } else if (texto.startsWith('$(', i)) {
          substituir();
        } else {
          if (texto[i] === '`' || (texto[i] === '$' && /[\w{]/.test(texto[i + 1] ?? ''))) desconhecida = true;
          atual += texto[i++];
        }
      }
      i++;
    } else if (texto.startsWith('$(', i)) {
      substituir();
    } else {
      if (c === '`' || (c === '$' && /[\w{]/.test(texto[i + 1] ?? ''))) desconhecida = true;
      atual += c;
      i++;
    }
  }
  fechar();
  return palavras;
}

/** O `$(…)` que começa em `i`: o texto, se for `cat <<EOF` (o heredoc), e onde termina. */
function substituicao(texto, i) {
  const m = /^\$\(\s*cat\s+<<-?\s*(['"]?)(\w+)\1[ \t]*\n/.exec(texto.slice(i));
  if (m) {
    const comeco = i + m[0].length;
    const resto = texto.slice(comeco);
    const fim = resto.search(new RegExp(`^${m[2]}[ \\t]*$`, 'm'));
    if (fim < 0) return { texto: null, fim: texto.length };
    const depois = texto.indexOf(')', comeco + fim + m[2].length);
    return { texto: resto.slice(0, fim), fim: depois < 0 ? texto.length : depois + 1 };
  }
  let nivel = 0;
  for (let k = i + 1; k < texto.length; k++) {
    if (texto[k] === '(') nivel++;
    else if (texto[k] === ')' && --nivel === 0) return { texto: null, fim: k + 1 };
  }
  return { texto: null, fim: texto.length };
}

/** A branch em que a pasta está; null fora de um repositório ou com o HEAD solto (o CI). */
function branchAtual(pasta) {
  try {
    const nome = execFileSync('git', ['rev-parse', '--abbrev-ref', 'HEAD'], { cwd: pasta, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
    return nome && nome !== 'HEAD' ? nome : null;
  } catch {
    return null;
  }
}

/** As issues que o corpo cita, com a palavra usada e se ela fecha a issue (`Closes`, `Fixes`, `Resolves`) ou só cita (`Refs`). */
export function citacoesDoCorpo(corpo) {
  const semComentarios = corpo.replace(/<!--[\s\S]*?-->/g, '');
  return [...semComentarios.matchAll(/\b(close[sd]?|fix(?:e[sd])?|resolve[sd]?|refs?)\s*:?\s+(?:[\w.-]+\/[\w.-]+)?#(\d+)/gi)]
    .map((m) => ({ palavra: m[1], numero: Number(m[2]), fecha: !/^refs?$/i.test(m[1]) }));
}

export function issuesDoCorpo(corpo) {
  return citacoesDoCorpo(corpo).map((c) => c.numero);
}

async function verificarIssuesNoGitHub(numeros) {
  const token = process.env.GITHUB_TOKEN;
  const repo = process.env.GITHUB_REPOSITORY;
  if (!token || !repo) return [];
  const achados = [];
  for (const n of numeros) {
    try {
      const r = await fetch(`https://api.github.com/repos/${repo}/issues/${n}`, {
        headers: { Authorization: `Bearer ${token}`, Accept: 'application/vnd.github+json', 'User-Agent': 'verificar-cofre' },
      });
      if (r.status === 404) achados.push(achado('pr/issue', 'PR', 0, `a issue #${n} citada no corpo não existe`));
      else if (r.ok && (await r.json()).pull_request) achados.push(achado('pr/issue', 'PR', 0, `#${n} é um PR, não uma issue`));
      else if (!r.ok) achados.push({ ...achado('pr/issue', 'PR', 0, `não deu para conferir a issue #${n} (HTTP ${r.status})`), aviso: true });
    } catch (e) {
      achados.push({ ...achado('pr/issue', 'PR', 0, `não deu para conferir a issue #${n} (${e.message})`), aviso: true });
    }
  }
  return achados;
}

// ---------- planos de contrato ----------

/** O que não é plano na raiz de docs/plan/ (o processo traz o modelo do contrato; os outros são índice e prompt). */
const NAO_SAO_PLANOS = new Set(['processo.md', 'README.md', 'prompt-de-sessao.md']);
const REVISAR = /^\*\*Revisar:\*\*\s*(sim|não)(?![\p{L}\p{N}])/u;

/**
 * Lê um plano no formato do contrato (processo.md, item 4): a issue da linha `Issue: [#N](…)` e as etapas
 * (`## <k>. …`), cada uma com `**Revisar:**` na primeira linha e as seções `### Parar se` e `### Pronto quando`.
 * Linhas de bloco de código não contam. `ehContrato` diz se o plano usa o campo `**Revisar:**` em algum lugar;
 * `revisar` é 'sim', 'não' ou null (ausente ou fora do formato); em `parar` e `pronto`, `presente` diz se a seção
 * existe e `texto` o que ela tem (vazio se só linhas em branco); `secoes` lista todo `### ` da etapa, com o nome e a
 * linha. Usado pelo verificador e pelo `tools/piloto.mjs`.
 */
export function lerContratos(texto) {
  let emCodigo = false;
  const linhas = texto.split('\n').map((l) => {
    if (/^\s*(```|~~~)/.test(l)) { emCodigo = !emCodigo; return null; }
    return emCodigo ? null : l;
  });
  const ehContrato = linhas.some((l) => l?.startsWith('**Revisar:**'));

  let issue = null, linhaIssue = null;
  const titulo = linhas.findIndex((l) => l?.startsWith('# '));
  for (let i = titulo + 1; i < linhas.length && !/^##(?!#)\s/.test(linhas[i] ?? ''); i++) {
    if (linhas[i]?.trim()) {
      linhaIssue = i + 1;
      issue = Number(/Issue: \[#(\d+)\]\(/.exec(linhas[i])?.[1]) || null;
      break;
    }
  }

  const etapas = [];
  let atual = null, secao = null, vistaPrimeira = false;
  linhas.forEach((l, i) => {
    if (l === null) return;
    const nova = /^##(?!#)\s+(\d+)\.\s+(.*)$/.exec(l);
    if (nova || /^##(?!#)\s/.test(l)) {
      atual = nova && { numero: Number(nova[1]), linha: i + 1, titulo: nova[2].trim(), revisar: null,
        parar: { presente: false, texto: '' }, pronto: { presente: false, texto: '' }, secoes: [] };
      if (atual) etapas.push(atual);
      secao = null; vistaPrimeira = false;
      return;
    }
    if (!atual) return;
    if (!vistaPrimeira && l.trim()) {
      vistaPrimeira = true;
      atual.revisar = REVISAR.exec(l)?.[1] ?? null;
    }
    const cabecalho = /^###(?!#)\s+(.*?)\s*$/.exec(l);
    if (cabecalho) {
      const nome = cabecalho[1];
      atual.secoes.push({ nome, linha: i + 1 });
      secao = null;
      if (nome === 'Parar se' && !atual.parar.presente) { atual.parar.presente = true; secao = atual.parar; }
      else if (nome === 'Pronto quando' && !atual.pronto.presente) { atual.pronto.presente = true; secao = atual.pronto; }
    } else if (secao && l.trim()) {
      secao.texto = secao.texto ? `${secao.texto}\n${l.trim()}` : l.trim();
    }
  });
  return { ehContrato, issue, linhaIssue, etapas };
}

/** Todo plano de contrato (o que usa `**Revisar:**`) na raiz de docs/plan/ tem a issue, e cada etapa o seu contrato completo. */
export function verificarContratos(raiz) {
  const pasta = join(raiz, 'docs/plan');
  if (!existsSync(pasta)) return [];
  const achados = [];
  for (const nome of readdirSync(pasta).filter((n) => n.endsWith('.md') && !NAO_SAO_PLANOS.has(n)).sort()) {
    if (!statSync(join(pasta, nome)).isFile()) continue;
    const arquivo = `docs/plan/${nome}`;
    const plano = lerContratos(lerTexto(join(pasta, nome)));
    if (!plano.ehContrato) continue;
    const falta = (linha, mensagem) => achados.push(achado('plano/contrato', arquivo, linha, mensagem));
    if (plano.issue === null) falta(plano.linhaIssue ?? 1, 'a primeira linha depois do título precisa ser "Issue: [#N](…)", que é como o Piloto acha o plano da issue');
    if (!plano.etapas.length) falta(1, 'usa "**Revisar:**", mas não tem nenhuma seção "## k. título" (k = número da etapa no checklist da issue)');
    let anterior = 0;
    for (const e of plano.etapas) {
      const nomeEtapa = `etapa ${e.numero} ("${e.titulo}")`;
      if (e.numero <= anterior) falta(e.linha, `${nomeEtapa}: número repetido ou fora de ordem (a anterior é a ${anterior}); a seção ## k. é o k-ésimo item do checklist da issue`);
      else anterior = e.numero;
      if (e.revisar === null) falta(e.linha, `${nomeEtapa}: a primeira linha da seção precisa ser "**Revisar:** sim" ou "**Revisar:** não" (com ou sem " — motivo")`);
      for (const [campo, rotulo] of [[e.parar, 'Parar se'], [e.pronto, 'Pronto quando']]) {
        if (!campo.presente) falta(e.linha, `${nomeEtapa}: falta a seção "### ${rotulo}"`);
        else if (!campo.texto) falta(e.linha, `${nomeEtapa}: a seção "### ${rotulo}" está vazia (use "—" se não há nada a dizer)`);
      }
      for (const s of e.secoes.filter((s) => /^Desenho(?!\p{L})/u.test(s.nome))) {
        falta(s.linha, `${nomeEtapa}: a seção "### Desenho" saiu do contrato (#517); descreva o desenho no "### Decidido", citando os artboards, e comprove com os prints do comprovar-pr (processo.md, item 8)`);
      }
    }
  }
  return achados;
}

// ---------- formulários de issue ----------

/** Os tipos de issue, um rótulo cada (ADR-0028). Definidos só aqui: o `tools/piloto.mjs` importa. */
export const TIPOS_DE_ISSUE = ['bug', 'melhoria', 'manutenção', 'ideia'];
/** Os tipos que viram implementação e entram no Piloto; a `ideia` termina numa decisão. */
export const TIPOS_IMPLEMENTAVEIS = ['bug', 'melhoria', 'manutenção'];

const ITEM_ABERTO = /^\s*[-*]\s+\[ \]\s/;

/** Um valor escalar de YAML numa linha: entre aspas duplas (com os escapes de JSON), simples, ou cru. */
function escalarYaml(cru) {
  const v = cru.trim();
  if (v.startsWith('"')) { try { return JSON.parse(v); } catch { return v.slice(1, -1); } }
  if (v.startsWith("'")) return v.slice(1, -1).replace(/''/g, "'");
  return v;
}

/**
 * Lê um formulário de issue do GitHub (`.github/ISSUE_TEMPLATE/*.yml`) no formato que este repositório usa: `labels`
 * numa lista entre colchetes e, em `body`, cada campo com `type`, `id`, `label`, `value` (numa linha ou em bloco `|`)
 * e `required`. Não é um leitor de YAML completo: é o bastante para os formulários daqui, e o que ele não entende
 * (um campo sem `label`, os rótulos fora de colchetes) aparece como falta na regra `issue/formulario`.
 */
export function lerFormulario(texto) {
  const linhas = texto.replace(/\r\n/g, '\n').split('\n');
  const emLinha = /^labels:\s*\[(.*)\]\s*$/m.exec(texto);
  let rotulos = emLinha?.[1].split(',').map(escalarYaml).filter(Boolean) ?? [];
  const inicio = linhas.findIndex((l) => /^labels:\s*$/.test(l));
  if (!emLinha && inicio >= 0) {
    rotulos = [];
    for (let i = inicio + 1; i < linhas.length && /^\s+-\s/.test(linhas[i]); i++) rotulos.push(escalarYaml(linhas[i].replace(/^\s+-\s/, '')));
  }
  const campos = [];
  let atual = null;
  for (let i = 0; i < linhas.length; i++) {
    const linha = linhas[i];
    const tipo = /^\s*-\s+type:\s*(\S+)/.exec(linha);
    if (tipo) { atual = { tipo: tipo[1], id: null, rotulo: null, valor: '', obrigatorio: false, linha: i + 1 }; campos.push(atual); continue; }
    if (!atual) continue;
    const chave = /^(\s*)(id|label|value|required):\s*(.*)$/.exec(linha);
    if (!chave) continue;
    const [, recuo, nome, resto] = chave;
    let valor = resto;
    if (/^[|>][-+]?\s*$/.test(resto)) {
      const bloco = [];
      while (i + 1 < linhas.length && (linhas[i + 1].trim() === '' || linhas[i + 1].search(/\S/) > recuo.length)) bloco.push(linhas[++i]);
      const margem = Math.min(...bloco.filter((l) => l.trim()).map((l) => l.search(/\S/)));
      valor = bloco.map((l) => l.slice(Number.isFinite(margem) ? margem : 0)).join('\n').trim();
    } else {
      valor = escalarYaml(resto);
    }
    if (nome === 'id') atual.id = valor;
    else if (nome === 'label') atual.rotulo = valor;
    else if (nome === 'value') atual.valor = valor;
    else atual.obrigatorio = valor === 'true';
  }
  return { rotulos, campos };
}

/**
 * Os formulários de issue batem com o processo (item 3) e com o contrato do Piloto (`contratoDaIssue`), #525: cada um
 * tem um rótulo só, que é um tipo e existe em `.github/rotulos.json`; os de tipo implementável têm "Em aberto"
 * obrigatório começando por "Nada", "Pronto quando" obrigatório e "Etapas" obrigatório com exatamente um item aberto
 * no valor padrão. O `config.yml` não é formulário.
 */
export function verificarFormularios(raiz) {
  const pasta = join(raiz, '.github/ISSUE_TEMPLATE');
  if (!existsSync(pasta)) return [];
  const achados = [];
  const caminhoRotulos = join(raiz, '.github/rotulos.json');
  let existentes = null;
  if (existsSync(caminhoRotulos)) {
    try {
      existentes = new Set(JSON.parse(lerTexto(caminhoRotulos)).map((r) => r.nome));
    } catch (erro) {
      achados.push(achado('issue/formulario', '.github/rotulos.json', 1, `não é um JSON válido (${erro.message})`));
    }
  }
  // A lista dos tipos (aqui) e a dos rótulos (rotulos.json) andam juntas: um tipo sem rótulo não existe no GitHub.
  for (const tipo of existentes ? TIPOS_DE_ISSUE : []) {
    if (!existentes.has(tipo)) achados.push(achado('issue/formulario', '.github/rotulos.json', 1, `o tipo "${tipo}" (TIPOS_DE_ISSUE em tools/verificar.mjs) não está aqui; mude as duas listas juntas`));
  }
  for (const nome of readdirSync(pasta).filter((n) => /\.ya?ml$/.test(n) && !/^config\.ya?ml$/.test(n)).sort()) {
    const arquivo = `.github/ISSUE_TEMPLATE/${nome}`;
    const { rotulos, campos } = lerFormulario(lerTexto(join(pasta, nome)));
    const falta = (linha, mensagem) => achados.push(achado('issue/formulario', arquivo, linha, mensagem));
    const tipos = rotulos.filter((r) => TIPOS_DE_ISSUE.includes(r));
    if (rotulos.length !== 1 || tipos.length !== 1) {
      falta(1, `"labels" precisa ter exatamente um rótulo, o do tipo (${TIPOS_DE_ISSUE.join(', ')}); tem [${rotulos.join(', ')}]`);
    }
    for (const r of rotulos) if (existentes && !existentes.has(r)) falta(1, `o rótulo "${r}" não está em .github/rotulos.json`);
    if (!TIPOS_IMPLEMENTAVEIS.includes(tipos[0])) continue;

    const campo = (rotulo) => campos.find((c) => c.rotulo === rotulo);
    const emAberto = campo('Em aberto');
    if (!emAberto) falta(1, 'falta o campo "Em aberto" (o Piloto recusa a issue com decisão pendente; o padrão é "Nada.")');
    else {
      if (!emAberto.obrigatorio) falta(emAberto.linha, '"Em aberto" precisa ser obrigatório (required: true)');
      if (!/^nada/i.test(emAberto.valor)) falta(emAberto.linha, '"Em aberto" precisa vir com o valor "Nada." (o que o contratoDaIssue aceita como vazio)');
    }
    const pronto = campo('Pronto quando');
    if (!pronto) falta(1, 'falta o campo "Pronto quando"');
    else if (!pronto.obrigatorio) falta(pronto.linha, '"Pronto quando" precisa ser obrigatório (required: true)');
    const etapas = campo('Etapas');
    if (!etapas) falta(1, 'falta o campo "Etapas" (o Piloto acha a etapa da vez pelo checklist; sem ele, o /piloto iniciar recusa a issue)');
    else {
      if (!etapas.obrigatorio) falta(etapas.linha, '"Etapas" precisa ser obrigatório (required: true)');
      const itens = etapas.valor.split('\n').filter((l) => ITEM_ABERTO.test(l)).length;
      if (itens !== 1) falta(etapas.linha, `"Etapas" precisa vir com exatamente um item "- [ ] …" no valor padrão (tem ${itens}): a issue de um PR só fica como está`);
    }
  }
  return achados;
}

// ---------- execução ----------

let raizCache;
function raizDoRepo() {
  raizCache ??= normalize(join(dirname(fileURLToPath(import.meta.url)), '..'));
  return raizCache;
}

export function verificarRepositorio(raiz) {
  return [
    ...verificarRaizDocs(raiz),
    ...verificarConflitos(raiz),
    ...verificarMermaid(raiz),
    ...verificarAdrs(raiz),
    ...verificarLinks(raiz),
    ...verificarHeuristicas(raiz),
    ...verificarTokensDoFront(raiz),
    ...verificarCatalogoDoFront(raiz),
    ...verificarVersoesDosWorkflows(raiz),
    ...verificarContratos(raiz),
    ...verificarFormularios(raiz),
  ];
}

function formatar(achados, avisar) {
  const nivel = avisar ? 'aviso' : 'erro';
  return achados.map((a) => `${a.aviso ? 'aviso' : nivel}  ${a.arquivo}${a.linha ? `:${a.linha}` : ''}  [${a.regra}] ${a.mensagem}`).join('\n');
}

function anotacoesGitHub(achados, avisar) {
  for (const a of achados) {
    const tipo = avisar || a.aviso ? 'warning' : 'error';
    const local = a.arquivo === 'PR' ? '' : ` file=${a.arquivo},line=${a.linha || 1},`;
    console.log(`::${tipo}${local || ' '}title=${a.regra}::${a.mensagem}`);
  }
}

async function lerStdin() {
  if (process.stdin.isTTY) return '';
  let dados = '';
  for await (const parte of process.stdin) dados += parte;
  return dados;
}

/** Hook PreToolUse do Claude Code: avisa (additionalContext) ou nega (permissionDecision). */
async function executarHook(raiz, avisar) {
  let entrada = {};
  try { entrada = JSON.parse(await lerStdin() || '{}'); } catch { /* sem entrada: só o repositório */ }
  const ferramenta = entrada.tool_name ?? '';
  const input = entrada.tool_input ?? {};
  const pasta = entrada.cwd ?? raiz;
  const comando = ferramenta === 'Bash' ? input.command ?? '' : '';
  const lerArquivo = (arquivo) => { try { return readFileSync(resolve(pasta, arquivo), 'utf8'); } catch { return null; } };
  const ghPr = ferramenta === 'Bash' ? lerGhPrCreate(comando, { lerArquivo }) : null;
  if (ferramenta === 'Bash' && !ghPr && !/\bgit\s+push\b/.test(comando)) return 0;
  const achados = verificarRepositorio(raiz);
  if (/create_pull_request/.test(ferramenta)) {
    achados.push(...verificarPr({ titulo: input.title, corpo: input.body, branch: input.head, base: input.base }));
  }
  if (ghPr) {
    // o que não dá para ler na linha (corpo de --body-file -, título por variável) fica para o CI
    achados.push(...verificarPr(
      { titulo: ghPr.titulo ?? '', corpo: ghPr.corpo ?? '', branch: ghPr.branch ?? branchAtual(pasta) ?? '', base: ghPr.base ?? '' },
      { conferirTitulo: ghPr.titulo !== null, conferirCorpo: ghPr.corpo !== null },
    ));
  }
  if (!achados.length) return 0;
  const texto = `Verificador (tools/verificar.mjs, ADR-0026) achou ${achados.length} problema(s):\n${formatar(achados, avisar)}`;
  const saida = avisar
    ? { systemMessage: `Verificador: ${achados.length} aviso(s) antes de ${ferramenta === 'Bash' && !ghPr ? 'git push' : 'abrir o PR'}`,
        hookSpecificOutput: { hookEventName: 'PreToolUse', additionalContext: `${texto}\nCorrija no mesmo PR (ou diga ao usuário por que não).` } }
    : { hookSpecificOutput: { hookEventName: 'PreToolUse', permissionDecision: 'deny', permissionDecisionReason: `${texto}\nCorrija e tente de novo.` } };
  console.log(JSON.stringify(saida));
  return 0;
}

async function principal(argv) {
  const opcoes = new Set(argv.filter((a) => a.startsWith('--')));
  const valor = (nome) => { const i = argv.indexOf(nome); return i >= 0 ? argv[i + 1] : undefined; };
  const avisar = opcoes.has('--avisar');
  const raiz = raizDoRepo();

  if (opcoes.has('--hook')) return executarHook(raiz, avisar);

  const achados = verificarRepositorio(raiz);
  const base = valor('--base');
  if (base) achados.push(...verificarMigracoes(raiz, base));

  if (opcoes.has('--pr')) {
    const evento = process.env.GITHUB_EVENT_PATH && JSON.parse(readFileSync(process.env.GITHUB_EVENT_PATH, 'utf8'));
    const pr = evento?.pull_request;
    if (pr) {
      const doPr = verificarPr({ titulo: pr.title, corpo: pr.body ?? '', branch: pr.head?.ref ?? '', base: pr.base?.ref ?? '' }, { conferirTitulo: false });
      achados.push(...doPr);
      if (!pr.head?.ref?.startsWith('release-please--')) achados.push(...(await verificarIssuesNoGitHub(issuesDoCorpo(pr.body ?? ''))));
    }
  }

  if (process.env.GITHUB_ACTIONS) anotacoesGitHub(achados, avisar);
  if (!achados.length) { console.log('Verificador: nada a apontar.'); return 0; }
  console.log(formatar(achados, avisar));
  const erros = achados.filter((a) => !a.aviso).length;
  console.log(`\n${achados.length} achado(s)${avisar ? ' (só avisos: --avisar)' : ''}.`);
  return erros && !avisar ? 1 : 0;
}

const caminhoReal = (c) => { try { return realpathSync.native(c).toLowerCase(); } catch { return normalize(c).toLowerCase(); } };
if (process.argv[1] && caminhoReal(process.argv[1]) === caminhoReal(fileURLToPath(import.meta.url))) {
  principal(process.argv.slice(2)).then((codigo) => { process.exitCode = codigo; });
}
