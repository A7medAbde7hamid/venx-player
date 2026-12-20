// Venx — its own update check.
//
// He installs from a file today. This asks one small static file over HTTPS what
// the newest build is, and when there is a newer one it says so in plain words,
// downloads the APK itself, checks its size and its hash, and only then hands it
// to the system installer — which still asks him, because installing anything
// without a tap is not something this app will ever do.
//
// It never touches the start of the app: the check runs once the app is idle,
// it is silent when there is nothing new, and every failure is one sentence.
import { native } from './native.js';
import { t } from './i18n.js';

// Where the newest build is announced. A plain static file on the project's own
// releases, so it does not expire and needs no account to read.
export const UPDATE_BASE = 'https://github.com/A7medAbde7hamid/venx/releases/latest/download';
export const VERSION_URL = `${UPDATE_BASE}/version.json`;

let current = null;          // the newest build we know about
let checking = false;

export function versionCodeOf() {
  const v = window.__venxVersion || {};
  return Number(v.code) || 0;
}

export function versionNameOf() {
  const v = window.__venxVersion || {};
  return String(v.name || '');
}

// "Is there something newer" is a comparison, not a guess: a version file with
// no readable code, or one older than what is installed, is nothing to say.
export function isNewer(info, installedCode = versionCodeOf()) {
  const code = Number(info?.versionCode);
  if (!Number.isFinite(code) || code <= 0) return false;
  return code > installedCode;
}

// One sentence per failure, never a stack trace in his face.
export function updateSentence(reason) {
  switch (reason) {
    case 'offline': return 'Could not reach the update page. Nothing was downloaded.';
    case 'empty': return 'The update page had nothing in it. Nothing was downloaded.';
    case 'size': return 'The download did not match the size it should be. Nothing was installed.';
    case 'hash': return 'The download did not match its checksum. Nothing was installed.';
    case 'install': return 'The download finished but the installer did not open.';
    case 'permission': return 'Android blocked the installer. Allow Venx to install apps, then try again. The file is downloaded and waiting.';
    case 'no-space': return t('noSpaceForDownload');
    default: return 'The update could not be checked. Nothing was changed.';
  }
}

export async function checkForUpdate({ url = VERSION_URL, timeout = 8000 } = {}) {
  if (checking) return current;
  checking = true;
  try {
    // On the phone the request goes through the app's own HTTP stack: a release
    // asset does not send CORS headers, so a WebView fetch of it is refused.
    let info = null;
    const viaPhone = await native.updateFetch?.(url).catch(() => null);
    if (viaPhone) {
      if (!viaPhone.ok || !viaPhone.body) return null;
      try { info = JSON.parse(viaPhone.body); } catch { return null; }
    } else {
      const res = await fetch(url, { cache: 'no-store', signal: AbortSignal.timeout(timeout) });
      if (!res.ok) return null;
      info = await res.json();
    }
    if (!info || !info.apk) return null;
    // the APK is named next to the version file it came from, so a build
    // published anywhere (a release, a mirror) resolves without a second setting
    info.baseUrl = url.replace(/\/[^/]*$/, '');
    current = info;
    return info;
  } catch {
    return null;
  } finally {
    checking = false;
  }
}

// The hash the file must have. SHA-256 over the bytes, hex, lower case.
export async function sha256Hex(buffer) {
  const digest = await crypto.subtle.digest('SHA-256', buffer);
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

// Download, verify, then hand over. Nothing is installed here: the phone's own
// installer opens and he decides.
export async function downloadAndInstall(info, { onProgress = null } = {}) {
  if (!info?.apk) return { ok: false, reason: 'empty' };
  const base = info.baseUrl || UPDATE_BASE;
  const url = /^https?:\/\//i.test(info.apk) ? info.apk : `${base}/${String(info.apk).replace(/^\/+/, '')}`;
  const name = `venx-${info.versionName || info.versionCode || 'update'}.apk`;
  // On the phone the download happens natively, which also means the hash is
  // computed over the bytes as they arrive instead of holding the whole file in
  // the web layer twice.
  if (native.available() && typeof native.updateDownload === 'function') {
    if (onProgress) onProgress(0);
    const got = await native.updateDownload(url, name);
    if (!got?.ok) return { ok: false, reason: 'offline' };
    if (info.size && Number(info.size) !== Number(got.size)) return { ok: false, reason: 'size', got: got.size };
    if (!/^[0-9a-f]{64}$/.test(String(info.sha256 || '').toLowerCase())) {
      return { ok: false, reason: 'hash-missing' };
    }
    if (String(got.sha256).toLowerCase() !== String(info.sha256).toLowerCase()) {
      return { ok: false, reason: 'hash', got: got.sha256 };
    }
    if (onProgress) onProgress(1);
    const opened = await native.installApk(got.path);
    // "the installer did not open" is the wrong thing to say when Android refused
    // the install and we have just sent him to the screen that fixes it
    if (opened?.ok) return { ok: true, verified: true, path: got.path, opened: true, reason: null };
    return { ok: false, verified: true, path: got.path, opened: false,
             reason: opened?.needsPermission ? 'permission' : 'install' };
  }
  let buffer;
  try {
    const res = await fetch(url, { cache: 'no-store' });
    if (!res.ok) return { ok: false, reason: 'offline' };
    const total = Number(res.headers.get('content-length')) || Number(info.size) || 0;
    if (res.body && onProgress && total) {
      const reader = res.body.getReader();
      const chunks = [];
      let got = 0;
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        chunks.push(value);
        got += value.length;
        onProgress(Math.min(1, got / total));
      }
      const all = new Uint8Array(got);
      let at = 0;
      for (const c of chunks) { all.set(c, at); at += c.length; }
      buffer = all.buffer;
    } else {
      buffer = await res.arrayBuffer();
    }
  } catch {
    return { ok: false, reason: 'offline' };
  }
  if (info.size && Number(info.size) !== buffer.byteLength) return { ok: false, reason: 'size' };
  // A release that does not say what its own hash is cannot be checked, so it is
  // not offered at all. Before this, a version file without sha256 installed
  // whatever came back.
  const expected = String(info.sha256 || '').toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(expected)) return { ok: false, reason: 'hash-missing' };
  {
    const got = await sha256Hex(buffer);
    if (got !== expected) return { ok: false, reason: 'hash', got };
  }
  // A verified file. The phone writes it where the installer can read it.
  if (!native.available()) return { ok: true, verified: true, bytes: buffer.byteLength, name, browser: true };
  const saved = await native.saveUpdate(name, buffer);
  if (!saved?.path) return { ok: false, reason: 'install' };
  const opened = await native.installApk(saved.path);
  return { ok: !!opened?.ok, verified: true, path: saved.path, opened: !!opened?.ok, reason: opened?.ok ? null : 'install' };
}

// The automatic check: after the app is up, never during. Silent unless there is
// something newer to say.
// A build he has already said "not now" to is not raised again for a week: an
// offer that reappears on every launch is a nag, not a feature. A manual check
// always asks, because that is him asking.
export const DISMISS_DAYS = 7;

export async function dismissedRecently(info, now = Date.now()) {
  try {
    const { getMeta } = await import('./db.js');
    const d = await getMeta('updateDismissed');
    if (!d || Number(d.code) !== Number(info?.versionCode)) return false;
    return now - Number(d.at || 0) < DISMISS_DAYS * 864e5;
  } catch { return false; }
}

export async function rememberDismissed(info) {
  try {
    const { setMeta } = await import('./db.js');
    await setMeta('updateDismissed', { code: Number(info?.versionCode) || 0, at: Date.now() });
  } catch { /* a forgotten dismissal only means one more offer */ }
}

export function scheduleUpdateCheck(delay = 4000) {
  const run = async () => {
    const info = await checkForUpdate().catch(() => null);
    if (!info || !isNewer(info)) return;
    if (await dismissedRecently(info)) return;
    const { showUpdateReady } = await import('./updates-ui.js');
    showUpdateReady(info);
  };
  if (window.requestIdleCallback) requestIdleCallback(() => setTimeout(run, delay), { timeout: delay + 4000 });
  else setTimeout(run, delay);
}
