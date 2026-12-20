// Venx — the lyrics surface: a three-line preview under the artwork, a full
import { t, tf } from './i18n.js';
// sheet with tap-to-seek, and the tap-to-sync screen that turns a plain text
// lyric into a timed one by hand.
import { player, seekTo, toggle, play, position } from './player.js';
import { translateLines } from './translate.js';
import { ensureLyrics, put, getCached, linesAt, saveManual, saveTiming, setOffset, plainToLines, searchByLine, recordFromResult } from './lyrics.js';
import { $, $$, escapeHtml as esc, openSheet, closeSheet, toast, fmtTime, isSheetOpen, motionOff } from './ui.js';

let current = null;      // the lyrics record on screen
let currentTrack = null;
let lastIndex = -2;
let shown = null;        // the translation on screen: { id, to, lines }

export async function refreshLyrics(track) {
  currentTrack = track;
  const host = $('#npLyrics');
  if (!host || !track) return;
  const cached = await getCached(track.id);
  if (!cached) {
    host.innerHTML = `<div class="lyr-state"><span class="lyr-dot"></span>${t('lyrLooking')}</div>`;
  }
  const record = cached || await ensureLyrics(track);
  if (currentTrack?.id !== track.id) return;   // a newer track took over
  current = record;
  lastIndex = -2;
  renderPreview();
}

export function renderPreview() {
  const host = $('#npLyrics');
  if (!host) return;
  const t = player.current ? position() : 0;
  if (!current || current.state === 'searching') {
    host.innerHTML = `<div class="lyr-state"><span class="lyr-dot"></span>${t('lyrLooking')}</div>`;
    return;
  }
  if (current.state === 'offline') {
    host.innerHTML = `<div class="lyr-state lyr-empty">
      <span>${t('lyrOffline')}</span>
      <button class="lyr-link" data-lyr="retry">${t('lyrSearchAgain')}</button></div>`;
    return;
  }
  if (current.state === 'notfound') {
    host.innerHTML = `<div class="lyr-state lyr-empty">
      <span>${t('lyrNone')}</span>
      <button class="lyr-link" data-lyr="open">${t('lyrAdd')}</button></div>`;
    return;
  }
  if (current.state === 'instrumental') {
    host.innerHTML = `<div class="lyr-state">${t('instrumentalWord')}</div>`;
    return;
  }
  if (current.state === 'plain') {
    const lines = plainToLines(current.plain || '').slice(0, 3);
    host.innerHTML = `<div class="lyr-plain" data-lyr="open">${lines.map((l) => `<p dir="auto">${esc(l)}</p>`).join('')}
      <span class="lyr-badge">${t('lyrPlain')}</span></div>`;
    return;
  }
  // synced: the whole song is laid out once and only the active class moves, so the
  // line eases in and out instead of being replaced by a fresh element every time
  const { index } = linesAt(current, t);
  const lines = current.lines || [];
  host.innerHTML = `<div class="lyr-preview" data-lyr="open">
    <div class="lyr-scroll" id="lyrScroll">
      ${lines.map((l, i) => `<p class="lyr-line ${i === index ? 'is-now' : ''}" data-i="${i}" dir="auto">${esc(l.text)}</p>`).join('')}
    </div>
    ${current.timedByHand ? `<span class="lyr-badge">${t('lyrTimedByYou')}</span>` : ''}
  </div>`;
  centrePreview(index, false);
}

// the preview scrolls the active line to the middle, easing like the full page
function centrePreview(index, smooth = true) {
  const box = document.getElementById('lyrScroll');
  if (!box) return;
  const el = box.children[index];
  if (!el) return;
  const to = Math.max(0, el.offsetTop + el.offsetHeight / 2 - box.clientHeight / 2);
  if (!smooth || motionOff()) { box.scrollTop = to; return; }
  box.scrollTo({ top: to, behavior: 'smooth' });
}

export function onTime(t) {
  if (!current?.lines?.length) return;
  const { index } = linesAt(current, t);
  if (index === lastIndex) return;
  lastIndex = index;
  const host = $('#npLyrics');
  const box = document.getElementById('lyrScroll');
  if (!host || !box) return;
  // only the class moves; the words stay where they are and ease between states
  box.querySelectorAll('.lyr-line').forEach((el, i) => el.classList.toggle('is-now', i === index));
  centrePreview(index, true);
}

// ---------- full lyrics sheet ----------
export async function openLyricsSheet() {
  const track = player.current;
  if (!track) return;
  const record = current?.id === track.id ? current : await ensureLyrics(track);
  current = record;
  const body = lyricsBody(record);
  openSheet({
    title: 'Lyrics',
    body,
    onMount: (host) => {
      wireLyricsSheet(host, track);
      scrollActiveIntoView(host);
    },
  });
}

function lyricsBody(record) {
  if (record.state === 'synced') {
    return `<div class="lyr-sheet" id="lyrSheet">
      ${record.lines.map((l, i) => `<button class="lyr-row" data-i="${i}" data-t="${l.t}">
        <span class="lyr-time">${fmtTime(l.t)}</span>
        <span class="lyr-text" dir="auto">${esc(l.text)}</span>
        ${trFor(record, i)}
      </button>`).join('')}
    </div>
    ${lyrTools(record)}`;
  }
  if (record.state === 'plain') {
    return `<div class="lyr-sheet is-plain" id="lyrSheet">
      ${plainToLines(record.plain || '').map((l, i) => `<p class="lyr-text" dir="auto">${esc(l)}</p>${trFor(record, i)}`).join('')}
    </div>
    ${lyrTools(record)}`;
  }
  if (record.state === 'instrumental') return `<div class="empty"><p>${t('lyrInstrumental')}</p></div>${lyrTools(record)}`;
  return `<div class="empty"><p>${t('lyrNoneYet')}</p></div>${lyrTools(record)}`;
}

function trFor(record, i) {
  if (!shown || shown.id !== record.id || !shown.lines) return '';
  const text = shown.lines[i];
  return text ? `<span class="lyr-tr" dir="auto">${esc(text)}</span>` : '';
}

function lyrTools(record) {
  const canSync = record.state === 'plain' || record.state === 'synced' || record.state === 'notfound';
  return `<div class="lyr-tools">
    ${canSync ? `<button class="btn btn-primary" data-lyr="sync"><svg class="ico"><use href="#i-clock"/></svg>${record.state === 'synced' ? t('lyrAdjust') : t('lyrSetTiming')}</button>` : ''}
    <div class="lyr-tool-row">
      <button class="chip-btn" data-lyr="paste"><svg class="ico"><use href="#i-plus"/></svg>${t('lyrPaste')}</button>
      ${record.state === 'synced' ? `<button class="chip-btn" data-lyr="minus"><svg class="ico"><use href="#i-prev"/></svg>0.1s</button>
      <button class="chip-btn" data-lyr="plus"><svg class="ico"><use href="#i-next"/></svg>0.1s</button>` : ''}
      <button class="chip-btn" data-lyr="retry"><svg class="ico"><use href="#i-refresh"/></svg>${t('lyrSearchAgain')}</button>
      <button class="chip-btn" data-lyr="lrcfile"><svg class="ico"><use href="#i-folder-plus"/></svg>${esc(t('loadLrc'))}</button>
      <button class="chip-btn" data-lyr="byname"><svg class="ico"><use href="#i-search"/></svg>${t('lyrSearchByName')}</button>
      <button class="chip-btn" data-lyr="translate"><svg class="ico"><use href="#i-spark"/></svg>${esc(shown && shown.id === record.id ? t('lyrShowOriginal') : t('lyrTranslate'))}</button>
      <button class="chip-btn" data-lyr="byline"><svg class="ico"><use href="#i-search"/></svg>${esc(t('lyrByLine'))}</button>
    </div>
    ${record.source ? `<div class="lyr-src">${record.timedByHand ? t('lyrTimingSetByYou') : `${t('lyrSource')} ${esc(record.source)}${record.how === 'by line' ? ` · ${esc(t('lyrLineFoundBy'))}` : ''}`}${record.offset ? ` · ${t('lyrOffset')} ${record.offset > 0 ? '+' : ''}${record.offset.toFixed(1)}s` : ''}</div>` : ''}
  </div>`;
}

function scrollActiveIntoView(host) {
  const active = host.querySelector('.lyr-row.is-now');
  if (active) active.scrollIntoView({ block: 'center' });
}

function wireLyricsSheet(host, track) {
  host.addEventListener('click', async (e) => {
    const row = e.target.closest('.lyr-row');
    if (row) { seekTo(Number(row.dataset.t)); return; }
    const act = e.target.closest('[data-lyr]');
    if (!act) return;
    const what = act.dataset.lyr;
    if (what === 'sync') { closeSheet(); openSyncScreen(track); }
    if (what === 'paste') { closeSheet(); openPasteSheet(track); }
    if (what === 'minus' || what === 'plus') {
      const delta = (what === 'plus' ? 0.1 : -0.1);
      current = await setOffset(track, Math.round(((current.offset || 0) + delta) * 10) / 10);
      openLyricsSheet();
      toast(tf('lyrOffsetToast', { v: `${current.offset > 0 ? '+' : ''}${current.offset.toFixed(1)}s` }), 1200);
    }
    if (what === 'retry') {
      closeSheet();
      current = await ensureLyrics(track, { force: true });
      renderPreview();
      openLyricsSheet();
    }
    if (what === 'lrcfile') {
      const input = document.createElement('input');
      input.type = 'file';
      input.accept = '.lrc,text/plain';
      input.addEventListener('change', async () => {
        const file = input.files?.[0];
        if (!file) return;
        const text = await file.text();
        const { importLrcFile } = await import('./lyrics.js');
        const rec = await importLrcFile(track, text);
        if (!rec) { toast(t('lrcBad'), 3000); return; }
        current = rec;
        toast(t('lrcLoaded'), 2500);
        openLyricsSheet();
      });
      input.click();
      return;
    }
    if (what === 'byline') { closeSheet(); openByLineSheet(track); return; }
    if (what === 'translate') {
      if (shown) { shown = null; openLyricsSheet(); return; }
      await doTranslate(track, current, act);
      return;
    }
    if (what === 'byname') {
      // a file called "1" has nothing to search for, so ask what to look up
      const tools = host.querySelector('.lyr-tools');
      if (!tools) return;
      tools.innerHTML = `<div class="lyr-byname">
        <label>${t('artist')}<input id="lyrArtist" class="ef-in" value="${esc(track.artist === 'Unknown artist' ? '' : track.artist || '')}" dir="auto"></label>
        <label>${t('title')}<input id="lyrTitle" class="ef-in" value="${esc(track.title || '')}" dir="auto"></label>
        <button class="btn btn-primary" data-lyrgo="1">${t('lyrSearch')}</button>
      </div>`;
      return;
    }
  });
  host.addEventListener('click', async (e) => {
    if (!e.target.closest('[data-lyrgo]')) return;
    const artist = host.querySelector('#lyrArtist')?.value.trim() || '';
    const title = host.querySelector('#lyrTitle')?.value.trim() || '';
    if (!title) return;
    const btn = host.querySelector('[data-lyrgo]');
    if (btn) { btn.textContent = 'Searching…'; btn.disabled = true; }
    const before = current;
    const found = await ensureLyrics(track, { force: true, query: { artist, title } });
    // a search by the wrong name must not throw away lyrics that already work
    if (found.state === 'notfound' && before && before.state && before.state !== 'notfound') {
      current = await put(before);
      renderPreview();
      openLyricsSheet();
      toast(t('lyrKeptOld'), 2200);
      return;
    }
    current = found;
    renderPreview();
    openLyricsSheet();
    if (current.state === 'notfound') toast(t('lyrStillNone'), 1800);
  });

  // keep the active line in view while the song plays
  const iv = setInterval(() => {
    if (!isSheetOpen()) { clearInterval(iv); return; }
    const rows = $$('.lyr-row', host);
    if (!rows.length) return;
    const { index } = linesAt(current, position());
    rows.forEach((r, i) => r.classList.toggle('is-now', i === index));
  }, 500);
}

// ---------- translate ----------
// The words go out to a translator only when the switch allows it, and a
// translation that does not come back says so instead of leaving blank lines.
async function doTranslate(track, record, btn) {
  if (!record) return;
  const lines = record.state === 'synced'
    ? (record.lines || []).map((l) => l.text)
    : plainToLines(record.plain || '');
  if (!lines.length) return;
  const arabic = lines.join(' ').match(/\p{Script=Arabic}/u);
  const to = arabic ? 'en' : 'ar';
  const label = btn ? btn.textContent : '';
  if (btn) { btn.textContent = t('lyrLineSearching'); btn.disabled = true; }
  let out = [];
  try {
    out = await translateLines(lines, to);
  } catch { out = []; }
  const got = (out || []).filter(Boolean).length;
  if (!got) {
    const { lookupsEnabled } = await import('./db.js');
    const on = await lookupsEnabled().catch(() => true);
    toast(on ? t('lyrTranslateFail') : t('lyrTranslateOff'), 3200);
    if (btn) { btn.textContent = label; btn.disabled = false; }
    return;
  }
  shown = { id: record.id, to, lines: out };
  openLyricsSheet();
}

// ---------- find by a line ----------
// He remembers a line, not a title. Every answer here is a sentence: nothing
// found, lookups off, search unreachable - never an empty box.
export function openByLineSheet(track) {
  openSheet({
    title: t('lyrLineTitle'),
    body: `<div class="lyr-byline">
      <input id="lyrLine" class="ef-in" dir="auto" autocomplete="off" placeholder="${esc(t('lyrLinePlaceholder'))}">
      <button class="btn btn-primary" data-linego="1">${esc(t('lyrLineSearch'))}</button>
      <div class="lyr-line-results" id="lyrLineResults"></div>
    </div>`,
    onMount: (host) => wireByLine(host, track),
  });
}

function wireByLine(host, track) {
  const input = host.querySelector('#lyrLine');
  const out = host.querySelector('#lyrLineResults');
  const say = (sentence) => { if (out) out.innerHTML = `<p class="lyr-note">${esc(sentence)}</p>`; };
  let results = [];

  const attach = async (result) => {
    const record = recordFromResult(result, track);
    if (!record) { say(t('lyrLineNoUse')); return; }
    current = await put(record);
    renderPreview();
    closeSheet();
    openLyricsSheet();
    toast(t('lyrLineSaved'), 1800);
  };

  const run = async () => {
    const line = (input?.value || '').trim();
    const btn = host.querySelector('[data-linego]');
    if (btn) { btn.textContent = t('lyrLineSearching'); btn.disabled = true; }
    say(t('lyrLineSearching'));
    const res = await searchByLine(line);
    if (btn) { btn.textContent = t('lyrLineSearch'); btn.disabled = false; }
    if (res.state === 'tooShort') { say(t('lyrLineTooShort')); return; }
    if (res.state === 'off') { say(t('lyrLineOff')); return; }
    if (res.state === 'failed') { say(t('lyrLineFailed')); return; }
    if (res.state === 'none') { say(t('lyrLineNone')); return; }
    results = res.results || [];
    out.innerHTML = `<p class="lyr-note">${esc(tf('lyrLineCount', { n: res.total }))}</p>` +
      results.map((r, i) => `<button class="lyr-hit" data-hit="${i}">
        <span class="lyr-hit-title" dir="auto">${esc(r.title)}</span>
        <span class="lyr-hit-sub" dir="auto">${esc([r.artist, r.album].filter(Boolean).join(' · '))}</span>
        <span class="lyr-hit-flag">${r.synced ? esc(t('lyrLineTimed')) : esc(t('lyrLinePlain'))} · ${esc(r.lineHit ? t('lyrLineHit') : t('lyrLineMaybe'))}</span>
      </button>`).join('');
    out.querySelectorAll('[data-hit]').forEach((b) => {
      b.addEventListener('click', () => attach(results[Number(b.dataset.hit)]));
    });
  };

  host.querySelector('[data-linego]')?.addEventListener('click', run);
  input?.addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); run(); } });
}

// ---------- paste ----------
export function openPasteSheet(track) {
  openSheet({
    title: t('lyrPaste'),
    body: `<div class="lyr-paste">
      <p>${t('lyrPasteHintA')} <code>[00:12.30]</code> ${t('lyrPasteHintB')}</p>
      <textarea id="lyrPaste" dir="auto" rows="9" placeholder="${t('lyrPlaceholder')}"></textarea>
      <button class="btn btn-primary" data-paste="save">${t('lyrSave')}</button>
    </div>`,
    onMount: (host) => {
      host.addEventListener('click', async (e) => {
        if (!e.target.closest('[data-paste]')) return;
        const text = host.querySelector('#lyrPaste').value.trim();
        if (!text) return;
        current = await saveManual(track, text);
        closeSheet();
        renderPreview();
        toast(current.state === 'synced' ? t('lyricsSavedTimed') : t('lyricsSaved'), 1800);
        if (current.state === 'plain') openSyncScreen(track);
      });
    },
  });
}

// ---------- tap-to-sync ----------
export function openSyncScreen(track) {
  const existing = current?.id === track.id ? current : null;
  let lines = [];
  if (existing?.state === 'synced') lines = existing.lines.map((l) => ({ text: l.text, t: l.t }));
  else if (existing?.state === 'plain') lines = plainToLines(existing.plain).map((text) => ({ text, t: null }));
  if (!lines.length) { openPasteSheet(track); return; }

  const overlay = document.createElement('div');
  overlay.className = 'sync-screen';
  overlay.innerHTML = `
    <header class="sync-head">
      <button class="iconbtn" data-sync="close" aria-label="${t('close')}"><svg class="ico"><use href="#i-chevron-down"/></svg></button>
      <div class="sync-head-mid"><span class="eyebrow">${t('lyrSetTimingHead')}</span><div class="sync-title" dir="auto">${esc(track.title)}</div></div>
      <button class="iconbtn" data-sync="undo" aria-label="${t('undo')}"><svg class="ico"><use href="#i-refresh"/></svg></button>
    </header>
    <div class="sync-clock"><span id="syncNow">0:00</span><span class="sync-hint">${t('lyrSyncHint')}</span></div>
    <div class="sync-list" id="syncList">
      ${lines.map((l, i) => `<button class="sync-row ${l.t == null ? 'is-untimed' : ''}" data-i="${i}">
        <span class="sync-t">${l.t == null ? '—' : fmtTime(l.t)}</span>
        <span class="sync-text" dir="auto">${esc(l.text)}</span>
      </button>`).join('')}
    </div>
    <div class="sync-foot">
      <button class="sync-tap" data-sync="tap"><span>${t('lyrTapLine')}</span><b id="syncNext" dir="auto">${esc(lines.find((l) => l.t == null)?.text || t('lyrAllTimed'))}</b></button>
      <div class="sync-actions">
        <button class="chip-btn" data-sync="play"><svg class="ico"><use href="#i-play"/></svg><span id="syncPlayLabel">${t('play')}</span></button>
        <button class="btn btn-primary" style="flex:1;height:46px" data-sync="save">${t('lyrSaveTiming')}</button>
      </div>
    </div>`;
  document.body.appendChild(overlay);
  document.body.classList.add('no-scroll');
  requestAnimationFrame(() => overlay.classList.add('is-open'));

  const list = overlay.querySelector('#syncList');
  const clock = overlay.querySelector('#syncNow');
  let nextIdx = lines.findIndex((l) => l.t == null);
  let history = [];

  const now = () => position();
  const paint = () => {
    const rows = list.querySelectorAll('.sync-row');
    rows.forEach((r, i) => {
      const l = lines[i];
      r.classList.toggle('is-untimed', l.t == null);
      r.classList.toggle('is-next', i === nextIdx);
      r.querySelector('.sync-t').textContent = l.t == null ? '—' : fmtTime(l.t);
    });
    overlay.querySelector('#syncNext').textContent = lines[nextIdx]?.text || t('lyrAllTimed');
    list.querySelector('.sync-row.is-next')?.scrollIntoView({ block: 'center', behavior: motionOff() ? 'auto' : 'smooth' });
  };
  const stamp = (i, t) => {
    history.push({ i, prev: lines[i].t });
    lines[i].t = Math.round(t * 100) / 100;
    nextIdx = lines.findIndex((l) => l.t == null);
    paint();
  };
  const tick = setInterval(() => { clock.textContent = fmtTime(now()); }, 120);
  paint();

  overlay.addEventListener('click', async (e) => {
    const act = e.target.closest('[data-sync]');
    const row = e.target.closest('.sync-row');
    if (row && !act) { stamp(Number(row.dataset.i), now()); return; }
    if (!act) return;
    const what = act.dataset.sync;
    if (what === 'close') { clearInterval(tick); overlay.remove(); document.body.classList.remove('no-scroll'); }
    if (what === 'tap') {
      if (nextIdx < 0) { toast(t('lyrAllTimed')); return; }
      stamp(nextIdx, now());
    }
    if (what === 'undo') {
      const last = history.pop();
      if (last) { lines[last.i].t = last.prev; nextIdx = lines.findIndex((l) => l.t == null); paint(); }
    }
    if (what === 'play') { toggle(); overlay.querySelector('#syncPlayLabel').textContent = player.playing ? t('pause') : t('play'); }
    if (what === 'save') {
      const timed = lines.filter((l) => l.t != null).sort((a, b) => a.t - b.t);
      if (!timed.length) { toast(t('lyrNoTimes')); return; }
      current = await saveTiming(track, timed);
      clearInterval(tick);
      overlay.remove();
      document.body.classList.remove('no-scroll');
      renderPreview();
      toast(t('lyrTimingSaved'), 2000);
    }
  });
}
