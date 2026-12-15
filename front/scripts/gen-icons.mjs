// Gera os ícones do app instalável (ADR-0023, item 1) a partir de public/favicon.svg e de
// icons/icon-maskable.svg (o fundo cheio, com o desenho dentro da zona segura de 80%). Os PNGs entram
// no commit: o build não roda isto. O sharp vem pelo npx (sharp-cli), fora das dependências do build.
//
//   cd front; node scripts/gen-icons.mjs
import { execFileSync } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const SHARP_CLI = 'sharp-cli@6.1.1';
const front = join(dirname(fileURLToPath(import.meta.url)), '..');
const favicon = join(front, 'public', 'favicon.svg');
const maskable = join(front, 'icons', 'icon-maskable.svg');

const icons = [
  { from: favicon, to: 'pwa-192x192.png', size: 192 },
  { from: favicon, to: 'pwa-512x512.png', size: 512 },
  { from: favicon, to: 'favicon-32x32.png', size: 32 },
  { from: maskable, to: 'maskable-icon-512x512.png', size: 512 },
  // o iOS não usa transparência no ícone da tela inicial: o de fundo cheio
  { from: maskable, to: 'apple-touch-icon-180x180.png', size: 180 },
];

for (const { from, to, size } of icons) {
  // no Windows o npx é um .cmd e pede o shell, que não põe aspas: os caminhos vão entre aspas
  const windows = process.platform === 'win32';
  const caminho = (p) => (windows ? `"${p}"` : p);
  const out = join(front, 'public', to);
  execFileSync(
    'npx',
    ['--yes', SHARP_CLI, '--density', '600', '-i', caminho(from), '-o', caminho(out), 'resize', String(size), String(size)],
    {
      stdio: 'inherit',
      shell: windows,
    },
  );
  console.log(`${to} (${size}×${size})`);
}
