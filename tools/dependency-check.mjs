// What the dependency tree is, and whether it can be checked here.
//
// The build machine has no network, so an advisory lookup cannot run in this environment.
// This script records the exact versions in use and says plainly whether an advisory check
// was possible, so a green run is never mistaken for "no known advisories".
import { readFileSync, existsSync } from 'node:fs';
import { execSync } from 'node:child_process';

const pkg = JSON.parse(readFileSync('package.json', 'utf8'));
const lock = existsSync('package-lock.json');
console.log(`dependencies: ${Object.entries(pkg.dependencies || {}).map(([k, v]) => `${k}@${v}`).join(', ')}`);
console.log(`lockfile: ${lock ? 'present' : 'MISSING'}`);

let auditRan = false;
try {
  const out = execSync('npm audit --omit=dev --json', { stdio: ['ignore', 'pipe', 'ignore'], timeout: 20000 });
  const report = JSON.parse(out.toString());
  const total = (report.metadata && report.metadata.vulnerabilities) || {};
  console.log(`advisories: ${JSON.stringify(total)}`);
  auditRan = true;
} catch (e) {
  console.log('advisories: NOT CHECKED - npm audit could not run here (no network or no npm)');
}
if (!auditRan) {
  console.log('This is a gap, not a pass. Run `npm audit --omit=dev` on a machine with network.');
  process.exitCode = 2;
}
