// Gera o ícone do app para o instalador e a bandeja (deploy\app.ico) a partir do favicon do front
// (a fechadura), renderizando cada tamanho do SVG: nada de reduzir um bitmap grande. O .ico é
// commitado; rode de novo só se a marca mudar. O sharp fica fora das dependências do build:
//
//   cd <pasta temporária>; npm install sharp@0.35.4
//   node <repositório>\installer\gen-icon.mjs        (rodado de dentro da pasta temporária)
import { createRequire } from 'node:module';
import { readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

// o sharp vem do node_modules da pasta de onde o script é rodado
const sharp = createRequire(join(process.cwd(), 'noop.js'))('sharp');

const repo = fileURLToPath(new URL('..', import.meta.url));
const svg = await readFile(join(repo, 'front', 'public', 'favicon.svg'));

// a bandeja escolhe pela DPI do monitor (16 a 100%, 20 a 125%, 24 a 150%, 32 a 200%…); 256 é o do
// Explorer e de "Adicionar ou remover programas"
const sizes = [16, 20, 24, 32, 40, 48, 64, 256];

/**
 * Uma imagem do .ico: até 64 px, DIB de 32 bits (BGRA, de baixo para cima, com a máscara AND
 * zerada), que o System.Drawing do .NET Framework (a bandeja) lê; o de 256, PNG.
 */
async function image(size) {
  const render = sharp(svg, { density: Math.ceil((72 * size) / 32) * 2 }).resize(size, size);
  if (size >= 256) return render.png({ compressionLevel: 9 }).toBuffer();
  const rgba = await render.ensureAlpha().raw().toBuffer();
  const info = Buffer.alloc(40);
  info.writeUInt32LE(40, 0);
  info.writeInt32LE(size, 4);
  info.writeInt32LE(size * 2, 8); // a altura conta a cor e a máscara
  info.writeUInt16LE(1, 12);
  info.writeUInt16LE(32, 14);
  const pixels = Buffer.alloc(size * size * 4);
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const from = (y * size + x) * 4;
      const to = ((size - 1 - y) * size + x) * 4;
      pixels[to] = rgba[from + 2];
      pixels[to + 1] = rgba[from + 1];
      pixels[to + 2] = rgba[from];
      pixels[to + 3] = rgba[from + 3];
    }
  }
  const mask = Buffer.alloc(Math.ceil(size / 32) * 4 * size);
  return Buffer.concat([info, pixels, mask]);
}

const pngs = await Promise.all(sizes.map(image));

// ICONDIR (6 bytes) + uma ICONDIRENTRY (16 bytes) por tamanho + as imagens
const header = Buffer.alloc(6 + 16 * sizes.length);
header.writeUInt16LE(0, 0);
header.writeUInt16LE(1, 2);
header.writeUInt16LE(sizes.length, 4);
let offset = header.length;
sizes.forEach((size, i) => {
  const entry = 6 + 16 * i;
  header.writeUInt8(size >= 256 ? 0 : size, entry);
  header.writeUInt8(size >= 256 ? 0 : size, entry + 1);
  header.writeUInt8(0, entry + 2);
  header.writeUInt8(0, entry + 3);
  header.writeUInt16LE(1, entry + 4);
  header.writeUInt16LE(32, entry + 6);
  header.writeUInt32LE(pngs[i].length, entry + 8);
  header.writeUInt32LE(offset, entry + 12);
  offset += pngs[i].length;
});

const out = join(repo, 'deploy', 'app.ico');
await writeFile(out, Buffer.concat([header, ...pngs]));
console.log(`${out}: ${sizes.join(', ')} px`);
