// Exercise the public Java verifier in a disposable workspace, without writing to the checkout.
import { strict as assert } from 'node:assert';
import { spawnSync } from 'node:child_process';
import { cpSync, mkdirSync, mkdtempSync, readFileSync, realpathSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, dirname, join, resolve } from 'node:path';

const cp = readFileSync('.local/server.cp', 'utf8').trim();
const script = resolve('scripts/VerifyGamepacks.java');
const temp = realpathSync(tmpdir());
const cwd = mkdtempSync(join(temp, 'sg-ci-'));
function game(id, changes) {
    const src = join(cwd, 'gamepacks', id, 'src');
    mkdirSync(src, { recursive: true });
    cpSync('examples/TNTRun', src, { recursive: true });
    const manifest = join(src, 'manifest.json');
    const data = JSON.parse(readFileSync(manifest, 'utf8'));
    writeFileSync(manifest, JSON.stringify({ ...data, id, alias: id, version: '9.8.7', ...changes }));
}
function check(name, success, ...markers) {
    const result = spawnSync('java', ['-cp', cp, script], { cwd, encoding: 'utf8', timeout: 60000 });
    if (result.error) throw result.error;
    const output = result.stdout + result.stderr;
    assert.equal(result.status, success ? 0 : 1, output);
    for (const marker of markers) assert.ok(output.includes(marker), name+' missing '+marker+'\n'+output);
    console.log('PASS', name);
}
try {
    cpSync('build/packs', join(cwd, 'build/packs'), { recursive: true });
    game('tntrun', { depends: ['colorparty'] });
    game('extra', { depends: ['tntrun'] });
    check('same ID and transitive dependencies', true, 'REPLACE tntrun', 'VERIFIED tntrun 9.8.7',
        'VERIFIED colorparty ', 'VERIFIED extra 9.8.7');
    game('extra', { alias: 'colorparty' });
    check('alias collision with retained sample', false, '[2/2]', 'Incomplete catalog');
    game('extra', { depends: ['missing'] });
    check('missing dependency', false, '[2/2]', 'Incomplete catalog');
    game('extra', { id: 'tntrun' });
    game('tntrun', { id: 'extra' });
    check('swapped directory IDs despite valid catalog size', false, 'Expected ID');
    game('extra', {});
    game('tntrun', {});
    writeFileSync(join(cwd, 'build/packs/TNTRun.zip'), 'invalid');
    check('replacement cannot hide a broken original', false, '[1/2]', 'Incomplete catalog');
} finally {
    const dir = realpathSync(cwd);
    assert.ok(dirname(dir) === temp && basename(dir).startsWith('sg-ci-'));
    rmSync(dir, { recursive: true });
}
