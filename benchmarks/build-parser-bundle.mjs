import * as esbuild from 'esbuild';
import { mkdir, readFile } from 'node:fs/promises';

const outfile = 'test-output/benchmarks/parser-bundle.js';
const appId = /<tizen:application\b[^>]*\sid="([^"]*)"/.exec(await readFile('tizen/config.xml', 'utf8'))?.[1];
const define = {
  __APP_ID__: JSON.stringify(appId),
  __APP_VERSION__: JSON.stringify('0.0.0-benchmark'),
  __ENABLE_PSEUDO_LOCALE__: 'false',
};
await mkdir('test-output/benchmarks', { recursive: true });
await esbuild.build({
  entryPoints: ['benchmarks/parser-entry.ts'],
  bundle: true,
  outfile,
  format: 'iife',
  target: ['chrome94'],
  define,
  minify: true,
});
console.log(`Built ${outfile}`);
