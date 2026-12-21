// Venx — shared UI helpers: DOM, formatting, art cache, colour extraction,
// toasts and bottom sheets.
import { createToastQueue } from './toastqueue.js';
import { db } from './db.js';
import { t, tf, countLabel } from './i18n.js';

export const $ = (sel, root = document) => root.querySelector(sel);
export const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));

export function escapeHtml(s = '') {
  return String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

export function fmtTime(sec) {
  if (!isFinite(sec) || sec < 0) return '0:00';
  const s = Math.floor(sec % 60);
  const m = Math.floor(sec / 60) % 60;
  const h = Math.floor(sec / 3600);
  if (h > 0) return `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  return `${m}:${String(s).padStart(2, '0')}`;
}

export function fmtCount(n, one, many) {
  // a count is a word in the app's language, not a number with an s bolted on
  return countLabel(n, one);
}

export function plural(n, one, many) {
  return n === 1 ? one : many;
}

export function clamp(v, a, b) { return Math.min(b, Math.max(a, v)); }

/**
 * Should anything move? The app's own switch decides: off means nothing moves anywhere,
 * on means it moves even when the phone asks for reduced motion, and unset follows the
 * phone. Everything that animates in JavaScript asks this, not the media query.
 */
export function motionOff() {
  const mode = document.documentElement.dataset.motion;
  if (mode === 'off') return true;
  if (mode === 'on') return false;
  try { return matchMedia('(prefers-reduced-motion: reduce)').matches; } catch { return false; }
}

export function hash(str) {
  let h = 2166136261;
  for (let i = 0; i < str.length; i++) { h ^= str.charCodeAt(i); h = Math.imul(h, 16777619); }
  return (h >>> 0).toString(36);
}

export function debounce(fn, ms = 120) {
  let t;
  return (...args) => { clearTimeout(t); t = setTimeout(() => fn(...args), ms); };
}

// ---------- tiny event bus ----------
const listeners = new Map();
export const bus = {
  on(evt, fn) {
    if (!listeners.has(evt)) listeners.set(evt, new Set());
    listeners.get(evt).add(fn);
    return () => listeners.get(evt)?.delete(fn);
  },
  emit(evt, ...args) { listeners.get(evt)?.forEach((fn) => { try { fn(...args); } catch (e) { console.warn(e); } }); },
};

// ---------- artwork cache ----------
const artUrls = new Map(); // artId -> objectURL
const artPending = new Map();

export function artUrl(artId) {
  if (!artId) return null;
  return artUrls.get(artId) || null;
}

export async function ensureArt(artId) {
  if (!artId) return null;
  if (artUrls.has(artId)) return artUrls.get(artId);
  if (artPending.has(artId)) return artPending.get(artId);
  const p = (async () => {
    const row = await db.get('art', artId);
    if (!row || !row.blob) return null;
    const url = URL.createObjectURL(row.blob);
    if (artUrls.size > 400) {
      const first = artUrls.keys().next().value;
      URL.revokeObjectURL(artUrls.get(first));
      artUrls.delete(first);
    }
    artUrls.set(artId, url);
    return url;
  })();
  artPending.set(artId, p);
  const out = await p;
  artPending.delete(artId);
  return out;
}

// Fill any <img data-art="id"> inside root.
export async function hydrateArt(root = document) {
  const imgs = $$('img[data-art]', root);
  await Promise.all(imgs.map(async (img) => {
    if (img.dataset.done) return;
    img.dataset.done = '1';
    const url = await ensureArt(img.dataset.art);
    if (url) { img.src = url; img.style.opacity = '1'; }
  }));
}

// ---------- colour from artwork ----------
function rgbToHsl(r, g, b) {
  r /= 255; g /= 255; b /= 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b);
  const l = (max + min) / 2;
  let h = 0, s = 0;
  if (max !== min) {
    const d = max - min;
    s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
    if (max === r) h = ((g - b) / d + (g < b ? 6 : 0)) / 6;
    else if (max === g) h = ((b - r) / d + 2) / 6;
    else h = ((r - g) / d + 4) / 6;
  }
  return [h, s, l];
}

function hslToRgb(h, s, l) {
  h = ((h % 1) + 1) % 1;
  if (s === 0) { const v = Math.round(l * 255); return [v, v, v]; }
  const q = l < 0.5 ? l * (1 + s) : l + s - l * s;
  const p = 2 * l - q;
  const f = (t) => {
    if (t < 0) t += 1; if (t > 1) t -= 1;
    if (t < 1 / 6) return p + (q - p) * 6 * t;
    if (t < 1 / 2) return q;
    if (t < 2 / 3) return p + (q - p) * (2 / 3 - t) * 6;
    return p;
  };
  return [Math.round(f(h + 1 / 3) * 255), Math.round(f(h) * 255), Math.round(f(h - 1 / 3) * 255)];
}

const FALLBACK = [[206, 158, 96], [122, 78, 52]];

export async function colorsFromUrl(url) {
  if (!url) return null;
  try {
    const img = await new Promise((res, rej) => {
      const i = new Image();
      i.crossOrigin = 'anonymous';
      i.onload = () => res(i);
      i.onerror = rej;
      i.src = url;
    });
    const c = document.createElement('canvas');
    c.width = c.height = 36;
    const ctx = c.getContext('2d', { willReadFrequently: true });
    ctx.drawImage(img, 0, 0, 36, 36);
    const data = ctx.getImageData(0, 0, 36, 36).data;
    // The accent is the colour the cover is actually made of, not its loudest
    // pixel: buckets are counted by area, so a small bright logo cannot win
    // over the field behind it.
    const buckets = new Array(24).fill(0).map(() => ({ n: 0, r: 0, g: 0, b: 0, s: 0 }));
    let total = 0;
    for (let i = 0; i < data.length; i += 4) {
      const a = data[i + 3];
      if (a < 200) continue;
      const [h, s, l] = rgbToHsl(data[i], data[i + 1], data[i + 2]);
      if (l < 0.10 || l > 0.94) continue;
      if (s < 0.10) continue;
      const idx = Math.floor(h * 24) % 24;
      const b = buckets[idx];
      b.n += 1; b.r += data[i]; b.g += data[i + 1]; b.b += data[i + 2]; b.s += s;
      total += 1;
    }
    if (!total) return null;
    const ranked = buckets.filter((b) => b.n > total * 0.04).sort((a, b) => b.n - a.n);
    if (!ranked.length) return null;
    const top = ranked[0];
    const avg = [top.r / top.n, top.g / top.n, top.b / top.n];
    let [h, s, l] = rgbToHsl(...avg);
    // floor and ceiling: a near-black or near-white cover must still give a
    // colour you can see, and a neon cover must not give a garish one
    s = clamp(s * 1.15 + 0.12, 0.36, 0.74);
    l = clamp(l, 0.46, 0.62);
    const primary = hslToRgb(h, s, l);
    // last guard: never hand back something that reads as white or as black.
    // A pale cover used to leave the accent white, which made the play button
    // vanish on a dark one. Brass is the app's own colour, so fall back to it.
    const lum = (0.2126 * primary[0] + 0.7152 * primary[1] + 0.0722 * primary[2]) / 255;
    if (lum > 0.70 || lum < 0.20) return { primary: [206, 158, 96], second: [138, 106, 66] };
    const second = hslToRgb(h + 0.06, clamp(s * 0.9, 0.22, 0.66), clamp(l * 0.6, 0.22, 0.42));
    return { primary, second };
  } catch {
    return null;
  }
}

export function applyAccent(colors, { dark = true } = {}) {
  const [p, s] = colors ? [colors.primary, colors.second] : FALLBACK;
  const root = document.documentElement;
  root.style.setProperty('--a1', p.join(' '));
  root.style.setProperty('--a2', s.join(' '));
  if (!dark) {
    // lighten the accent slightly for paper background legibility
    const [h, sa, l] = rgbToHsl(...p);
    const [r, g, b] = hslToRgb(h, clamp(sa, 0.35, 0.8), clamp(l * 0.82, 0.28, 0.5));
    root.style.setProperty('--a1', [r, g, b].join(' '));
  }
  const meta = document.querySelector('meta[name="theme-color"]');
  const bg = getComputedStyle(document.body).backgroundColor;
  if (meta && bg) meta.setAttribute('content', bg);
}


// The whole app takes its tone from the cover: a very dark base tint and a
// slightly lighter raised surface, both clamped so body text and the dimmed
// artist line keep their contrast. No colours, no tint: the theme's own.
export function applyTint(colors, { dark = true } = {}) {
  const root = document.documentElement;
  const body = document.body;
  if (!colors) {
    for (const el of [root, body]) {
      if (!el) continue;
      el.style.removeProperty('--bg');
      el.style.removeProperty('--bg-2');
    }
    if (body) body.style.removeProperty('background-color');
    return;
  }
  const [h, sa] = rgbToHsl(...colors.primary);
  if (dark) {
    const [r1, g1, b1] = hslToRgb(h, clamp(sa * 0.55, 0.10, 0.30), 0.055);
    const [r2, g2, b2] = hslToRgb(h, clamp(sa * 0.50, 0.09, 0.26), 0.085);
    for (const el of [root, body]) { if (!el) continue; el.style.setProperty('--bg', `rgb(${r1},${g1},${b1})`); el.style.setProperty('--bg-2', `rgb(${r2},${g2},${b2})`); }
    if (body) body.style.backgroundColor = `rgb(${r1},${g1},${b1})`;
  } else {
    const [r1, g1, b1] = hslToRgb(h, clamp(sa * 0.40, 0.08, 0.22), 0.945);
    const [r2, g2, b2] = hslToRgb(h, clamp(sa * 0.35, 0.06, 0.18), 0.975);
    for (const el of [root, body]) { if (!el) continue; el.style.setProperty('--bg', `rgb(${r1},${g1},${b1})`); el.style.setProperty('--bg-2', `rgb(${r2},${g2},${b2})`); }
    if (body) body.style.backgroundColor = `rgb(${r1},${g1},${b1})`;
  }
}

// ---------- toast ----------
let toastTimer;
// One voice for anything that fails while he is waiting. The bubble says what
// failed in his words; the technical detail goes to the diagnostics, and the
// bubble carries a Details action for the times he wants it. A sentence like
// "Cannot read properties of null" on his screen is our internals leaking, and
// it tells him nothing he can act on.
let lastFailureAt = 0;
let lastFailure = null;

let failureLabel = () => '';
export function setFailureLabelProvider(fn) { failureLabel = fn; }

export function reportFailure(label, err, { screen = false } = {}) {
  // A handler that threw inside a sheet reached here with no label at all, which is
  // exactly the generic "something did not work" he kept seeing on now-playing. Ask
  // the app which screen is up instead of saying nothing.
  let what = String(label || '').trim().slice(0, 40);
  if (!what) { try { what = String(failureLabel() || '').slice(0, 40); } catch { what = ''; } }
  // A screen that will not build is a different sentence from a button that did not
  // work: it names the screen and says what he can do about it. "Something did not
  // work" is how a real bug stays invisible for weeks.
  if (what && screen) return reportProblem(tf('screenFailed', { screen: what }), err);
  return reportProblem(what ? tf('actionFailed', { what }) : t('somethingFailed'), err);
}

export function reportProblem(sentence, err) {
  const message = String(err?.message || err || 'unknown');
  lastFailure = { at: Date.now(), what: String(sentence || ''), message: message.slice(0, 400) };
  import('./diag.js').then((d) => d.log('failure', { where: lastFailure.what, message: lastFailure.message })).catch(() => {});
  const now = Date.now();
  if (now - lastFailureAt < 3500) return false;
  lastFailureAt = now;
  try {
    toastAction(String(sentence || t('somethingFailed')), t('details'), () => openFailureDetails(), 6000);
  } catch { /* the report itself must never throw */ }
  return true;
}

// What he sees if he asks: the sentence, then the technical line, and a way to
// carry it somewhere useful.
export function openFailureDetails() {
  const f = lastFailure || { at: Date.now(), what: '', message: '' };
  const text = `${new Date(f.at).toISOString()}\n${f.what}\n${f.message}`;
  openSheet({
    title: t('failureDetails'),
    body: `<div class="name-sheet">
      <p class="confirm-msg">${escapeHtml(f.what || t('somethingFailed'))}</p>
      <pre class="diag">${escapeHtml(f.message || '')}</pre>
      <div class="name-actions">
        <button class="btn btn-ghost" data-fail-close>${escapeHtml(t('cancel'))}</button>
        <button class="btn btn-primary" data-fail-copy>${escapeHtml(t('copyDetails'))}</button>
      </div></div>`,
    onMount: (host) => {
      host.addEventListener('click', async (e) => {
        if (e.target.closest('[data-fail-close]')) { closeSheet(); return; }
        if (!e.target.closest('[data-fail-copy]')) return;
        try { await navigator.clipboard.writeText(text); closeSheet(); toast(t('copyDetailsDone')); }
        catch (err) { reportProblem(t('copyFailed'), err); }
      });
    },
  });
}

// One element, one timer, and a rule for what may interrupt what: the rule lives in
// toastqueue.js, where it is tested without a DOM. A plain toast arriving while an undo
// is on screen waits instead of taking the button with it.
const toasts = createToastQueue();

// Which keyed message is on screen. A message about a failure can be taken back by the
// success that disproves it, so it needs a name: the queue push, the tail, the re-hand.
let toastKey = '';

function showToast(msg, ms, key = '') {
  const t = $('#toast');
  if (!t) return;
  t.textContent = msg;
  toastKey = key;
  noteToast(key, 'shown');
  t.classList.add('is-on');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    t.classList.remove('is-on');
    toastKey = '';
    drainToasts();
  }, ms);
}

function drainToasts() {
  if (toasts.blocked()) return;            // an offer is still on screen
  const action = pendingActions.shift();
  if (action) { showAction(action[0], action[1], action[2], action[3]); return; }
  const next = toasts.next();
  if (next) showToast(next[0], next[1], next[2] || '');
}

// A keyed message is a claim about the phone, so what it said and whether it was taken
// back has to be readable afterwards: a toast that is gone from the screen leaves no
// other trace, and "did the success retract it" was not answerable from Device check.
function noteToast(key, state) {
  if (!key) return;
  import('./diag.js').then((d) => d.log('toast', { key, state })).catch(() => {});
}

export function toast(msg, ms = 2200, key = '') {
  // The same keyed message arriving again is the same news: refresh it rather than
  // stacking a second copy behind it.
  if (key && key === toastKey) {
    const t = $('#toast');
    if (t) { t.textContent = msg; clearTimeout(toastTimer); toastTimer = setTimeout(() => { t.classList.remove('is-on'); toastKey = ''; drainToasts(); }, ms); }
    return;
  }
  if (toasts.blocked()) { toasts.push([msg, ms, key]); return; }
  showToast(msg, ms, key);
}

/** Takes back a message by name, on screen or still waiting: a later attempt succeeded,
 *  so what was said about the earlier failure is no longer true. */
export function withdrawToast(key) {
  if (!key) return;
  toasts.drop((item) => item[2] === key);
  if (toastKey !== key) return;
  noteToast(key, 'withdrawn');
  const t = $('#toast');
  toastKey = '';
  clearTimeout(toastTimer);
  if (!t) return;
  t.classList.remove('is-on');
  drainToasts();
}

// A toast with one way back. Used where an action is worth doing quickly but
// not worth losing sleep over: the offer expires with the toast.
let pendingActions = [];

export function toastAction(msg, label, onAct, ms = 6000) {
  const el = $('#toast');
  if (!el) return;
  if (toasts.blocked()) {
    // An offer is already on screen. Replacing it would take its undo button away, which
    // is the same loss UX-01 is about; this one waits its turn instead.
    pendingActions.push([msg, label, onAct, ms]);
    if (pendingActions.length > 2) pendingActions.shift();
    return;
  }
  showAction(msg, label, onAct, ms);
}

function showAction(msg, label, onAct, ms) {
  const el = $('#toast');
  if (!el) return;
  toastKey = '';                           // an offer owns the toast; no keyed message is on it
  el.innerHTML = `<span class="toast-msg"></span><button class="toast-act" type="button" aria-label="${escapeHtml(label)}"></button>`;
  el.querySelector('.toast-msg').textContent = msg;
  const btn = el.querySelector('.toast-act');
  btn.textContent = label;
  toasts.offer(ms);
  btn.addEventListener('click', () => {
    el.classList.remove('is-on');
    clearTimeout(toastTimer);
    toasts.clearOffer();
    onAct();
    drainToasts();
  });
  el.classList.add('is-on');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    el.classList.remove('is-on');
    toasts.clearOffer();
    drainToasts();
  }, ms);
}

// ---------- bottom sheet ----------
let sheetOnClose = null;
let sheetCloseTimer = null;
// Every listener a sheet adds runs inside this: a sheet handler that throws
// used to become an unhandled promise rejection, which on a phone is a button
// that does nothing. Wrapping happens once, centrally, so a new sheet cannot
// forget it. The own property is removed straight after the sheet's mount work,
// so the element goes back to the browser's own addEventListener.
function wrapSheetListeners(el) {
  if (!el || typeof el.addEventListener !== 'function') return el;
  const original = el.addEventListener.bind(el);
  el.addEventListener = (type, fn, options) => {
    if (typeof fn !== 'function') return original(type, fn, options);
    const wrapped = async function (...args) {
      try { return await fn.apply(this, args); }
      catch (err) { reportFailure('', err); }
    };
    return original(type, wrapped, options);
  };
  setTimeout(() => { try { delete el.addEventListener; } catch { /* already gone */ } }, 0);
  return el;
}

export function openSheet({ title = '', body = '', onMount, onClose } = {}) {
  // a sheet opened while another is closing must survive the pending teardown
  if (sheetCloseTimer) { clearTimeout(sheetCloseTimer); sheetCloseTimer = null; }
  const host = $('#sheetHost');
  $('#sheetTitle').textContent = title;
  // A fresh body element per open. #sheetBody is the same node every time, so
  // listeners from the last open stayed attached: after opening the lyrics
  // sheet twice, one tap ran two handlers and they fought each other (the
  // translate toggle turned the translation off and straight back on).
  const stale = $('#sheetBody');
  if (stale) { const fresh = stale.cloneNode(false); stale.replaceWith(fresh); }
  $('#sheetBody').innerHTML = body;
  // a sheet opened after a scrolled one must start at its own top, not at the
  // scroll position the last sheet was left in
  $('#sheetBody').scrollTop = 0;
  host.hidden = false;
  // a toast from the last action must not sit over the sheet's own words
  const tst = $('#toast');
  if (tst) { tst.classList.remove('is-on'); clearTimeout(toastTimer); }
  requestAnimationFrame(() => {
    host.classList.add('is-open');
    // again after layout: a restored scroll position from the last sheet can be
    // applied by the browser after the first assignment
    $('#sheetBody').scrollTop = 0;
  });
  sheetOnClose = onClose || null;
  onMount?.(wrapSheetListeners($('#sheetBody')));
  document.body.classList.add('no-scroll');
}
export function closeSheet() {
  const host = $('#sheetHost');
  if (!host || host.hidden) return;
  host.classList.remove('is-open');
  document.body.classList.remove('no-scroll');
  if (sheetCloseTimer) clearTimeout(sheetCloseTimer);
  sheetCloseTimer = setTimeout(() => {
    host.hidden = true;
    $('#sheetBody').innerHTML = '';
    sheetCloseTimer = null;
  }, 320);
  sheetOnClose?.(); sheetOnClose = null;
}
export function isSheetOpen() {
  const host = $('#sheetHost');
  return host && !host.hidden;
}

// ---------- misc ----------
export function haptic(ms = 8) {
  try { navigator.vibrate?.(ms); } catch { /* unsupported */ }
}

export function initials(name = '') {
  return name.trim().split(/\s+/).slice(0, 2).map((w) => w[0] || '').join('').toUpperCase();
}

// A track with no artist is stored as 'Unknown artist' so the index stays stable in
// either language; the words on screen come from the table.
export function artistLabel(name) {
  const s = String(name || '').trim();
  return !s || s === 'Unknown artist' ? t('unknownArtist') : s;
}

export function greeting() {
  const h = new Date().getHours();
  if (h < 5) return t('greetLate');
  if (h < 12) return t('greetMorning');
  if (h < 17) return t('greetAfternoon');
  return t('greetEvening');
}
