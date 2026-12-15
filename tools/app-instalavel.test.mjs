// O app instalável (ADR-0023, item 1): o service worker guarda só a casca, nenhum dado, e o manifest
// tem o que o Chrome pede para instalar. Lê os arquivos do front: node --test tools/*.test.mjs
import assert from 'node:assert/strict';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { describe, test } from 'node:test';
import { fileURLToPath } from 'node:url';

const front = join(dirname(fileURLToPath(import.meta.url)), '..', 'front');
const ler = (arquivo) => JSON.parse(readFileSync(join(front, arquivo), 'utf8'));

describe('ngsw-config.json', () => {
  const config = ler('ngsw-config.json');

  test('sem dataGroups: nenhuma resposta da API fica no aparelho', () => {
    assert.equal(config.dataGroups, undefined);
  });

  test('a navegação para /api não cai na casca', () => {
    assert.ok(config.navigationUrls.includes('!/api/**'));
    assert.ok(config.navigationUrls.includes('!/api'));
  });

  test('nenhum grupo de arquivos pega a API', () => {
    for (const grupo of config.assetGroups) {
      for (const arquivo of grupo.resources.files ?? []) {
        assert.ok(!arquivo.startsWith('/api'), `${grupo.name}: ${arquivo}`);
      }
      assert.equal(grupo.resources.urls, undefined, `${grupo.name} não guarda URL de fora`);
    }
  });

  test('o angular.json usa este arquivo', () => {
    assert.equal(ler('angular.json').projects.frontend.architect.build.options.serviceWorker, 'ngsw-config.json');
  });
});

describe('manifest.webmanifest', () => {
  const manifest = ler('public/manifest.webmanifest');

  test('instalável: nome, início, standalone e os ícones de 192 e 512 (um maskable)', () => {
    assert.equal(manifest.name, 'Cofre');
    assert.equal(manifest.start_url, '/');
    assert.equal(manifest.display, 'standalone');
    const tamanhos = manifest.icons.map((i) => i.sizes);
    assert.ok(tamanhos.includes('192x192'));
    assert.ok(tamanhos.includes('512x512'));
    assert.ok(manifest.icons.some((i) => i.purpose === 'maskable'));
  });

  test('os ícones existem em public/', () => {
    for (const icone of manifest.icons) {
      assert.ok(existsSync(join(front, 'public', icone.src)), icone.src);
    }
  });
});

describe('index.html', () => {
  const html = readFileSync(join(front, 'src', 'index.html'), 'utf8');

  test('liga o manifest e não busca fonte fora', () => {
    assert.match(html, /rel="manifest"/);
    assert.doesNotMatch(html, /fonts\.googleapis|fonts\.gstatic/);
  });
});
