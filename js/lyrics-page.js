// Venx — the lyrics page: its own full screen, the line being sung pinned to
// the middle of it, everything else fading with distance from that line.
import { player, position } from './player.js';
import { ensureLyrics, getCached, linesAt, plainToLines, setOffset, sungWords } from './lyrics.js';
import { getMeta, setMeta } from './db.js';
import { t as tr } from './i18n.js';
import { $, escapeHtml as esc, motionOff, bus, toast } from './ui.js';

let record = null;
let track = null;
let lastIdx = -1;
let holdUntil = 0;      // while the person is scrolling by hand, stop following
let bound = false;
let openId = 0;
let followTimer = null;
let frame = null;
let activePointer = false;

// The backdrop is a 70px blur of the artwork, full screen: baked once per track into a
// small image (js/backdrop.js) and shown as a plain picture, so the open pays nothing for
// a full-screen filter.
const baked = new Map();      // artwork url + size -> data url

function artUrl() {
  const el = $('#npArt');
  const css = el ? getComputedStyle(el).backgroundImage : '';
  const m = /url\(["']?(.*?)["']?\)/.exec(css || '');
  return m ? m[1] : '';
}

function backdropBox() {
  return [Math.max(320, Math.round(window.innerWidth || 400)),
          Math.max(400, Math.round(window.innerHeight || 700))];
}

async function bakeFor(url, w, h) {
  const key = `${url}@${w}x${h}`;
  if (baked.has(key)) return baked.get(key);
  const { bakeBackdrop } = await import('./backdrop.js');
  const out = await bakeBackdrop(url, w, h);
  baked.set(key, out);
  return out;
}

/** Bakes the next backdrop before it is needed, so the open pays nothing for it. */
export function primeLyricsBackdrop() {
  try {
    const url = artUrl();
    if (!url) return;
    const [w, h] = backdropBox();
    bakeFor(url, w, h).catch(() => {});
  } catch { /* the live filter still works */ }
}

function applyBackdrop(el) {
  const url = artUrl();
  if (!url) { el.style.backgroundImage = 'none'; el.classList.remove('is-preblurred'); return; }
  const [w, h] = backdropBox();
  const hit = baked.get(`${url}@${w}x${h}`);
  if (hit) {
    el.style.backgroundImage = `url("${hit}")`;
    el.classList.add('is-preblurred');
    return;
  }
  el.classList.remove('is-preblurred');
  el.style.backgroundImage = `url("${url}")`;
  bakeFor(url, w, h).catch(() => {});   // ready for the next open
}

export async function openLyricsPage() {
  const t = player.current;
  const page = $('#lyrPage');
  if (!t || !page) return;
  const requestId = ++openId;
  track = t;
  record = null;
  stopMove();
  clearTimeout(followTimer);
  activePointer = false;
  holdUntil = 0;
  lastIdx = -1;
  const translate = $('#lyrTransBtn');
  translate.hidden = true;
  translate.disabled = false;
  translate.onclick = null;
  $('#lyrTranslatePrompt').hidden = true;
  $('#lyrOffset').hidden = true;
  // The page is revealed at the end of this function, not at the start: building the
  // line list while the open transition runs is what made the screen stall. The
  // backdrop is applied now, from the baked image, so it costs nothing to show.
  const reveal = () => {
    if (openId !== requestId) return;
    page.hidden = false;
    requestAnimationFrame(() => page.classList.add('show'));
  };
  applyBackdrop($('#lyrBg'));

  const none = $('#lyrNone');
  const view = $('#lyrView');
  const list = $('#lyrList');
  none.hidden = true;
  view.hidden = false;
  view.classList.remove('is-plain');
  list.innerHTML = '<p class="lyr-line is-now" dir="auto">…</p>';

  wireFindAgain();
  $('#lyrFindPanel').hidden = true;
  const cached = await getCached(t.id);
  // Nothing cached means a lookup that can take seconds: show the screen now with its
  // placeholder rather than leaving the tap looking dead, and fill it in when it lands.
  if (!cached) reveal();
  let rec = cached;
  if (!rec) {
    // A lookup that throws is a failed question, not an answer. It is turned into an
    // explicit state here so the screen can say which of the two happened.
    // One deadline for the whole lookup, not one per provider: the screen used to sit on
    // "..." for about eight seconds because each site got its own wait. Past the
    // deadline it is a failed question, and it says so.
    try {
      rec = await Promise.race([
        ensureLyrics(t),
        new Promise((r) => setTimeout(() => r({ state: 'offline' }), 6000)),
      ]);
    } catch { rec = { state: 'offline' }; }
  }
  if (openId !== requestId || player.current?.id !== t.id) return;
  record = rec;

  const lines = rec?.state === 'synced' ? (rec.lines || []) : [];
  const plain = rec?.state === 'plain' ? plainToLines(rec.plain || '') : [];
  if (!lines.length && !plain.length) {
    // Explicit states, not a guess from an empty result: a lookup that never reached
    // anyone is not a song without words, and telling him it is sends him looking for
    // a problem in his own files.
    const state = rec?.state || 'none';
    $('#lyrNoneText').textContent = state === 'instrumental' ? tr('lyrNoneInstrumental')
      : state === 'offline' ? tr('lyrOffline')
        : tr('lyrNonePlain');
    none.hidden = false;
    view.hidden = true;
    reveal();
    return;
  }

  if (lines.length) {
    // With word times, each word is its own span so the voice can move through
    // the line. Without them the line lights up as a whole, and the screen says
    // which of the two it is doing rather than pretending to be karaoke.
    const words = lines.some((l) => l.words && l.words.length);
    list.innerHTML = lines.map((l, i) => {
      if (words && l.words && l.words.length) {
        return `<p class="lyr-line has-words" data-i="${i}" dir="auto">${l.words
          .map((w) => `<span class="lyr-w">${esc(w.text)}</span>`).join('')}</p>`;
      }
      return `<p class="lyr-line" data-i="${i}" dir="auto">${esc(l.text)}</p>`;
    }).join('');
    wireTranslation(lines.map((l) => l.text), requestId, t.id);
  } else {
    view.classList.add('is-plain');
    list.innerHTML = plain.map((l) => `<p class="lyr-line" dir="auto">${esc(l)}</p>`).join('');
    wireTranslation(plain, requestId, t.id);
    view.scrollTop = 0;
    reveal();
    return;
  }
  // Some .lrc files are early or late. He can shift the whole file rather than
  // live with it, and the shift is remembered for this track.
  setupOffset(rec);
  bindScroll();
  lastIdx = linesAt(record, position()).index;
  paintActive(lastIdx);
  syncPausedClass();
  centerOn(Math.max(0, lastIdx), false);
  reveal();
}


// Arabic under each line, on demand and remembered for this track. One line in,
// one line out: if the translation comes back short, the lines stay lined up.
async function wireTranslation(texts, requestId, trackId) {
  const btn = $('#lyrTransBtn');
  const prompt = $('#lyrTranslatePrompt');
  const message = $('#lyrTranslateMessage');
  const yes = $('#lyrTranslateGo');
  const no = $('#lyrTranslateCancel');
  const active = () => openId === requestId && player.current?.id === trackId;
  const key = `lyricsTranslation:ar:${trackId}`;
  const signature = JSON.stringify(texts);
  let cached = await getMeta(key).catch(() => null);
  if (!active()) return;
  let translated = cached?.signature === signature ? cached.lines : null;
  let on = false;
  const paint = () => {
    $('#lyrList').querySelectorAll('.lyr-line').forEach((el, i) => {
      el.querySelector('.lyr-tr')?.remove();
      if (on && translated?.[i]) {
        const span = document.createElement('span');
        span.className = 'lyr-tr';
        span.lang = 'ar';
        span.textContent = translated[i];
        el.appendChild(span);
      }
    });
    btn.classList.toggle('is-on', on);
    btn.setAttribute('aria-pressed', String(on));
    if (lastIdx >= 0 && Date.now() >= holdUntil) centerOn(lastIdx, false);
  };
  const resetPrompt = () => { prompt.hidden = true; yes.hidden = false; no.textContent = tr('cancel'); };
  btn.hidden = false;
  btn.textContent = tr('lyrTranslation');
  paint();
  no.onclick = resetPrompt;
  btn.onclick = () => {
    if (!active()) return;
    if (translated?.some(Boolean)) { on = !on; paint(); return; }
    if (!prompt.hidden) { resetPrompt(); return; }
    message.textContent = tr('lyrTranslationNotice');
    yes.textContent = tr('lyrTranslation');
    prompt.hidden = false;
  };
  yes.onclick = async () => {
    if (!active() || btn.disabled) return;
    resetPrompt();
    btn.disabled = true;
    btn.textContent = tr('lyrTranslating');
    try {
      const { translateLines } = await import('./translate.js');
      const lines = await translateLines(texts, 'ar', { active });
      if (!active()) return;
      if (!lines.some(Boolean)) throw new Error('missing translation');
      translated = lines;
      if (lines.every(Boolean)) await setMeta(key, { signature, lines }).catch(() => {});
      if (!active()) return;
      on = true;
      paint();
    } catch {
      if (!active()) return;
      message.textContent = tr('lyrTranslationFailed');
      yes.hidden = true;
      no.textContent = tr('lyrTranslationClose');
      prompt.hidden = false;
    } finally {
      if (active()) {
        btn.disabled = false;
        btn.textContent = tr('lyrTranslation');
      }
    }
  };
}

// The lookup can answer with the wrong song, and until now there was no way out of
// it from this screen: the words were simply wrong with no control in sight. This
// opens a search he fills in, remembers the words he chose for this track, and
// re-reads the page with them.
function wireFindAgain() {
  const btn = $('#lyrFindAgain');
  const panel = $('#lyrFindPanel');
  if (!btn || !panel || btn.dataset.wired) return;
  btn.dataset.wired = '1';
  const close = () => { panel.hidden = true; };
  btn.addEventListener('click', () => {
    panel.hidden = !panel.hidden;
    if (panel.hidden) return;
    const a = $('#lyrFindArtist');
    const ti = $('#lyrFindTitle');
    if (a) a.value = track && track.artist && track.artist !== 'Unknown artist' ? track.artist : '';
    if (ti) ti.value = track?.title || '';
    (a && !a.value ? a : ti)?.focus();
  });
  $('#lyrFindCancel')?.addEventListener('click', close);
  $('#lyrFindGo')?.addEventListener('click', async () => {
    const artist = ($('#lyrFindArtist')?.value || '').trim();
    const title = ($('#lyrFindTitle')?.value || '').trim();
    if (!track || !title) return;
    const go = $('#lyrFindGo');
    if (go) { go.disabled = true; go.textContent = tr('lyrSearching'); }
    const found = await ensureLyrics(track, { force: true, query: { artist, title } });
    if (go) { go.disabled = false; go.textContent = tr('lyrSearch'); }
    close();
    if (!found || found.state === 'notfound' || found.state === 'offline') {
      toast(tr('lyrNoFind'), 3200);
      return;
    }
    await openLyricsPage();
  });
}

function setupOffset(rec) {
  const box = $('#lyrOffset');
  const val = $('#lyrOffVal');
  if (!box || !val) return;
  if (!rec?.lines?.length) { box.hidden = true; return; }
  box.hidden = false;
  // one format for all three: the unit on every number, sign always shown
  const fmt = (n) => `${n > 0 ? '+' : n < 0 ? '−' : ''}${Math.abs(n).toFixed(1)}${tr('lyrSecUnit')}`;
  const show = () => { val.textContent = fmt(record?.offset || 0); };
  show();
  const bump = async (d) => {
    if (!record || !track) return;
    const next = Math.round(((record.offset || 0) + d) * 10) / 10;
    record = { ...record, offset: next };
    show();
    await setOffset(track, next);
    lyricsTick(position());
  };
  const minus = $('#lyrOffMinus');
  const plus = $('#lyrOffPlus');
  if (minus) minus.onclick = () => bump(-0.2);
  if (plus) plus.onclick = () => bump(0.2);
}

export function closeLyricsPage() {
  const page = $('#lyrPage');
  if (!page || page.hidden) return;
  openId++;
  stopMove();
  clearTimeout(followTimer);
  track = null;
  record = null;
  page.classList.remove('show');
  setTimeout(() => { if (!page.classList.contains('show')) page.hidden = true; }, 240);
}

export function __lyrDebug(t = 30) {
  return {
    hasRecord: !!record,
    lines: record?.lines?.length || 0,
    lastIdx,
    at: record?.lines?.length ? linesAt(record, t).index : null,
    holdUntil,
    open: lyricsPageOpen(),
  };
}

export function lyricsPageOpen() {
  const p = $('#lyrPage');
  return !!p && !p.hidden;
}

export function lyricsTick(t) {
  if (!lyricsPageOpen() || player.current?.id !== track?.id || !record?.lines?.length) return;
  syncPausedClass();
  const { index } = linesAt(record, t);
  if (index !== lastIdx) {
    lastIdx = index;
    paintActive(index);
  }
  paintWords(index, t);
  // Nothing moves while the track is paused: a screen that keeps drifting reads as
  // broken, and he is looking at it long enough to notice.
  if (!player.playing) return;
  if (index >= 0 && !activePointer && Date.now() >= holdUntil) centerOn(index, true);
}

function syncPausedClass() {
  const page = $('#lyrPage');
  if (page) page.classList.toggle('is-paused', !player.playing);
}

function paintActive(index) {
  const list = $('#lyrList');
  list.querySelectorAll('.is-now').forEach((el) => el.classList.remove('is-now'));
  const lines = record?.lines || [];
  const at = lines[index]?.t;
  // Two lines can share one timestamp in a hand-made file. Lighting only the last of
  // them made the other flash past unread, so a shared time is treated as one moment
  // and both lines light together - no stacking, no flicker between them.
  list.querySelectorAll('.lyr-line').forEach((el, i) => {
    if (i === index || (at != null && lines[i] && Number(lines[i].t) === Number(at))) el.classList.add('is-now');
  });
  // a new line starts with no words sung yet
  list.querySelectorAll('.lyr-w.is-sung').forEach((w) => w.classList.remove('is-sung'));
}

// Inside the line that is playing, light the words that have been reached.
function paintWords(index, t) {
  if (!record?.lines?.[index]?.words) return;
  const line = $('#lyrList')?.children?.[index];
  if (!line || !line.classList.contains('has-words')) return;
  const n = sungWords(record.lines[index].words, t);
  const spans = line.querySelectorAll('.lyr-w');
  for (let i = 0; i < spans.length; i++) spans[i].classList.toggle('is-sung', i < n);
}

function bindScroll() {
  if (bound) return;
  bound = true;
  const view = $('#lyrView');
  const pauseFollow = () => {
    stopMove();
    clearTimeout(followTimer);
    if (activePointer) return;
    // The hold ends on a line change, not on a clock: during a long instrumental he
    // scrolls ahead to read, and a timer that recentres four seconds later pulls the
    // page back to a line that has not moved.
    holdUntil = Date.now() + 4000;
    const heldAt = lastIdx;
    followTimer = setTimeout(() => {
      holdUntil = 0;
      if (!lyricsPageOpen() || activePointer) return;
      if (lastIdx !== heldAt) centerOn(lastIdx, true);   // only when the lyric moved on
    }, 4000);
  };
  view.addEventListener('pointerdown', () => { activePointer = true; pauseFollow(); });
  const release = () => { if (activePointer) { activePointer = false; pauseFollow(); } };
  window.addEventListener('pointerup', release);
  window.addEventListener('pointercancel', release);
  view.addEventListener('wheel', pauseFollow, { passive: true });
  view.addEventListener('scroll', () => {
    if (!activePointer && Date.now() < holdUntil) pauseFollow();
  }, { passive: true });
  if (typeof ResizeObserver === 'function') {
    new ResizeObserver(() => {
      if (lyricsPageOpen() && record?.lines?.length && !activePointer && Date.now() >= holdUntil) {
        centerOn(Math.max(0, lastIdx), false);
      }
    }).observe(view);
  }
}

function stopMove() {
  if (frame !== null) cancelAnimationFrame(frame);
  frame = null;
}

// Fixed row geometry: highlighting changes only colour and opacity, so the
// target never moves as a line becomes active. Only this function moves it.
function centerOn(index, smooth) {
  const view = $('#lyrView');
  const el = $('#lyrList')?.children[index];
  if (!el || !view) return;
  stopMove();
  const from = view.scrollTop;
  const to = Math.min(view.scrollHeight - view.clientHeight,
    Math.max(0, el.offsetTop + el.offsetHeight / 2 - view.clientHeight / 2));
  if (!smooth || Math.abs(to - from) < 1 || motionOff()) {
    view.scrollTop = to;
    return;
  }
  const start = performance.now();
  const duration = 320;
  const step = (now) => {
    const t = Math.max(0, Math.min(1, (now - start) / duration));
    const eased = t * t * (3 - 2 * t);
    view.scrollTop = from + (to - from) * eased;
    frame = t < 1 ? requestAnimationFrame(step) : null;
  };
  frame = requestAnimationFrame(step);
}

// The page shows whatever is playing now, so it moves with the music: he tapped
// next, the queue advanced on its own, the widget or the notification changed it, or
// the service moved on while the app was in the background. It clears the old lines
// as it rebuilds, and it starts from the new track's own position.
bus.on('track', (next) => {
  if (!lyricsPageOpen()) return;
  if (!next || next.id === track?.id) return;
  openLyricsPage().catch(() => {});
});
