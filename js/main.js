// Venx — boot, routing and event wiring.
import { openDB, getSettings, setSettings, db } from './db.js';
import { lib, loadLibrary, importDirectory, importFiles, importNativeLibrary, backfillArt, resolveUrl, toggleFavourite, requestAccess, permissionState, stats, listPlaylists, createPlaylist, clearLibrary, forgetSource } from './library.js';
import { player, initPlayer, setQueue, playIndex, toggle, next, prev, seekFraction, seekTo, setVolume, toggleMute, setRate, setSleep, stopSleep, toggleShuffle, cycleRepeat, restoreQueue } from './player.js';
import { $, $$, bus, toast, reportFailure, reportProblem, setFailureLabelProvider, toastAction, openSheet, closeSheet, isSheetOpen, colorsFromUrl, applyAccent, applyTint, artUrl, ensureArt, hydrateArt, fmtTime, escapeHtml as esc, haptic, motionOff } from './ui.js';
import * as V from './views.js';
import { refreshLyrics, onTime as lyricsTick, openLyricsSheet } from './lyrics-ui.js';
import { openLyricsPage, closeLyricsPage, lyricsPageOpen, lyricsTick as pageTick } from './lyrics-page.js';
import { seekUI } from './seek.js';
import { native } from './native.js';
import { t, tf, initLang, setLang, applyStatic, lang, __STR as STR } from './i18n.js';

const state = { route: { name: 'library' }, lastAccent: null, accentToken: 0 };

// ---------- theme ----------
async function applyTheme() {
  let s = await getSettings();
  // One-time: every accent preset stored before 0.2.121 came from a default,
  // not from him - the chips had no handler - so it is not a choice to keep.
  if (s.accentModel !== 2) {
    await setSettings({ accent: 'art', accentFromArt: true, accentModel: 2 });
    s = await getSettings();
  }
  let theme = s.theme || 'ink';
  if (theme === 'system') theme = matchMedia('(prefers-color-scheme: light)').matches ? 'porcelain' : 'ink';
  if (theme === 'dark') theme = 'ink';
  if (theme === 'light') theme = 'porcelain';
  const root = document.documentElement;
  root.dataset.theme = theme;
  root.classList.toggle('light', theme === 'porcelain');
  root.style.removeProperty('--a1');
  root.style.removeProperty('--a2');
  // The cover is the accent unless he picked a preset himself. Nothing is
  // written inline here: the inline fallback used to beat every theme rule.
  const fromArt = !s.accent || s.accent === 'art';
  root.dataset.accent = fromArt ? 'art' : (s.accent === 'theme' || s.accent === 'auto' ? '' : s.accent);
  if (fromArt) accentForTrack(player.current);
  // off / on / auto: auto (never chosen) follows the phone, and an explicit choice wins
  root.dataset.motion = s.npMotion === false ? 'off' : s.npMotion === true ? 'on' : 'auto';
  const np = document.getElementById('np');
  if (np) {
    np.dataset.layout = s.layout || 'cover';
    np.dataset.art = (s.seek || 'ring') === 'ring' ? 'circle' : 'square';
  }
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute('content', theme === 'porcelain' ? '#f2eee5' : theme === 'amoled' ? '#000000' : theme === 'tide' ? '#06121a' : theme === 'dune' ? '#15100b' : '#08080b');
}

matchMedia('(prefers-color-scheme: light)').addEventListener?.('change', async () => {
  const s = await getSettings();
  if (s.theme === 'system') applyTheme();
});

// ---------- accent from artwork ----------
async function accentForTrack(track) {
  const s = await getSettings();
  const token = ++state.accentToken;
  const dark = document.documentElement.dataset.theme !== 'light';
  const fromArt = !s.accent || s.accent === 'art';
  if (!track?.artId) {
    applyTint(null, { dark });
    if (fromArt) {
      // no cover, no derived accent: fall back to the theme, not to gold
      const r = document.documentElement;
      r.style.removeProperty('--a1');
      r.style.removeProperty('--a2');
    }
    return;
  }
  const url = await ensureArt(track.artId);
  if (!url) { applyTint(null, { dark }); return; }
  const colors = await colorsFromUrl(url);
  if (token !== state.accentToken) return; // a newer track won
  // Low-chroma guard: a grey cover must not turn the whole UI to sludge.
  let usable = colors;
  if (colors) {
    const [r, g, b] = colors.primary;
    const max = Math.max(r, g, b), min = Math.min(r, g, b);
    const chroma = (max - min) / 255;
    const lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
    if (chroma < 0.12 || lum < 0.1) usable = null;
  }
  applyTint(usable, { dark });
  if (fromArt) applyAccent(usable, { dark });
}

// ---------- routing ----------
function parseHash() {
  const raw = location.hash.replace(/^#\/?/, '');
  const [name = 'library', ...rest] = raw.split('/');
  return { name: name || 'library', param: rest.map(decodeURIComponent).join('/') };
}

// Where back goes from a screen that is not the home. A screen that is not
// listed falls back to the library, so a new screen is never a dead end.
// Which tab owns a route, and where that tab's home is.
function tabIn(route, tab) {
  const libraryFamily = ['library', 'folder', 'artist', 'album', 'genre', 'playlist', 'stats'];
  if (tab === 'library') return libraryFamily.includes(route.name);
  return route.name === tab;
}

function tabRoot(tab) { return `#/${tab}`; }

// Where each tab was last left. Tabs keep their own place; only a second tap on
// the active tab resets it.
const tabMemory = {};
function rememberTab(route) {
  const tabs = ['library', 'search', 'favourites', 'settings'];
  const owner = tabs.find((tb) => tabIn(route, tb));
  if (owner) tabMemory[owner] = `#/${route.name}${route.param ? `/${encodeURIComponent(route.param)}` : ''}`;
}
function lastInTab(tab) {
  const h = tabMemory[tab];
  if (!h) return null;
  const r = parseHashOf(h);
  return tabIn(r, tab) ? h : null;
}
function parseHashOf(hash) {
  const raw = String(hash || '').replace(/^#\/?/, '');
  const [name = 'library', ...rest] = raw.split('/');
  return { name: name || 'library', param: rest.map(decodeURIComponent).join('/') };
}

function atTabRoot(route, tab) {
  if (tab !== 'library') return route.name === tab;
  return route.name === 'library' && !route.param;
}

function routeParent(route) {
  const tabs = ['folders', 'artists', 'albums', 'genres', 'songs'];
  if (route.name === 'library') {
    // a library tab is one step below the library itself
    return route.param && tabs.includes(route.param) ? '#/library' : null;
  }
  if (route.name === 'recent' || route.name === 'favourites' || route.name === 'stats') return '#/library';
  switch (route.name) {
    case 'folder': return '#/library/folders';
    case 'artist': return '#/library/artists';
    case 'album': return '#/library/albums';
    case 'genre': return '#/library/genres';
    case 'playlist': return '#/library/playlists';
    case 'catalog': return '#/search';
    case 'recap': return '#/stats';
    case 'search': case 'settings': return null;   // a tab root: back leaves the tab
    default: return '#/library';
  }
}

const TOPBAR = {
  library: { kicker: t('libraryKicker'), title: t('library'), actions: ['select', 'import'] },
  recent: { kicker: t('kHistory'), title: t('recent'), actions: ['import'] },
  favourites: { kicker: t('favouritesKicker'), title: t('favourites'), actions: ['import'] },
  search: { kicker: t('searchKicker'), title: t('search'), actions: [] },
  settings: { kicker: 'Venx', title: t('settings'), actions: [] },
  catalog: { kicker: 'Venx', title: '', actions: [] },
  album: { kicker: t('kAlbum'), title: '', actions: [] },
  genre: { kicker: t('kGenre'), title: '', actions: [] },
  artist: { kicker: t('kArtist'), title: '', actions: [] },
  folder: { kicker: t('kFolder'), title: '', actions: [] },
  playlist: { kicker: t('kPlaylist'), title: '', actions: [] },
};

const ACTION_ICONS = { sort: 'i-sort', import: 'i-folder-plus', select: 'i-check', folderNew: 'i-folder-plus' };

// The bar above the screen. The folders tab gets its own "new folder" here as
// well as at the end of the grid, because a long grid should not hide the one
// action, and switching tabs repaints the bar so it is always the right one.
const ACTION = { sort: 'sort-sheet', select: 'toggle-select', import: 'import-menu', folderNew: 'new-folder' };
async function paintTopbar(route) {
  const cfg = TOPBAR[route.name] || TOPBAR.library;
  let actions = cfg.actions.slice();
  if (route.name === 'library') {
    const s = await getSettings();
    if (s.view === 'folders') actions = ['folderNew', ...actions];
  }
  $('#topbarActions').innerHTML = actions.map((a) =>
    `<button class="iconbtn" data-act="${ACTION[a] || 'import-menu'}" aria-label="${t('ariaAct' + a.charAt(0).toUpperCase() + a.slice(1))}"><svg class="ico"><use href="#${ACTION_ICONS[a]}"/></svg></button>`).join('');
}

async function render(opts = {}) {
  const keepY = opts.keepScroll ? window.scrollY : 0;
  const route = parseHash();
  rememberTab(route);
  // a preview belongs to the catalog screen and nowhere else
  if (route.name !== 'catalog') import('./catalog.js').then((c) => c.stopPreview()).catch(() => {});
  state.route = route;
  // The entrance animation belongs to arriving on a screen, not to the screen being
  // redrawn: selecting a row, favouriting a track or editing a queue all re-render, and
  // replaying the whole screen's entrance after each of those is a flash where nothing
  // changed. Only a change of route animates.
  const viewKey = route.name + ':' + (route.param || '');
  const entering = viewKey !== state.lastViewKey;
  state.lastViewKey = viewKey;
  const viewEl = $('#view');
  if (viewEl) {
    viewEl.classList.toggle('is-enter', entering);
    clearTimeout(enterTimer);
    if (entering) enterTimer = setTimeout(() => viewEl.classList.remove('is-enter'), 700);
  }
  const cfg = TOPBAR[route.name] || TOPBAR.library;
  $('#viewKicker').textContent = cfg.kicker;
  $('#backBtn').hidden = ['library', 'recent', 'favourites', 'search', 'settings'].includes(route.name);

  await paintTopbar(route);

  // sidebar / tabs active state
  $$('.navitem,.tab').forEach((b) => b.classList.toggle('is-on', b.dataset.nav === route.name));

  // The title is set before the screen draws, so a screen that fails cannot
  // leave the previous screen's title above its own content.
  $('#viewTitle').textContent = TOPBAR[route.name]?.title || 'Venx';
  switch (route.name) {
    case 'library': await V.renderLibrary(); $('#viewTitle').textContent = t('library'); break;
    case 'recent': V.renderRecent(); $('#viewTitle').textContent = t('recent'); break;
    case 'stats': V.renderStats(); $('#viewTitle').textContent = t('listening'); break;
    case 'recap': await V.renderRecap(route.param); $('#viewTitle').textContent = t('recapTitle'); break;
    case 'favourites': V.renderFavourites(); $('#viewTitle').textContent = t('favourites'); break;
    case 'search': V.renderSearch(); $('#viewTitle').textContent = t('search'); break;
    case 'settings': await V.renderSettings(); $('#viewTitle').textContent = t('settings'); break;
    case 'catalog': V.renderCatalog(); $('#viewTitle').textContent = t('catalogTitle'); break;
    case 'album': V.renderAlbum(route.param); $('#viewTitle').textContent = V.albumTitleFor(route.param) || t('kAlbum'); break;
    case 'artist': V.renderArtist(route.param); $('#viewTitle').textContent = V.artistNameFor(route.param) || t('kArtist'); break;
    case 'folder': V.renderFolder(route.param); $('#viewTitle').textContent = t('kFolder'); break;
    case 'genre': V.renderGenre(route.param); $('#viewTitle').textContent = t('kGenre'); break;
    case 'playlist': await V.renderPlaylist(route.param); $('#viewTitle').textContent = t('kPlaylist'); break;
    default: location.hash = '#/library';
  }
  // A re-render caused by playing a track must not move the list under the
  // person's thumb: put the scroll back where it was and redraw the window.
  if (keepY > 0) {
    window.scrollTo({ top: keepY });
    V.viewState.vlist?.draw(true);
  } else {
    window.scrollTo({ top: 0 });
  }
  hydrateArt($('#view'));
  try { V.wireRailPeek($('#view')); } catch { /* a peeking card is cosmetic */ }
  await renderSidebarPlaylists();
}

async function renderSidebarPlaylists() {
  const host = $('#sidePlaylists');
  if (!host) return;
  const pls = await listPlaylists();
  host.innerHTML = pls.slice(0, 14).map((p) => `<button class="navitem" data-playlist="${esc(p.id)}">
    <svg class="ico"><use href="#i-queue"/></svg><span>${esc(p.name)}</span></button>`).join('');
}

// ---------- now playing ----------
// Tapping the lock screen card or the widget asks for the player itself, from a
// cold start or from a running app.
// The media session's next and previous arrive here: the page owns the list he started
// from, so it is the page that moves through it. The native side then gets the new
// track the same way it gets any other, and the notification follows.
window.__venxSkip = (dir) => {
  try {
    // the page may have advanced on its own a moment before the service asked
    const now = performance.now();
    if (now - window.__venxSkipAt < 1200) return;
    window.__venxSkipAt = now;
    if (dir > 0) next(); else prev();
  } catch { /* nothing playing: nothing to skip */ }
};
window.__venxSkipAt = 0;

window.__venxOpenPlayer = async () => {
  try {
    if (!player.current) {
      // The card in the shade and the widget ask for the player itself. If the app was
      // closed while the service kept playing, the track is in the session, not in a
      // saved queue - so ask the session before falling back to a saved queue.
      const { adoptSession, restoreQueue } = await import('./player.js');
      const adopted = await adoptSession();
      if (!adopted) {
        const { lib } = await import('./library.js');
        await restoreQueue(lib.byId);
      }
    }
  } catch { /* nothing to restore */ }
  if (player.current) openNP();
};

// The screen's parts, in the order they arrive.
const NP_PARTS = ['.np-head', '.np-titles', '.np-timeline', '.np-controls', '.np-row'];
// The close's cleanup runs 440 ms after the close starts. Reopening inside that window used
// to leave it scheduled: it fired over the fresh entrance, snapping the parts and cancelling
// the cover's flight. One timer, cleared by whoever takes the screen back.
let npCloseTimer = 0;

/** Stops whatever the last close or open was doing, so a new one starts clean. */
function cancelNpMotion() {
  clearTimeout(npCloseTimer);
  npCloseTimer = 0;
  NP_PARTS.forEach((sel) => document.querySelectorAll(sel).forEach((el) => el.getAnimations?.().forEach((a) => a.cancel())));
  $('#npArt')?.getAnimations?.().forEach((a) => a.cancel());
  const el = $('#np');
  if (el) el.style.transition = '';
}

function openNP() {
  if (!player.current) return;
  const np = $('#np');
  if (np.getAttribute('aria-hidden') === 'false') return;
  cancelNpMotion();
  np.setAttribute('aria-hidden', 'false');
  document.body.classList.add('no-scroll');
  // the screen can be opened long after the track event fired (from the card,
  // for instance), so it paints what is playing now rather than waiting.
  if (player.current) import('./views.js').then((m) => m.updateNowPlaying(player.current)).catch(() => {});
  // The screen is a place, not a page: it arrives in the order it is read - cover,
  // then the words, then the controls - instead of all at once. Each part fades and
  // rises a few pixels, so the eye is led rather than jumped at.
  const parts = NP_PARTS;
  if (!motionOff()) {
    parts.forEach((sel, i) => {
      const el = document.querySelector(sel);
      if (!el) return;
      el.animate(
        [{ opacity: 0, transform: 'translateY(10px)' }, { opacity: 1, transform: 'none' }],
        { duration: 340, delay: 90 + i * 55, easing: 'cubic-bezier(.16,1,.3,1)', fill: 'both' },
      );
    });
  }
  const from = $('#pbArt').getBoundingClientRect();
  const to = $('#npArt').getBoundingClientRect();
  if (from.width && to.width && !motionOff()) {
    const dx = (from.left + from.width / 2) - (to.left + to.width / 2);
    const dy = (from.top + from.height / 2) - (to.top + to.height / 2);
    const scale = from.width / to.width;
    $('#npArt').animate(
      [{ transform: `translate(${dx}px,${dy}px) scale(${scale})`, borderRadius: '9px', opacity: 0.9 },
       { transform: 'none', borderRadius: '18px', opacity: 1 }],
      { duration: 520, easing: 'cubic-bezier(.16,1,.3,1)' },
    );
  }
}
function closeNP() {
  const np = $('#np');
  if (np.getAttribute('aria-hidden') === 'true') return;
  document.body.classList.remove('no-scroll');
  // Going back is the same journey in reverse, in the same time it took to arrive: the
  // screen leaves at once and the parts follow it out in the reverse of the order they came
  // in, with the cover flying back to the bar it came from. Closing used to be a dismissal
  // with no motion when the bar could not be measured, which is what made the screen look
  // like it vanished instead of being put away.
  const duration = 440;
  const parts = ['.np-row', '.np-controls', '.np-timeline', '.np-titles', '.np-head'];
  const cleanup = () => {
    // Only the close that is still the close may clean up. A reopen inside the window
    // clears the timer, and this is the second guard for anything that slips past it.
    if (np.getAttribute('aria-hidden') !== 'true') return;
    cancelNpMotion();
  };
  if (motionOff()) {
    np.setAttribute('aria-hidden', 'true');
    cleanup();
    return;
  }
  const artFrom = $('#npArt')?.getBoundingClientRect();
  const artTo = $('#pbArt')?.getBoundingClientRect();
  const bar = $('#playerbar');
  const canFly = !!(artFrom && artFrom.width && artTo && artTo.width && bar && !bar.hidden);
  parts.forEach((sel, i) => {
    const el = document.querySelector(sel);
    if (!el) return;
    el.animate(
      [{ opacity: 1, transform: 'none' }, { opacity: 0, transform: 'translateY(10px)' }],
      { duration: 300, delay: i * 40, easing: 'cubic-bezier(.16,1,.3,1)', fill: 'both' },
    );
  });
  if (canFly) {
    const dx = (artTo.left + artTo.width / 2) - (artFrom.left + artFrom.width / 2);
    const dy = (artTo.top + artTo.height / 2) - (artFrom.top + artFrom.height / 2);
    const scale = artTo.width / artFrom.width;
    $('#npArt').animate(
      [{ transform: 'none', borderRadius: '18px' }, { transform: `translate(${dx}px,${dy}px) scale(${scale})`, borderRadius: '9px' }],
      { duration: 380, easing: 'cubic-bezier(.16,1,.3,1)', fill: 'forwards' },
    );
  }
  // The page itself leaves on the same clock the open used, whether or not there is a bar
  // to fly the cover back to.
  np.style.transition = `transform ${duration}ms var(--ease-out)`;
  np.setAttribute('aria-hidden', 'true');
  clearTimeout(npCloseTimer);
  npCloseTimer = setTimeout(cleanup, duration);
}

// ---------- import ----------
// New music fills in its own missing details. Every import goes through here so
// no path can forget: the tracks that were not there before are the ones
// looked up, once, and only their blank fields are written.
export async function withAutoFill(importFn) {
  const before = new Set(lib.tracks.map((x) => x.id));
  const result = await importFn();
  const fresh = lib.tracks.filter((x) => !before.has(x.id));
  if (fresh.length) scheduleAutoFill(fresh);
  return result;
}

let autoFillTimer = null;
let enterTimer = 0;
export function scheduleAutoFill(fresh, delay = 1500) {
  clearTimeout(autoFillTimer);
  autoFillTimer = setTimeout(() => runAutoFill(fresh), delay);
}

export async function runAutoFill(fresh) {
  const { autoFill } = await import('./meta.js');
  const res = await autoFill(fresh).catch(() => null);
  if (!res || !res.filled) return res || null;
  await render();
  const done = res.filled === 1 ? t('autoFillOne') : tf('autoFillDone', { n: res.filled });
  toastAction(done, t('undo'), async () => {
    const { undoTags } = await import('./library.js');
    const back = await undoTags();
    await render();
    toast(tf('tRestoredCount', { n: back }));
  });
  // covers for the same new tracks, only while the switch is on
  try {
    const job = await import('./coverjob.js');
    job.startCoverJob({ ids: fresh.map((x) => x.id) }).catch(() => {});
  } catch { /* the cover job is a bonus, not the fill */ }
  return res;
}

async function pickFolder() {
  if (native.available()) {
    toast(t('tScanning'));
    await withAutoFill(() => importNativeLibrary());
    await render();
    return;
  }
  if (window.showDirectoryPicker) {
    try {
      const handle = await window.showDirectoryPicker({ mode: 'read', id: 'venx-music' });
      toast(t('tReadingFolder'), 4000);
      const n = await withAutoFill(() => importDirectory(handle));
      await render();
      if (!n) toast(t('tNoAudioFolder'));
      return;
    } catch (err) {
      if (err?.name === 'AbortError') return;
      console.warn(err);
    }
  }
  $('#filePicker').click();
}

async function pickFiles() {
  if (window.showOpenFilePicker) {
    try {
      const handles = await window.showOpenFilePicker({ multiple: true, types: [{ description: 'Audio', accept: { 'audio/*': ['.mp3', '.m4a', '.flac', '.ogg', '.opus', '.wav', '.aac'] } }] });
      const files = await Promise.all(handles.map((h) => h.getFile()));
      await withAutoFill(() => importFiles(files, { label: t('pickedFiles') }));
      await render();
      return;
    } catch (err) {
      if (err?.name === 'AbortError') return;
    }
  }
  $('#filePicker').click();
}

function importMenu() {
  openSheet({
    title: t('addMusic'),
    body: `
      <button class="opt" data-im="folder"><svg class="ico"><use href="#i-folder-plus"/></svg>${t('chooseFolder')}<span style="margin-left:auto;color:var(--muted);font-size:11.5px">${t('staysConnected')}</span></button>
      <button class="opt" data-im="files"><svg class="ico"><use href="#i-upload"/></svg>${t('pickFiles')}</button>
      <button class="opt" data-im="playlist"><svg class="ico"><use href="#i-queue"/></svg>${t('importPlaylistFile')}</button>
      ${native.available() ? `<button class="opt" data-im="native"><svg class="ico"><use href="#i-phone"/></svg>${t('scanDevice')}</button>` : ''}`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        const b = e.target.closest('[data-im]');
        if (!b) return;
        closeSheet();
        const kind = b.dataset.im;
        if (kind === 'folder') pickFolder();
        if (kind === 'files') pickFiles();
        if (kind === 'native') { await importNativeLibrary(); await render(); backfillArt(); }
        if (kind === 'playlist') importPlaylistFile();
      });
    },
  });
}

function importPlaylistFile() {
  const input = document.createElement('input');
  input.type = 'file';
  input.accept = '.m3u,.m3u8,.pls,.xspf,text/plain';
  input.onchange = async () => {
    const file = input.files?.[0];
    if (!file) return;
    const text = await file.text();
    const { importPlaylistText } = await import('./playlists-import.js');
    const report = await importPlaylistText(text, file.name);
    showImportReport(report);
  };
  input.click();
}

function showImportReport(r) {
  openSheet({
    title: `Playlist: ${r.matched} of ${r.total} matched`,
    body: `<div style="padding:4px 14px 10px;color:var(--muted);font-size:13px;line-height:1.6">
        ${r.exact} exact · ${r.fuzzy} fuzzy · ${r.unmatched} not in your library</div>
      ${r.items.slice(0, 80).map((it) => `<div class="opt" style="cursor:default">
        <svg class="ico" style="color:${it.track ? 'var(--accent)' : 'var(--muted)'}"><use href="#${it.track ? 'i-check' : 'i-x'}"/></svg>
        <span style="flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${esc(it.label)}</span>
        <span style="font-size:11px;color:var(--muted)">${it.track ? it.how : 'missing'}</span></div>`).join('')}
      ${r.playlistId ? `<div style="padding:14px"><button class="btn btn-primary" style="width:100%" data-sheet-close>${esc(tf('savedAs', { name: r.name }))}</button></div>` : ''}`,
  });
  if (r.playlistId) renderSidebarPlaylists();
}

// ---------- events ----------
function wire() {
  // Press and hold a track to start selecting. A phone has no modifier key, so
  // this is the only natural way to begin a selection from the list.
  let lpTimer = null;
  let lastLongPressAt = 0;
  let lpRowId = '';
  document.addEventListener('pointerdown', (e) => {
    const row = e.target.closest('[data-track-id]');
    if (!row || V.viewState.selectMode) return;
    lpTimer = setTimeout(() => {
      lpTimer = null;
      lastLongPressAt = Date.now();
      lpRowId = row.dataset.trackId;
      V.viewState.selectMode = true;
      V.viewState.selected.clear();
      V.viewState.selected.add(row.dataset.trackId);
      V.renderSelectBar();
      try { navigator.vibrate?.(12); } catch { /* no vibration motor */ }
      render({ keepScroll: true });
    }, 450);
  }, { passive: true });
  const cancelLp = () => { if (lpTimer) { clearTimeout(lpTimer); lpTimer = null; } };
  document.addEventListener('pointerup', cancelLp, { passive: true });
  document.addEventListener('pointercancel', cancelLp, { passive: true });
  document.addEventListener('scroll', cancelLp, { passive: true, capture: true });

  document.addEventListener('click', async (e) => {
    const navBtn = e.target.closest('[data-nav]');
    if (navBtn) {
      const tab = navBtn.dataset.nav;
      const route = parseHash();
      // Tapping the tab you are already in returns to that tab's home; tapping
      // another tab switches without resetting where you were in it.
      if (tabIn(route, tab)) {
        // second tap on the tab you are in: back to that tab's home
        if (!atTabRoot(route, tab)) { location.hash = tabRoot(tab); return; }
        return;
      }
      // switching tabs puts you back where you left that tab
      location.hash = lastInTab(tab) || tabRoot(tab);
      return;
    }
    const plBtn = e.target.closest('[data-playlist]');
    if (plBtn) { location.hash = `#/playlist/${encodeURIComponent(plBtn.dataset.playlist)}`; return; }
    // the arrow does exactly what the system back does: pop one level inside
    // this tab, never jump to whichever tab was open before
    if (e.target.closest('#backBtn')) { if (!window.__venxBack?.()) location.hash = '#/library'; return; }
    if (e.target.closest('[data-sheet-close]')) { closeSheet(); return; }
    if (e.target.closest('#sheetHost .sheet-scrim')) { closeSheet(); return; }

    const seg = e.target.closest('[data-seg]');
    if (seg) { await setSettings({ view: seg.dataset.seg }); await paintTopbar(state.route); V.renderLibrary(); return; }

    // In select mode a whole album, artist or folder is one tap: the point of
    // selecting across containers is that the container itself is selectable.
    const pickGroup = async (el, kind) => {
      const ids = el.dataset.groupIds ? el.dataset.groupIds.split(',') : [];
      if (!ids.length) return false;
      const sel = V.viewState.selected;
      const allIn = ids.every((id) => sel.has(id));
      for (const id of ids) { if (allIn) sel.delete(id); else sel.add(id); }
      V.renderSelectBar();
      await render({ keepScroll: true });
      return true;
    };

    const album = e.target.closest('[data-album-key]');
    if (album) {
      if (V.viewState.selectMode && await pickGroup(album, 'album')) return;
      location.hash = `#/album/${encodeURIComponent(album.dataset.albumKey)}`; return;
    }
    const artist = e.target.closest('[data-artist-key]');
    if (artist) {
      if (V.viewState.selectMode && await pickGroup(artist, 'artist')) return;
      location.hash = `#/artist/${encodeURIComponent(artist.dataset.artistKey)}`; return;
    }
    const folder = e.target.closest('[data-folder-key]');
    if (folder) {
      if (V.viewState.selectMode && await pickGroup(folder, 'folder')) return;
      location.hash = `#/folder/${encodeURIComponent(folder.dataset.folderKey)}`; return;
    }
    const genre = e.target.closest('[data-genre-key]');
    if (genre) { location.hash = `#/genre/${encodeURIComponent(genre.dataset.genreKey)}`; return; }
    // Settings is long enough to need a way in: the chips jump to a section.
    const goto = e.target.closest('[data-goto]');
    if (goto) {
      const el = document.getElementById(goto.dataset.goto);
      if (el) {
        const y = el.getBoundingClientRect().top + window.scrollY - 56;
        window.scrollTo({ top: Math.max(0, y), behavior: motionOff() ? 'auto' : 'smooth' });
      }
      return;
    }

    const themeTile = e.target.closest('[data-theme-set]');
    if (themeTile) { await setSettings({ theme: themeTile.dataset.themeSet }); await applyTheme(); V.renderSettings(); return; }

    const filterEl = e.target.closest('[data-filter]');
    if (filterEl) {
      await setSettings({ filter: filterEl.dataset.filter });
      await render();
      return;
    }

    const mixEl = e.target.closest('[data-mix]');
    if (mixEl) {
      const { mixes } = await import('./library.js');
      const mix = mixes().find((m) => m.id === mixEl.dataset.mix);
      if (mix?.tracks.length) {
        await setQueue(mix.tracks, 0, mix.title);
        haptic();
      }
      return;
    }

    const plEl = e.target.closest('[data-playlist-id]');
    if (plEl) { location.hash = `#/playlist/${plEl.dataset.playlistId}`; return; }

    const trackEl = e.target.closest('[data-track-id]');
    // the click that ends the long press belongs to the press, not a tap
    if (trackEl && lpRowId === trackEl.dataset.trackId && Date.now() - lastLongPressAt < 400) { lpRowId = ''; return; }
    if (trackEl && V.viewState.selectMode) {
      const id = trackEl.dataset.trackId;
      const sel = V.viewState.selected;
      if (sel.has(id)) sel.delete(id); else sel.add(id);
      V.renderSelectBar();
      const row = trackEl;
      row.querySelector('.pick')?.classList.toggle('is-on', sel.has(id));
      return;
    }
    if (trackEl) {
      // a control inside the row is that control's click, not a tap on the song
      const innerAct = e.target.closest('[data-act]');
      if (innerAct) { await handleAction(innerAct.dataset.act, innerAct); return; }
      const id = trackEl.dataset.trackId;
      const track = lib.byId.get(id);
      if (!track) return;
      const list = V.viewState.list.length ? V.viewState.list : lib.tracks;
      const ctx = V.viewState.context;
      const idx = list.findIndex((t) => t.id === id);
      // stamped here, at the tap, before anything is awaited: this is the number the
      // Device check reports as finger-to-sound
      player._pressAt = performance.now();
      // The bridge needs a timestamp on the same clock the phone reads, and performance.now()
      // is milliseconds since this page loaded: the plugin subtracted it from the wall clock
      // and reported the age of the epoch as the time to start. Two clocks, one tap.
      player._pressEpoch = Date.now();
      try {
        await setQueue(list, idx < 0 ? 0 : idx, ctx);
      } catch (err) {
        reportFailure(t('playWord'), err);
        return;
      }
      haptic();
      return;
    }

    const recapOpen = e.target.closest('[data-recap],[data-recap-live]');
    if (recapOpen) { location.hash = recapOpen.dataset.recap ? `#/recap/${recapOpen.dataset.recap}` : '#/recap'; return; }
    const act = e.target.closest('[data-act]');
    if (act) {
      // one action failing must not look like a dead button: the label he tapped
      // becomes the subject of the message
      try {
        await handleAction(act.dataset.act, act);
      } catch (err) {
        const label = (act.getAttribute('aria-label') || act.textContent || '').trim().replace(/\s+/g, ' ');
        reportFailure(label || act.dataset.act, err);
      }
      return;
    }

    // The two now-playing layouts are a preference like any other: the tile has
    // to save it, repaint the player with it, and show which one is chosen.
    const layoutTile = e.target.closest('[data-layout-set]');
    if (layoutTile) {
      const next = layoutTile.dataset.layoutSet === 'console' ? 'console' : 'cover';
      await setSettings({ layout: next });
      await applyTheme();
      document.querySelectorAll('[data-layout-set]').forEach((tile) => {
        tile.classList.toggle('is-on', tile.dataset.layoutSet === next);
      });
      haptic();
      return;
    }

    const selAct = e.target.closest('[data-select-act]');
    if (selAct) {
      const what = selAct.dataset.selectAct;
      if (what === 'cancel') { V.viewState.selectMode = false; V.viewState.selected.clear(); V.renderSelectBar(); await render({ keepScroll: true }); }
      else if (what === 'all') { V.viewState.selected = new Set(V.viewState.list.map((x) => x.id)); V.renderSelectBar(); await render({ keepScroll: true }); }
      else if (what === 'edit') { V.openBulkEditSheet(); }
      else if (what === 'queue') {
        const ids = new Set(V.viewState.selected);
        const tracks = V.viewState.list.filter((x) => ids.has(x.id));
        const { addToQueue } = await import('./player.js');
        const n = await addToQueue(tracks);
        toast(tf('tAddedToQueue', { n }));
        V.viewState.selectMode = false; V.viewState.selected.clear(); V.renderSelectBar();
        await render({ keepScroll: true });
      } else if (what === 'playlist') {
        V.openAddToPlaylist([...V.viewState.selected]);
      } else if (what === 'tags') {
        V.openFillTagsSheet([...V.viewState.selected]);
      } else if (what === 'delete') {
        const ids = [...V.viewState.selected];
        const yes = await V.confirmSheet(t('tRemoveTracks'), tf('tRemoveTracksAsk', { n: ids.length }));
        if (yes) {
          const { removeTracks, restoreTracks } = await import('./library.js');
          const removed = await removeTracks(ids);
          V.viewState.selectMode = false; V.viewState.selected.clear(); V.renderSelectBar();
          await render();
          toastAction(tf('tRemovedCount', { n: removed.length }), t('undo'), async () => {
            const n = await restoreTracks(removed);
            await render();
            toast(tf('tRestoredCount', { n }));
          });
        }
      }
      return;
    }

    // catalog search and preview
    const catPlay = e.target.closest('[data-cat-play]');
    if (catPlay) {
      const { playPreview, stopPreview, previewing } = await import('./catalog.js');
      const id = catPlay.dataset.catPlay;
      const item = (V.viewState.catalogResults || []).find((r) => r.id === id);
      if (previewing() === id) { stopPreview(); } else if (item) {
        const res = await playPreview(item);
        // A whole-file preview can fail where a clip could not: the source has to be
        // reachable and the file has to be there. Said, not swallowed.
        if (res && res.ok === false) toast(t('previewFailed'), 4000);
      }
      V.renderCatalogRows();
      return;
    }
    const catFilter = e.target.closest('[data-cat-filter]');
    if (catFilter) {
      V.viewState.catalogFilter = catFilter.dataset.catFilter === 'full' ? 'full' : 'all';
      V.renderCatalogRows();
      return;
    }
    if (e.target.closest('#catGo')) { V.runCatalogSearch($('#catInput')?.value || ''); return; }
    const dl = e.target.closest('[data-dl]');
    if (dl) {
      const label = dl.textContent;
      dl.textContent = '…';
      const { downloadUrlFor } = await import('./catalog.js');
      const item = (V.viewState.catalogResults || []).find((r) => r.id === dl.dataset.dl);
      const url = await downloadUrlFor(item);
      if (!url) { toast(t('archiveNone'), 4000); dl.textContent = label; return; }
      const ext = /\.[a-z0-9]{2,4}(?:$|\?)/i.exec(url);
      const safe = `${item.artist ? item.artist + ' - ' : ''}${item.title || 'download'}`.replace(/[\\/:*?"<>|]+/g, ' ').trim().slice(0, 90);
      // what the library held before the download, so the new track is found by
      // being new rather than by guessing at its title
      const hadIds = new Set(lib.tracks.map((x) => x.id));
      // Where a downloaded song ends up is part of the promise: the phone files
      // it with the rest of his music and the app says so.
      if (native.available()) {
        // He picks the folder, and the file is written into it: a download is
        // what makes a folder he made in the app hold something real.
        const { downloadTarget, setDownloadTarget, createFolder, listFolders, folders } = await import('./library.js');
        const chosen = await V.openDownloadTarget(await downloadTarget());
        if (!chosen) { dl.textContent = label; return; }
        const known = (await listFolders()).some((f) => String(f.name).toLowerCase() === chosen.toLowerCase())
          || folders().some((f) => String(f.name).toLowerCase() === chosen.toLowerCase());
        if (!known) { try { await createFolder(chosen); } catch { /* the write below still tries */ } }
        await setDownloadTarget(chosen);
        const res = await native.downloadUrl(url, safe + (ext ? ext[0].toLowerCase() : '.mp3'), chosen);
        dl.textContent = label;
        if (res?.ok && res.saved) {
          toast(tf('downloadedTo', { where: `Music/${res.folder || chosen}` }), 5000);
          await import('./library.js').then((m) => m.importNativeLibrary()).catch(() => {});
          await loadLibrary();
          await render();
        } else if (res?.ok) {
          toast(t('archiveSavedPrivate'), 6000);
        } else if (res?.reason === 'no-space') {
          toast(t('noSpaceForDownload'), 6000);
        } else {
          toast(t('tLinkFail')(res?.reason || 'error'), 5000);
        }
        return;
      }
      const { addFromUrl } = await import('./library.js');
      const res = await addFromUrl(url);
      dl.textContent = label;
      if (res.ok) {
        toast(t('tLinkDone')(res.added));
        await loadLibrary();
        await render();
        const added = lib.tracks.find((x) => !hadIds.has(x.id));
        if (added) V.openAddToPlaylist([added.id]);
      } else toast(t('tLinkFail')(res.error || 'error'), 5000);
      return;
    }
    if (e.target.closest('#linkGo')) {
      const input = $('#linkInput');
      const url = input?.value || '';
      const lib2 = await import('./library.js');
      // A Drive link is a different animal: it redirects and it can be private.
      if (lib2.driveFileId(url)) {
        toast(t('driveFetching'), 4000);
        const res = await lib2.addFromDriveLink(url);
        if (res.ok) { toast(t('tLinkDone')(res.added)); await loadLibrary(); await render(); }
        else if (res.reason === 'not-shared') toast(t('driveNotShared'), 7000);
        else if (res.reason === 'no-space') toast(t('noSpaceForDownload'), 6000);
        else toast(t('tLinkFail')(res.reason || 'error'), 6000);
        return;
      }
      toast(t('linkAdd') + '…', 2500);
      const res = await lib2.addFromUrl(url);
      if (res.ok) { toast(t('tLinkDone')(res.added)); await loadLibrary(); await render(); }
      else toast(res.error === 'not audio' ? t('tLinkBad') : t('tLinkFail')(res.error || 'error'), 5000);
      return;
    }
    const catTry = e.target.closest('[data-cat-try]');
    if (catTry) {
      const input = document.getElementById('searchInput');
      if (input) { input.value = catTry.dataset.catTry; input.dispatchEvent(new Event('input', { bubbles: true })); }
      return;
    }
    if (e.target.closest('[data-act="open-catalog"]')) { location.hash = '#/catalog'; return; }

    // seek targets that are not inside the player
    if (e.target.closest('#pbMain')) openNP();
  });

  // keyboard
  document.addEventListener('keydown', async (e) => {
    if (e.target.matches('input,textarea')) return;
    if (e.code === 'Space') { e.preventDefault(); toggle(); }
    else if (e.code === 'ArrowRight' && e.shiftKey) { next(); }
    else if (e.code === 'ArrowLeft' && e.shiftKey) { prev(); }
    else if (e.code === 'Escape') { if (isSheetOpen()) closeSheet(); else closeNP(); }
    else if (e.code === 'KeyF' && (e.metaKey || e.ctrlKey)) { e.preventDefault(); location.hash = '#/search'; }
    else if (e.code === 'Slash' && !e.metaKey) { e.preventDefault(); location.hash = '#/search'; setTimeout(() => $('#searchInput')?.focus(), 120); }
  });

  document.addEventListener('click', (e) => {
    if (e.target.closest('#npLyrics [data-lyr="open"]')) openLyricsSheet();
  });
  $('#npClose').addEventListener('click', closeNP);
  $('#pbMain').addEventListener('click', openNP);
  $('#npMore').addEventListener('click', () => V.openNpMoreSheet());
  $('#lyrClose').addEventListener('click', closeLyricsPage);
  $('#lyrFind').addEventListener('click', () => { closeLyricsPage(); openLyricsSheet(); });
  $('#npArt').addEventListener('click', () => openLyricsPage());
  $('#pbQueue').addEventListener('click', V.openQueue);
  $('#npQueue').addEventListener('click', V.openQueue);
  $('#npLyricsBtn').addEventListener('click', () => openLyricsPage());
  $('#npPlay').addEventListener('click', toggle);
  $('#pbPlay').addEventListener('click', (e) => { e.stopPropagation(); toggle(); });
  $('#npNext').addEventListener('click', () => next());
  $('#pbNext').addEventListener('click', (e) => { e.stopPropagation(); next(); });
  // the line in the bar is a control now, and its ends are measured from the title and
  // the next button rather than hard-coded
  V.initPbSeek();
  V.watchPbProgress();
  V.positionPbProgress();
  window.addEventListener('resize', () => V.positionPbProgress());
  window.addEventListener('orientationchange', () => setTimeout(() => V.positionPbProgress(), 250));
  $('#npPrev').addEventListener('click', () => prev());
  $('#pbPrev').addEventListener('click', (e) => { e.stopPropagation(); prev(); });
  $('#npShuffle').addEventListener('click', toggleShuffle);
  $('#pbShuffle').addEventListener('click', toggleShuffle);
  $('#npRepeat').addEventListener('click', cycleRepeat);
  $('#pbRepeat').addEventListener('click', cycleRepeat);
  $('#npLike')?.addEventListener('click', async () => { if (player.current) { await toggleFavourite(player.current.id); V.syncButtons(); V.renderPlayerBar(); } });
  $('#pbLike').addEventListener('click', async () => { if (player.current) { await toggleFavourite(player.current.id); V.syncButtons(); V.renderPlayerBar(); } });

  // seek bars
  const wireSeek = (el, factor = 1) => {
    if (!el) return;
    const start = () => { el.dataset.dragging = '1'; };
    const end = () => { seekFraction(Number(el.value) / 1000); delete el.dataset.dragging; };
    el.addEventListener('pointerdown', start);
    el.addEventListener('input', () => {
      el.style.setProperty('--p', `${Number(el.value) / 10}%`);
      const d = player.current?.duration || 0;
      if (d) $('#npCur').textContent = fmtTime((Number(el.value) / 1000) * d);
    });
    el.addEventListener('change', end);
    el.addEventListener('pointerup', end);
    void factor;
  };
  wireSeek($('#npSeek'));
  wireSeek($('#pbSeek'));

  // volume
  const volHandler = (el) => {
    if (!el) return;
    el.addEventListener('input', () => {
      const v = Number(el.value) / 100;
      setVolume(v, { persist: true });
      el.style.setProperty('--p', `${el.value}%`);
    });
  };
  volHandler($('#pbVol'));

  $('#filePicker').addEventListener('change', async (e) => {
    if (!e.target.files?.length) return;
    toast(t('tReadingFiles'), 4000);
    await withAutoFill(() => importFiles(e.target.files, { label: t('pickedFiles') }));
    await render();
    e.target.value = '';
  });

  // drag and drop
  let dragDepth = 0;
  window.addEventListener('dragenter', (e) => {
    if (!e.dataTransfer?.types?.includes('Files')) return;
    dragDepth++; $('#dropHint').classList.add('is-on');
  });
  window.addEventListener('dragleave', () => { dragDepth = Math.max(0, dragDepth - 1); if (!dragDepth) $('#dropHint').classList.remove('is-on'); });
  window.addEventListener('dragover', (e) => e.preventDefault());
  window.addEventListener('drop', async (e) => {
    e.preventDefault(); dragDepth = 0; $('#dropHint').classList.remove('is-on');
    const items = Array.from(e.dataTransfer.items || []);
    const files = Array.from(e.dataTransfer.files || []);
    if (items.length && items[0].webkitGetAsEntry) {
      const entries = items.map((i) => i.webkitGetAsEntry()).filter(Boolean);
      const dirs = entries.filter((en) => en.isDirectory);
      if (dirs.length) {
        // walk the dropped tree
        const out = [];
        const walk = (entry, prefix) => new Promise((res) => {
          if (entry.isFile) entry.file((f) => { out.push({ file: f, relPath: prefix + f.name }); res(); });
          else {
            const reader = entry.createReader();
            const readBatch = () => reader.readEntries(async (batch) => {
              if (!batch.length) return res();
              for (const b of batch) await walk(b, `${prefix}${entry.name}/`);
              readBatch();
            });
            readBatch();
          }
        });
        for (const d of dirs) await walk(d, '');
        const audio = out.filter((o) => /\.(mp3|m4a|flac|ogg|opus|wav|aac|wma)$/i.test(o.file.name));
        if (audio.length) {
          const { importFiles: imp } = await import('./library.js');
          await imp(audio.map((a) => a.file), { label: dirs[0].name || t('droppedFolder') });
          await render();
        }
        return;
      }
    }
    if (files.length) { await withAutoFill(() => importFiles(files, { label: t('droppedFiles') })); await render(); }
  });

  // nothing drifts while the app is in the background
  const setAway = () => { document.documentElement.dataset.away = document.hidden ? 'true' : 'false'; };
  document.addEventListener('visibilitychange', setAway);
  setAway();

  // scroll state for the frosted topbar
  window.addEventListener('scroll', () => {
    document.body.dataset.scrolled = String(window.scrollY > 12);
  }, { passive: true });

  window.addEventListener('hashchange', render);
}

async function handleAction(act, el) {
  switch (act) {
    case 'import-folder': pickFolder(); break;
    case 'import-files': pickFiles(); break;
    case 'cleanup': V.openCleanupSheet(); break;
    case 'clear-history': {
      const yes = await V.confirmSheet(t('clearHistory'), t('clearHistoryAsk'));
      if (!yes) break;
      const { clearListeningHistory } = await import('./library.js');
      const n = await clearListeningHistory();
      await render();
      toast(tf('clearHistoryDone', { n }));
      break;
    }
    case 'recap-copy': {
      const card = document.querySelector('.recap-card');
      const text = (card?.innerText || '').replace(/\n{2,}/g, '\n').trim();
      try { await navigator.clipboard.writeText(text); toast(t('recapCopied')); }
      catch (err) { reportProblem(t('copyFailed'), err); }
      break;
    }
    case 'eq-sheet': V.openEqualizerSheet(); break;
    case 'import-menu': importMenu(); break;
    case 'sort-sheet': V.openSortSheet(); break;
    case 'play-list': {
      const list = V.viewState.list || [];
      // a play button that does nothing is worse than one that says why, so
      // both the empty case and a failure are spoken instead of swallowed
      if (!list.length) { toast(t('playNothingHere'), 3200); break; }
      try {
        await setQueue(list, 0, V.viewState.context);
      } catch (err) {
        reportFailure(t('playWord'), err);
      }
      break;
    }
    case 'shuffle-list': {
      const list = V.viewState.list.slice().sort(() => Math.random() - 0.5);
      if (list.length) { if (!player.shuffle) await toggleShuffle(); await setQueue(list, 0, V.viewState.context); }
      break;
    }
    case 'missing-rescan': {
      // From the row itself: say why it is still here, and offer the check.
      const { toastAction } = await import('./ui.js');
      toastAction(t('missingRowBody'), t('missingRowAsk'), async () => {
        const { refreshLibrary } = await import('./library.js');
        const res = await refreshLibrary();
        await render();
        toast(res.missing ? t('refreshMissing')(res.missing) : t('refreshAdded')(res.added || 0), 4000);
      }, 9000);
      break;
    }
    case 'track-menu': {
      const id = el.dataset.id;
      const t = lib.byId.get(id);
      if (t) V.openTrackMenu(t);
      break;
    }
    case 'set-accent': {
      const pick = el.dataset.accentSet;
      await setSettings({ accent: pick, accentFromArt: pick === 'art' });
      await applyTheme();
      V.renderSettings();
      break;
    }
    case 'toggle-select': {
      V.viewState.selectMode = !V.viewState.selectMode;
      V.viewState.selected.clear();
      await render({ keepScroll: true });
      V.renderSelectBar();
      break;
    }
    case 'set-lang': {
      await setLang(el.dataset.lang);
      // the notification, the widget labels and the permission prompts follow the
      // app, not the phone
      try { native.setAppLocale?.(el.dataset.lang); } catch { /* no native side */ }


      applyStatic();
      await render();
      break;
    }
    case 'merge-artist': {
      const el = document.querySelector('[data-act="merge-artist"]');
      await V.openMergeArtistSheet(el?.dataset.name || '');
      break;
    }
    case 'wifi-transfer': { await V.openWifiSheet(); break; }
    case 'autoplay': { await V.openAutoPlaySheet(); break; }
    case 'duplicates': { await V.openDuplicatesSheet(); break; }
    case 'backups': { await V.openBackupsSheet(); break; }
    case 'backup': {
      const { exportLibrary } = await import('./library.js');
      const data = await exportLibrary();
      const text = JSON.stringify(data, null, 2);
      const name = `venx-backup-${new Date().toISOString().slice(0, 10)}.json`;
      // On the phone the file goes through the share sheet: the WebView download
      // path fails silently, and a backup he believes in but does not have is
      // worse than no backup at all.
      const shared = native.available()
        ? await native.shareFile({ name, data: text, mime: 'application/json', title: t('backup') })
        : { ok: false };
      if (!shared.ok) {
        const blob = new Blob([text], { type: 'application/json' });
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = name;
        document.body.appendChild(a); a.click(); a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 4000);
      }
      toast(t('backupPortable'), 4500);
      break;
    }
    case 'restore': {
      const input = document.createElement('input');
      input.type = 'file';
      input.accept = 'application/json,.json';
      input.addEventListener('change', async () => {
        const file = input.files?.[0];
        if (!file) return;
        try {
          const { MAX_BACKUP_BYTES } = await import('./backup.js');
          if (file.size > MAX_BACKUP_BYTES) { toast(t('restoreTooLarge'), 4000); return; }
          const { prepareLibraryRestore, applyLibraryRestore } = await import('./library.js');
          const plan = await prepareLibraryRestore(JSON.parse(await file.text()));
          if (!plan) { toast(t('restoreBad'), 4000); return; }
          const summary = plan.guidance === 'addFolderFirst'
            ? tf('restoreNoMatch', { wanted: plan.wanted })
            : tf('restorePreview', { tracks:plan.tracks.length, playlists:plan.playlists.length, missing:plan.missing });
          const yes = await new Promise((resolve) => openSheet({
            title: t('restore'),
            body: `<div class="bulk-edit"><p>${esc(summary)}</p><button class="btn btn-primary" id="restoreYes">${esc(t('restore'))}</button></div>`,
            onMount: (host) => host.querySelector('#restoreYes')?.addEventListener('click', () => { resolve(true); closeSheet(); }),
            onClose: () => resolve(false),
          }));
          if (!yes) return;
          const result = await applyLibraryRestore(plan);
          await initLang();
  try { native.setAppLocale?.(lang()); } catch { /* no native side */ }
          applyStatic();
          await applyTheme();
          await render();
          const check = result.check || {};
          if (!result.applied && plan.guidance === 'addFolderFirst') toast(t('restoreAppliedNoTracks'), 6000);
          else if (check.verdict === 'match') toast(tf('restoreChecked', { matched: check.matched }), 5000);
          else if (check.verdict === 'partial') toast(tf('restorePartial', { matched: check.matched, bad: check.mismatchedCount }), 6000);
          else toast(tf('restoreSummary', { tracks:result.applied, playlists:result.playlists }), 4500);
        } catch { toast(t('restoreFailed'), 4000); }
      });
      input.click();
      break;
    }
    // the loudness switch has one handler, further down: two cases with the same
    // label meant the first one won and only flipped a setting, while the code that
    // tells the loudness engine and re-measures the current track never ran
    case 'analyse-audio': {
      if (!native.available()) { toast(t('analyseUnavailable')); break; }
      const job = await import('./loudjob.js');
      if (job.isRunning()) { job.pauseJob(); toast(t('analysePaused')); await render(); break; }
      const pending = lib.tracks.filter((x) => typeof x.loudDb !== 'number').length;
      if (!pending) { toast(t('analyseNone')); break; }
      toast(t('analyseStart')(pending), 4000);
      if (player.playing) toast(t('analyseWaiting'), 6000);
      job.startJob().then(async (r) => {
        const st = r.state || {};
        toast(t('analyseFinished')(st.done || 0, st.failed || 0), 6000);
        await render();
      }).catch(() => {});
      break;
    }
    case 'fill-tags': { await V.openFillTagsSheet(); break; }
    case 'undo-tags': {
      const { undoTags } = await import('./library.js');
      const n = await undoTags();
      toast(t('undoTagsDone')(n), 4000);
      await render();
      break;
    }
    case 'refresh-library': {
      toast(t('refreshLib'), 2000);
      const { refreshLibrary } = await import('./library.js');
      const res = await refreshLibrary();
      await render();
      toast(res.added ? t('refreshAdded')(res.added) : t('refreshAdded')(0), 4000);
      if (res.missing) toast(t('refreshMissing')(res.missing), 5000);
      // Counts only: a refresh diagnostic names no file.
      import('./diag.js').then((d) => d.log('refresh', {
        added: res.added || 0, missing: res.missing || 0, restored: res.restored || 0,
      })).catch(() => {});
      break;
    }
    case 'fetch-covers': {
      const job = await import('./coverjob.js');
      if (job.coverJobRunning()) { job.pauseCoverJob(); toast(t('coverJobPaused')); await render(); break; }
      const missing = lib.tracks.filter((x) => !x.artId).length;
      if (!missing) { toast(t('coverJobNone')); break; }
      job.startCoverJob().then(async (r) => {
        if (r && r.error === 'lookups off') { toast(t('lookupOff'), 4000); return; }
        const st = r.state || {};
        toast(t('coverJobDone')(st.found || 0, st.failed || 0), 6000);
        await render();
      }).catch(() => {});
      break;
    }
    case 'clear-covers': {
      const { clearLookupCovers } = await import('./library.js');
      const n = await clearLookupCovers();
      await render();
      toast(t('tCoversCleared')(n));
      break;
    }
    case 'toggle-lookups': {
      const s = await getSettings();
      const on = s.onlineLookups !== false;
      await setSettings({ onlineLookups: !on });
      toast(on ? t('lookupsOff') : t('lookupsOn'));
      await render();
      break;
    }
    case 'toggle-calls': {
      const s = await getSettings();
      await setSettings({ hideCalls: s.hideCalls === false });
      await render();
      break;
    }
    case 'toggle-motion': {
      const s = await getSettings();
      await setSettings({ npMotion: s.npMotion === false });
      await applyTheme();
      V.renderSettings();
      break;
    }
    case 'seek-chooser': seekUI.openChooser(); break;
    case 'speed-sheet': V.openSpeedSheet(); break;
    case 'crossfade-sheet': { await V.openCrossfadeSheet(); break; }
    case 'sleep-sheet': V.openSleepSheet(); break;
    case 'forget-source': {
      const id = el.dataset.id;
      openSheet({
        title: t('removeSourceTitle'),
        body: `<div style="padding:2px 16px 14px;color:var(--muted);font-size:13px;line-height:1.6">${t('removeSourceBody')}</div>
          <button class="opt" data-confirm="1" style="color:#e0674f"><svg class="ico" style="color:inherit"><use href="#i-trash"/></svg>${t('remove')}</button>`,
        onMount: (body) => body.addEventListener('click', async (e) => {
          if (!e.target.closest('[data-confirm]')) return;
          await forgetSource(id); closeSheet(); await render(); toast(t('tSourceRemoved'));
        }),
      });
      break;
    }
    case 'clear-library': {
      openSheet({
        title: t('clearLibraryTitle'),
        body: `<div style="padding:2px 16px 14px;color:var(--muted);font-size:13px;line-height:1.6">${t('clearLibraryBody')}</div>
          <button class="opt" data-confirm="1" style="color:#e0674f"><svg class="ico" style="color:inherit"><use href="#i-trash"/></svg>${t('clearEverything')}</button>`,
        onMount: (body) => body.addEventListener('click', async (e) => {
          if (!e.target.closest('[data-confirm]')) return;
          await clearLibrary(); closeSheet(); await render(); toast(t('tLibraryCleared'));
        }),
      });
      break;
    }
    case 'queue-list': {
      const list = V.viewState.list || [];
      if (!list.length) { toast(t('nothingToAdd'), 3200); break; }
      const { addToQueue } = await import('./player.js');
      const n = await addToQueue(list);
      toastAction(tf('tAddedToQueue', { n }), t('sheetAddPlaylist'), () => V.openAddToPlaylist(list.map((x) => x.id)));
      break;
    }
    case 'queue-add': {
      const id = el.dataset.id;
      const { lib } = await import('./library.js');
      const track = lib.byId.get(id);
      if (!track) { toast(t('trackGone'), 3600); break; }
      const { addToQueue } = await import('./player.js');
      await addToQueue([track]);
      toastAction(t('tAddedOneToQueue'), t('sheetAddPlaylist'), () => V.openAddToPlaylist([id]));
      break;
    }
    case 'new-smart': { await V.openSmartSheet(); break; }
    case 'lookup-info': { await V.openLookupSheet(); break; }
    case 'update-check': { const u = await import('./updates-ui.js'); await u.openUpdateSheet(); break; }
    case 'toggle-normalise': {
      const { normaliseEnabled, setNormalise, normaliseTrack } = await import('./loudness.js');
      const on = await normaliseEnabled();
      await setNormalise(!on);
      await render();
      toast(!on ? t('normaliseOn') : t('normaliseOff'));
      if (!on && player.current) normaliseTrack(player.current).catch(() => {});
      break;
    }
    case 'new-folder': {
      const name = await V.askName(t('newFolder'), '', t('folderName'));
      if (!name) break;
      const { createFolder } = await import('./library.js');
      const f = await createFolder(name.trim());
      await render();
      if (f) toast(f.dir?.onDisk ? tf('tFolderCreated', { where: `Music/${f.name}` }) : tf('tFolderPending', { where: `Music/${f.name}` }), 5000);
      break;
    }
    case 'folder-info': {
      const { listFolders } = await import('./library.js');
      const f = (await listFolders()).find((x) => x.id === el.dataset.id);
      if (!f) { toast(t('folderGone'), 3600); break; }
      openSheet({
        title: f.name,
        body: `<div class="name-sheet"><p class="confirm-msg" dir="auto">Music/${esc(f.name)}</p>
          <p>${t('folderEmptyHint')}</p></div>`,
      });
      break;
    }
    case 'new-playlist': {
      const name = await V.askName(t('newPlaylist'), '', t('playlistName'));
      if (name) {
        const p = await createPlaylist(name);
        renderSidebarPlaylists();
        toast(t('tPlaylistCreated'));
        location.hash = `#/playlist/${p.id}`;
      }
      break;
    }
    case 'album-menu': {
      const key = state.route.param;
      const { albums } = await import('./library.js');
      const a = albums().find((x) => x.key === key);
      if (a) V.openAlbumMenu(a);
      break;
    }
    case 'playlist-menu': {
      const pls = await listPlaylists();
      const p = pls.find((x) => x.id === el.dataset.id);
      if (p) V.openPlaylistMenu(p);
      break;
    }
    case 'import-native': {
      const n = await withAutoFill(() => importNativeLibrary());
      await render();
      if (!n) toast(t('tNothingImported'), 3200);
      break;
    }
    case 'crash-log': {
      const log = await native.crashLog();
      openSheet({
        title: t('lastCrash'),
        body: log
          ? `<pre class="diag">${esc(log)}</pre>
             <div style="padding:0 14px 14px"><button class="btn btn-ghost" data-clear-crash style="width:100%;height:44px">${t('clearLog')}</button></div>`
          : `<div class="empty"><p>${t('noCrashRecorded')}</p></div>`,
        onMount: (host) => host.addEventListener('click', async (e) => {
          if (!e.target.closest('[data-clear-crash]')) return;
          await native.clearCrashLog();
          closeSheet();
          toast(t('tCrashCleared'));
        }),
      });
      break;
    }
    case 'diagnostics': {
      const d = await native.diagnostics();
      const { diagLines } = await import('./diag-lines.js');
      const diag = await import('./diag.js');
      const sum = { ...diag.summary(), library: lib.tracks.length };
      const withCover = lib.tracks.filter((t) => t.artId).length;
      const health = {
        tracks: lib.tracks.length,
        albums: new Set(lib.tracks.map((t) => t.albumKey)).size,
        withCover,
        withoutCover: lib.tracks.length - withCover,
        sources: lib.sources.map((x) => `${x.kind}:${x.name}`),
      };
      // Every line below comes from the same translation table as the rest of
      // the app. These were written inline once and stayed Arabic in an English
      // app, so they now live in diag-lines.js and go through t().
      const lines = await diagLines(d, sum);
      openSheet({
        title: t('deviceCheck'),
        body: `<div class="diag-lines">
            ${lines.map((l) => `<p>${esc(l)}</p>`).join('')}
          </div>
          <pre class="diag">${esc(JSON.stringify({ ...d, library: health, checks: sum, lastPlaybackError: player.lastError || null }, null, 2))}</pre>
          <div style="padding:0 16px 14px;color:var(--muted);font-size:12px;line-height:1.5">
          ${esc(t('diagHelp'))}</div>`,
      });
      break;
    }
    default: break;
  }
}

// ---------- the app checks itself ----------
// Runs on launch and on every return to the foreground, and writes what the
// phone reports about playback. Nobody has to open a screen for this to be true.
async function runSelfCheck(reason) {
  if (!native.available()) return;
  try {
    const d = await native.diagnostics();
    // The phone's selection counter wins if it is ahead of ours: a page whose storage was
    // cleared must not hand the phone generations it has already finished with.
    if (d && Number.isFinite(Number(d.queueGeneration))) {
      const { reconcileQueueGen } = await import('./player.js');
      reconcileQueueGen(Number(d.queueGeneration));
    }
    const { position } = await import('./player.js');
    const diag = await import('./diag.js');
    diag.selfCheck(reason, {
      session: d.session || (d.available ? 'unknown' : 'unavailable'),
      notification: d.notificationPosted,
      musicActive: d.musicActive,
      serviceError: d.serviceError || null,
      playing: !!player.playing,
      pos: Math.round((position() || 0) * 10) / 10,
    });
  } catch { /* a failed self-check must never break the app */ }
}

// Paints what the boot can paint without the library: the title, the kicker, the
// active tab and a quiet skeleton where the rows will be.
function paintShell() {
  try {
    const route = parseHash();
    const cfg = TOPBAR[route.name] || TOPBAR.library;
    const kick = document.getElementById('viewKicker');
    if (kick) kick.textContent = cfg.kicker;
    const title = document.getElementById('viewTitle');
    if (title) title.textContent = TOPBAR[route.name]?.title || 'Venx';
    document.querySelectorAll('.navitem,.tab').forEach((b) => b.classList.toggle('is-on', b.dataset.nav === route.name));
    const view = document.getElementById('view');
    if (view && !view.children.length) {
      view.innerHTML = '<div class="boot-skel" aria-hidden="true">' + '<div class="boot-skel-row"></div>'.repeat(8) + '</div>';
    }
  } catch { /* the shell is a nicety; a failure here must not stop the boot */ }
}

// The one screen that must never be blank: if the index will not open, say so in
// his language, and give him the one action that fixes it without touching a file.
function showBootFailure(err) {
  try {
    const host = document.getElementById('view') || document.body;
    const blocked = String(err && err.message) === 'open-blocked';
    // If the failure happened while the language was loading, the table may not be there:
    // the screen then uses a plain pair of sentences rather than a row of key names.
    // The language table itself may be the thing that failed to load, so this screen does
    // not ask it: it reads the language that was set from the saved choice before the
    // database was touched, and carries both sentences itself.
    // The sentences stay in the translation table, but the language is taken from the
    // attribute set from the saved choice before the database was touched: the table's
    // "current" language is still its default when the database is what failed.
    const english = document.documentElement.lang === 'en';
    const say = (key) => {
      try {
        const table = english ? STR.en : STR.ar;
        return table[key] || STR.en[key] || key;
      } catch { return key; }
    };
    host.innerHTML = `<div class="empty" style="padding:36px 20px;text-align:center">
      <h3>${say('bootFailTitle')}</h3>
      <p>${blocked ? say('bootFailBlocked') : say('bootFailBody')}</p>
      <div style="margin-top:18px">
        <button class="btn btn-primary" data-act="reset-index">${say('bootFailReset')}</button>
      </div>
    </div>`;
    document.addEventListener('click', async (e) => {
      const b = e.target.closest('[data-act="reset-index"]');
      if (!b) return;
      b.disabled = true;
      const { resetLocalData } = await import('./db.js');
      await resetLocalData();
      location.reload();
    }, { once: false });
  } catch { /* nothing left to do */ }
}

// ---------- player wiring ----------
let loudnessTimer = 0;
function wirePlayer() {
  bus.on('track', async (t) => {
    V.updateNowPlaying(t);
    import('./player.js').then((m) => m.applyEqualizer());
    // Loudness waits until the track is actually playing: measuring a track that has
    // never been measured copies the whole file into the cache and decodes it, and
    // doing that at the moment of the tap put a file copy in front of the first
    // sample. One timer, not one per tap - five fast skips used to queue five
    // measures, and the last one to finish set the gain for a track he had already
    // left. The gain belongs to the session, so it must belong to the current track.
    clearTimeout(loudnessTimer);
    loudnessTimer = setTimeout(() => {
      import('./loudness.js').then(async (m) => {
        const { player } = await import('./player.js');
        if (player.current !== t || !player.playing) return;
        await m.normaliseTrack(t);
      }).catch(() => {});
    }, 1200);
    seekUI.mount();
    // the lyrics backdrop is baked here, while nothing is waiting on it, instead of
    // during the open transition
    import('./lyrics-page.js').then((m) => m.primeLyricsBackdrop?.()).catch(() => {});
    refreshLyrics(t);
    accentForTrack(t);
    document.title = t ? `${t.title} · Venx` : 'Venx';
    // refresh the visible list so the playing row shows its equaliser
    if (V.viewState.vlist) V.viewState.vlist.draw(true);
  });
  // A queue edit that never reached the player: say so, because the screen is
  // showing the new order and the phone is playing the old one.
  bus.on('queueStale', () => { toast(t('queueAppliesNext')); });
  // A state change used to redraw the whole visible list every time, so a pause or a
  // play rebuilt rows that could not have changed. On his 473-track library that is
  // real work on the main thread for nothing: the list only needs redrawing when the
  // track that is playing changed, not when it paused.
  let lastListKey = '';
  bus.on('state', () => {
    V.syncButtons();
    V.renderPlayerBar();
    const listKey = player.current?.id || '';
    if (V.viewState.vlist && listKey !== lastListKey) { lastListKey = listKey; V.viewState.vlist.draw(true); }
  });
  bus.on('time', ({ t, d }) => { V.updateTimes(t, d); lyricsTick(t); pageTick(t); });
  bus.on('volume', (v) => {
    ['#pbVol'].forEach((sel) => {
      const el = $(sel);
      if (el && document.activeElement !== el) { el.value = String(Math.round(v * 100)); el.style.setProperty('--p', `${v * 100}%`); }
    });
    const icon = $('#pbVolBtn use');
    if (icon) icon.setAttribute('href', v === 0 ? '#i-volume-off' : '#i-volume');
  });
  bus.on('rate', () => V.syncButtons());
  // a preview never competes with the library, and never survives the screen
  bus.on('player', () => { import('./catalog.js').then((c) => c.stopPreview()).catch(() => {}); });
  bus.on('coverjob', () => { try { const el = document.getElementById('coverProgress'); if (el) el.textContent = V.coverLineFor(); } catch { /* settings not open */ } });
  bus.on('sleep', () => { V.syncButtons(); try { V.updateSleepChip(); } catch { /* no bar yet */ } });
  // Playing a track updates the recency lists, which changes the height of
  // everything above the track list. Keep the row the person tapped exactly
  // where it was on screen, whatever moved above it.
  bus.on('library', (libArg, meta) => {
    if (meta?.reason === 'play') return;
    if (!['library', 'favourites', 'recent'].includes(state.route.name)) return;
    const rows = [...document.querySelectorAll('.track')];
    const anchor = rows.find((r) => r.getBoundingClientRect().top > 80);
    const anchorId = anchor?.dataset.trackId;
    const wantTop = anchor ? anchor.getBoundingClientRect().top : 0;
    const pin = () => {
      if (!anchorId) return;
      const again = [...document.querySelectorAll('.track')].find((r) => r.dataset.trackId === anchorId);
      if (!again) return;
      const delta = again.getBoundingClientRect().top - wantTop;
      if (Math.abs(delta) > 1) window.scrollBy(0, delta);
    };
    render({ keepScroll: true }).then(() => {
      pin();
      V.viewState.vlist?.draw(true);
      requestAnimationFrame(() => { pin(); V.viewState.vlist?.draw(true); });
    });
  });
  bus.on('import', (p) => {
    if (p.phase === 'read') toast(tf('readingProgress', { done: p.done, total: p.total }), 1200);
    if (p.phase === 'scan' && p.found > 200) toast(tf('foundFiles', { n: p.found }), 1500);
  });
  bus.on('permission', (s) => { if (s === 'granted') toast(t('tReconnected')); });
  bus.on('track', (tr) => {
    import('./library.js').then((m) => m.setMixContext?.(tr?.id || null)).catch(() => {});
  });
}

// ---------- demo ----------
async function loadDemo() {
  try {
    const res = await fetch('./demo/demo.json', { cache: 'no-cache' });
    const data = await res.json();
    const files = [];
    for (const item of data.tracks) {
      const r = await fetch(`./demo/${item.file}`);
      const blob = await r.blob();
      files.push(new File([blob], item.file.split('/').pop(), { type: 'audio/mpeg' }));
    }
    await importFiles(files, { label: '@demo' });
    // Seed two lyric records so the lyrics surfaces are visible in the demo.
    const { put } = await import('./lyrics.js');
    const seeded = lib.tracks.slice().sort((a, b) => a.title.localeCompare(b.title));
    if (seeded[0]) {
      const lrc = `[00:00.00]Night bus, empty seats
[00:04.00]The city breathing slow
[00:09.50]Every window is a screen
[00:14.00]And everybody knows
[00:19.00]We ride until the morning
[00:24.00]Until the streets go quiet
[00:29.00]Hold the last light with me
[00:34.00]Hold it for a while`;
      await put({ id: seeded[0].id, state: 'synced', source: 'demo', lines: lrc.split('\n').map((l) => {
        const m = l.match(/^\[(\d+):(\d+)\.(\d+)\](.*)$/);
        return { t: Number(m[1]) * 60 + Number(m[2]) + Number('0.' + m[3]), text: m[4].trim() };
      }), offset: 0, fetchedAt: Date.now() });
    }
    if (seeded[3]) {
      const arabic = ['مدينة بتنادي', 'وأنا ماشي في الضلمة', 'أضواء بتلمع', 'على وشوش ناس غريبة', 'والصوت بيعلى', 'والليل بيسيب حكاية'];
      await put({ id: seeded[3].id, state: 'plain', source: 'demo', plain: arabic.join(String.fromCharCode(10)), offset: 0, fetchedAt: Date.now() });
    }  } catch (err) {
    console.warn('demo load failed', err);
    toast(t('tDemoMissing'));
  }
}

// ---------- boot ----------
async function boot() {
  // The saved language is applied from storage before anything opens a database, so the
  // one screen that cannot be navigated away from is in the right language even when the
  // database is the thing that failed.
  try {
    const saved = localStorage.getItem('venx.lang');
    // The app's default is Arabic, and it is the same default the pre-boot script in
    // index.html applies. Null here meant the failure screen read the markup's English
    // on a first launch, which is not what this app defaults to.
    const want = saved === 'en' || saved === 'ar' ? saved : 'ar';
    document.documentElement.lang = want;
    document.documentElement.dir = want === 'ar' ? 'rtl' : 'ltr';
  } catch { /* storage that will not read is not a boot failure */ }
  // The phone's selection counter is taken before anything can start a selection. The
  // self-check runs on a 3.5s timer, which left a window where the page was behind.
  if (native.available()) {
    // Awaited, not fired and forgotten: a selection started in the first milliseconds would
    // otherwise still hand the phone a generation it has already finished with.
    try {
      const d = await native.diagnostics();
      if (d && Number.isFinite(Number(d.queueGeneration))) {
        const m = await import('./player.js');
        m.reconcileQueueGen(Number(d.queueGeneration));
      }
    } catch { /* the self-check repeats this on the 3.5s timer */ }
  }
  try {
    // The language comes first, and it is inside this try because loading it opens the
    // database: an index that will not open must land on the boot-failure screen, not on
    // an unhandled rejection with nothing on screen. The screen itself reads the language
    // if it loaded and falls back to a plain pair of sentences if it did not.
    await initLang();
    const { resumeIfUnfinished } = await import('./loudjob.js');
    resumeIfUnfinished().catch(() => {});
    const { resumeCoverJob } = await import('./coverjob.js');
    resumeCoverJob().catch(() => {});
  } catch { /* a background job must never block startup */ }
  document.documentElement.classList.toggle('native', native.available());
  // A connected device is a hint, not a command: play only if he chose this kind.
  try {
    await native.watchAudioDevices();
    // the service is what resumes when headphones connect while the app is
    // closed, so it needs the same choice the screen shows
    getSettings().then((st) => native.setAutoPlay(st.autoPlay || {})).catch(() => {});
    native.onAudioDevice(async (ev) => {
      if (!ev?.added) return;
      const st = await getSettings();
      const want = st.autoPlay?.[ev.kind];
      if (!want) return;
      const { player, play } = await import('./player.js');
      if (player.playing) return;
      if (!player.current && !(player.queue || []).length) return;   // nothing to resume
      play();
    });
  } catch { /* a missing device event is not a reason to fail startup */ }
  // A database that refuses to open used to leave a white screen and no words,
  // because this line ran before any error handler existed.
  try {
    await openDB();
  } catch (err) {
    showBootFailure(err);
    return;
  }
  // Installing an older build over a newer one would leave records this build
  // does not understand. Say so plainly and touch nothing.
  // The language has to be in place before anything is spoken: this screen appears when
  // the app refuses to start, which is the worst moment to hand him the wrong language.
  await initLang();
  const newer = await (await import('./db.js')).newerLibraryVersion();
  if (newer) {
    const host = document.getElementById('view') || document.body;
    host.innerHTML = `<div class="empty" style="padding:32px 20px">
      <h3>${t('newerTitle')}</h3>
      <p>${t('newerBody')}</p>
    </div>`;
    return;
  }
  (await import('./db.js')).recordSchemaVersion().catch(() => {});
  // at boot, not only from the picker: on Android 12 and older AppCompat has nowhere
  // to persist the choice, so without this a cold start hands the notification, the
  // widget labels and the permission prompts back to the phone's language
  try { native.setAppLocale?.(lang()); } catch { /* no native side */ }
  // an error that kills a screen must leave a trace the app can show, because a
  // silent failure is indistinguishable from "the button does nothing"
  const screenLabel = () => {
    const n = state.route?.name;
    if (!n) return '';
    const label = t(n);
    return label && label !== n ? label : '';
  };
  // a sheet handler that throws is caught inside ui.js, where the route is not
  // visible: hand it the label of the screen that is up, so it never falls back to
  // the generic sentence he cannot act on.
  setFailureLabelProvider(screenLabel);
  window.addEventListener('error', (e) => {
    import('./diag.js').then((d) => d.log('error', { message: String(e.message || '').slice(0, 200), where: 'window' })).catch(() => {});
    // logged and spoken: a failure only in the log is still a dead button
    reportFailure(screenLabel(), e.error || e.message, { screen: true });
  });
  // A full store used to fail silently: the write simply did not happen. Say it once,
  // in Arabic, and stop pretending the data is safe.
  let saidNoSpaceAt = 0;
  const noteQuota = (err) => {
    const name = String(err?.name || '') + ' ' + String(err?.message || err || '');
    if (!/QuotaExceeded|quota/i.test(name)) return false;
    // One sentence, not one per failed write: a bulk import failing fifty times says
    // it once. But ten seconds later a second failure is a fresh thing he did and got
    // no answer for, so it speaks again. Either way it is a quota error, so it never
    // falls through to the generic message.
    const now = Date.now();
    if (now - saidNoSpaceAt < 10000) return true;
    saidNoSpaceAt = now;
    import('./i18n.js').then(({ t }) => toast(t('storageFull'), 6000)).catch(() => {});
    return true;
  };
  window.addEventListener('unhandledrejection', (e) => {
    if (noteQuota(e.reason)) return;
    const m = e.reason && (e.reason.message || e.reason);
    import('./diag.js').then((d) => d.log('error', { message: String(m || '').slice(0, 200), where: 'promise' })).catch(() => {});
    reportFailure(screenLabel(), e.reason || m, { screen: true });
  });
  // One back handler, claimed in order: an open sheet, the lyrics screen, the
  // player, then the route's parent. Returning false lets the platform close the
  // app, which only happens at the true root.
  window.__venxBack = () => {
    try {
      if (typeof isSheetOpen === 'function' && isSheetOpen()) { closeSheet(); return true; }
      if (typeof lyricsPageOpen === 'function' && lyricsPageOpen()) { closeLyricsPage(); return true; }
      const np = document.getElementById('np');
      if (np && np.getAttribute('aria-hidden') !== 'true') { closeNP(); return true; }
      const route = parseHash();
      const parent = routeParent(route);
      if (parent) { location.hash = parent; return true; }
      if (window.history.length > 1 && !/^#\/library/.test(location.hash || '')) { window.history.back(); return true; }
      return false;
    } catch { return false; }
  };

  // the app's own version, generated at build time, so the update check compares
  // against the APK it is actually bundled in
  try {
    const { VERSION } = await import('./version.js');
    window.__venxVersion = VERSION;
  } catch { window.__venxVersion = window.__venxVersion || {}; }
  applyStatic();
  await applyTheme();
  // Boot timing, kept because "it feels slow" is a question about numbers, not
  // impressions: each step is marked, and the whole set is logged once.
  const boot = { startedAt: Math.round(performance.now()), steps: {} };
  window.__venxBoot = boot;
  const mark = (name, from) => { boot.steps[name] = Math.round(performance.now() - from); };
  // came up from the lock screen card or the widget: show the player, whatever
  // tab was open last time.
  native.takeOpenRequest?.().then((open) => {
    if (open === 'player') setTimeout(() => window.__venxOpenPlayer?.(), 250);
  }).catch(() => {});
  initPlayer({ resolve: (t) => resolveUrl(t) });

  try { const { resumeSleepAfterBackground } = await import('./player.js'); await resumeSleepAfterBackground(); } catch { /* no stored timer */ }

  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      import('./player.js').then((m) => m.resumeSleepAfterBackground?.()).catch(() => {});
    }
  });
  wire();
  wirePlayer();
  V.renderPlayerBar();
  // The frame first, the library second. The index read is the longest step of the
  // boot and none of the chrome needs it, so the app's shape is on screen before
  // the read starts and the rows fill in when it lands.
  paintShell();
  {
    const t0 = performance.now();
    await loadLibrary();
    // the number a "does it feel slow" question needs, measured on the phone
    import('./diag.js').then((d) => d.log('library-load', {
      ms: Math.round(performance.now() - t0), tracks: lib.tracks.length,
    })).catch(() => {});
    mark('library', t0);
  }
  const qp = new URLSearchParams(location.search);
  if (qp.get('seek')) { await setSettings({ seek: qp.get('seek') }); }
  if (qp.get('theme')) { await setSettings({ theme: qp.get('theme') }); await applyTheme(); }
  if (qp.get('layout')) { await setSettings({ layout: qp.get('layout') }); await applyTheme(); }
  await applyTheme();
  await seekUI.mount();

// The mini bar's progress line, against the targets he named rather than against
// padding: in English it runs from the start of the title to the end of Next, in
// Arabic from the start of Next to the title. Measured from the rendered boxes every
// time, because a title that wraps or a language that mirrors moves both ends.
function pinProgressLine() {
  const bar = document.getElementById('playerbar');
  const line = document.getElementById('pbProgress');
  const title = document.getElementById('pbTitle');
  const next = document.getElementById('pbNext');
  if (!bar || !line || !title || !next || bar.hidden) return;
  const icon = next.querySelector('svg, i, img');
  const t = title.getBoundingClientRect();
  // The glyph, not the 40px touch box: the line ends where the icon ends. If the glyph
  // has not been drawn yet, the button is inset to where the 22px glyph would sit.
  const nb = next.getBoundingClientRect();
  const n = icon ? icon.getBoundingClientRect()
    : { left: nb.left + (nb.width - 22) / 2, right: nb.right - (nb.width - 22) / 2, width: 22 };
  if (!t.width || !n.width) return;
  const rtl = document.documentElement.dir === 'rtl';
  const left = rtl ? n.left : t.left;
  const right = rtl ? t.right : n.right;
  line.style.insetInlineStart = 'auto';
  line.style.insetInlineEnd = 'auto';
  line.style.left = Math.round(left) + 'px';
  line.style.right = Math.round(window.innerWidth - right) + 'px';
}

  const params = new URLSearchParams(location.search);
  if (params.get('demo') === '1' && !lib.tracks.length) await loadDemo();
  if (params.get('screen') === 'nowplaying') {
    // used for screenshots and deep links
    setTimeout(() => openNP(), 300);
  }

  {
    const t0 = performance.now();
    await render();
    mark('render', t0);
  }
  pinProgressLine();
  window.addEventListener('resize', pinProgressLine);
  const repin = () => { requestAnimationFrame(pinProgressLine); setTimeout(pinProgressLine, 350); setTimeout(pinProgressLine, 900); setTimeout(pinProgressLine, 1500); };
  bus.on('track', repin);
  bus.on('state', repin);
  bus.on('lang', repin);
  // A title that changes length, or a bar that is shown after a track is picked, moves
  // both ends. Watching the two elements is steadier than guessing when they settle.
  try {
    const ro = new ResizeObserver(() => pinProgressLine());
    for (const id of ['pbTitle', 'pbArtist', 'pbNext', 'playerbar']) {
      const el = document.getElementById(id);
      if (el) ro.observe(el);
    }
  } catch { /* older WebView: the events above still re-pin */ }
  {
    const t0 = performance.now();
    // A live session first: the service may have been playing the whole time the app
    // was closed, and then the mini player, the seek bar and the transport all have to
    // come back with it. Nothing is adopted when the session is empty.
    try {
      const { adoptSession } = await import('./player.js');
      await adoptSession();
    } catch { /* an unreachable session is not a reason to fail startup */ }
    await restoreQueue(lib.byId);
    V.renderPlayerBar();
    mark('restoreQueue', t0);
  }
  boot.steps.total = Math.round(performance.now() - boot.startedAt);
  // The session is what a tap waits for on a cold process, but starting it is work:
  // it goes after the first frame, not in front of it.
  const warm = () => { try { native.warmService?.(); } catch { /* no native side */ } };
  (window.requestIdleCallback || ((fn) => setTimeout(fn, 120)))(warm, { timeout: 1500 });
  // the update check runs after everything else, never during: silent unless
  // there is a newer build to talk about
  import('./updates.js').then((m) => m.scheduleUpdateCheck(4000)).catch(() => {});
  // The search index for an older library is built here, one slice at a time,
  // when the app is otherwise idle: it used to hold up the first paint.
  {
    const idle = window.requestIdleCallback || ((fn) => setTimeout(fn, 400));
    const step = async () => {
      const libm = await import('./library.js');
      const left = libm.buildHayChunk(250);
      if (left > 0) idle(step, { timeout: 2000 });
    };
    idle(step, { timeout: 2000 });
  }
  import('./diag.js').then((d) => d.log('boot', boot.steps)).catch(() => {});
  // Fill in covers that were missing at import time, without blocking the UI.
  if (native.available()) setTimeout(() => { backfillArt(); }, 1200);
  // the cover store gets a ceiling, checked once per launch when the app is idle
  import('./library.js').then((m) => m.scheduleArtPrune()).catch(() => {});
  // and the library is copied into the app once a day, without being asked
  Promise.all([import('./snapshots.js'), import('./library.js')])
    .then(([snap, libm]) => snap.scheduleSnapshot(() => libm.exportLibrary()))
    .catch(() => {});

  // Re-ask for folder access on the first gesture: a stored handle needs one
  // user activation to come back to life after a reload.
  document.addEventListener('visibilitychange', () => {
    import('./diag.js').then((d) => {
      d.playback(document.hidden ? 'hidden' : 'visible', { pos: player._pos || 0, playing: player.playing, native: native.available() });
    }).catch(() => {});
  });

  const perm = await permissionState();
  if (perm === 'prompt') {
    const once = async () => {
      const ok = await requestAccess();
      if (ok) await render();
    };
    document.addEventListener('pointerdown', once, { once: true });
  }

  // A file handed over from WhatsApp, Telegram or a file manager: import it
  // rather than playing it once, so it is in the library next time.
  const takeIncoming = async () => {
    try {
      const inc = await native.takeIncomingFile();
      if (!inc?.uri) return;
      toast(t('incomingImporting'), 3000);
      // the phone already copied it into its own cache when it took the share,
      // so there is no second copy and no permission to lose
      const path = inc.path || await native.stageFile(inc.uri);
      if (!path) { toast(t('incomingFailed'), 4000); return; }
      const src = window.Capacitor?.convertFileSrc ? window.Capacitor.convertFileSrc(path) : path;
      const blob = await (await fetch(src)).blob();
      const mime = String(inc.mime || '').toLowerCase();
      const fallbackExt = mime.includes('flac') ? 'flac' : mime.includes('wav') ? 'wav'
        : mime.includes('mp4') ? 'm4a' : mime.includes('ogg') ? 'ogg' : 'mp3';
      const name = inc.name && /\.[a-z0-9]{2,4}$/i.test(inc.name) ? inc.name : `shared-audio.${fallbackExt}`;
      const file = new File([blob], name, { type: blob.type || 'audio/mpeg' });
      const n = await withAutoFill(() => importFiles([file], { label: 'Shared' }));
      // He shared one file and is waiting to hear that it landed: say which one,
      // not just that something did.
      if (n) {
        const title = name.replace(/\.[a-z0-9]{2,4}$/i, '');
        toast(n === 1 ? t('sharedOne')(title) : t('sharedMany')(n), 3200);
        await loadLibrary(); await render();
        // One copy, in his library. The browser's copy in Downloads is removed once the
        // import has actually landed, and only that handle - never a path or a folder.
        // A refusal leaves the file alone and is not reported as a failure: the song is
        // already in, which is the part that matters.
        native.removeSharedSource(inc.uri).catch(() => {});
      } else toast(t('incomingFailed'), 4000);
    } catch (err) {
      // nothing shared is normal; a share that arrived and could not be read is
      // not, and he is standing there waiting for it
      if (inc?.uri) reportProblem(t('shareFailed'), err);
    }
  };
  takeIncoming();
  // A file shared into the app while it is already open arrives as a new
  // intent, not as a launch: the phone calls this, and the same import runs.
  // Without it the share was silently dropped until the next cold start.
  window.__venxShared = () => { takeIncoming(); };
  document.addEventListener('visibilitychange', () => { if (!document.hidden) takeIncoming(); });



  // after the library and any first-run import have settled, record what this
  // install holds so the next launch can prove an upgrade kept it
  setTimeout(() => {
    import('./diag.js').then(async (d) => {
      const r = await d.checkUpgrade();
      // His library losing a row in an upgrade is his data going missing. It used to
      // be a line in a log; it is now said to him, once, with the number.
      if (r?.dropped?.length) {
        const lost = Number((r.dropped.find((x) => x.startsWith('tracks')) || '').split('→')[1]) || 0;
        const before = Number((r.dropped.find((x) => x.startsWith('tracks')) || '').split(' ')[1]) || 0;
        const n = Math.max(0, before - lost);
        if (n > 0) toast(t('upgradeLost')(n), 6000);
      }
    }).catch(() => {});
  }, 2500);
  setTimeout(() => runSelfCheck('launch'), 3500);
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) runSelfCheck('resume');
  });

  // a bundled app update must never be served from an old shell cache
  const isNative = !!(window.Capacitor && window.Capacitor.isNativePlatform && window.Capacitor.isNativePlatform());
  if (!isNative && 'serviceWorker' in navigator && location.protocol !== 'file:') {
    navigator.serviceWorker.register('./sw.js').catch((e) => console.warn('sw', e));
  }

  // every script error goes into the same crash file the Device check reads
  const recordCrash = (kind, detail) => {
    const text = `${kind}: ${detail}`;
    import('./diag.js').then((d) => d.log('crash', { text })).catch(() => {});
    native.appendCrash(text);
  };
  window.addEventListener('error', (e) => {
    const where = e.filename ? ` at ${e.filename}:${e.lineno}:${e.colno}` : '';
    const stack = e.error?.stack ? `\n${String(e.error.stack).slice(0, 1200)}` : '';
    recordCrash('error', `${e.message}${where}${stack}`);
  });
  window.addEventListener('unhandledrejection', (e) => {
    const r = e.reason;
    recordCrash('promise', r?.stack ? String(r.stack).slice(0, 1500) : String(r));
  });

  window.__venx = { lib, player, V, setQueue, render };
}

boot();
