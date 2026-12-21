import { spawnSync } from 'node:child_process';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
const configs = {
  win32: ['src-tauri/tauri.prototype.conf.json'],
  linux: [JSON.stringify({
    bundle: { active: true, targets: ['deb', 'appimage'], linux: { deb: { depends: ['libmpv2'] } } },
  })],
};
const platformConfigs = configs[process.platform];
if (!platformConfigs) throw new Error('This build supports Windows and Linux.');
if (process.platform === 'win32' && process.arch !== 'x64') {
  throw new Error('The Windows package requires an x64 Node.js and Rust toolchain for the bundled libmpv.');
}

const args = [
  resolve(root, 'node_modules/@tauri-apps/cli/tauri.js'),
  'build',
  ...platformConfigs.flatMap((config) => ['--config', config]),
  '--config', JSON.stringify({ build: { frontendDist: '../dist-tauri-env' } }),
  '--', '--locked',
];
const result = spawnSync(process.execPath, args, {
  cwd: root,
  env: {
    ...process.env,
    IPTV_TAURI_BUILD_WITH_ENV: '1',
    CARGO_TARGET_DIR: resolve(root, 'src-tauri/target/with-env'),
  },
  stdio: 'inherit',
});
if (result.error) throw result.error;
process.exitCode = result.status ?? 1;
