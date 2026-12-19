// The transfer page carries no code. This pulls the real page out of the Java
// source, so the test cannot drift from what the phone actually serves, and
// checks the two things that matter: the address holds no secret, and every
// request that moves a file proves it knows the code.
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const java = readFileSync(join(here, '../../android/app/src/main/java/com/venx/music/VenxMediaPlugin.java'), 'utf8');

export function extractPage() {
  const start = java.indexOf('private String wifiPage()');
  if (start < 0) throw new Error('wifiPage() not found');
  const body = java.slice(start, java.indexOf('\n    }', start));
  const parts = [...body.matchAll(/"((?:[^"\\]|\\.)*)"/g)].map((m) => m[1].replace(/\\"/g, '"').replace(/\\\\/g, '\\'));
  if (!parts.length) throw new Error('no page body found');
  return parts.join('');
}

const page = extractPage();
let bad = 0;
const check = (label, ok, extra = '') => { if (!ok) { bad++; console.log(`FAIL ${label}${extra ? ': ' + extra : ''}`); } };

check('the page is real html', page.startsWith('<!doctype html>') && page.includes('</script>'));
check('no code in the address', !page.includes('?c='), page.slice(0, 120));
check('no code baked into the page', !/const CODE\s*=/.test(page));
check('uploads send the code in a header', page.includes("'X-Venx-Code'"));
check('the page asks for the code', page.includes("id=c") && page.includes('Type the code'));
check('a wrong code asks again', page.includes('did not match'));
check('the code is kept in the tab only', page.includes('sessionStorage'));

// the server side has to match: page request free, everything else checked,
// and the query still accepted for anything written against the old address
check('the page request is not gated', java.includes('boolean page = method.equals("GET") && "/".equals(path)'));
check('the header is read', java.includes('x-venx-code'));
check('the query is still accepted', java.includes('String supplied = params.get("c")'));
check('the address has no code', java.includes('result.put("url", wifi.url + "/")'));

// the page must never echo the code back into the document
check('no code in a title or heading', !/CODE\s*=\s*['"]\d{8}['"]/.test(page));

if (!bad) console.log(`wifi page: ${page.length} bytes, all checks passed`);
process.exit(bad ? 1 : 0);
