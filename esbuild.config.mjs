import * as esbuild from 'esbuild';
import { cpSync, readFileSync, writeFileSync, readdirSync, rmSync, mkdirSync } from 'fs';
import { readApplicationIds, syncConfigVersion, tizenIndexHtml } from './scripts/tizen-config.mjs';
import { writeThirdPartyNotices } from './scripts/third-party-notices.mjs';
import { scaleFontSizes } from './scripts/css-transforms.mjs';

// `--preview` builds the desktop preview (pseudo-locale on, no Samsung
// WebAPIs script) into its own folder so it never overwrites a package input.
const isPreview = process.argv.includes('--preview');
const OUT = isPreview ? 'dist-preview' : 'dist';
const version = JSON.parse(readFileSync('package.json', 'utf8')).version;

function transformStylesheets(outDir) {
  for (const file of readdirSync(outDir)) {
    if (!file.endsWith('.css')) continue;
    const path = `${outDir}/${file}`;
    writeFileSync(path, scaleFontSizes(readFileSync(path, 'utf8')));
  }
}

mkdirSync(OUT, { recursive: true });
const libsMarker = '<!-- libs -->';
writeFileSync(
  `${OUT}/index.html`,
  tizenIndexHtml(readFileSync('index.html', 'utf8'), libsMarker, { preview: isPreview }),
);

// `tz pack` run inside the output dir leaves these behind; keep them out of a package.
for (const leftover of ['Debug', 'projects', 'tizen_web_project.yaml']) {
  rmSync(`${OUT}/${leftover}`, { recursive: true, force: true });
}
const configXml = readFileSync('tizen/config.xml', 'utf8');
const { appId } = readApplicationIds(configXml);
writeFileSync(`${OUT}/config.xml`, syncConfigVersion(configXml, version));
cpSync('assets/tizen/icon.png', `${OUT}/icon.png`);

cpSync('css', `${OUT}/css`, { recursive: true });
transformStylesheets(`${OUT}/css`);
cpSync('assets/group-icons', `${OUT}/assets/group-icons`, { recursive: true });
cpSync('assets/icons', `${OUT}/assets/icons`, { recursive: true });

const define = {
  '__APP_VERSION__': JSON.stringify(version),
  '__APP_ID__': JSON.stringify(appId),
  '__ENABLE_PSEUDO_LOCALE__': JSON.stringify(isPreview),
};
// Tizen 7.0+ ships Chromium 94 (docs/tizen/decisions.md D-004).
const TARGET = ['chrome94'];

const shippedBuilds = [
  {
    entryPoints: ['src/app.ts'],
    bundle: true,
    outfile: `${OUT}/js/app.js`,
    format: 'iife',
    target: TARGET,
    external: ['hls.js', 'mpegts.js', 'shaka-player'],
    define,
  },
  {
    entryPoints: ['src/workers/app-worker.ts'],
    bundle: true,
    outfile: `${OUT}/js/app-worker.js`,
    format: 'iife',
    target: TARGET,
    define,
  },
];

const bundled = await Promise.all(shippedBuilds.map((config) =>
  esbuild.build({ ...config, minify: true, metafile: true })));

// Shaka stays a separate lazy bundle for Widevine and ClearKey DASH.
cpSync('node_modules/shaka-player/dist/shaka-player.dash.js', `${OUT}/js/shaka-player.dash.js`);

// HLS and MPEG-TS play through MSE with these libraries.
await esbuild.build({
  entryPoints: ['src/mse-libs.ts'],
  bundle: true,
  outfile: `${OUT}/js/mse-libs.js`,
  format: 'iife',
  target: TARGET,
  minify: true,
});

writeThirdPartyNotices({
  outDir: OUT,
  metafiles: bundled.map(({ metafile }) => metafile),
});

console.log('Build complete.');
