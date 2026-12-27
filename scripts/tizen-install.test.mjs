import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const SCRIPT = join(__dirname, 'tizen-install.sh');

describe.skipIf(process.platform === 'win32')('tizen-install.sh', () => {
  let dir;
  beforeEach(() => { dir = mkdtempSync(join(tmpdir(), 'tizen-install-')); });
  afterEach(() => { rmSync(dir, { recursive: true, force: true }); });

  // A stub `tz` that records its calls; the first install fails with `message`.
  function run(message) {
    const calls = join(dir, 'calls');
    const failed = join(dir, 'failed');
    const tz = join(dir, 'tz');
    writeFileSync(tz, `#!/bin/bash
echo "$@" >> '${calls}'
if [ "$1" = install ] && [ -n '${message}' ] && [ ! -e '${failed}' ]; then
  touch '${failed}'; echo '${message}'; exit 1
fi
`, { mode: 0o755 });
    const { status } = spawnSync(SCRIPT, [tz, 'app.wgt', 'Pkg1', '-e', 'tv1'], { encoding: 'utf8' });
    return { status, calls: existsSync(calls) ? readFileSync(calls, 'utf8').trim().split('\n') : [] };
  }

  it('installs in place', () => {
    expect(run('')).toEqual({ status: 0, calls: ['install -p app.wgt -e tv1'] });
  });

  it('keeps the installed app when the TV refuses the signature', () => {
    const { status, calls } = run('install failed[118, -12], reason: Check certificate error : :Invalid format of certificate in signature.');
    expect(status).toBe(1);
    expect(calls).toEqual(['install -p app.wgt -e tv1']);
  });

  it('removes the old install and retries after any other failure', () => {
    expect(run('install failed[118]')).toEqual({ status: 0, calls: [
      'install -p app.wgt -e tv1', 'uninstall -p Pkg1.iptv-tizen -e tv1', 'install -p app.wgt -e tv1',
    ] });
  });
});
