import * as esbuild from 'esbuild';
import { cpSync, existsSync, readFileSync, writeFileSync, readdirSync, rmSync, mkdirSync } from 'fs';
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

if (existsSync('.env.local')) process.loadEnvFile('.env.local');

const isPreview = process.argv.includes('--preview');
const platformArg = process.argv.find((arg) => arg.startsWith('--platform='));
const PLATFORM = platformArg ? platformArg.slice('--platform='.length) : 'webos';
if (PLATFORM !== 'webos' && PLATFORM !== 'tizen') {
  throw new Error(`Unknown --platform=${PLATFORM}; expected webos or tizen.`);
}
const IS_TIZEN = PLATFORM === 'tizen';
const OUT = IS_TIZEN ? 'dist-tizen' : 'dist';
// Checked-in but regenerated on every build; never a source input.
const GENERATED_STYLESHEET = 'legacy-webos-base.css';
// Read version from package.json (single source of truth)
const version = JSON.parse(readFileSync('package.json', 'utf8')).version;

// Sync version to appinfo.json (webOS). Tizen reads config.xml instead.
const appinfo = JSON.parse(readFileSync('appinfo.json', 'utf8'));
if (!IS_TIZEN && appinfo.version !== version) {
  appinfo.version = version;
  writeFileSync('appinfo.json', JSON.stringify(appinfo, null, 2) + '\n');
}

function transformStylesheets(outDir) {
  for (const file of readdirSync(outDir)) {
    if (!file.endsWith('.css')) continue;
    const path = `${outDir}/${file}`;
    const css = convertLegacyColorSyntax(readFileSync(path, 'utf8'));
    writeFileSync(path, scaleFontSizes(css));
  }
}

// Copy static assets to the output dir. The source HTML is the webOS version;
// preview builds swap only the platform library at build time, and Tizen
// loads the Samsung WebAPIs plus the MSE engines in the same spot.
mkdirSync(OUT, { recursive: true });
const indexHtml = readFileSync('index.html', 'utf8');
const previewLibsMarker = '<!-- preview-libs -->';
const outputIndexHtml = IS_TIZEN
  ? tizenIndexHtml(indexHtml, previewLibsMarker)
  : indexHtml.replace(previewLibsMarker, isPreview ? '<script src="js/preview-libs.js"></script>' : '');
if (outputIndexHtml === indexHtml) {
  throw new Error('Build could not find the preview library marker in index.html.');
}
writeFileSync(`${OUT}/index.html`, outputIndexHtml);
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
} else {
  cpSync('appinfo.json', 'dist/appinfo.json');
}
rmSync(`${OUT}/resources`, { recursive: true, force: true });
cpSync('resources', `${OUT}/resources`, { recursive: true });
const sourceStylesheets = linkedStylesheets(indexHtml, readdirSync('css'), GENERATED_STYLESHEET)
  .map((file) => readFileSync(`css/${file}`, 'utf8'));
if (!IS_TIZEN) {
  // Refresh the flex-`gap` fallback; see its header for the cascade rationale.
  writeFileSync(`css/${GENERATED_STYLESHEET}`, generateFlexGapFallback(sourceStylesheets));
}
cpSync('css', `${OUT}/css`, { recursive: true });
transformStylesheets(`${OUT}/css`);
if (!IS_TIZEN) {
  cpSync('assets/icon80.png', 'dist/icon.png');
  cpSync('assets/icon130.png', 'dist/largeIcon.png');
}
cpSync('assets/group-icons', `${OUT}/assets/group-icons`, { recursive: true });
cpSync('assets/icons', `${OUT}/assets/icons`, { recursive: true });

// Main app bundle — playback libraries remain separate. Shaka is shipped as a
// lazy TV bundle for Widevine and is also used by the desktop preview.
const serviceId = JSON.parse(readFileSync('bundled-service/src/services.json', 'utf8')).id;
const define = {
  '__APP_VERSION__': JSON.stringify(version),
  '__SUBDL_API_KEY__': JSON.stringify(process.env.IPTV_SUBDL_API_KEY?.trim() ?? ''),
  '__ASSRT_API_KEY__': JSON.stringify(process.env.IPTV_ASSRT_API_KEY?.trim() ?? ''),
  '__OPENSUBTITLES_API_KEY__': JSON.stringify(process.env.IPTV_OPENSUBTITLES_API_KEY?.trim() ?? ''),
  '__APP_ID__': JSON.stringify(IS_TIZEN ? tizenIds.appId : appinfo.id),
  // No bundled service on Tizen; the capability keeps every caller away.
  '__SERVICE_ID__': JSON.stringify(IS_TIZEN ? '' : serviceId),
  '__ENABLE_PSEUDO_LOCALE__': JSON.stringify(isPreview),
  '__PLATFORM__': JSON.stringify(PLATFORM),
};
// One platform implementation per build; see docs/tizen/architecture.md.
const alias = { '@platform/impl': `./src/platform/${PLATFORM}/index.ts` };
// Target Chromium 53 — the engine on webOS 4. This down-levels newer
// syntax (`?.`, `??`, etc.) which would otherwise fail to parse on
// older TVs and leave the app on a blank screen.
// Tizen 7+ ships Chromium 94 (docs/tizen/decisions.md D-004).
const TARGET = [IS_TIZEN ? 'chrome94' : 'chrome53'];

// Shared config for the main app bundle (src/app.ts). The shipped build and
// compat-gate scan use the same tree-shaken graph.
const appBuild = {
  entryPoints: ['src/app.ts'],
  bundle: true,
  outfile: `${OUT}/js/app.js`,
  format: 'iife',
  target: TARGET,
  banner: { js: LEGACY_JS_BANNER },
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
  banner: { js: LEGACY_JS_BANNER },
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

const shakaBundle = readFileSync('node_modules/shaka-player/dist/shaka-player.dash.js', 'utf8');
validateShakaBundle(shakaBundle);
writeFileSync(`${OUT}/js/shaka-player.dash.js`, shakaBundle);

// webOS 4 (Chromium 53) bundle compat gate. Down-leveling handles post-53
// *syntax*, but not *APIs* — and dependencies get bundled in without passing
// through the eslint source gate. Scan a NON-minified build of the same entry
// (same tree-shaken graph, readable identifiers) for banned APIs.
if (IS_TIZEN) {
  // The gate lists Chromium-53 gaps; a chrome94 bundle is meant to use newer
  // APIs. The per-target gate is TZ-204.
  console.log('Compat gate: skipped for the Tizen bundle (Chromium 94, see TZ-204).');
} else {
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
} else if (isPreview) {
  await esbuild.build({
    entryPoints: ['src/preview-libs.ts'],
    bundle: true,
    outfile: 'dist/js/preview-libs.js',
    format: 'iife',
    target: TARGET,
    minify: true,
  });
} else {
  rmSync('dist/js/preview-libs.js', { force: true });
}

writeThirdPartyNotices({
  outDir: OUT,
  metafiles: bundled.map(({ metafile }) => metafile),
});

console.log('Build complete.');
