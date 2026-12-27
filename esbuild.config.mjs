import * as esbuild from 'esbuild';
import { cpSync, existsSync, readFileSync, writeFileSync, readdirSync, rmSync, mkdirSync } from 'fs';
import { randomUUID } from 'node:crypto';
import { parseEnv } from 'node:util';
import {
  LEGACY_JS_BANNER,
  scanBundle,
  formatViolations,
} from './scripts/compat-gate.mjs';
import { readApplicationIds, syncConfigVersion, tizenIndexHtml } from './scripts/tizen-config.mjs';
import { validateShakaBundle } from './scripts/shaka-compat-gate.mjs';
import { writeThirdPartyNotices } from './scripts/third-party-notices.mjs';
import {
  convertLegacyColorSyntax,
  generateFlexGapFallback,
  linkedStylesheets,
  scaleFontSizes,
} from './scripts/css-transforms.mjs';

const isPreview = process.argv.includes('--preview');
const platformArg = process.argv.find((arg) => arg.startsWith('--platform='));
const PLATFORM = platformArg ? platformArg.slice('--platform='.length) : 'webos';
const TARGETS = { webos: ['dist', 'chrome53'], tizen: ['dist-tizen', 'chrome85'], tauri: ['dist-tauri', 'chrome94'] };
if (!Object.hasOwn(TARGETS, PLATFORM)) {
  throw new Error(`Unknown --platform=${PLATFORM}; expected webos, tizen or tauri.`);
}
const IS_WEBOS = PLATFORM === 'webos';
const IS_TIZEN = PLATFORM === 'tizen';
const IS_TAURI = PLATFORM === 'tauri';
const tauriWithEnv = IS_TAURI && process.env.IPTV_TAURI_BUILD_WITH_ENV === '1';
if (!IS_TAURI && existsSync('.env.local')) process.loadEnvFile('.env.local');
const [defaultOut, target] = TARGETS[PLATFORM];
const OUT = tauriWithEnv ? 'dist-tauri-env' : defaultOut;
const desktopEnv = tauriWithEnv ? parseEnv(readFileSync('.env', 'utf8')) : {};
const desktopValue = (name) => desktopEnv[name]?.trim() ?? '';
const xtreamSeed = tauriWithEnv ? {
  url: desktopValue('IPTV_XTREAM_URL'),
  username: desktopValue('IPTV_XTREAM_USERNAME'),
  password: desktopValue('IPTV_XTREAM_PASSWORD'),
} : null;
if (xtreamSeed && (!xtreamSeed.url || !xtreamSeed.username || !xtreamSeed.password)) {
  throw new Error('Set IPTV_XTREAM_URL, IPTV_XTREAM_USERNAME and IPTV_XTREAM_PASSWORD in .env.');
}
// Checked-in but regenerated on every build; never a source input.
const GENERATED_STYLESHEET = 'legacy-webos-base.css';
// Read version from package.json (single source of truth)
const version = JSON.parse(readFileSync('package.json', 'utf8')).version;

// Sync version to appinfo.json (webOS). Tizen reads config.xml instead.
const appinfo = IS_WEBOS ? JSON.parse(readFileSync('appinfo.json', 'utf8')) : null;
if (IS_WEBOS && appinfo.version !== version) {
  appinfo.version = version;
  writeFileSync('appinfo.json', JSON.stringify(appinfo, null, 2) + '\n');
}

function transformStylesheets(outDir) {
  for (const file of readdirSync(outDir)) {
    if (!file.endsWith('.css')) continue;
    const path = `${outDir}/${file}`;
    const source = readFileSync(path, 'utf8');
    const css = IS_TAURI ? source : convertLegacyColorSyntax(source);
    writeFileSync(path, scaleFontSizes(css));
  }
}

// Copy static assets to the output dir. The source HTML is the webOS version;
// preview builds swap only the platform library at build time, and Tizen
// loads the Samsung WebAPIs plus the MSE engines in the same spot.
if (IS_TAURI) rmSync(OUT, { recursive: true, force: true });
mkdirSync(OUT, { recursive: true });
const indexHtml = readFileSync('index.html', 'utf8');
const previewLibsMarker = '<!-- preview-libs -->';
const outputIndexHtml = IS_TIZEN
  ? tizenIndexHtml(indexHtml, previewLibsMarker)
  : indexHtml.replace(previewLibsMarker, IS_WEBOS && isPreview ? '<script src="js/preview-libs.js"></script>' : '');
if (outputIndexHtml === indexHtml) {
  throw new Error('Build could not find the preview library marker in index.html.');
}
const desktopStylesheet = /^  <link rel="stylesheet" href="css\/legacy-webos-[\w-]+\.css">\r?\n/gm;
let frontendHtml = outputIndexHtml;
if (IS_TAURI) {
  const themeBootstrap = /<script>([\s\S]+?)<\/script>/;
  const script = frontendHtml.match(themeBootstrap);
  if (!script) throw new Error('Build could not find the theme bootstrap in index.html.');
  mkdirSync(`${OUT}/js`, { recursive: true });
  const fitCanvas = readFileSync('src/platform/tauri/fit-canvas.js', 'utf8');
  writeFileSync(`${OUT}/js/desktop-bootstrap.js`, `${script[1]}\n${fitCanvas}`);
  frontendHtml = frontendHtml.replace('<title>webOS IPTV Player</title>', '<title>IPTV Player</title>')
    .replace(desktopStylesheet, '')
    .replace(themeBootstrap, '<script src="js/desktop-bootstrap.js"></script>')
    .replace('</head>', '  <link rel="stylesheet" href="css/desktop.css">\n</head>');
}
writeFileSync(`${OUT}/index.html`, frontendHtml);
let tizenIds = null;
if (IS_TIZEN) {
  // `tz pack` run inside the output dir leaves these behind; keep them out of a package.
  for (const leftover of ['Debug', 'projects', 'tizen_web_project.yaml']) {
    rmSync(`${OUT}/${leftover}`, { recursive: true, force: true });
  }
  const configXml = readFileSync('tizen/config.xml', 'utf8');
  tizenIds = readApplicationIds(configXml);
  writeFileSync(`${OUT}/config.xml`, syncConfigVersion(configXml, version));
  cpSync('assets/tizen/icon.png', `${OUT}/icon.png`);
} else if (IS_WEBOS) {
  cpSync('appinfo.json', `${OUT}/appinfo.json`);
}
if (!IS_TAURI) {
  rmSync(`${OUT}/resources`, { recursive: true, force: true });
  cpSync('resources', `${OUT}/resources`, { recursive: true });
}
if (IS_WEBOS) {
  const sourceStylesheets = linkedStylesheets(indexHtml, readdirSync('css'), GENERATED_STYLESHEET)
    .map((file) => readFileSync(`css/${file}`, 'utf8'));
  // Refresh the flex-`gap` fallback; see its header for the cascade rationale.
  writeFileSync(`css/${GENERATED_STYLESHEET}`, generateFlexGapFallback(sourceStylesheets));
}
cpSync('css', `${OUT}/css`, {
  recursive: true,
  filter: (path) => !IS_TAURI || !/legacy-webos-[\w-]+\.css$/.test(path),
});
if (IS_TAURI) cpSync('src/platform/tauri/desktop.css', `${OUT}/css/desktop.css`);
transformStylesheets(`${OUT}/css`);
if (IS_WEBOS) {
  cpSync('assets/icon80.png', `${OUT}/icon.png`);
  cpSync('assets/icon130.png', `${OUT}/largeIcon.png`);
}
cpSync('assets/group-icons', `${OUT}/assets/group-icons`, { recursive: true });
cpSync('assets/icons', `${OUT}/assets/icons`, { recursive: true });

// Main app bundle — playback libraries remain separate. Shaka is shipped as a
// lazy TV bundle for Widevine and is also used by the desktop preview.
const serviceId = IS_WEBOS ? JSON.parse(readFileSync('bundled-service/src/services.json', 'utf8')).id : '';
const appId = appinfo?.id ?? tizenIds?.appId ?? 'com.lennylxx.iptv.desktop';
const subtitleKey = (name) => IS_TAURI ? desktopValue(name) : (process.env[name]?.trim() ?? '');
const define = {
  '__APP_VERSION__': JSON.stringify(version),
  '__SUBDL_API_KEY__': JSON.stringify(subtitleKey('IPTV_SUBDL_API_KEY')),
  '__ASSRT_API_KEY__': JSON.stringify(subtitleKey('IPTV_ASSRT_API_KEY')),
  '__OPENSUBTITLES_API_KEY__': JSON.stringify(subtitleKey('IPTV_OPENSUBTITLES_API_KEY')),
  '__TAURI_XTREAM_SEED__': JSON.stringify(xtreamSeed),
  '__TAURI_METADATA_KEYS__': JSON.stringify(tauriWithEnv ? {
    omdb: desktopValue('IPTV_OMDB_API_KEY'),
    tmdb: desktopValue('IPTV_TMDB_API_KEY'),
  } : null),
  '__TAURI_ENV_BUILD_ID__': JSON.stringify(tauriWithEnv ? randomUUID() : ''),
  '__OPENSUBTITLES_USERNAME__': JSON.stringify(desktopValue('IPTV_OPENSUBTITLES_USERNAME')),
  '__OPENSUBTITLES_PASSWORD__': JSON.stringify(desktopValue('IPTV_OPENSUBTITLES_PASSWORD')),
  '__APP_ID__': JSON.stringify(appId),
  '__SERVICE_ID__': JSON.stringify(serviceId),
  '__ENABLE_PSEUDO_LOCALE__': JSON.stringify(IS_WEBOS && isPreview),
  '__PLATFORM__': JSON.stringify(PLATFORM),
};
// One platform implementation per build; see docs/tizen/architecture.md.
const alias = { '@platform/impl': `./src/platform/${PLATFORM}/index.ts` };
// Target Chromium 53 — the engine on webOS 4. This down-levels newer
// syntax (`?.`, `??`, etc.) which would otherwise fail to parse on
// older TVs and leave the app on a blank screen.
// Tizen 6.5+ ships Chromium 85 (docs/tizen/decisions.md D-004).
const TARGET = [target];
const banner = IS_TAURI ? undefined : { js: LEGACY_JS_BANNER };

// Shared config for the main app bundle (src/app.ts). The shipped build and
// compat-gate scan use the same tree-shaken graph.
const appBuild = {
  entryPoints: ['src/app.ts'],
  bundle: true,
  outfile: `${OUT}/js/app.js`,
  format: 'iife',
  target: TARGET,
  banner,
  external: ['hls.js', 'mpegts.js', 'shaka-player'],
  define,
  alias,
};
const workerBuild = {
  entryPoints: ['src/workers/app-worker.ts'],
  bundle: true,
  outfile: `${OUT}/js/app-worker.js`,
  format: 'iife',
  target: TARGET,
  banner,
  define,
  alias,
};
const shippedBuilds = [
  { name: 'app', config: appBuild },
  { name: 'worker', config: workerBuild },
];

// Shipped bundles (minified, both go into the IPK).
const bundled = await Promise.all(shippedBuilds.map(({ config }) =>
  esbuild.build({ ...config, minify: true, metafile: true })));

if (!IS_TAURI) {
  const shakaBundle = readFileSync('node_modules/shaka-player/dist/shaka-player.dash.js', 'utf8');
  validateShakaBundle(shakaBundle);
  writeFileSync(`${OUT}/js/shaka-player.dash.js`, shakaBundle);
}

// webOS 4 (Chromium 53) bundle compat gate. Down-leveling handles post-53
// *syntax*, but not *APIs* — and dependencies get bundled in without passing
// through the eslint source gate. Scan a NON-minified build of the same entry
// (same tree-shaken graph, readable identifiers) for banned APIs.
if (IS_TIZEN) {
  // The gate lists Chromium-53 gaps; a chrome85 bundle is meant to use newer
  // APIs. The per-target gate is TZ-204.
  console.log('Compat gate: skipped for the Tizen bundle (Chromium 85, see TZ-204).');
} else if (IS_WEBOS) {
  for (const { name, config } of shippedBuilds) {
    const scan = await esbuild.build({ ...config, minify: false, write: false });
    const violations = scanBundle(scan.outputFiles[0].text);
    if (violations.length > 0) {
      throw new Error(`${name} bundle:\n${formatViolations(violations)}`);
    }
  }
  console.log('Compat gate: app, worker and Shaka bundles are Chromium-53 clean.');
}

// HLS and MPEG-TS libraries: desktop preview only on webOS, always on Tizen,
// which plays through MSE. Shaka stays in its separate lazy bundle.
if (IS_TIZEN) {
  await esbuild.build({
    entryPoints: ['src/preview-libs.ts'],
    bundle: true,
    outfile: `${OUT}/js/mse-libs.js`,
    format: 'iife',
    target: TARGET,
    minify: true,
  });
} else if (IS_WEBOS && isPreview) {
  await esbuild.build({
    entryPoints: ['src/preview-libs.ts'],
    bundle: true,
    outfile: `${OUT}/js/preview-libs.js`,
    format: 'iife',
    target: TARGET,
    minify: true,
  });
} else if (IS_WEBOS) {
  rmSync(`${OUT}/js/preview-libs.js`, { force: true });
}

writeThirdPartyNotices({
  outDir: OUT,
  metafiles: bundled.map(({ metafile }) => metafile),
});

console.log('Build complete.');
