// Venx — views. Plain render functions that build markup; interaction is
// delegated in main.js so a re-render never leaves stale listeners behind.
import { lib, albums, artists, splitArtists, mergeArtists, folders, sortedTracks, favourites, recentlyPlayed, recentlyAdded, search, stats, listeningStats, cairoMonth, listPlaylists, listFolders, mixes, folderName, albumTitleOf, updateTrackInfo, setCoverFor, searchCovers, coverBlobFromUrl, duplicateGroups, hideTracks, unhideTracks } from './library.js';
import { player, setQueue, position, duration, setVolume, seekTo } from './player.js';
import { $, $$, escapeHtml as esc, fmtTime, fmtCount, artUrl, hydrateArt, openSheet, closeSheet, toast, toastAction, ensureArt, bus, artistLabel } from './ui.js';
import { getSettings, setSettings } from './db.js';
import { t, tf, tracksLabel, t as tr, lang } from './i18n.js';
import { describe as describeRules } from './smart.js';
import * as SMART from './smart.js';
import { lib as libState } from './library.js';
import { STYLES } from './seekstyles.js';
import { findDuplicates, rowFacts } from './dupes.js';
import { canWriteTrack, albumKeyOf } from './library.js';
// a native bridge that is missing or unhappy must never take a screen with it
const canNative = () => { try { return native.available(); } catch { return false; } };
import { searchCatalog, searchAllSources, SOURCES, playPreview, stopPreview, previewing, previewIsFull } from './catalog.js';
import { seekUI } from './seek.js';
import { native } from './native.js';


// A card that is only partly in the frame shows its cover and nothing else: half
// a word in the gutter reads as a broken row, a picture peeking in reads as
// "there is more this way".
export function wireRailPeek(root = document) {
  const rails = root.querySelectorAll('.scroller');
  rails.forEach((rail) => {
    // Every card's box, read once per frame instead of once per scroll event: the
    // unthrottled version forced a layout per card per event, which is the stutter a
    // slow phone shows when a row of covers is flicked.
    const mark = () => {
      const r = rail.getBoundingClientRect();
      rail.querySelectorAll(':scope > .card').forEach((card) => {
        const c = card.getBoundingClientRect();
        const fully = c.left >= r.left - 1 && c.right <= r.right + 1;
        card.classList.toggle('is-peek', !fully);
      });
    };
    mark();
    if (!rail._peekBound) {
      let queued = 0;
      rail.addEventListener('scroll', () => {
        if (queued) return;
        queued = requestAnimationFrame(() => { queued = 0; mark(); });
      }, { passive: true });
      rail._peekBound = true;
    }
  });
}

export const viewState = {
  selectMode: false,
  selected: new Set(),
  route: { name: 'library' },
  list: [],          // the list currently shown, used as the play queue
  context: 'Library',
  query: '',
  vlist: null,
};

// ---------- small builders ----------
function phFor(text) {
  let h = 0;
  const key = String(text || '');
  for (let i = 0; i < key.length; i++) h = (h * 31 + key.charCodeAt(i)) >>> 0;
  return h % 360;
}

function initialsFor(t) {
  const src = (t?.album || t?.title || '').trim();
  if (!src) return '♪';
  const words = src.split(/\s+/).filter(Boolean);
  return (words[0]?.[0] || '') + (words[1]?.[0] || '');
}

function artBox(track, cls = 'track-art', icon = 'i-note') {
  const t = typeof track === 'string' ? { artId: track } : (track || {});
  const hue = phFor(`${t.album || ''}${t.artist || ''}${t.title || ''}`);
  const layer = `<span class="art-ph-layer" style="--ph-h:${hue}"><span dir="auto">${esc(initialsFor(t))}</span></span>`;
  if (!t.artId) return `<span class="${cls} art-box">${layer}</span>`;
  const url = artUrl(t.artId);
  return `<span class="${cls} art-box">${layer}<img data-art="${esc(t.artId)}" alt="" loading="lazy" decoding="async" ${url ? `src="${url}"` : 'style="opacity:0"'}></span>`;
}

function trackRow(t, i, { showArt = true, sub = null } = {}) {
  const playing = player.current?.id === t.id;
  const subHtml = sub
    ? esc(sub)
    : `<bdi dir="auto">${esc(artistLabel(t.artist))}</bdi>${t.album ? `<span class="dot">·</span><bdi dir="auto">${esc(t.album)}</bdi>` : ''}`;
  // without artwork the row needs its own column set, or the text lands in the
  // art column and gets squeezed to a few characters
  // A row whose file is not there says so on the row itself. Before this it looked
  // exactly like a playable row and only failed when he pressed it.
  const missing = !!t.missing;
  return `<div class="track ${showArt ? '' : 'no-art'} ${playing ? 'is-playing' : ''} ${missing ? 'is-missing' : ''}" data-track-id="${esc(t.id)}" data-missing="${missing ? '1' : '0'}" role="button" tabindex="0" aria-label="${tf('byArtist', { title: esc(t.title), artist: esc(artistLabel(t.artist)) })}">
    <span class="idx">${showArt ? i + 1 : (t.trackNo || i + 1)}</span>
    <span class="eq"><i></i><i></i><i></i></span>
    ${showArt ? artBox(t) : ''}
    <span class="track-meta">
      <span class="track-name" dir="auto">${esc(t.title)}</span>
      <span class="track-sub">${subHtml}</span>
    </span>
    <span class="track-end">
      ${viewState.selectMode
        ? `<i class="pick ${viewState.selected.has(t.id) ? 'is-on' : ''}"></i>`
        : `${missing ? `<button class="track-missing" data-act="missing-rescan" data-id="${esc(t.id)}" aria-label="${tr('missingRescan')}">${tr('missingBadge')}</button>` : ''}
           <span class="track-dur">${t.duration ? fmtTime(t.duration) : ''}</span>
           <button class="track-add" data-act="queue-add" data-id="${esc(t.id)}" aria-label="${tr('addToQueue')}"><svg class="ico"><use href="#i-plus"/></svg></button>
           <button class="track-more" data-act="track-menu" data-id="${esc(t.id)}" aria-label="${tr('moreOptions')}"><svg class="ico"><use href="#i-more"/></svg></button>`}
    </span>
  </div>`;
}

function albumCard(a) {
  return `<button class="card" data-album-key="${esc(a.key)}" data-group-ids="${a.tracks.map((t) => esc(t.id)).join(',')}">
    ${artBox({ artId: a.artId, album: a.album, artist: a.artist }, 'card-art', 'i-disc')}
    <span class="card-title" dir="auto">${esc(a.album)}</span>
    <span class="card-sub"><bdi dir="auto">${esc(artistLabel(a.artist))}</bdi></span>
  </button>`;
}

function artistCard(a) {
  return `<button class="card round" data-artist-key="${esc(a.key)}" data-group-ids="${a.tracks.map((t) => esc(t.id)).join(',')}">
    ${artBox({ artId: a.artId, album: a.artist, artist: a.artist }, 'card-art', 'i-person')}
    <span class="card-title" dir="auto">${esc(artistLabel(a.artist))}</span>
    <span class="card-sub">${fmtCount(a.tracks.length, 'track')}</span>
  </button>`;
}

// ---------- virtual list ----------
export class VirtualList {
  constructor(mount, { rowH = 61, render, overscan = 8 } = {}) {
    this.mount = mount;
    this.rowH = rowH;
    this.render = render;
    this.overscan = overscan;
    this.items = [];
    this.start = -1;
    this.end = -1;
    this.onScroll = () => {
      if (this._raf) return;
      this._raf = requestAnimationFrame(() => { this._raf = null; this.draw(); });
    };
    window.addEventListener('scroll', this.onScroll, { passive: true });
    window.addEventListener('resize', this.onScroll, { passive: true });
  }
  set(items) {
    this.items = items;
    this.start = -1;
    this.draw(true);
  }
  destroy() {
    window.removeEventListener('scroll', this.onScroll);
    window.removeEventListener('resize', this.onScroll);
  }
  draw(force = false) {
    const { mount } = this;
    if (!mount || !document.body.contains(mount)) return;
    const top = mount.getBoundingClientRect().top + window.scrollY;
    const viewH = window.innerHeight;
    const rel = window.scrollY - top;
    const per = Math.ceil(viewH / this.rowH);
    const start = Math.max(0, Math.floor(rel / this.rowH) - this.overscan);
    const end = Math.min(this.items.length, start + per + this.overscan * 2);
    if (!force && start === this.start && end === this.end) return;
    this.start = start; this.end = end;
    const slice = this.items.slice(start, end);
    // reserve the whole list height, so a jump to a letter can actually reach it
    const bottom = Math.max(0, (this.items.length - end) * this.rowH);
    mount.innerHTML = `<div style="height:${start * this.rowH}px"></div>${slice.map((t, i) => this.render(t, start + i)).join('')}<div style="height:${bottom}px"></div>`;
    hydrateArt(mount);
  }
}

// Album and artist pages list tracks that all share one cover, so the row is a
// number, the text and the duration. Laid out with flex, not the grid the
// library rows use, so nothing depends on an artwork column existing.
function albumRow(t, i) {
  const playing = player.current?.id === t.id;
  return `<div class="track album-row ${playing ? 'is-playing' : ''}" data-track-id="${esc(t.id)}" role="button" tabindex="0" aria-label="${tf('byArtist', { title: esc(t.title), artist: esc(artistLabel(t.artist)) })}">
    <span class="album-no">${t.trackNo || i + 1}</span>
    <span class="track-meta">
      <span class="track-name" dir="auto">${esc(t.title)}</span>
      <span class="track-sub"><bdi dir="auto">${esc(artistLabel(t.artist))}</bdi></span>
    </span>
    <span class="track-dur">${t.duration ? fmtTime(t.duration) : ''}</span>
    <button class="track-more" data-act="track-menu" data-id="${esc(t.id)}" aria-label="${tr('moreOptions')}"><svg class="ico"><use href="#i-more"/></svg></button>
  </div>`;
}

// ---------- letter rail ----------
function azEntries(items, keyOf) {
  const out = [];
  let last = '';
  items.forEach((it, i) => {
    const ch = String(keyOf(it) || '').trim().charAt(0);
    // files named "1", "2", "3" have no letters to jump by: group them under
    // one marker instead of filling the rail with digits
    const letter = /[a-z\u0600-\u06ff]/i.test(ch) ? ch.toUpperCase() : '#';
    if (letter !== last) { out.push({ letter, index: i }); last = letter; }
  });
  return out;
}

function azRail(entries) {
  if (entries.length < 4) return '';
  return `<div class="az-rail">${entries
    .map((e) => `<button data-az="${e.index}" aria-label="${esc(e.letter)}">${esc(e.letter)}</button>`)
    .join('')}</div>`;
}

// One rail for every list that is sorted by name. A virtual list jumps by row
// height; a grid finds the card itself, because a grid has no single row height
// that survives a change of column count.
function attachRail(view, items, keyOf, { rowH = 61, selector = null } = {}) {
  const entries = azEntries(items, keyOf);
  const letters = entries.filter((e) => e.letter !== '#');
  const hashBucket = entries.find((e) => e.letter === '#');
  const numericShare = hashBucket ? (items.length - hashBucket.index) / items.length : 0;
  // a rail made of digits helps nobody: only show it when names are mostly words
  if (items.length < 20 || letters.length < 6 || numericShare >= 0.6) return;
  view.insertAdjacentHTML('beforeend', azRail(entries));
  const rail = view.querySelector('.az-rail');
  if (!rail) return;
  rail.addEventListener('click', (e) => {
    const btn = e.target.closest('[data-az]');
    if (!btn) return;
    const i = Number(btn.dataset.az);
    if (!Number.isFinite(i)) return;
    if (selector) {
      const els = view.querySelectorAll(selector);
      els[i]?.scrollIntoView({ block: 'start', behavior: 'auto' });
    } else {
      const mount = view.querySelector('#trackList') || view.querySelector('.tracks');
      if (!mount) return;
      const top = mount.getBoundingClientRect().top + window.scrollY;
      window.scrollTo({ top: Math.max(0, top + i * rowH - 10), behavior: 'auto' });
    }
    rail.querySelectorAll('button').forEach((b) => b.classList.toggle('is-on', b === btn));
  });
}

// ---------- library ----------
export async function renderLibrary() {
  const s = await getSettings();
  const st = stats();
  const view = $('#view');
  const recent = recentlyPlayed(10);
  const justAdded = recentlyAdded(10);
  const mixList = mixes();
  const counts = {
    all: lib.tracks.length,
    untagged: lib.tracks.filter((t) => !t.album).length,
    nocover: lib.tracks.filter((t) => !t.artId).length,
    fav: lib.tracks.filter((t) => t.fav).length,
  };

  if (!lib.tracks.length) { view.innerHTML = onboarding(); return; }

  let playlists = [];
  try { playlists = await listPlaylists(); } catch { playlists = []; }
  // The shelf is content plus one way to make more, and it sits at the end of
  // the screen: what he already has comes first, the making comes last.
  const playlistShelf = `<section class="section" style="margin-top:18px">
      <div class="section-head"><h2 class="section-title">${t('playlists')}</h2>
        <button class="linkbtn" data-act="new-smart">${t('newSmart')}</button></div>
      <div class="scroller">${playlists.map((p) => `<button class="card pl-card" data-playlist-id="${esc(p.id)}">
        <span class="pl-art ${p.smart ? 'is-smart' : ''}">${p.smart ? '<svg class="ico"><use href="#i-spark"/></svg>' : p.trackIds.length}</span>
        <span class="track-name" dir="auto">${esc(p.name)}</span>
        <span class="track-sub">${p.smart ? esc(describeRules(p.smart)) : fmtCount(p.trackIds.length, 'track', 'tracks')}</span></button>`).join('')}
        <button class="card pl-card is-empty" data-act="new-playlist">
          <span class="pl-art"><svg class="ico"><use href="#i-plus"/></svg></span>
          <span class="track-name">${t('newPlaylist')}</span>
          <span class="track-sub">${t('playlistEmptyHint')}</span></button></div>
    </section>`;
  const listeningLink = `<button class="listening-link" data-nav="stats">
      <svg class="ico"><use href="#i-eq"/></svg><span>${t('listening')}</span>
      <span class="val">${t('listeningOpen')}</span></button>`;
  const tabs = [['songs', 'Tracks'], ['albums', 'Albums'], ['artists', 'Artists'], ['genres', 'Genres'], ['folders', 'Folders']];
  // Content first: what he just got, then what the app made for him, then what
  // he played last. The making controls live at the bottom of the screen.
  const justAddedSection = justAdded.length ? `<section class="section" style="margin-top:14px">
      <div class="section-head"><h2 class="section-title">${t('justAdded')}</h2></div>
      <div class="scroller">${justAdded.map((t) => `<button class="card" data-track-id="${esc(t.id)}" data-ctx="library">
        ${artBox(t, 'card-art')}
        <span class="card-title" dir="auto">${esc(t.title)}</span>
        <span class="card-sub"><bdi dir="auto">${esc(artistLabel(t.artist))}</bdi></span></button>`).join('')}</div>
    </section>` : '';
  const mixSection = mixList.length ? `<section class="section">
      <div class="section-head"><h2 class="section-title">${t('madeForYou')}</h2></div>
      <div class="scroller">${mixList.map((m) => `<button class="card mix-card ${mixList.length === 1 ? 'is-solo' : ''}" data-mix="${esc(m.id)}">
        ${artBox({ artId: m.artId, album: m.title, artist: m.sub }, 'card-art')}
        <span class="card-title">${esc(m.title)}</span>
        <span class="card-sub">${esc(m.sub)}</span>
      </button>`).join('')}</div>
    </section>` : '';
  const recentSection = recent.length ? `<section class="section" style="margin-top:14px">
      <div class="section-head"><h2 class="section-title">${t('recentlyPlayed')}</h2>
        <button class="section-link" data-nav="recent">${t('seeAll')}</button></div>
      <div class="scroller">${recent.map((t) => `<button class="card" data-track-id="${esc(t.id)}" data-ctx="recent">
        ${artBox(t, 'card-art')}
        <span class="card-title" dir="auto">${esc(t.title)}</span>
        <span class="card-sub"><bdi dir="auto">${esc(artistLabel(t.artist))}</bdi></span>
      </button>`).join('')}</div>
    </section>` : '';
  const head = `
    <div class="tabbar-top" role="tablist">
      ${tabs.map(([k, label]) => `<button role="tab" data-seg="${k}" class="${s.view === k ? 'is-on' : ''}">${t(k)}</button>`).join('')}
      <button class="tab-sort" data-act="sort-sheet" aria-label="${t('ariaSort')}"><svg class="ico"><use href="#i-sort"/></svg></button>
    </div>
    <div class="lib-stats">${t('stats')(st.tracks.toLocaleString(), st.albums.toLocaleString(), fmtTime(st.seconds))}</div>
    ${s.view === 'songs' ? `<div class="filter-row">
      ${[['all', t('all')], ['untagged', t('noAlbum')], ['nocover', t('noCover')], ['fav', t('favourites')]]
        .map(([k, label]) => `<button class="filter-chip ${(s.filter || 'all') === k ? 'is-on' : ''}" data-filter="${k}">${label}<i>${counts[k].toLocaleString()}</i></button>`).join('')}
    </div>` : ''}
    ${s.view === 'songs' ? justAddedSection + mixSection + recentSection + listeningLink + playlistShelf : ''}
  `;

  if (s.view === 'albums') {
    const list = albums();
    view.innerHTML = `${head}<div class="grid-albums stagger">${list.map((a, i) => `<div style="--i:${Math.min(i, 10)}">${albumCard(a)}</div>`).join('')}</div>`;
    attachRail(view, list, (a) => a.album, { selector: '[data-album-key]' });
    hydrateArt(view);
    wireRailPeek(view);
    return;
  }
  if (s.view === 'artists') {
    const list = artists();
    view.innerHTML = `${head}<div class="grid-albums stagger">${list.map((a, i) => `<div style="--i:${Math.min(i, 10)}">${artistCard(a)}</div>`).join('')}</div>`;
    attachRail(view, list, (a) => a.artist, { selector: '[data-artist-key]' });
    hydrateArt(view);
    wireRailPeek(view);
    return;
  }
  if (s.view === 'genres') {
    const map = new Map();
    for (const t of lib.tracks) {
      const g = (t.genre || '').trim() || tr('unknownGenre');
      if (!map.has(g)) map.set(g, { key: g, genre: g, tracks: [], artId: t.artId });
      const e = map.get(g);
      e.tracks.push(t);
      if (!e.artId && t.artId) e.artId = t.artId;
    }
    const list = Array.from(map.values()).sort((a, b) => a.genre.localeCompare(b.genre));
    view.innerHTML = `${head}<div class="tracks stagger">${list.map((g, i) => `<div class="track" data-genre-key="${esc(g.key)}" role="button" tabindex="0" style="--i:${Math.min(i, 10)}">
      ${artBox(g.artId, 'track-art')}
      <span class="track-meta"><span class="track-name" dir="auto">${esc(g.genre)}</span>
        <span class="track-sub">${fmtCount(g.tracks.length, 'track')}</span></span>
      <span class="track-end"><svg class="ico chev" style="width:16px;height:16px;opacity:.5"><use href="#i-chevron-right"/></svg></span>
    </div>`).join('')}</div>`;
    hydrateArt(view);
    wireRailPeek(view);
    return;
  }
  if (s.view === 'folders') {
    const list = folders();
    const appFolders = await listFolders().catch(() => []);
    const onPhone = new Set(list.map((f) => String(f.name || '').toLowerCase()));
    // a folder made in the app that no song has landed in yet: it is real, it is
    // just empty, so it still gets a card
    const waiting = appFolders.filter((f) => !onPhone.has(String(f.name || '').toLowerCase()));
    // The same card the artists grid uses: square picture, then the name and the
    // count underneath. A folder is a thing with a picture, not a row.
    const folderCard = (f, i) => {
      const covers = (f.covers || []).slice(0, 4);
      // one cover fills the tile; two to four fill every cell of the mosaic
      const art = covers.length
        ? (covers.length === 1
          ? `<span class="card-art folder-single"><img data-art="${esc(covers[0])}" alt="" loading="lazy" decoding="async"></span>`
          : `<span class="card-art folder-mosaic n${covers.length}">${covers.map((a) => `<img data-art="${esc(a)}" alt="" loading="lazy" decoding="async">`).join('')}</span>`)
        : `<span class="card-art folder-glyph" style="--ph-h:${(phFor(f.key) % 360)}"><svg class="ico venx-mark"><use href="#i-venx"/></svg></span>`;
      return `<div style="--i:${Math.min(i, 10)}"><button class="card folder-card" data-folder-key="${esc(f.key)}" data-group-ids="${f.tracks.map((t) => esc(t.id)).join(',')}">
        ${art}
        <span class="card-title" dir="auto">${esc(f.name === '(root)' ? t('rootFolder') : f.name)}</span>
        <span class="card-sub" dir="auto">${f.parent ? `${esc(f.parent)} · ` : ''}${fmtCount(f.tracks.length, 'track')}</span>
      </button></div>`;
    };
    const emptyCard = (f) => `<div><button class="card folder-card" data-act="folder-info" data-id="${esc(f.id)}">
        <span class="card-art folder-glyph" style="--ph-h:${(phFor(f.id) % 360)}"><svg class="ico venx-mark"><use href="#i-venx"/></svg></span>
        <span class="card-title" dir="auto">${esc(f.name)}</span>
        <span class="card-sub">${t('folderOnPhoneEmpty')}</span></button></div>`;
    // Playlists live in the same grid, because that is where he looks for "things
    // I put together myself", and each one says it is not a folder on the phone.
    const plCard = (p) => `<div><button class="card folder-card" data-playlist-id="${esc(p.id)}">
        <span class="card-art folder-glyph" style="--ph-h:${(phFor(p.id) % 360)}"><svg class="ico"><use href="#i-queue"/></svg></span>
        <span class="card-title" dir="auto">${esc(p.name)}</span>
        <span class="card-sub">${fmtCount(p.trackIds.length, 'track')} · ${t('playlistOnlyInApp')}</span></button></div>`;
    const folderNew = `<div><button class="card folder-card" data-act="new-folder">
        <span class="card-art folder-glyph is-new"><svg class="ico"><use href="#i-folder-plus"/></svg></span>
        <span class="card-title">${t('newFolder')}</span>
        <span class="card-sub">${t('newFolderHint')}</span></button></div>`;
    const plNew = `<div><button class="card folder-card" data-act="new-playlist">
        <span class="card-art folder-glyph is-new"><svg class="ico"><use href="#i-plus"/></svg></span>
        <span class="card-title">${t('newPlaylist')}</span>
        <span class="card-sub">${t('playlistEmptyHint')}</span></button></div>`;
    // a playlist whose name is also a folder on the phone is the same thing twice:
    // the folder is the one that shows
    const plVisible = (playlists || []).filter((p) => !onPhone.has(String(p.name || '').toLowerCase()));
    // his own folders first, then the two ways to make something new
    view.innerHTML = `${head}<div class="grid-albums stagger">${list.map(folderCard).join('')}${waiting.map(emptyCard).join('')}${plVisible.map(plCard).join('')}${folderNew}${plNew}</div>`;
    attachRail(view, list, (f) => (f.name === '(root)' ? t('rootFolder') : f.name), { selector: '[data-folder-key]' });
    hydrateArt(view);
    wireRailPeek(view);
    return;
  }

  const filter = s.filter || 'all';
  const base = filter === 'untagged' ? lib.tracks.filter((t) => !t.album)
    : filter === 'nocover' ? lib.tracks.filter((t) => !t.artId)
    : filter === 'fav' ? lib.tracks.filter((t) => t.fav)
    : lib.tracks;
  const list = sortedTracks(base, s.sort, s.sortDir);
  viewState.list = list;
  viewState.context = 'Library';
  // These four sentences live where the state is decided, not in the dictionary, so a
  // key sweep never saw them and they stayed English on an Arabic screen.
  const emptyMsg = filter === 'untagged' ? t('emptyAllTagged')
    : filter === 'nocover' ? t('emptyAllCovered')
    : filter === 'fav' ? t('emptyNoFav')
    : t('emptyNothingBody');
  view.innerHTML = list.length
    ? `${head}<div class="tracks" id="trackList"></div>`
    : `${head}<div class="empty"><h3>${t('emptyNothing')}</h3><p>${esc(emptyMsg)}</p>
        <button class="btn btn-ghost" data-filter="all">${t('showAllTracks')}</button></div>`;
  hydrateArt(view);
  const mount = $('#trackList');
  if (!mount) return;
  if (viewState.vlist) viewState.vlist.destroy();
  viewState.vlist = new VirtualList(mount, { render: (t, i) => trackRow(t, i) });
  viewState.vlist.set(list);
  attachRail(view, list, (x) => x.title);
}

function onboarding() {
  if (canNative()) return nativeOnboarding();
  return `<div class="onboard">
    <div class="onboard-kicker">Venx</div>
    <h2>${t('obTitle')}</h2>
    <p class="lede">${t('obLede')}</p>
    <div class="onboard-actions">
      <button class="btn btn-primary" data-act="import-folder"><svg class="ico"><use href="#i-folder-plus"/></svg>${t('obChooseFolder')}</button>
      <button class="btn btn-ghost" data-act="import-files"><svg class="ico"><use href="#i-upload"/></svg>${t('obPickFiles')}</button>
    </div>
    <div class="onboard-facts">
      <div class="fact"><svg class="ico"><use href="#i-lock"/></svg><div><b>${t('obFactLocal')}</b><span>${t('obFactLocalNote')}</span></div></div>
      <div class="fact"><svg class="ico"><use href="#i-spark"/></svg><div><b>${t('obFactBig')}</b><span>${t('obFactBigNote')}</span></div></div>
      <div class="fact"><svg class="ico"><use href="#i-note"/></svg><div><b>${t('obFactFree')}</b><span>${t('obFactFreeNote')}</span></div></div>
    </div>
    <div class="onboard-foot"><svg class="ico"><use href="#i-lock"/></svg><span>${t('obFoot')}</span></div>
  </div>`;
}

function nativeOnboarding() {
  return `<div class="onboard">
    <div class="onboard-kicker">Venx</div>
    <h2>${t('obPhoneTitle')}</h2>
    <p class="lede">${t('obPhoneLede')}</p>
    <div class="onboard-actions">
      <button class="btn btn-primary" data-act="import-native"><svg class="ico"><use href="#i-phone"/></svg>${t('obAllowScan')}</button>
    </div>
  </div>`;
}

// ---------- simple lists ----------
export function renderRecent() {
  const list = recentlyPlayed(200);
  viewState.list = list;
  viewState.context = t('recent');
  renderListPage(t('recent'), list, { empty: t('emptyRecent'), kicker: t('historyKicker') });
}

export function renderFavourites() {
  const list = favourites();
  viewState.list = list;
  viewState.context = 'Favourites';
  renderListPage(t('favourites'), list, { empty: t('favouritesEmpty'), kicker: t('favouritesKicker') });
}

function renderListPage(title, list, { empty, kicker } = {}) {
  const view = $('#view');
  if (!list.length) {
    view.innerHTML = `<div class="empty"><svg class="ico"><use href="#i-heart"/></svg><h3>${esc(title)}</h3><p>${esc(empty || '')}</p></div>`;
    return;
  }
  view.innerHTML = `
    <div class="lib-stats" style="margin-top:6px">${esc(kicker || '')} <span style="opacity:.4">·</span> ${fmtCount(list.length, 'track')} <span style="opacity:.4">·</span> ${fmtTime(list.reduce((n, t) => n + (t.duration || 0), 0))}</div>
    <div class="hero-actions"><button class="btn btn-primary" style="height:44px;padding:0 22px;flex:none" data-act="play-list"><svg class="ico"><use href="#i-play"/></svg>${t('playWord')}</button>
        <button class="btn btn-ghost" style="height:44px;padding:0 16px;flex:none" data-act="queue-list"><svg class="ico"><use href="#i-queue"/></svg>${t('addToQueue')}</button>
      <button class="btn btn-ghost" style="height:44px;padding:0 18px;flex:none" data-act="shuffle-list"><svg class="ico"><use href="#i-shuffle"/></svg>${t('shuffleWord')}</button></div>
    <div class="tracks" id="trackList"></div>`;
  const mount = $('#trackList');
  if (viewState.vlist) viewState.vlist.destroy();
  viewState.vlist = new VirtualList(mount, { render: (t, i) => trackRow(t, i) });
  viewState.vlist.set(list);
}

// ---------- search ----------
export function renderCatalog() {
  const view = $('#view');
  view.innerHTML = `
    <div class="section" style="margin-top:12px">
      <p style="color:var(--muted);font-size:12.5px;line-height:1.6;margin:0 0 10px">${esc(t('catalogHint'))}</p>
      <div class="cat-search">
        <input id="catInput" type="search" placeholder="${esc(t('catalogPlaceholder'))}" autocomplete="off">
        <button class="btn btn-ghost" id="catGo">${esc(t('catalogSearch'))}</button>
      </div>
      <div class="cat-filters">
        <button class="cat-chip is-on" data-cat-filter="all" aria-pressed="true">${esc(t('catFilterAll'))}</button>
        <button class="cat-chip" data-cat-filter="full" aria-pressed="false">${esc(t('catFilterFull'))}</button>
      </div>
      <p class="cat-fails" id="catFails"></p>
      <div id="catResults" class="cat-results"><div class="empty"><p>${esc(t('catalogEmpty'))}</p></div></div>
      <div class="link-add">
        <b>${esc(t('addFromLink'))}</b>
        <span>${esc(t('addFromLinkHint'))}</span>
        <div class="cat-search">
          <input id="linkInput" type="url" placeholder="${esc(t('linkPlaceholder'))}" autocomplete="off">
          <button class="btn btn-ghost" id="linkGo">${esc(t('linkAdd'))}</button>
        </div>
      </div>
    </div>`;
}

function catalogRow(r) {
  const src = SOURCES[r.source] || { short: r.source, label: r.source };
  const meta = [r.artist, r.album].filter(Boolean).join(' · ');
  const extra = [r.seconds ? `${Math.floor(r.seconds / 60)}:${String(r.seconds % 60).padStart(2, '0')}` : '', r.license || '']
    .filter(Boolean).join(' · ');
  return `
    <div class="cat-row" data-cat-id="${esc(r.id)}">
      <div class="cat-art">${r.art ? `<img src="${esc(r.art)}" alt="" loading="lazy">` : '<span class="cat-art-none"></span>'}</div>
      <div class="cat-text">
        <b dir="auto">${esc(r.title)}</b>
        <span dir="auto">${esc(meta)}</span>
        <i class="cat-badge ${r.full ? 'is-dl' : ''}">${esc(r.full ? t('catFullFile') : t('previewOnly'))}</i>
        <i class="cat-src">${esc(t('catFrom'))} ${esc(src.label)}${extra ? ` · ${esc(extra)}` : ''}</i>
      </div>
      ${r.full
        ? `<button class="cat-play" data-dl="${esc(r.id)}">${esc(t('archiveDownload'))}</button>`
        : `<button class="cat-play" data-cat-play="${esc(r.id)}">${previewing() === r.id ? esc(t('previewStop')) : esc(previewIsFull(r) ? t('previewPlayFull') : t('previewPlay'))}</button>`}
    </div>`;
}

export function renderCatalogRows() {
  const box = $('#catResults');
  if (!box) return;
  const all = viewState.catalogResults || [];
  const onlyFull = viewState.catalogFilter === 'full';
  const list = onlyFull ? all.filter((r) => r.full) : all;
  const fullCount = all.filter((r) => r.full).length;
  document.querySelectorAll('[data-cat-filter]').forEach((chip) => {
    const on = (chip.dataset.catFilter === 'full') === onlyFull;
    chip.classList.toggle('is-on', on);
    chip.setAttribute('aria-pressed', on ? 'true' : 'false');
  });
  const fullChip = document.querySelector('[data-cat-filter="full"]');
  if (fullChip) fullChip.textContent = `${t('catFilterFull')}${fullCount ? ` (${fullCount})` : ''}`;
  if (!list.length) {
    box.innerHTML = `<div class="empty"><p>${esc(onlyFull ? t('catNoFull') : t('catalogNoResults'))}</p></div>`;
    return;
  }
  // The transliterated rows are shown under their own line, never mixed in as if the
  // Arabic query had found them: it did not, and he is told what did.
  let note = '';
  let spoken = '';
  // The transliterated rows are shown under their own line, never mixed in as if the
  // Arabic query had found them: it did not, and he is told what did. Audiobooks get the
  // same treatment for the same reason - a novel is not a song.
  box.innerHTML = list.map((r) => {
    let out = '';
    if (r.translit && !note) {
      note = tf('catTranslitNote', { as: r.translit });
      out += `<div class="cat-note" dir="auto">${esc(note)}</div>`;
    }
    if (r.spoken && !spoken) {
      spoken = t('catSpokenNote');
      out += `<div class="cat-note" dir="auto">${esc(spoken)}</div>`;
    }
    return out + catalogRow(r);
  }).join('');
}

export async function runCatalogSearch(query) {
  const box = $('#catResults');
  if (!box) return;
  const q = String(query || '').trim();
  if (!q) { box.innerHTML = `<div class="empty"><p>${esc(t('catalogEmpty'))}</p></div>`; return; }
  box.innerHTML = `<div class="empty"><p>${esc(t('catalogSearch'))}…</p></div>`;
  const fails = $('#catFails');
  if (fails) fails.textContent = '';
  const { items, failed } = await searchAllSources(q);
  viewState.catalogResults = items;
  viewState.archiveResults = items.filter((r) => r.full);
  if (fails) {
    fails.textContent = failed.length
      ? t('catSourceDown').replace('{sources}', failed.map((id) => (SOURCES[id] || { short: id }).short).join(', '))
      : '';
  }
  renderCatalogRows();
}

export function renderSearch() {
  const view = $('#view');
  view.innerHTML = `
    <div class="search-field">
      <svg class="ico"><use href="#i-search"/></svg>
      <input id="searchInput" type="search" placeholder="${esc(t('searchPlaceholder'))}" autocomplete="off" spellcheck="false" value="${esc(viewState.query)}">
    </div>
    <div id="searchResults"></div>`;
  const input = $('#searchInput');
  // Typing redraws the whole result list, so it runs on a short timer rather
  // than on every key: the list still feels immediate, and a fast thumb does not
  // queue eight redraws of a four thousand track search.
  let searchTimer = null;
  input.addEventListener('input', () => {
    viewState.query = input.value;
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => { searchTimer = null; drawSearchResults(); }, 70);
  });
  if (window.matchMedia('(min-width:920px)').matches) input.focus();
  drawSearchResults();
}

function drawSearchResults() {
  const host = $('#searchResults');
  if (!host) return;
  const q = viewState.query.trim();
  if (!q) {
    const recent = recentlyPlayed(8);
    host.innerHTML = `
      <div class="section"><div class="section-head"><h2 class="section-title">${t('searchEmptyTitle')}</h2></div>
      <p style="color:var(--muted);font-size:13px;line-height:1.6">${t('searchEmptyNote')}</p></div>
      <div class="section"><div class="section-head"><h2 class="section-title">${t('searchEmptyCatalog')}</h2></div>
        <div class="chip-row">${['catTryPop', 'catTryRap', 'catTryClassic', 'catTryQuran', 'catTryPiano'].map((k) => `<button class="chip" data-cat-try="${esc(t(k))}">${esc(t(k))}</button>`).join('')}</div></div>
      ${recent.length ? `<div class="section"><div class="section-head"><h2 class="section-title">${t('recentlyPlayed')}</h2></div>
        <div class="scroller">${recent.map((t) => `<button class="card" data-track-id="${esc(t.id)}" data-ctx="recent">
          ${artBox(t, 'card-art')}
          <span class="card-title" dir="auto">${esc(t.title)}</span><span class="card-sub"><bdi dir="auto">${esc(artistLabel(t.artist))}</bdi></span></button>`).join('')}</div></div>` : ''}`;
    hydrateArt(host);
    return;
  }
  const results = search(q, 80);
  viewState.list = results;
  viewState.context = 'Search';
  if (!results.length) {
    host.innerHTML = `<div class="empty"><svg class="ico"><use href="#i-search"/></svg><h3>${t('emptyNoMatches')}</h3><p>${t('emptyNoMatchesBody')(esc(q))}</p></div>
      <div id="catSection"></div><div id="ytSection"></div>`;
    drawCatalogSection(q);
    drawYoutubeSection(q);
    return;
  }
  host.innerHTML = `<div class="lib-stats" style="margin-top:16px">${fmtCount(results.length, 'result')}</div><div class="tracks" id="trackList"></div>
    <div id="catSection"></div><div id="ytSection"></div>`;
  const mount = $('#trackList');
  if (viewState.vlist) viewState.vlist.destroy();
  viewState.vlist = new VirtualList(mount, { render: (t, i) => trackRow(t, i) });
  viewState.vlist.set(results);
  drawCatalogSection(q);
  drawYoutubeSection(q);
}

// YouTube is the part of the search that can actually be downloaded. It answers
// from the same screen so he never has to leave the app to find the song.
let ytSeq = 0;
async function drawYoutubeSection(q) {
  const host = document.getElementById('ytSection');
  if (!host) return;
  const seq = ++ytSeq;
  host.innerHTML = `<div class="section"><div class="section-head"><h2 class="section-title">${esc(t('ytSection'))}</h2></div>
    <p class="cat-note" id="ytNote">${esc(t('ytLooking'))}</p><div id="ytList" class="cat-results"></div></div>`;
  let items = [];
  try {
    const { searchYoutube } = await import('./ytsearch.js');
    items = await searchYoutube(q, 20);
  } catch { items = null; }
  if (seq !== ytSeq) return;
  const note = document.getElementById('ytNote');
  const list = document.getElementById('ytList');
  if (!list) return;
  if (items === null) { if (note) note.textContent = t('ytFailed'); return; }
  if (!items.length) { if (note) note.textContent = t('ytNone'); return; }
  if (note) note.textContent = '';
  list.innerHTML = items.map((r) => `<div class="cat-row yt-row" data-yt-id="${esc(r.id)}">
      <div class="cat-row-main"><div class="cat-row-title yt-title"><span dir="auto">${esc(r.title)}</span>${r.duration ? `<span class="yt-dur" dir="ltr">${esc(r.duration)}</span>` : ''}</div>
      ${r.channel ? `<div class="cat-row-sub"><bdi dir="auto">${esc(r.channel)}</bdi></div>` : ''}
      <div class="yt-row-note" hidden></div></div>
      <button class="chip yt-get" data-yt-get="${esc(r.id)}">${esc(t('ytGet'))}</button></div>`).join('');
  items.forEach((r) => paintYoutubeRow(r.id));
  list.querySelectorAll('[data-yt-get]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const id = btn.getAttribute('data-yt-get');
      const row = items.find((x) => x.id === id);
      if (row) startDownload(row, btn, note);
    });
  });
}

// The sites refuse the app's own WebView, so the app stops pretending otherwise:
// the tap hands the page to his browser with the video already in it, and the file
// comes back through the share sheet he already uses. The row says which of those
// things is happening, and never sits in a state that is not true.
const ytState = new Map();   // video id -> { phase, note }
const YT_PHASE = { idle: 'idle', busy: 'busy', browser: 'browser', failed: 'failed', saved: 'saved' };

function ytRowState(id) { return ytState.get(id) || { phase: YT_PHASE.idle }; }

function paintYoutubeRow(id) {
  const row = document.querySelector(`[data-yt-id="${id}"]`);
  if (!row) return;
  const st = ytRowState(id);
  const btn = row.querySelector('[data-yt-get]');
  const note = row.querySelector('.yt-row-note');
  const label = st.phase === YT_PHASE.busy ? t('ytWorking')
    : st.phase === YT_PHASE.saved ? t('ytSavedShort')
    : (st.phase === YT_PHASE.failed || st.phase === YT_PHASE.browser) ? t('ytRetry')
    : t('ytGet');
  if (btn) {
    btn.textContent = label;
    btn.disabled = st.phase === YT_PHASE.busy;
    btn.dataset.busy = st.phase === YT_PHASE.busy ? '1' : '';
  }
  if (note) {
    note.textContent = st.note || '';
    note.hidden = !st.note;
  }
  row.dataset.phase = st.phase;
}

async function startDownload(row, btn, note) {
  const st = ytRowState(row.id);
  if (st.phase === YT_PHASE.busy) return;
  if (note) note.textContent = '';
  await runChain(row, `${row.title} - ${row.channel}`, note);
}

// The chain, in order, inside a page he never sees. Every attempt says which site it
// is on, so the row is never a spinner with no story. When the list runs out the row
// says the sites refused, and the browser opens with the song already in it.
async function runChain(row, name, note) {
  const { native } = await import('./native.js');
  const { CHAIN, BROWSER_SITE } = await import('./ytsearch.js');
  const video = `https://youtu.be/${row.id}`;
  for (let i = 0; i < CHAIN.length; i++) {
    const site = CHAIN[i];
    ytState.set(row.id, { phase: YT_PHASE.busy, note: t('ytTrying')(i + 1, CHAIN.length, site.id) });
    paintYoutubeRow(row.id);
    const res = await native.fetchAudio({
      pageUrl: site.url ? site.url(row.id) : site.page,
      videoUrl: video,
      name,
      timeoutMs: 18000,
    });
    if (!res?.ok || !res.id) continue;
    for (let k = 0; k < 9; k++) {
      await new Promise((r) => setTimeout(r, 2000));
      const s = await native.audioStatus(res.id);
      if (s?.state === 'done') {
        ytState.set(row.id, { phase: YT_PHASE.saved, note: t('ytSaved') });
        paintYoutubeRow(row.id);
        try { const { refreshLibrary } = await import('./library.js'); await refreshLibrary(); } catch { /* next render picks it up */ }
        return;
      }
      if (s?.state === 'failed' || s?.state === 'error') break;
    }
  }
  // The whole list refused. Say whose fault it is, then open the page in his browser
  // with the song already in it - the route that cannot be refused.
  ytState.set(row.id, { phase: YT_PHASE.failed, note: t('ytRefused') });
  paintYoutubeRow(row.id);
  const opened = await native.openExternal(BROWSER_SITE.url(row.id));
  ytState.set(row.id, {
    phase: opened?.ok ? YT_PHASE.browser : YT_PHASE.failed,
    note: opened?.ok ? t('ytFallbackOpened') : t('ytNoBrowser'),
  });
  paintYoutubeRow(row.id);
}

// The catalog lives on this screen rather than behind a button: his library is
// a local answer and always arrives first, and the network section fills in
// under it, saying so while it looks and if it cannot be reached.
let catSeq = 0;
async function drawCatalogSection(q) {
  const host = document.getElementById('catSection');
  if (!host) return;
  const seq = ++catSeq;
  host.innerHTML = `<div class="section"><div class="section-head"><h2 class="section-title">${esc(t('catFromCatalog'))}</h2></div>
    <p class="cat-note" id="catNote">${esc(t('catLooking'))}</p><div id="catList" class="cat-results"></div></div>`;
  let items = [];
  let failed = [];
  try {
    const { searchAllSources } = await import('./catalog.js');
    ({ items, failed } = await searchAllSources(q));
    items = items.slice(0, 16);
  } catch { items = []; }
  if (seq !== catSeq) return;
  const note = document.getElementById('catNote');
  const list = document.getElementById('catList');
  if (!list) return;
  if (!items.length) {
    if (note) note.textContent = t('catNoAnswer');
    return;
  }
  const fullCount = items.filter((r) => r.full).length;
  if (note) {
    note.textContent = tf('catNoteMixed', { full: fullCount, total: items.length })
      + (failed.length ? ' ' + t('catSourceDown').replace('{sources}', failed.join(', ')) : '');
  }
  // the same row the catalog screen uses: source label, preview or full file,
  // and a download button that only exists where a real file can be fetched
  list.innerHTML = items.map(catalogRow).join('');
  viewState.catalogResults = items;
  hydrateArt(list);
}

// ---------- album / artist / folder / playlist ----------
export function albumTitleFor(key) {
  const a = albums().find((x) => x.key === key);
  return a?.album || '';
}

export function artistNameFor(key) {
  const a = artists().find((x) => x.key === key);
  return a?.artist || '';
}

export function renderAlbum(key) {
  const a = albums().find((x) => x.key === key);
  const view = $('#view');
  if (!a) { view.innerHTML = `<div class="empty"><h3>${t('emptyAlbum')}</h3></div>`; return; }
  viewState.list = a.tracks;
  viewState.context = a.album;
  view.innerHTML = `<div class="hero">
    ${artBox({ artId: a.artId, album: a.album, artist: a.artist }, 'hero-art', 'i-disc')}
    <div>
      <h2 dir="auto">${esc(a.album)}</h2>
      <div class="hero-meta">${esc(artistLabel(a.artist))}<span style="opacity:.4">·</span>${a.year ? `${esc(a.year)}<span style="opacity:.4">·</span>` : ''}${fmtCount(a.tracks.length, 'track')}<span style="opacity:.4">·</span>${fmtTime(a.duration)}</div>
      <div class="hero-actions">
        <button class="btn btn-primary" style="height:44px;padding:0 22px;flex:none" data-act="play-list"><svg class="ico"><use href="#i-play"/></svg>${t('play')}</button>
        <button class="btn btn-ghost" style="height:44px;padding:0 16px;flex:none" data-act="queue-list"><svg class="ico"><use href="#i-queue"/></svg>${t('addToQueue')}</button>
        <button class="iconbtn" data-act="shuffle-list" aria-label="${t('shuffle')}"><svg class="ico"><use href="#i-shuffle"/></svg></button>
        <button class="iconbtn" data-act="album-menu" aria-label="${t('more')}"><svg class="ico"><use href="#i-more"/></svg></button>
      </div>
    </div>
  </div>
  <div class="tracks" id="trackList" style="margin-top:22px"></div>`;
  hydrateArt(view);
  const mount = $('#trackList');
  if (viewState.vlist) viewState.vlist.destroy();
  viewState.vlist = new VirtualList(mount, { render: (t, i) => albumRow(t, i) });
  viewState.vlist.set(a.tracks);
}

export async function openMergeArtistSheet(currentName) {
  const list = artists().filter((a) => a.artist.toLowerCase() !== String(currentName).toLowerCase());
  openSheet({
    title: t('mergeArtist'),
    body: `<p class="dup-safe">${esc(t('mergeArtistHint'))}</p>
      <div class="dup-list">${list.slice(0, 200).map((a) => `
        <div class="dup-row">
          <div class="dup-text"><b dir="auto">${esc(artistLabel(a.artist))}</b><span>${esc(t('dupCount')(a.tracks.length))}</span></div>
          <button class="btn btn-ghost" data-merge-into="${esc(artistLabel(a.artist))}">${esc(t('mergeInto'))}</button>
        </div>`).join('')}</div>`,
    onMount: (host) => {
      host.addEventListener('click', async (ev) => {
        const btn = ev.target.closest('[data-merge-into]');
        if (!btn) return;
        btn.disabled = true;
        const into = btn.dataset.mergeInto;
        const n = await mergeArtists(currentName, into);
        closeSheet();
        toast(t('mergedCount')(n), 3000);
        location.hash = `#/artist/${encodeURIComponent(into.toLowerCase())}`;
        bus.emit('library', null);
      });
    },
  });
}

export function renderArtist(key) {
  const a = artists().find((x) => x.key === key);
  const view = $('#view');
  if (!a) { view.innerHTML = `<div class="empty"><h3>${t('emptyArtist')}</h3></div>`; return; }
  viewState.list = sortedTracks(a.tracks, 'album', 'asc');
  viewState.context = a.artist;
  const albs = albums().filter((al) => a.tracks.some((t) => t.albumKey === al.key));
  view.innerHTML = `<div class="hero">
    ${artBox({ artId: a.artId, album: a.artist, artist: a.artist }, 'hero-art round', 'i-person')}
    <div>
      <h2 dir="auto">${esc(artistLabel(a.artist))}</h2>
      <div class="hero-meta">${fmtCount(a.tracks.length, 'track')}<span style="opacity:.4">·</span>${fmtCount(albs.length, 'album')}</div>
      <div class="hero-actions">
        <button class="btn btn-primary" style="height:44px;padding:0 22px;flex:none" data-act="play-list"><svg class="ico"><use href="#i-play"/></svg>${t('play')}</button>
        <button class="btn btn-ghost" style="height:44px;padding:0 16px;flex:none" data-act="queue-list"><svg class="ico"><use href="#i-queue"/></svg>${t('addToQueue')}</button>
        <button class="iconbtn" data-act="shuffle-list" aria-label="${t('shuffle')}"><svg class="ico"><use href="#i-shuffle"/></svg></button>
        <button class="iconbtn" data-act="merge-artist" data-name="${esc(artistLabel(a.artist))}" aria-label="${esc(t('mergeArtist'))}"><svg class="ico"><use href="#i-plus"/></svg></button>
      </div>
    </div>
  </div>
  <section class="section"><div class="section-head"><h2 class="section-title">${t('albums')}</h2></div>
    <div class="scroller">${albs.map(albumCard).join('')}</div></section>
  <section class="section"><div class="section-head"><h2 class="section-title">${t('allTracks')}</h2></div>
    <div class="tracks" id="trackList"></div></section>`;
  hydrateArt(view);
  const mount = $('#trackList');
  if (viewState.vlist) viewState.vlist.destroy();
  viewState.vlist = new VirtualList(mount, { render: (t, i) => trackRow(t, i) });
  viewState.vlist.set(viewState.list);
}

export function renderGenre(key) {
  const all = lib.tracks.filter((t) => ((t.genre || '').trim() || tr('unknownGenre')) === key);
  const list = sortedTracks(all, 'artist', 'asc');
  viewState.list = list;
  viewState.context = key;
  view.innerHTML = `<div class="lib-stats" style="margin-top:6px">${esc(key)} · ${fmtCount(list.length, 'track')}</div>
    <div class="hero-actions"><button class="btn btn-primary" style="height:44px;padding:0 22px;flex:none" data-act="play-list"><svg class="ico"><use href="#i-play"/></svg>${t('play')}</button>
        <button class="btn btn-ghost" style="height:44px;padding:0 16px;flex:none" data-act="queue-list"><svg class="ico"><use href="#i-queue"/></svg>${t('addToQueue')}</button></div>
    <div class="tracks" id="trackList"></div>`;
  const mount = $('#trackList');
  if (viewState.vlist) viewState.vlist.destroy();
  viewState.vlist = new VirtualList(mount, { render: (t, i) => trackRow(t, i) });
  viewState.vlist.set(list);
}

export function renderFolder(key) {
  const f = folders().find((x) => x.key === key);
  const view = $('#view');
  if (!f) { view.innerHTML = `<div class="empty"><h3>${t('emptyFolder')}</h3></div>`; return; }
  const list = sortedTracks(f.tracks, 'title', 'asc');
  viewState.list = list;
  viewState.context = f.folder;
  view.innerHTML = `<div class="lib-stats" style="margin-top:6px">${esc(f.folder)} <span style="opacity:.4">·</span> ${fmtCount(list.length, 'track')}</div>
    <div class="hero-actions"><button class="btn btn-primary" style="height:44px;padding:0 22px;flex:none" data-act="play-list"><svg class="ico"><use href="#i-play"/></svg>${t('play')}</button>
        <button class="btn btn-ghost" style="height:44px;padding:0 16px;flex:none" data-act="queue-list"><svg class="ico"><use href="#i-queue"/></svg>${t('addToQueue')}</button></div>
    <div class="tracks" id="trackList"></div>`;
  const mount = $('#trackList');
  if (viewState.vlist) viewState.vlist.destroy();
  viewState.vlist = new VirtualList(mount, { render: (t, i) => trackRow(t, i) });
  viewState.vlist.set(list);
}

export async function renderPlaylist(id) {
  const pls = await listPlaylists();
  const p = pls.find((x) => x.id === id);
  const view = $('#view');
  if (!p) { view.innerHTML = `<div class="empty"><h3>${t('emptyPlaylist')}</h3></div>`; return; }
  const list = p.trackIds.map((tid) => lib.byId.get(tid)).filter(Boolean);
  viewState.list = list;
  viewState.context = p.name;
  view.innerHTML = `<div class="hero"><div>
      <h2 style="font-size:40px">${esc(p.name)}</h2>
      <div class="hero-meta">${fmtCount(list.length, 'track')}<span style="opacity:.4">·</span>${fmtTime(list.reduce((n, t) => n + (t.duration || 0), 0))}<span style="opacity:.4">·</span>${p.smart ? t('smartFillsItself') : t('playlistOnlyInApp')}</div>
      ${p.smart ? `<div class="smart-line"><svg class="ico"><use href="#i-spark"/></svg><span dir="auto">${esc(describeRules(p.smart))}</span>
        <button class="linkbtn" data-act="playlist-menu" data-id="${esc(p.id)}">${esc(t('smartEdit'))}</button></div>` : ''}
      <div class="hero-actions">
        <button class="btn btn-primary" style="height:44px;padding:0 22px;flex:none" data-act="play-list"><svg class="ico"><use href="#i-play"/></svg>${t('play')}</button>
        <button class="btn btn-ghost" style="height:44px;padding:0 16px;flex:none" data-act="queue-list"><svg class="ico"><use href="#i-queue"/></svg>${t('addToQueue')}</button>
        <button class="iconbtn" data-act="playlist-menu" data-id="${esc(p.id)}" aria-label="${t('more')}"><svg class="ico"><use href="#i-more"/></svg></button>
      </div></div></div>
    <div class="tracks" id="trackList"></div>`;
  const mount = $('#trackList');
  if (viewState.vlist) viewState.vlist.destroy();
  viewState.vlist = new VirtualList(mount, { render: (t, i) => trackRow(t, i) });
  viewState.vlist.set(list);
}


// ---------- listening ----------
// Built only from what the app already records: a play count and when it was
// last played. Nothing here is invented, and an empty history says so.
export function renderStats() {
  const view = $('#view');
  const st = listeningStats();
  // a span a person reads: minutes under an hour, hours and minutes above it
  const span = (totalMinutes) => (totalMinutes < 60
    ? `${totalMinutes} ${t('spanMinShort')}`
    : `${Math.floor(totalMinutes / 60)} ${t('spanHourShort')} ${totalMinutes % 60} ${t('spanMinShort')}`);
  const mins = Math.round(st.hours * 60);
  const hours = span(mins);
  const librarySpan = span(Math.round(st.librarySeconds / 60));
  if (!st.played) {
    view.innerHTML = `<div class="empty"><h3>${t('statsEmpty')}</h3><p>${t('statsEmptyHint')}</p></div>`;
    return;
  }
  const tile = (n, label, extra = '') => `<div class="stat-tile${extra}"><b>${n}</b><span>${label}</span></div>`;
  const maxPlays = st.topTracks[0]?.playCount || 1;
  view.innerHTML = `
    <div class="stat-grid">
      ${tile(st.totalPlays.toLocaleString(), t('statPlays'))}
      ${tile(st.played.toLocaleString(), t('statTracksPlayed'))}
      ${tile(hours, t('statHoursListened'), ' is-time')}
    </div>
    <p class="stat-note">${esc(tf('statsLibraryLine', { tracks: st.libraryTracks, span: librarySpan }))}</p>
    ${st.untimed ? `<p class="stat-note">${esc(t('statsNotTimed'))}</p>` : ''}
    <button class="btn btn-ghost" data-recap-live style="margin:10px 0 0">${esc(t('recapOpen'))}</button>
    <section class="section">
      <div class="section-head"><h2 class="section-title">${t('mostPlayed')}</h2></div>
      <div class="stat-list">
        ${st.topTracks.map((tr, i) => `<button class="stat-row" data-track-id="${esc(tr.id)}" data-ctx="stats">
          <span class="stat-num">${i + 1}</span>
          <span class="track-meta"><span class="track-name" dir="auto">${esc(tr.title)}</span>
            <span class="track-sub" dir="auto">${esc(artistLabel(tr.artist))}</span></span>
          <span class="stat-count">${tr.playCount}</span>
          <span class="stat-bar" style="--w:${Math.round((tr.playCount / maxPlays) * 100)}%"></span>
        </button>`).join('')}
      </div>
    </section>
    <section class="section">
      <div class="section-head"><h2 class="section-title">${t('topArtists')}</h2></div>
      <div class="stat-list">
        ${st.topArtists.map((a, i) => `<button class="stat-row" data-artist-key="${esc(a.name.toLowerCase())}">
          <span class="stat-num">${i + 1}</span>
          <span class="track-meta"><span class="track-name" dir="auto">${esc(a.name)}</span>
            <span class="track-sub">${tracksLabel(a.tracks)}</span></span>
          <span class="stat-count">${a.plays}</span>
        </button>`).join('')}
      </div>
    </section>
    <section class="section">
      <div class="section-head"><h2 class="section-title">${t('statsTopAlbums')}</h2></div>
      <div class="stat-list">
        ${(st.topAlbums || []).map((a, i) => `<button class="stat-row" data-album-key="${esc(a.key)}">
          <span class="stat-num">${i + 1}</span>
          <span class="track-meta"><span class="track-name" dir="auto">${esc(a.name)}</span>
            <span class="track-sub" dir="auto">${esc(artistLabel(a.artist))} · ${tracksLabel(a.tracks)}</span></span>
          <span class="stat-count">${a.plays}</span>
        </button>`).join('')}
      </div>
    </section>
    <section class="section" id="statMonths">
      <div class="section-head"><h2 class="section-title">${t('statsByMonth')}</h2></div>
      <div class="stat-list" id="statMonthList"></div>
      <p class="stat-note" id="statMonthNote"></p>
    </section>
    <section class="section" id="statReports"></section>
    <section class="section">
      <button class="settings-row" data-act="clear-history">
        <span class="settings-text"><b>${t('clearHistory')}</b><span>${t('clearHistoryHint')}</span></span>
      </button>
    </section>
    <div style="height:20px"></div>`;
  drawListenReports();
  drawMonths();
}

// Listening by month, from the buckets the player writes as it plays. The note
// under it says where the history starts, because a chart that silently begins
// three weeks ago would read as "you listened to nothing before that".
export async function drawMonths() {
  const list = document.querySelector('#statMonthList');
  const note = document.querySelector('#statMonthNote');
  if (!list) return;
  try {
    const { getMonths, monthRows } = await import('./history.js');
    const rows = monthRows(await getMonths());
    if (!rows.length) {
      list.innerHTML = `<p class="ef-note">${esc(t('statsMonthEmpty'))}</p>`;
    } else {
      const span = (ms) => {
        const mins = Math.round((Number(ms) || 0) / 60000);
        return mins < 60 ? `${mins} ${t('spanMinShort')}` : `${Math.floor(mins / 60)} ${t('spanHourShort')} ${mins % 60} ${t('spanMinShort')}`;
      };
      list.innerHTML = rows.slice(0, 12).map((r) => `<div class="stat-row">
        <span class="track-meta"><span class="track-name">${esc(r.month)}</span>
          <span class="track-sub">${esc(tf('statsMonthRow', { plays: r.plays, span: span(r.ms) }))}</span></span>
        <span class="stat-count">${r.plays}</span>
      </div>`).join('');
    }
    if (note) note.textContent = t('statsMonthGap');
  } catch { /* a history that cannot be read changes nothing else on the screen */ }
}

// Saved months are the record of listening that has already been cleared, so
// they stay readable after the counters go back to zero.
export async function drawListenReports() {
  const box = document.querySelector('#statReports');
  if (!box) return;
  const { listenReports } = await import('./library.js');
  const reports = await listenReports();
  if (!reports.length) { box.innerHTML = ''; return; }
  const span = (ms) => {
    const m = Math.round(ms / 60000);
    return m < 60 ? `${m} ${t('spanMinShort')}` : `${Math.floor(m / 60)} ${t('spanHourShort')} ${m % 60} ${t('spanMinShort')}`;
  };
  box.innerHTML = `
    <div class="section-head"><h2 class="section-title">${t('pastMonths')}</h2></div>
    <div class="stat-list">
      ${reports.map((r) => `<button class="stat-row" data-recap="${esc(r.month)}">
        <span class="track-meta"><span class="track-name">${esc(r.month)}</span>
          <span class="track-sub">${esc(tf('reportLine', { plays: r.plays, tracks: r.tracks, span: span(r.listenMs) }))}</span></span>
        <span class="stat-count">›</span>
      </button>`).join('')}
    </div>`;
}

// ---------- monthly recap ----------
// A month of real measured listening on one card he can screenshot. Every
// number comes from a play that happened; a thin month says so instead of
// padding itself.
function monthLabel(month) {
  const [y, m] = String(month || '').split('-').map(Number);
  if (!y || !m) return month || '';
  try {
    const ar = (document.documentElement.getAttribute('lang') || 'en').startsWith('ar');
    return new Intl.DateTimeFormat(ar ? 'ar-EG' : 'en-GB', { month: 'long', year: 'numeric' })
      .format(new Date(Date.UTC(y, m - 1, 15)));
  } catch { return month; }
}

function currentMonthReport() {
  const st = listeningStats();
  return {
    month: cairoMonth(),
    plays: st.totalPlays,
    tracks: st.played,
    listenMs: Math.round(st.hours * 3600000),
    topTracks: st.topTracks.slice(0, 5).map((x) => ({ title: x.title, artist: x.artist || '', plays: x.playCount || 0 })),
    topArtists: st.topArtists.slice(0, 5).map((a) => ({ name: a.name, plays: a.plays })),
    live: true,
  };
}

export async function renderRecap(month) {
  const view = $('#view');
  view.innerHTML = '<div id="recapMount"></div>';
  const { renderStory } = await import('./recap.js');
  await renderStory(document.querySelector('#recapMount'), month, { onClose: () => { location.hash = '#/stats'; } });
}

// ---------- settings ----------
function autoPlaySummary(s) {
  const ap = s.autoPlay || {};
  const on = [];
  if (ap.wired) on.push(t('autoPlayWired'));
  if (ap.bluetooth) on.push(t('autoPlayBluetooth'));
  return on.length ? on.join(' · ') : t('autoPlayOff');
}

export function coverLineFor() { return coverLine(); }

function coverLine() {
  const list = libState.tracks || [];
  const total = list.length;
  if (!total) return t('coverJobHint');
  const withArt = list.filter((x) => !!x.artId).length;
  const pct = Math.round((withArt / total) * 100);
  const fmt = t('coverJobProgress');
  const line = typeof fmt === 'function' ? fmt(withArt, total, pct) : `${withArt}/${total} (${pct}%)`;
  return `${line} · ${t('coverJobHint')}`;
}

function loudLine() {
  const measured = (libState.tracks || []).filter((x) => typeof x.loudDb === 'number').length;
  const total = (libState.tracks || []).length;
  if (!total) return '';
  const pct = Math.round((measured / total) * 100);
  const waiting = loudWaiting && measured < total;
  return waiting ? `${measured}/${total} (${pct}%) · ${t('analyseWaitingShort')}` : `${measured}/${total} (${pct}%)`;
}

export async function openFillTagsSheet(onlyIds = null) {
  const { proposeTagFills, applyTagFills } = await import('./library.js');
  let proposals = proposeTagFills();
  if (onlyIds && onlyIds.length) {
    const want = new Set(onlyIds);
    proposals = proposals.filter((p) => want.has(p.id));
  }
  if (!proposals.length) { toast(t('fillTagsNone')); return; }
  const sample = proposals.slice(0, 6).map((p) => {
    const tr = lib.byId.get(p.id);
    return `<div class="dup-row"><div class="dup-text"><b dir="auto">${esc(tr?.title || '')}</b>
      <span dir="auto">${esc(Object.entries(p.patch).map(([k, v]) => `${k}: ${v}`).join(' · '))}</span></div></div>`;
  }).join('');
  openSheet({
    title: t('fillTags'),
    body: `<p class="dup-safe">${esc(t('fillTagsCount')(proposals.length))}</p>
      <p class="dup-safe">${esc(t('fillTagsSafety'))}</p>
      <div class="dup-list">${sample}</div>
      <button class="btn btn-primary" id="fillGo" style="width:100%;height:46px;margin-top:14px">${esc(t('fillTagsGo')(proposals.length))}</button>`,
    onMount: (host) => {
      host.querySelector('#fillGo')?.addEventListener('click', async () => {
        const n = await applyTagFills(proposals);
        closeSheet();
        toast(t('fillTagsDone')(n), 5000);
        await render();
      });
    },
  });
}

// Set from the job's own state each time Settings paints, so a counter that is
// not moving says why instead of looking broken.
let loudWaiting = false;

export async function renderSettings() {
  const view = $('#view');
  try {
    const { jobState } = await import('./loudjob.js');
    const js = await jobState();
    loudWaiting = !!(js && js.waitingForPlayback);
  } catch { loudWaiting = false; }
  let tagUndoLine = '';
  try {
    const { tagUndoState } = await import('./library.js');
    const u = await tagUndoState();
    if (u) tagUndoLine = t('undoTagsLine')(u.items.length);
  } catch { /* no undo is fine */ }
  // Paint at once. A tab that waits on three reads before it shows anything
  // looks broken whenever one of them is slow, and on a large library it is.
  view.innerHTML = `<div class="set-group"><h3>${t('appearance')}</h3>
    <div class="set-card"><div class="set-row"><svg class="ico"><use href="#i-settings"/></svg>
      <span class="set-row-text"><b>${t('settings')}</b><span>…</span></span></div></div></div>`;
  let s = {};
  let st = { tracks: 0, albums: 0, duration: 0 };
  let pls = [];
  try { s = (await getSettings()) || {}; } catch (e) { console.warn('settings', e); }
  try { st = stats(); } catch (e) { console.warn('stats', e); }
  try { pls = await listPlaylists(); } catch (e) { console.warn('playlists', e); }
  const themes = [['ink', t('themeInk'), '#0b0b10', '#f4f1ea', '#ce9e60'], ['amoled', t('themeAmoled'), '#000000', '#ffffff', '#deb06e'], ['porcelain', t('themePorcelain'), '#f2eee5', '#16140f', '#b06a2c'], ['dune', t('themeDune'), '#15100b', '#f6ead6', '#d6964e'], ['tide', t('themeTide'), '#06121a', '#e8f2f4', '#68beb2'], ['system', t('themeAuto'), '#2a2a31', '#dcd8cf', '#ce9e60']];
  view.innerHTML = `
    <div class="set-index">
      ${[['g-look', t('appearance')], ['g-library', t('libraryGroup')], ['g-play', t('playbackGroup')], ['g-device', t('deviceGroup')], ['g-about', t('about')]]
        .map(([id, label]) => `<button class="set-chip" data-goto="${id}">${esc(label)}</button>`).join('')}
    </div>
    <div class="set-group" id="g-look"><h3>${t('appearance')}</h3>
      <div class="set-card">
        <div class="theme-grid">
          ${themes.map(([k, label, bg, fg, ac]) => `<button class="theme-tile ${s.theme === k ? 'is-on' : ''}" data-theme-set="${k}">
            <span class="theme-swatch" style="background:${bg}"><i style="background:${fg};width:70%"></i><i style="background:${fg};width:45%"></i><i style="background:${ac};width:30%"></i></span>
            <span class="theme-name">${label}</span></button>`).join('')}
        </div>
        <div class="accent-row">
          <span class="accent-label">${t('language')}</span>
          ${[['ar', 'العربية'], ['en', 'English']].map(([k, label]) => `<button class="accent-chip ${(s.lang || 'ar') === k ? 'is-on' : ''}" data-act="set-lang" data-lang="${k}" style="width:auto;padding:0 14px;border-radius:999px;font-size:12.5px;color:var(--text-dim)">${label}</button>`).join('')}
        </div>
        <button class="set-row accent-cover" data-act="set-accent" data-accent-set="art">
          <span class="ac-swatch ac-art"></span>
          <span class="set-row-text"><b>${t('accentArt')}</b><span>${t('accentArtHint')}</span></span>
          <span class="switch ${(s.accent || 'art') === 'art' ? 'is-on' : ''}"></span>
        </button>
        <div class="accent-row accent-pick">
          <span class="accent-label">${t('accentFixed')}</span>
          ${[['theme', t('accentTheme')], ['blue', t('accentBlue')], ['brass', t('accentBrass')], ['rose', t('accentRose')], ['moss', t('accentMoss')], ['ice', t('accentIce')], ['clay', t('accentClay')]]
            .map(([k, label]) => {
              const cur = s.accent || 'art';
              const on = k === 'theme' ? (cur === 'theme' || cur === 'auto') : cur === k;
              return `<button class="accent-chip ${on ? 'is-on' : ''}" data-act="set-accent" data-accent-set="${k}" title="${label}"><i class="ac-${k}"></i><span class="ac-name">${label}</span></button>`;
            }).join('')}
        </div>
        <button class="set-row" data-act="seek-chooser">
          <svg class="ico"><use href="#i-speed"/></svg>
          <span class="set-row-text"><b>${t('seekControl')}</b><span>${tf('seekHint', { n: STYLES.length })}</span></span>
          <span class="val">${t((STYLES.find((x) => x.id === (s.seek || 'bar')) || STYLES[0]).label)}</span>
        </button>
        <div class="set-row" style="display:block">
          <b style="font-size:14px;font-weight:500">${t('layoutLabel')}</b>
          <div class="layout-pick">
            <button class="layout-tile ${(s.layout || 'cover') === 'cover' ? 'is-on' : ''}" data-layout-set="cover">
              <span class="layout-mock"><i class="lm-art"></i><i class="lm-line"></i><i class="lm-line short"></i><i class="lm-bar"></i></span>
              <span>${t('layoutCover')}</span></button>
            <button class="layout-tile ${s.layout === 'console' ? 'is-on' : ''}" data-layout-set="console">
              <span class="layout-mock compact"><i class="lm-art sm"></i><i class="lm-line"></i><i class="lm-line short"></i><i class="lm-bar"></i><i class="lm-line"></i></span>
              <span>${t('layoutConsole')}</span></button>
          </div>
        </div>
        <button class="set-row" data-act="wifi-transfer">
          <svg class="ico"><use href="#i-folder-plus"/></svg>
          <span class="set-row-text"><b>${t('wifiTitle')}</b><span>${t('wifiHint')}</span></span>
        </button>
        <button class="set-row" data-act="autoplay">
          <svg class="ico"><use href="#i-volume"/></svg>
          <span class="set-row-text"><b>${t('autoPlay')}</b><span>${t('autoPlayHint')}</span></span>
          <span class="set-row-end">${autoPlaySummary(s)}</span>
        </button>
        <button class="set-row" data-act="duplicates">
          <svg class="ico"><use href="#i-note"/></svg>
          <span class="set-row-text"><b>${t('duplicates')}</b><span>${t('duplicatesHint')}</span></span>
          <span class="set-row-end">${dupSummary().groups || ''}</span>
        </button>
        <button class="set-row" data-act="backups">
          <svg class="ico"><use href="#i-folder-plus"/></svg>
          <span class="set-row-text"><b>${t('backupsTitle')}</b><span>${t('backupsHint')}</span></span>
        </button>
        <button class="set-row" data-act="backup">
          <svg class="ico"><use href="#i-folder-plus"/></svg>
          <span class="set-row-text"><b>${t('backup')}</b><span>${t('backupHint')}</span></span>
        </button>
        <button class="set-row" data-act="restore">
          <svg class="ico"><use href="#i-folder-plus"/></svg>
          <span class="set-row-text"><b>${t('restore')}</b><span>${t('restoreHint')}</span></span>
        </button>
        <button class="set-row" data-act="toggle-normalise">
          <svg class="ico"><use href="#i-eq"/></svg>
          <span class="set-row-text"><b>${t('normalise')}</b><span>${t('normaliseHint')}</span></span>
          <span class="switch ${s.normalise === false ? '' : 'is-on'}"></span>
        </button>
        <button class="set-row" data-act="analyse-audio">
          <svg class="ico"><use href="#i-note"/></svg>
          <span class="set-row-text"><b>${t('analyseAudio')}</b><span id="loudProgress">${esc(loudLine(s))}</span></span>
          <span class="switch ${s.analyseRunning ? 'is-on' : ''}"></span>
        </button>
        <button class="set-row" data-act="update-check"><svg class="ico"><use href="#i-cloud"/></svg>
          <span class="set-row-text"><b>${t('updateCheck')}</b><span>${esc(tf('updateCurrent', { version: (window.__venxVersion && window.__venxVersion.name) || '' }))}</span></span></button>
        <button class="set-row" data-act="lookup-info"><svg class="ico"><use href="#i-search"/></svg>
          <span class="set-row-text"><b>${t('lookupInfo')}</b><span>${t('lookupHint')}</span></span></button>
        <button class="set-row" data-act="toggle-lookups">
          <svg class="ico"><use href="#i-cloud"/></svg>
          <span class="set-row-text"><b>${t('onlineLookups')}</b><span>${t('onlineLookupsHint')}</span></span>
          <span class="switch ${s.onlineLookups === false ? '' : 'is-on'}"></span>
        </button>
        <button class="set-row" data-act="toggle-normalise">
          <svg class="ico"><use href="#i-eq"/></svg>
          <span class="set-row-text"><b>${t('normalise')}</b><span>${t('normaliseHint')}</span></span>
          <span class="switch ${s.normalise === false ? '' : 'is-on'}"></span>
        </button>
        <button class="set-row" data-act="fill-tags">
          <svg class="ico"><use href="#i-note"/></svg>
          <span class="set-row-text"><b>${t('fillTags')}</b><span>${t('fillTagsHint')}</span></span>
        </button>
        <button class="set-row" data-act="undo-tags" ${tagUndoLine ? '' : 'hidden'}>
          <svg class="ico"><use href="#i-refresh"/></svg>
          <span class="set-row-text"><b>${t('undoTags')}</b><span>${tagUndoLine || ''}</span></span>
        </button>
        <button class="set-row" data-act="refresh-library">
          <svg class="ico"><use href="#i-library"/></svg>
          <span class="set-row-text"><b>${t('refreshLib')}</b><span>${t('refreshLibHint')}</span></span>
        </button>
        <button class="set-row" data-act="fetch-covers">
          <svg class="ico"><use href="#i-note"/></svg>
          <span class="set-row-text"><b>${t('coverJobStart')}</b><span id="coverProgress">${esc(coverLine())}</span></span>
        </button>
        <button class="set-row" data-act="clear-covers">
          <svg class="ico"><use href="#i-trash"/></svg>
          <span class="set-row-text"><b>${t('clearCovers')}</b><span>${t('clearCoversHint')}</span></span>
        </button>
        <button class="set-row" data-act="toggle-calls">
          <svg class="ico"><use href="#i-phone"/></svg>
          <span class="set-row-text"><b>${t('hideCalls')}</b><span>${t('hideCallsHint')}</span></span>
          <span class="switch ${s.hideCalls === false ? '' : 'is-on'}"></span>
        </button>
        <button class="set-row" data-act="toggle-motion">
          <svg class="ico"><use href="#i-spark"/></svg>
          <span class="set-row-text"><b>${t('motion')}</b><span>${t('motionHint')}</span></span>
          <span class="switch ${s.npMotion === false ? '' : 'is-on'}"></span>
        </button>
      </div>
    </div>

    <div class="set-group" id="g-library"><h3>${t('libraryGroup')}</h3>
      <div class="set-card">
        <div class="set-row"><svg class="ico"><use href="#i-note"/></svg>
          <span class="set-row-text"><b>${fmtCount(st.tracks, 'track')}</b><span>${fmtCount(st.albums, 'album')} · ${fmtTime(st.seconds)} · ${tf('withArtwork', { n: st.art.toLocaleString() })}</span></span></div>
        ${lib.sources.map((src) => `<button class="set-row" data-act="forget-source" data-id="${esc(src.id)}">
          <svg class="ico"><use href="#i-folder-plus"/></svg>
          <span class="set-row-text"><b>${esc(src.name)}</b><span>${src.kind === 'native' ? t('srcNative') : src.kind === 'dir' ? t('srcFolder') : t('srcPicked')}</span></span>
          <span class="val">${t('remove')}</span></button>`).join('')}
        <button class="set-row" data-act="cleanup"><svg class="ico"><use href="#i-spark"/></svg>
          <span class="set-row-text"><b>${t('setNameUntagged')}</b><span>${(() => { const n = lib.tracks.filter((x) => !x.album).length; return tf('setUntaggedCount', { n: n.toLocaleString() }); })()}</span></span>
          <span class="val">${t('open')}</span></button>
        <button class="set-row" data-act="import-folder"><svg class="ico"><use href="#i-folder-plus"/></svg>
          <span class="set-row-text"><b>${t('setAddFolder')}</b><span>${t('setAddFolderNote')}</span></span></button>
        <button class="set-row" data-act="import-files"><svg class="ico"><use href="#i-upload"/></svg>
          <span class="set-row-text"><b>${t('setPickFiles')}</b><span>${t('setPickFilesNote')}</span></span></button>
        ${canNative() ? `<button class="set-row" data-act="import-native"><svg class="ico"><use href="#i-phone"/></svg>
          <span class="set-row-text"><b>${t('scanDevice')}</b><span>${t('scanDeviceNote')}</span></span></button>` : ''}
      </div>
    </div>

    <div class="set-group" id="g-play"><h3>${t('playbackGroup')}</h3>
      <div class="set-card">
        <button class="set-row" data-act="eq-sheet"><svg class="ico"><use href="#i-eq"/></svg>
          <span class="set-row-text"><b>${t('setEqualiser')}</b><span>${t('setEqualiserNote')}</span></span>
          <span class="val">${s.eq?.enabled ? t('on') : t('off')}</span></button>
        <button class="set-row" data-act="speed-sheet"><svg class="ico"><use href="#i-speed"/></svg>
          <span class="set-row-text"><b>${t('setSpeed')}</b><span>${t('setSpeedNote')}</span></span>
          <span class="val">${player.rate}×</span></button>
        <button class="set-row" data-act="crossfade-sheet"><svg class="ico"><use href="#i-eq"/></svg>
          <span class="set-row-text"><b>${t('crossfade')}</b><span>${t('crossfadeHint')}</span></span>
          <span class="val">${player.crossfade ? `${player.crossfade}s` : t('off')}</span></button>
        <button class="set-row" data-act="sleep-sheet"><svg class="ico"><use href="#i-moon"/></svg>
          <span class="set-row-text"><b>${t('setSleep')}</b><span>${t('setSleepNote')}</span></span>
          <span class="val">${player.sleep ? t('on') : t('off')}</span></button>
      </div>
    </div>

    <div class="set-group" id="g-device"><h3>${t('deviceGroup')}</h3>
      <div class="set-card">
        <button class="set-row" data-act="crash-log"><svg class="ico"><use href="#i-x"/></svg>
          <span class="set-row-text"><b>${t('lastCrash')}</b><span>${t('lastCrashHint')}</span></span></button>
        <button class="set-row" data-act="diagnostics"><svg class="ico"><use href="#i-phone"/></svg>
          <span class="set-row-text"><b>${t('deviceCheck')}</b><span>${t('deviceHint')}</span></span></button>
        <button class="set-row" data-act="clear-library"><svg class="ico"><use href="#i-trash"/></svg>
          <span class="set-row-text"><b style="color:#e0674f">${t('setClearLibrary')}</b><span>${t('setClearLibraryNote')}</span></span></button>
      </div>
    </div>
    <div class="set-group" id="g-about"><h3>${t('about')}</h3>
      <div class="set-card">
        <div class="set-row"><svg class="ico"><use href="#i-spark"/></svg>
          <span class="set-row-text"><b>Venx ${(window.__venxVersion && window.__venxVersion.name) || ''}</b><span>${t('setAboutTagline')}</span></span></div>
        <div class="set-row"><svg class="ico"><use href="#i-lock"/></svg>
          <span class="set-row-text"><b>${t('setPrivacyTitle')}</b><span>${t('setPrivacyNote')}</span></span></div>
        ${pls.length ? `<div class="set-row"><svg class="ico"><use href="#i-queue"/></svg>
          <span class="set-row-text"><b>${fmtCount(pls.length, 'playlist')}</b><span>${esc(pls.map((p) => p.name).slice(0, 4).join(', '))}</span></span></div>` : ''}
      </div>
    </div>

    <div style="height:20px"></div>`;
  // the section strip has to know where the title bar ends, or it parks itself
  // under it and the header's blur shows the chips through
  requestAnimationFrame(() => {
    const bar = document.querySelector('.topbar');
    if (bar) document.documentElement.style.setProperty('--topbar-h', `${Math.round(bar.getBoundingClientRect().height)}px`);
  });
}

// ---------- player bar + now playing ----------
// A title and an artist line that both end in an ellipsis read as broken rather than
// as a long name. The mini player gives up the parenthetical first - "Zalam Kadaba"
// is the name, "From The TV Series ..." is the description - and the artist line
// below keeps its full width.
const LONG_NAME = /\s+[-–—]\s+|\s*[\(\[（]\s*/;
function shortForBar(title) {
  const s = String(title || '').trim();
  if (s.length <= 22) return s;
  const parts = s.split(LONG_NAME);
  const head = (parts[0] || '').trim().replace(/[\s,;:]+$/, '');
  return head.length >= 6 ? head : s;
}

export function renderPlayerBar() {
  const bar = $('#playerbar');
  const t = player.current;
  if (!t) { bar.hidden = true; return; }
  bar.hidden = false;
  $('#pbTitle').textContent = shortForBar(t.title);
  updateSleepChip();
  $('#pbArtist').textContent = [t.artist, t.album].filter(Boolean).join(' · ');
  const art = $('#pbArt');
  if (t.artId) {
    ensureArt(t.artId).then((url) => {
      if (url && player.current?.id === t.id) art.innerHTML = `<img src="${url}" alt="">`;
    });
  } else {
    art.className = 'pb-art art-ph';
    art.style.setProperty('--ph-h', phFor(`${t.album || ''}${t.artist || ''}`));
    art.innerHTML = `<span dir="auto">${esc(initialsFor(t))}</span>`;
  }
  syncButtons();
}

export function syncButtons() {
  const playing = player.playing;
  // while a track is opening, the button says so: the tap already switched the
  // screen, and a pause icon over silence is the lie he reported
  const loading = !!player.loading;
  const setIcon = (btn, id) => { const u = btn?.querySelector('use'); if (u) u.setAttribute('href', `#${id}`); };
  setIcon($('#pbPlay'), loading ? 'i-play' : playing ? 'i-pause' : 'i-play');
  setIcon($('#npPlay'), loading ? 'i-play' : playing ? 'i-pause' : 'i-play');
  $('#pbPlay')?.classList.toggle('is-loading', loading);
  $('#npPlay')?.classList.toggle('is-loading', loading);
  $('#pbPlay')?.setAttribute('aria-label', loading ? t('ariaLoading') : playing ? t('pause') : t('play'));
  $('#npPlay')?.setAttribute('aria-label', loading ? t('ariaLoading') : playing ? t('pause') : t('play'));

  // the cover shrinks when paused, the way the player he pointed at does
  $('#np')?.classList.toggle('is-paused', !playing && !loading);

  $('#pbShuffle')?.classList.toggle('is-on', player.shuffle);
  $('#npShuffle')?.classList.toggle('is-on', player.shuffle);
  $('#pbRepeat')?.classList.toggle('is-on', player.repeat !== 'off');
  $('#npRepeat')?.classList.toggle('is-on', player.repeat !== 'off');
  setIcon($('#pbRepeat'), player.repeat === 'one' ? 'i-repeat-one' : 'i-repeat');
  setIcon($('#npRepeat'), player.repeat === 'one' ? 'i-repeat-one' : 'i-repeat');

  const fav = !!player.current?.fav;
  $('#pbLike')?.classList.toggle('is-on', fav);
  $('#npLike')?.classList.toggle('is-on', fav);
  const use = $('#pbLike use'); if (use) use.setAttribute('href', fav ? '#i-heart-fill' : '#i-heart');
  const use2 = $('#npLike use'); if (use2) use2.setAttribute('href', fav ? '#i-heart-fill' : '#i-heart');

  const sl = player.sleep;
  const speedLabel = $('#npSpeedLabel');
  if (speedLabel) speedLabel.innerHTML = `${player.rate}&times;`;
  const sleepLabel = $('#npSleepLabel');
  if (sleepLabel) sleepLabel.textContent = sl ? (sl.mode === 'track' ? 'End' : sleepCountdown()) : '';
  $('#npSleepBtn')?.classList.toggle('is-on', !!sl);
}

function sleepCountdown() {
  if (!player.sleep || player.sleep.mode !== 'time') return 'Sleep';
  const left = Math.max(0, Math.round((player.sleep.endsAt - Date.now()) / 1000));
  return fmtTime(left);
}

// The header names where playback came from. A filesystem path is never a name.
const STR_DEMO = { ar: 'مكتبة تجريبية', en: 'Demo library' };
function sourceLabel(track) {
  const ctx = String(player.context || '');
  // The demo import stamped its label in whatever language the app was in at that
  // moment, so an install that imported in Arabic kept «مكتبة تجريبية» in English mode.
  // The label is a known one, so it is translated at the moment it is shown.
  if (ctx === '@demo' || (ctx && (ctx === STR_DEMO.ar || ctx === STR_DEMO.en))) return t('demoLibrary');
  const leaf = (v) => String(v || '').split('/').filter(Boolean).pop() || '';
  const title = String(track?.title || '').trim().toLowerCase();
  // "Playing from" naming the song that is playing tells him nothing, and a single whose
  // album tag repeats its own title lands exactly there. Anything that is the title is not
  // an answer.
  const usable = (v) => {
    const s = String(v || '').trim();
    if (!s) return '';
    if (title && s.toLowerCase() === title) return '';
    return s;
  };
  // The place he started from is the answer. The album tag is a fallback, not the source:
  // a folder of singles is where he pressed play, whatever the tags say.
  const fromCtx = usable(leaf(ctx));
  if (ctx && !ctx.includes('/') && !/^library$/i.test(ctx)) return usable(ctx) || t('library');
  if (fromCtx && !/^library$/i.test(fromCtx)) return fromCtx;
  const album = usable(track?.album);
  if (album) return album;
  const fromFolder = usable(folderName(track || {}));
  if (fromFolder) return fromFolder;
  return t('library');
}

function openRingtoneSheet(track) {
  const messages = { unsupported:'ringtoneUnsupported', source:'ringtoneSource', format:'ringtoneFormat',
    size:'ringtoneSize', unconfirmed:'ringtoneUnconfirmed', settings:'ringtoneSettingsError' };
  openSheet({
    title: t('ringtoneSet'),
    body: `<div class="name-sheet ringtone-sheet">
      <b dir="auto">${esc(track.title)}</b>
      <p>${t('ringtoneAbout')}</p>
      <p data-ring-status role="status" hidden></p>
      <div class="name-actions">
        <button class="btn btn-ghost" type="button" data-ring-settings hidden>${t('ringtoneSettings')}</button>
        <button class="btn btn-primary" type="button" data-ring-save>${t('ringtoneSet')}</button>
      </div>
    </div>`,
    onMount: (body) => {
      const save = body.querySelector('[data-ring-save]');
      const settings = body.querySelector('[data-ring-settings]');
      const status = body.querySelector('[data-ring-status]');
      const live = () => save.isConnected && !$('#sheetHost').hidden && $('#sheetHost').classList.contains('is-open');
      const show = (key) => { status.textContent = t(key); status.hidden = false; };
      const problem = (reason) => {
        settings.hidden = reason !== 'permission';
        show(reason === 'permission' ? 'ringtonePermission' : messages[reason] || 'ringtoneFailed');
      };
      settings.onclick = async () => {
        settings.disabled = true;
        const result = await native.openRingtoneAccess();
        if (!live()) return;
        if (result.ok) show('ringtoneReturn');
        else problem(result.reason);
        settings.disabled = false;
      };
      save.onclick = async () => {
        save.disabled = true;
        settings.disabled = true;
        const access = await native.ringtoneAccess();
        if (!live()) return;
        if (!access.ok) problem(access.reason);
        else {
          settings.hidden = true;
          show('ringtoneSaving');
          const result = await native.setTrackRingtone(track);
          if (!live()) { if (result.ok) toast(t('ringtoneDone')); return; }
          if (result.ok) { closeSheet(); toast(t('ringtoneDone')); return; }
          problem(result.reason);
        }
        save.disabled = false;
        settings.disabled = false;
      };
    },
  });
}

export function openNpMoreSheet() {
  const track = player.current;
  const st = { rate: player.rate, sleep: player.sleep };
  openSheet({
    title: t('sheetNowPlaying'),
    body: `
      <button class="opt" data-np="queue"><svg class="ico"><use href="#i-queue"/></svg>${t('queue')}</button>
      <button class="opt" data-np="lyrics"><svg class="ico"><use href="#i-note"/></svg>${t('lyricsLabel')}</button>
      <button class="opt" data-np="speed"><svg class="ico"><use href="#i-speed"/></svg>${t('setSpeed')}<span class="val">${st.rate}×</span></button>
      <button class="opt" data-np="sleep"><svg class="ico"><use href="#i-moon"/></svg>${t('setSleep')}<span class="val">${st.sleep ? (st.sleep.mode === 'track' ? t('endOfTrack') : t('on')) : t('off')}</span></button>
      <div class="opt vol-row"><svg class="ico"><use href="#i-volume"/></svg>
        <span class="vol-label">${t('volume')}</span>
        <input type="range" class="vol-slider" id="npVolSheet" min="0" max="100" value="${Math.round((player.volume ?? 1) * 100)}" aria-label="${t('volume')}">
      </div>
      <button class="opt" data-np="eq"><svg class="ico"><use href="#i-eq"/></svg>${t('setEqualiser')}</button>
      ${canNative() ? `<button class="opt" data-np="cast"><svg class="ico"><use href="#i-laptop"/></svg>${t('castRow')}</button>` : ''}
      ${track?.albumKey ? `<button class="opt" data-np="album"><svg class="ico"><use href="#i-disc"/></svg>${t('menuGoAlbum')}</button>` : ''}
      ${track?.artistKey ? `<button class="opt" data-np="artist"><svg class="ico"><use href="#i-person"/></svg>${t('menuGoArtist')}</button>` : ''}
      ${canNative() && track?.nativeId ? `<button class="opt" data-np="ringtone"><svg class="ico"><use href="#i-phone"/></svg>${t('ringtoneSet')}</button>` : ''}
      ${track ? `<button class="opt" data-np="edit"><svg class="ico"><use href="#i-spark"/></svg>${t('menuEdit')}</button>` : ''}`,
    onMount: (body) => {
      body.addEventListener('click', (e) => {
        const btn = e.target.closest('[data-np]');
        if (!btn) return;
        const what = btn.dataset.np;
        closeSheet();
        if (what === 'queue') openQueue();
        if (what === 'lyrics') {
          closeSheet();
          import('./lyrics-page.js').then((m) => setTimeout(() => m.openLyricsPage(), 260));
        }
        if (what === 'speed') openSpeedSheet();
        if (what === 'sleep') openSleepSheet();
        if (what === 'eq') openEqualizerSheet();
        if (what === 'album' && track) location.hash = `#/album/${encodeURIComponent(track.albumKey)}`;
        if (what === 'artist' && track) location.hash = `#/artist/${encodeURIComponent(track.artistKey)}`;
        if (what === 'edit' && track) openEditInfo(track);
        if (what === 'ringtone' && track?.nativeId) openRingtoneSheet(track);
        if (what === 'cast' && track) {
          // the phone serves the file, so it has to be staged first; a staged
          // path is what the server hands to the TV
          (async () => {
            const cast = await import('./cast.js');
            const { native } = await import('./native.js');
            let path = '';
            try {
              const uri = track.uri || (track.nativeId ? `content://media/external/audio/media/${track.nativeId}` : '');
              if (uri) path = await native.stageFile(uri);
            } catch { path = ''; }
            await cast.castCurrent(track, path);
          })();
        }
      });
      const vol = body.querySelector('#npVolSheet');
      vol?.addEventListener('input', (e) => setVolume(Number(e.target.value) / 100));
    },
  });
}

export async function updateNowPlaying(track) {
  const np = $('#np');
  if (!track) return;
  $('#npTitle').textContent = track.title;
  $('#npArtist').textContent = track.artist;
  const source = sourceLabel(track);
  const fromEl = $('#npFrom');
  const ql = document.querySelector('#npQueue span'); if (ql) ql.textContent = t('queueLabel');
  const ll = document.querySelector('#npLyricsBtn span'); if (ll) ll.textContent = t('lyricsLabel');
  const srcEl = $('#npSource');
  if (srcEl) srcEl.textContent = source;
  if (fromEl) fromEl.hidden = !source;
  const npAlbum = $('#npAlbum');
  if (npAlbum) npAlbum.textContent = [track.album, track.year].filter(Boolean).join(' · ');
  const artEl = $('#npArt');
  const titlesEl = document.querySelector('.np-titles');
  const bgEl = $('#npBg');
  const url = track.artId ? await ensureArt(track.artId) : null;
  // decode the next cover before fading, so the swap never lands mid-load
  if (url) await new Promise((res) => { const im = new Image(); im.onload = im.onerror = () => res(); im.src = url; });
  artEl.classList.add('is-swapping');
  titlesEl?.classList.add('is-swapping');
  setTimeout(() => {
    // The whole screen takes its colour from the cover, so the change of colour is the
    // biggest thing that happens on a track change. A cut there reads as a flash; the
    // new wash fades in over the old one and the old layer is dropped when it lands.
    if (bgEl) {
      const next = url ? `url("${url}")` : 'none';
      if (bgEl.style.backgroundImage && bgEl.style.backgroundImage !== next) {
        const wash = bgEl.cloneNode(false);
        wash.id = '';
        wash.style.backgroundImage = next;
        wash.style.opacity = '0';
        wash.style.transition = 'opacity .55s var(--ease-soft)';
        bgEl.parentNode.insertBefore(wash, bgEl.nextSibling);
        requestAnimationFrame(() => { wash.style.opacity = ''; });
        setTimeout(() => {
          bgEl.style.backgroundImage = next;
          wash.remove();
        }, 620);
      } else {
        bgEl.style.backgroundImage = next;
      }
    }
    if (url) {
      artEl.className = 'np-art';
      artEl.innerHTML = `<img src="${url}" alt="">`;
    } else {
      artEl.className = 'np-art art-ph';
      artEl.style.setProperty('--ph-h', phFor(`${track.album || ''}${track.artist || ''}`));
      artEl.innerHTML = `<span dir="auto">${esc(initialsFor(track))}</span>`;
    }
    requestAnimationFrame(() => {
      artEl.classList.remove('is-swapping');
      titlesEl?.classList.remove('is-swapping');
    });
  }, 230);
  renderPlayerBar();
  syncButtons();
}

let progAt = 0;
let progPct = -1;

// The mini bar's line was a picture of the position: it moved and nothing else. It is
// a seek bar now - drag it and the track goes there - and it stops painting from the
// clock while his finger is down, so the two never fight over the same pixel.
let pbDrag = false;
let pbDragAt = 0;

export function pbSeeking() { return pbDrag; }

export function initPbSeek() {
  const bar = $('#pbProgress');
  if (!bar || bar.dataset.wired) return;
  bar.dataset.wired = '1';
  bar.removeAttribute('aria-hidden');
  bar.setAttribute('role', 'slider');
  bar.setAttribute('tabindex', '0');
  bar.setAttribute('aria-label', t('ariaSeek'));
  const rtl = () => getComputedStyle(bar).direction === 'rtl';
  const ratioAt = (x) => {
    const r = bar.getBoundingClientRect();
    if (!r.width) return 0;
    const v = rtl() ? (r.right - x) / r.width : (x - r.left) / r.width;
    return Math.max(0, Math.min(1, v));
  };
  const paint = (v) => {
    const i = bar.querySelector('i');
    if (i) {
      i.style.transition = 'none';
      i.style.transform = `scaleX(${v})`;
      requestAnimationFrame(() => { i.style.transition = ''; });
    }
    bar.setAttribute('aria-valuenow', String(Math.round(v * 100)));
  };
  const commit = (v) => {
    const d = duration();
    if (!d) return;
    seekTo(v * d);
    updateTimes(v * d, d);
  };
  bar.addEventListener('pointerdown', (e) => {
    if (!duration()) return;
    pbDrag = true;
    pbDragAt = 0;
    try { bar.setPointerCapture(e.pointerId); } catch { /* older engines */ }
    const v = ratioAt(e.clientX);
    paint(v); commit(v);
    e.preventDefault(); e.stopPropagation();
  });
  bar.addEventListener('pointermove', (e) => {
    if (!pbDrag) return;
    const v = ratioAt(e.clientX);
    paint(v);
    const now = performance.now();
    if (now - pbDragAt > 120) { pbDragAt = now; commit(v); }
    e.preventDefault();
  });
  const end = (e) => {
    if (!pbDrag) return;
    pbDrag = false;
    commit(ratioAt(e.clientX));
  };
  bar.addEventListener('pointerup', end);
  bar.addEventListener('pointercancel', end);
  bar.addEventListener('click', (e) => e.stopPropagation());
  // The bar's ends depend on which side the text is on, so a change of language moves
  // them. Without this the line keeps the old side's geometry until something else
  // happens to reposition it.
  try {
    new MutationObserver(() => positionPbProgress()).observe(document.documentElement,
      { attributes: true, attributeFilter: ['dir', 'lang'] });
  } catch { /* no observer, no harm: resize still repositions */ }
  bar.addEventListener('keydown', (e) => {
    const d = duration();
    if (!d) return;
    const step = 5;
    if (e.key === 'ArrowRight') { seekTo(Math.min(d, position() + step)); e.preventDefault(); }
    if (e.key === 'ArrowLeft') { seekTo(Math.max(0, position() - step)); e.preventDefault(); }
  });
}

// Its two ends belong to things that can move: the first letter of the title and the
// far edge of the next button. Measured, not hard-coded, so it stays right if either
// moves - and it mirrors itself when the language does.
let pbWatch = false;

export function watchPbProgress() {
  if (pbWatch) return;
  pbWatch = true;
  const host = $('#playerbar');
  const bar = $('#pbProgress');
  const title = $('#pbTitle');
  const nextBtn = $('#pbNext');
  try {
    // The bar is hidden until something plays, so a measurement taken at boot is a
    // measurement of nothing. These fire when it appears, when the title changes
    // length, and when the button row moves - which is every case that matters.
    new ResizeObserver(() => positionPbProgress()).observe(host);
    new ResizeObserver(() => positionPbProgress()).observe(title);
    new ResizeObserver(() => positionPbProgress()).observe(nextBtn);
    new MutationObserver(() => positionPbProgress()).observe(host, { attributes: true, attributeFilter: ['hidden'] });
    new MutationObserver(() => positionPbProgress()).observe(title, { childList: true, characterData: true, subtree: true });
  } catch { /* no observers: the resize listener still covers rotation */ }
}

export function positionPbProgress() {
  const bar = $('#pbProgress');
  const host = $('#playerbar');
  const title = $('#pbTitle');
  const nextBtn = $('#pbNext');
  if (!bar || !host || !title || !nextBtn || host.hidden) return;
  const h = host.getBoundingClientRect();
  const t = title.getBoundingClientRect();
  const n = nextBtn.getBoundingClientRect();
  if (!h.width) return;
  const rtl = getComputedStyle(document.documentElement).direction === 'rtl';
  const px = (v) => `${Math.round(v * 100) / 100}px`;
  if (rtl) {
    // mirrored: the controls are on the left, the text column on the right
    bar.style.left = px(n.left - h.left);
    bar.style.right = px(h.right - t.right);
  } else {
    bar.style.left = px(t.left - h.left);
    bar.style.right = px(h.right - n.right);
  }
}

export function updateTimes(t, d) {
  const pct = d ? (t / d) * 100 : 0;
  const pbSeek = $('#pbSeek');
  if (pbSeek && !pbSeek.dataset.dragging) { pbSeek.value = String(Math.round(pct * 10)); pbSeek.style.setProperty('--p', `${pct}%`); }
  seekUI.set(t, d);
  // The bar glides between position updates instead of stepping to each one. The phone
  // pushes position every 500ms and a browser roughly every 250ms, so the glide is timed
  // to the gap actually seen: the bar moves continuously at either rate. A seek is a
  // jump, not a glide, so it snaps with the transition off for one frame.
  const prog = $('#pbProgress i');
  if (prog && !pbDrag) {
    const now = performance.now();
    const jumped = progPct < 0 || pct < progPct - 0.4 || Math.abs(pct - progPct) > 6;
    if (jumped) {
      prog.style.transition = 'none';
      prog.style.transform = `scaleX(${pct / 100})`;
      requestAnimationFrame(() => { prog.style.transition = ''; });
    } else {
      const gap = progAt ? Math.max(0.18, Math.min(0.9, (now - progAt) / 1000)) : 0.5;
      prog.style.transitionDuration = `${gap}s`;
      prog.style.transform = `scaleX(${pct / 100})`;
    }
    progAt = now;
    progPct = pct;
  }
  if (player.sleep) $('#npSleepLabel').textContent = player.sleep.mode === 'track' ? 'End' : sleepCountdown();
}

// ---------- sheets ----------
function V_list() { return viewState.list.length ? viewState.list : lib.tracks; }

export function openTrackMenu(track) {
  const inFav = track.fav;
  openSheet({
    title: track.title,
    body: `
      <button class="opt" data-sheet-act="fav"><svg class="ico"><use href="#${inFav ? 'i-heart-fill' : 'i-heart'}"/></svg>${inFav ? t('menuUnfav') : t('menuFav')}</button>
      ${track.autoFilled ? `<p class="dup-safe">${esc(t('autoFilledNote'))}</p>
      <button class="opt" data-sheet-act="undo-fill"><svg class="ico"><use href="#i-refresh"/></svg>${esc(t('undoFill'))}</button>` : ''}
      <button class="opt" data-sheet-act="edit"><svg class="ico"><use href="#i-spark"/></svg>${t('menuEdit')}</button>
      <button class="opt" data-sheet-act="lyrics"><svg class="ico"><use href="#i-note"/></svg>${t('menuLyrics')}</button>
      <button class="opt" data-sheet-act="story"><svg class="ico"><use href="#i-share"/></svg>${t('shareStory')}</button>
      <button class="opt" data-sheet-act="queue-next"><svg class="ico"><use href="#i-queue"/></svg>${t('menuPlayNext')}</button>
      <button class="opt" data-sheet-act="add-playlist"><svg class="ico"><use href="#i-plus"/></svg>${t('menuAddPlaylist')}</button>
      <button class="opt" data-sheet-act="go-album"><svg class="ico"><use href="#i-disc"/></svg>${t('menuGoAlbum')}</button>
      <button class="opt" data-sheet-act="go-artist"><svg class="ico"><use href="#i-person"/></svg>${t('menuGoArtist')}</button>
      <button class="opt" data-sheet-act="remove" style="color:#e0674f"><svg class="ico" style="color:inherit"><use href="#i-trash"/></svg>${t('menuRemove')}</button>`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        const btn = e.target.closest('[data-sheet-act]');
        if (!btn) return;
        const act = btn.dataset.sheetAct;
        closeSheet();
        if (act === 'fav') { const { toggleFavourite } = await import('./library.js'); await toggleFavourite(track.id); renderPlayerBar(); syncButtons(); }
        if (act === 'edit') openEditInfo(track);
        if (act === 'undo-fill') {
          const { undoTags } = await import('./library.js');
          const back = await undoTags();
          await renderLibrary();
          toast(tf('tRestoredCount', { n: back }));
        }
        if (act === 'lyrics') {
          const { openLyricsSheet } = await import('./lyrics-ui.js');
          if (player.current?.id !== track.id) { const list = V_list(); const i = list.findIndex((t) => t.id === track.id); await (await import('./player.js')).setQueue(list, i < 0 ? 0 : i, 'Library'); }
          openLyricsSheet();
        }
        if (act === 'story') {
          const { shareStory } = await import('./story.js');
          toast(t('shareStory') + '…', 2500);
          const res = await shareStory(track);
          toast(res?.ok === false ? t('shareStoryFail') : t('shareStoryDone'), 3000);
        }
        if (act === 'queue-next') { const { insertNext } = await import('./player.js'); await insertNext([track]); toast(t('tPlayingNext')); }
        if (act === 'add-playlist') openAddToPlaylist([track.id]);
        if (act === 'go-album') location.hash = `#/album/${encodeURIComponent(track.albumKey)}`;
        if (act === 'go-artist') {
          const first = (splitArtists(track.artist)[0] || track.artist || '').toLowerCase();
          location.hash = `#/artist/${encodeURIComponent(first)}`;
        }
        if (act === 'remove') { const { removeTrack } = await import('./library.js'); await removeTrack(track.id); toast(t('tRemovedFromLibrary')); }
      });
    },
  });
}

export async function openAddToPlaylist(trackIds) {
  const pls = await listPlaylists();
  openSheet({
    title: t('sheetAddPlaylist'),
    body: `${pls.map((p) => `<button class="opt" data-pl="${esc(p.id)}"><svg class="ico"><use href="#i-queue"/></svg>${esc(p.name)}<span class="val" style="margin-left:auto;color:var(--muted);font-size:12px">${p.trackIds.length}</span></button>`).join('')}
      <button class="opt" data-pl="__new"><svg class="ico"><use href="#i-plus"/></svg>${t('newPlaylist')}</button>`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        const btn = e.target.closest('[data-pl]');
        if (!btn) return;
        const { addToPlaylist, createPlaylist } = await import('./library.js');
        if (btn.dataset.pl === '__new') {
          const name = await askName(t('newPlaylist'), '', t('playlistName'));
          if (!name) return;
          const p = await createPlaylist(name.trim());
          await addToPlaylist(p.id, trackIds);
          toast(tf('addedToPlaylist', { name: p.name }));
        } else {
          await addToPlaylist(btn.dataset.pl, trackIds);
          toast(t('tAddedToPlaylist'));
        }
        closeSheet();
      });
    },
  });
}


// A name, typed in the app. window.prompt does nothing inside the Android web
// view, so creating or renaming a playlist on the phone silently failed.
export function confirmSheet(title, message) {
  return new Promise((resolve) => {
    let done = false;
    openSheet({
      title,
      body: `<div class="name-sheet"><p class="confirm-msg">${esc(message)}</p>
        <div class="name-actions">
          <button class="btn btn-ghost" data-confirm-no>${t('cancel')}</button>
          <button class="btn btn-danger" data-confirm-yes>${t('delete')}</button>
        </div></div>`,
      onMount: (body) => {
        const finish = (v) => { if (done) return; done = true; resolve(v); closeSheet(); };
        body.addEventListener('click', (e) => {
          if (e.target.closest('[data-confirm-yes]')) finish(true);
          else if (e.target.closest('[data-confirm-no]')) finish(false);
        });
      },
    });
  });
}

// A download has to land in a folder he chose, so the choice is his and it is
// shown as the real place: Music/<name>. The folders he made come first, then the
// folders the phone already has, then a new one.
export async function openDownloadTarget(current) {
  const names = new Set();
  for (const f of await listFolders().catch(() => [])) if (f.name) names.add(f.name);
  for (const f of folders()) if (f.name && f.name !== '(root)') names.add(f.name);
  if (current) names.add(current);
  const list = Array.from(names).sort((a, b) => String(a).localeCompare(String(b)));
  return new Promise((resolve) => {
    let done = false;
    const finish = (v) => { if (done) return; done = true; closeSheet(); resolve(v); };
    openSheet({
      title: t('saveTo'),
      body: `<div class="opt-list">${list.map((n) => `<button class="opt" data-target="${esc(n)}">
          <svg class="ico"><use href="#i-folder-plus"/></svg><span dir="auto">Music/${esc(n)}</span>
          ${n === current ? `<span class="val">${t('current')}</span>` : ''}</button>`).join('')}
        <button class="opt" data-target="__new"><svg class="ico"><use href="#i-plus"/></svg>${t('newFolderOption')}</button></div>`,
      onMount: (body) => {
        body.addEventListener('click', async (e) => {
          const btn = e.target.closest('[data-target]');
          if (!btn) return;
          if (btn.dataset.target === '__new') {
            if (done) return;
            done = true;
            closeSheet();
            const name = await askName(t('newFolder'), '', t('folderName'));
            resolve(name ? name.trim() : null);
            return;
          }
          finish(btn.dataset.target);
        });
      },
    });
  });
}

export function askName(title, value = '', label = t('nameWord')) {
  return new Promise((resolve) => {
    let done = false;
    openSheet({
      title,
      body: `<div class="name-sheet">
        <input class="name-input" id="nameInput" type="text" value="${esc(value)}" placeholder="${esc(label)}" autocomplete="off" />
        <div class="name-actions">
          <button class="btn btn-ghost" data-name-cancel>${t('cancel')}</button>
          <button class="btn btn-primary" data-name-ok>${t('save')}</button>
        </div></div>`,
      onMount: (body) => {
        const input = body.querySelector('#nameInput');
        input?.focus();
        input?.select?.();
        const finish = (v) => { if (done) return; done = true; resolve(v); closeSheet(); };
        body.addEventListener('click', (e) => {
          if (e.target.closest('[data-name-cancel]')) finish(null);
          else if (e.target.closest('[data-name-ok]')) finish((input?.value || '').trim() || null);
        });
        input?.addEventListener('keydown', (e) => {
          if (e.key === 'Enter') finish((input.value || '').trim() || null);
        });
      },
    });
  });
}


// Rules, not a list of ids: the playlist fills itself from the library every
// time it is opened, so it cannot go stale.
export function openSmartSheet(existing = null) {
  // one sheet at a time: a second one would save a second playlist
  if (document.querySelector('#smGenre') || document.querySelector('#smPlays')) return;
  const r = { ...(existing?.smart || {}) };
  const artists = [...new Set(lib.tracks.flatMap((x) => splitArtists(x.artist)))].filter(Boolean)
    .sort((a, b) => a.localeCompare(b)).slice(0, 120);
  const years = lib.tracks.map((x) => Number(x.year)).filter((y) => Number.isFinite(y) && y > 1800);
  const minYear = years.length ? Math.min(...years) : '';
  const maxYear = years.length ? Math.max(...years) : '';
  // Genre is a controlled value from his own library: a typed number can never
  // silently match nothing.
  const genres = [...new Set(lib.tracks.map((x) => String(x.genre || '').trim()).filter(Boolean))]
    .sort((a, b) => a.localeCompare(b)).slice(0, 80);
  const { PRESETS } = SMART;
  const presetRow = existing ? '' : `<div class="smart-presets">${PRESETS.map((p) => `<button class="chip" data-preset="${p.id}">${esc(t('preset_' + p.id))}</button>`).join('')}</div>`;
  openSheet({
    title: existing ? t('smartEdit') : t('newSmart'),
    body: `<div class="name-sheet">
      ${presetRow}
      <label class="smart-field"><span>${t('ruleArtist')}</span>
        <input class="name-input" id="smArtist" type="text" list="smArtists" value="${esc(artistLabel(r.artist))}" placeholder="${esc(t('ruleAnyArtist'))}" autocomplete="off" dir="auto">
        <datalist id="smArtists">${artists.map((a) => `<option value="${esc(a)}"></option>`).join('')}</datalist></label>
      <label class="smart-field"><span>${t('ruleAlbum')}</span>
        <input class="name-input" id="smAlbum" type="text" value="${esc(r.album || '')}" placeholder="${esc(t('ruleAnyAlbum'))}" autocomplete="off" dir="auto"></label>
      <label class="smart-field"><span>${t('ruleGenre')}</span>
        ${genres.length
          ? `<select class="name-input" id="smGenre"><option value="">${t('ruleGenreAny')}</option>${genres.map((g) => `<option value="${esc(g)}">${esc(g)}</option>`).join('')}</select>`
          : `<input class="name-input" id="smGenre" type="text" placeholder="${t('ruleGenreAny')}" autocomplete="off"></label>`}
      <div class="smart-pair">
        <label class="smart-field"><span>${t('ruleYearFrom')}</span>
          <input class="name-input" id="smYearMin" type="number" inputmode="numeric" placeholder="${minYear}"></label>
        <label class="smart-field"><span>${t('ruleYearTo')}</span>
          <input class="name-input" id="smYearMax" type="number" inputmode="numeric" placeholder="${maxYear}"></label>
      </div>
      <label class="smart-field"><span>${t('rulePlays')}</span>
        <input class="name-input" id="smPlays" type="number" inputmode="numeric" placeholder="0"></label>
      <label class="smart-field"><span>${t('ruleAdded')}</span>
        <input class="name-input" id="smDays" type="number" inputmode="numeric" placeholder="30"></label>
      <label class="smart-field"><span>${t('ruleNotPlayed')}</span>
        <input class="name-input" id="smNotPlayed" type="number" inputmode="numeric" placeholder="90"></label>
      <label class="smart-field"><span>${t('rulePlayedWithin')}</span>
        <input class="name-input" id="smPlayedWithin" type="number" inputmode="numeric" placeholder="14"></label>
      <label class="smart-check"><input type="checkbox" id="smFav"><span>${t('ruleFav')}</span></label>
      <label class="smart-field"><span>${t('ruleOrder')}</span>
        <select class="name-input" id="smSort">
          <option value="">${t('sortLibrary')}</option>
          <option value="plays">${t('sortByPlays')}</option>
          <option value="recent">${t('sortByRecent')}</option>
          <option value="added">${t('sortByAdded')}</option>
          <option value="title">${t('sortByTitle')}</option>
        </select></label>
      <div class="name-actions">
        <button class="btn btn-ghost" data-smart-cancel>${t('cancel')}</button>
        <button class="btn btn-primary" data-smart-save>${t('save')}</button>
      </div></div>`,
    onMount: (body) => {
      const num = (id) => { const v = body.querySelector(id)?.value?.trim(); return v === '' || v == null ? null : Number(v); };
      const fill = (id, value) => { const el = body.querySelector(id); if (el && value != null) el.value = String(value); };
      fill('#smYearMin', r.yearMin); fill('#smYearMax', r.yearMax);
      fill('#smPlays', r.minPlays); fill('#smDays', r.addedWithinDays); fill('#smNotPlayed', r.notPlayedDays);
      fill('#smPlayedWithin', r.playedWithinDays);
      const fav = body.querySelector('#smFav'); if (fav) fav.checked = !!r.favOnly;
      const sortSel = body.querySelector('#smSort'); if (sortSel && r.sort) sortSel.value = r.sort;
      // a preset fills the form and stops there: he can change any of it before
      // saving, and the result is an ordinary rule set he can edit later
      body.querySelectorAll('[data-preset]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const preset = PRESETS.find((x) => x.id === btn.dataset.preset);
          if (!preset) return;
          for (const id of ['#smArtist', '#smAlbum', '#smGenre', '#smYearMin', '#smYearMax', '#smPlays', '#smDays', '#smNotPlayed', '#smPlayedWithin']) fill(id, '');
          if (body.querySelector('#smFav')) body.querySelector('#smFav').checked = false;
          const q = preset.rules;
          fill('#smPlays', q.minPlays); fill('#smDays', q.addedWithinDays);
          fill('#smNotPlayed', q.notPlayedDays); fill('#smPlayedWithin', q.playedWithinDays);
          if (body.querySelector('#smSort')) body.querySelector('#smSort').value = q.sort || '';
          body.querySelectorAll('[data-preset]').forEach((x) => x.classList.toggle('is-on', x === btn));
        });
      });
      // One Save is one playlist. The values are read once, at the moment of
      // the tap, and a second run of this handler cannot create a second entry.
      let saving = false;
      body.addEventListener('click', async (e) => {
        if (e.target.closest('[data-smart-cancel]')) { closeSheet(); return; }
        if (!e.target.closest('[data-smart-save]')) return;
        if (saving) return;
        saving = true;
        const rules = {
          genre: body.querySelector('#smGenre')?.value?.trim() || '',
          artist: body.querySelector('#smArtist')?.value?.trim() || '',
          album: body.querySelector('#smAlbum')?.value?.trim() || '',
          yearMin: num('#smYearMin'), yearMax: num('#smYearMax'),
          minPlays: num('#smPlays'), addedWithinDays: num('#smDays'),
          playedWithinDays: num('#smPlayedWithin'), notPlayedDays: num('#smNotPlayed'),
          favOnly: !!body.querySelector('#smFav')?.checked,
          sort: body.querySelector('#smSort')?.value || '',
        };
        const { hasRules } = await import('./smart.js');
        if (!hasRules(rules)) {
          saving = false;
          toast(t('smartNeedsRule'), 4000);
          return;
        }
        const { db } = await import('./db.js');
        if (existing) {
          // editing keeps the playlist, its name and its place in the list
          const pl = { ...existing, smart: rules, updated: Date.now() };
          await db.put('playlists', pl);
          closeSheet();
          toast(t('smartUpdated'));
          await renderLibrary();
          return;
        }
        const name = await askName(t('newSmart'), tf('smartName', { genre: rules.artist || rules.genre || t('ruleEverything') }), t('playlistName'));
        if (!name) { saving = false; return; }
        const pl = { id: `pl_${Date.now().toString(36)}`, name, smart: rules, updated: Date.now(), trackIds: [] };
        await db.put('playlists', pl);
        closeSheet();
        toast(t('tSmartCreated'));
        await renderLibrary();
      });
    },
  });
}


// Missing or weak info, looked up and written into blanks only. Same preview
// then apply shape as filling tags from file names, and the same undo.
export async function openLookupSheet() {
  const { needsInfo, lookup, patchFor } = await import('./meta.js');
  const weak = lib.tracks.filter(needsInfo);
  if (!weak.length) { toast(t('lookupNone')); return; }
  const batch = weak.slice(0, 20);
  const { lookupsEnabled } = await import('./db.js');
  const online = await lookupsEnabled().catch(() => true);
  const missingOf = (tr) => {
    const fields = [];
    if (!tr.title || /^\d+$/.test(String(tr.title).trim())) fields.push(t('lookupFieldTitle'));
    if (!tr.artist || tr.artist === 'Unknown artist') fields.push(t('lookupFieldArtist'));
    if (!tr.album) fields.push(t('lookupFieldAlbum'));
    if (!tr.year) fields.push(t('lookupFieldYear'));
    return fields.join(', ');
  };
  openSheet({
    title: t('lookupInfo'),
    body: `<p class="dup-safe">${esc(tf('lookupCountLib', { n: weak.length }))}</p>
      <p class="dup-safe">${t('lookupNoDownload')}</p>
      <div class="dup-list">${batch.map((tr) => `
        <div class="dup-row">
          <div class="dup-text">
            <b dir="auto">${esc(tr.title || tr.name || '')}</b>
            <span dir="auto">${esc(t('lookupMissing')(missingOf(tr) || t('lookupFieldArtist')))}</span>
          </div>
        </div>`).join('')}</div>
      <p class="dup-safe">${t('lookupSafety')}</p>
      <div class="name-actions"><button class="btn btn-ghost" data-lookup-cancel>${t('cancel')}</button>
      ${online ? `<button class="btn btn-primary" data-lookup-go>${tf('lookupGo', { n: Math.min(20, weak.length) })}</button>` : ''}</div>
      ${online ? '' : `<p class="dup-safe" id="lookupProgress" style="padding:8px 0 0">${t('lookupOff')}</p>`}`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        if (e.target.closest('[data-lookup-cancel]')) { closeSheet(); return; }
        if (!e.target.closest('[data-lookup-go]')) return;
        const go = body.querySelector('[data-lookup-go]');
        go.disabled = true;
        const progress = body.querySelector('#lookupProgress');
        const batch = weak.slice(0, 20);
        const proposals = [];
        for (let i = 0; i < batch.length; i++) {
          const tr = batch[i];
          progress.textContent = tf('lookupProgress', { i: i + 1, n: batch.length });
          try {
            const found = await lookup(tr);
            const patch = patchFor(tr, found);
            if (patch) proposals.push({ id: tr.id, patch });
          } catch { /* a failed lookup is not a failed run */ }
        }
        if (!proposals.length) {
          progress.textContent = t('lookupNothing');
          go.disabled = false;
          return;
        }
        const { applyTagFills } = await import('./library.js');
        const n = await applyTagFills(proposals);
        closeSheet();
        toastAction(tf('lookupDone', { n }), t('undo'), async () => {
          const { undoTags } = await import('./library.js');
          const back = await undoTags();
          await renderLibrary();
          toast(tf('tRestoredCount', { n: back }));
        });
        await renderLibrary();
      });
    },
  });
}

export function openQueue() {
  const rowHtml = (t, i) => `<div class="queue-row ${i === player.index ? 'is-cur' : ''}" data-qi="${i}">
    <span class="qn">${i + 1}</span>
    ${t.artId ? `<img data-art="${esc(t.artId)}" alt="">` : `<span class="qa"></span>`}
    <span class="track-meta"><span class="track-name" dir="auto">${esc(t.title)}</span><span class="track-sub">${esc(artistLabel(t.artist))}</span></span>
    <span class="track-dur">${t.duration ? fmtTime(t.duration) : ''}</span>
    <button class="iconbtn q-del" data-qdel="${i}" aria-label="${tr('removeFromQueue')}"><svg class="ico"><use href="#i-x"/></svg></button>
    <span class="q-grab" data-grab="${i}" aria-label="${tr('reorderWord')}">≡</span>
  </div>`;
  openSheet({
    title: `${t('queue')} · ${player.queue.length}`,
    body: player.queue.length
      ? player.queue.map(rowHtml).join('') + `<div class="queue-foot"><button class="btn btn-ghost" data-qclear>${t('clearQueue')}</button></div>`
      : `<div class="empty"><p>${t('emptyNothingQueued')}</p></div>`,
    onMount: (body) => {
      hydrateArt(body);
      // a row can leave the queue without anyone discovering a horizontal swipe
      body.addEventListener('click', async (e) => {
        const clear = e.target.closest('[data-qclear]');
        if (clear) {
          // Emptying the queue is the one destructive thing this sheet can do, so it is
          // done and then offered back rather than guarded by a dialog he has to read.
          const before = player.queue.slice();
          const at = player.index;
          const ctx = player.context;
          const P = await import('./player.js');
          await P.clearQueue();
          closeSheet();
          const { toastAction } = await import('./ui.js');
          toastAction(t('queueCleared'), t('undo'), async () => {
            await P.setQueue(before, at, ctx);
          }, 8000);
          return;
        }
        const b = e.target.closest('[data-qdel]');
        if (!b) return;
        e.stopPropagation();
        const { removeFromQueue } = await import('./player.js');
        await removeFromQueue(Number(b.dataset.qdel));
        closeSheet();
        openQueue();
      });
      let dragFrom = -1;
      let dragging = false;
      let startY = 0;
      let startX = 0;
      const rows = () => [...body.querySelectorAll('[data-qi]')];

      const onDown = (e) => {
        const grab = e.target.closest('[data-grab]');
        const row = e.target.closest('[data-qi]');
        if (!row) return;
        dragFrom = Number(row.dataset.qi);
        startY = e.clientY; startX = e.clientX;
        dragging = !!grab;
        if (dragging) { row.classList.add('is-dragging'); row.setPointerCapture?.(e.pointerId); }
      };
      const onMove = (e) => {
        const row = e.target.closest?.('[data-qi]');
        if (!dragging || dragFrom < 0 || !row) return;
        const dy = e.clientY - startY;
        row.style.transform = `translateY(${dy}px)`;
        row.style.zIndex = '3';
      };
      const onUp = async (e) => {
        const row = body.querySelector('.is-dragging');
        const from = dragFrom;
        const dx = e.clientX - startX;
        dragFrom = -1;
        if (!row) {
          // a sideways swipe on a row removes it
          const r = e.target.closest?.('[data-qi]');
          if (r && Math.abs(dx) > 80) {
            const i = Number(r.dataset.qi);
            const { removeFromQueue } = await import('./player.js');
            await removeFromQueue(i);
            closeSheet(); openQueue();
          }
          return;
        }
        dragging = false;
        row.style.transform = '';
        row.style.zIndex = '';
        row.classList.remove('is-dragging');
        const rowsArr = rows();
        const h = row.offsetHeight || 1;
        const target = Math.max(0, Math.min(rowsArr.length - 1, from + Math.round((e.clientY - startY) / h)));
        if (target !== from) {
          const { reorderQueue } = await import('./player.js');
          await reorderQueue(from, target);
          closeSheet();
          openQueue();
        }
      };
      body.addEventListener('pointerdown', onDown);
      body.addEventListener('pointermove', onMove);
      body.addEventListener('pointerup', onUp);
      body.addEventListener('click', (e) => {
        if (dragging) return;
        const grab = e.target.closest('[data-grab]');
        if (grab) return;
        const row = e.target.closest('[data-qi]');
        if (!row) return;
        const i = Number(row.dataset.qi);
        import('./player.js').then(({ playIndex }) => { playIndex(i); closeSheet(); });
      });
    },
  });
}

export function openSpeedSheet() {
  const rates = [0.75, 1, 1.25, 1.5, 1.75, 2];
  openSheet({
    title: t('sheetSpeed'),
    body: rates.map((r) => `<button class="opt ${player.rate === r ? 'is-on' : ''}" data-rate="${r}">
      <svg class="ico"><use href="#i-speed"/></svg>${r === 1 ? t('speedNormal') : `${r}×`}
      <svg class="ico check" style="margin-left:auto"><use href="#i-check"/></svg></button>`).join(''),
    onMount: (body) => {
      body.addEventListener('click', (e) => {
        const btn = e.target.closest('[data-rate]');
        if (!btn) return;
        import('./player.js').then(({ setRate }) => setRate(Number(btn.dataset.rate)));
        closeSheet(); syncButtons();
      });
    },
  });
}

export function openCrossfadeSheet() {
  const opts = [0, 2, 4, 6, 8];
  openSheet({
    title: t('crossfade'),
    body: `${opts.map((sec) => `<button class="opt ${(Number(player.crossfade) || 0) === sec ? 'is-on' : ''}" data-cf="${sec}">
      <svg class="ico"><use href="#i-eq"/></svg>${sec === 0 ? t('off') : `${sec} ${t('seconds')}`}
      <svg class="ico check" style="margin-left:auto"><use href="#i-check"/></svg></button>`).join('')}
      <p class="dup-safe" style="padding:10px 14px 4px">${t('crossfadeNote')}</p>`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        const btn = e.target.closest('[data-cf]');
        if (!btn) return;
        const sec = Number(btn.dataset.cf);
        const { setCrossfade } = await import('./player.js');
        const { setSettings } = await import('./db.js');
        setCrossfade(sec);
        await setSettings({ crossfade: sec });
        closeSheet();
        toast(sec ? tf('tCrossfadeOn', { sec }) : t('tCrossfadeOff'));
        renderSettings();
      });
    },
  });
}

export function openSleepSheet() {
  const opts = [[15, tf('minutesN', { n: 15 })], [30, tf('minutesN', { n: 30 })], [45, tf('minutesN', { n: 45 })], [60, t('oneHour')]];
  openSheet({
    title: t('sheetSleep'),
    body: `${opts.map(([m, label]) => `<button class="opt" data-sleep="${m}"><svg class="ico"><use href="#i-moon"/></svg>${label}</button>`).join('')}
      <button class="opt" data-sleep="track"><svg class="ico"><use href="#i-note"/></svg>${t('sleepEndOfTrack')}</button>
      ${player.sleep ? `<button class="opt" data-sleep="off" style="color:#e0674f"><svg class="ico" style="color:inherit"><use href="#i-x"/></svg>${t('sleepOff')}</button>` : ''}`,
    onMount: (body) => {
      body.addEventListener('click', (e) => {
        const btn = e.target.closest('[data-sleep]');
        if (!btn) return;
        const v = btn.dataset.sleep;
        import('./player.js').then(({ setSleep, stopSleep }) => {
          if (v === 'off') stopSleep(); else setSleep(v === 'track' ? 'track' : Number(v));
        });
        closeSheet(); syncButtons();
      });
    },
  });
}

export function openSortSheet() {
  const sorts = [['title', t('sortTitle')], ['artist', t('sortArtist')], ['album', t('sortAlbum')],
    ['added', t('sortAdded')], ['duration', t('sortDuration')]];
  getSettings().then((s) => {
    openSheet({
      title: t('sheetSort'),
      body: sorts.map(([k, label]) => `<button class="opt ${s.sort === k ? 'is-on' : ''}" data-sort="${k}">
        <svg class="ico"><use href="#i-sort"/></svg>${label}
        <svg class="ico check" style="margin-left:auto"><use href="#i-check"/></svg></button>`).join('') +
        `<button class="opt" data-sortdir="1"><svg class="ico"><use href="#i-sort"/></svg>${s.sortDir === 'asc' ? t('sortDescending') : t('sortAscending')}</button>`,
      onMount: (body) => {
        body.addEventListener('click', async (e) => {
          const sortBtn = e.target.closest('[data-sort]');
          const dirBtn = e.target.closest('[data-sortdir]');
          if (sortBtn) { await setSettings({ sort: sortBtn.dataset.sort }); }
          else if (dirBtn) { const cur = await getSettings(); await setSettings({ sortDir: cur.sortDir === 'asc' ? 'desc' : 'asc' }); }
          else return;
          closeSheet();
          renderLibrary();
        });
      },
    });
  });
}


// Order inside a playlist, changed with arrows rather than a drag: the list is
// long, the phone is small, and an arrow lands first time. The order is saved
// as one list, the same shape the playlist already stores.
export function openReorderSheet(p) {
  const ids = p.trackIds.slice();
  const draw = () => ids.map((tid, i) => {
    const tr = lib.byId.get(tid);
    if (!tr) return '';
    return `<div class="reorder-row">
      <span class="track-meta"><span class="track-name" dir="auto">${esc(tr.title)}</span>
        <span class="track-sub">${esc(artistLabel(tr.artist))}</span></span>
      <button class="iconbtn" data-move="up" data-i="${i}" ${i === 0 ? 'disabled' : ''} aria-label="${t('moveUp')}">
        <svg class="ico ico-up"><use href="#i-chevron-down"/></svg></button>
      <button class="iconbtn" data-move="down" data-i="${i}" ${i === ids.length - 1 ? 'disabled' : ''} aria-label="${t('moveDown')}">
        <svg class="ico"><use href="#i-chevron-down"/></svg></button>
    </div>`;
  }).join('');
  openSheet({
    title: `${t('playlistReorder')} · ${p.name}`,
    body: `<div class="reorder-list">${draw()}</div>
      <div class="name-sheet"><div class="name-actions">
        <button class="btn btn-ghost" data-reorder-cancel>${t('cancel')}</button>
        <button class="btn btn-primary" data-reorder-save>${t('save')}</button></div></div>`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        const mv = e.target.closest('[data-move]');
        if (mv) {
          const i = Number(mv.dataset.i);
          const j = mv.dataset.move === 'up' ? i - 1 : i + 1;
          if (j < 0 || j >= ids.length) return;
          const [x] = ids.splice(i, 1);
          ids.splice(j, 0, x);
          body.querySelector('.reorder-list').innerHTML = draw();
          return;
        }
        if (e.target.closest('[data-reorder-cancel]')) { closeSheet(); return; }
        if (e.target.closest('[data-reorder-save]')) {
          const { updatePlaylist } = await import('./library.js');
          p.trackIds = ids;
          await updatePlaylist(p);
          closeSheet();
          renderPlaylist(p.id);
          toast(t('tPlaylistReordered'));
        }
      });
    },
  });
}

export function openPlaylistMenu(p) {
  openSheet({
    title: p.name,
    body: `<button class="opt" data-pm="rename"><svg class="ico"><use href="#i-settings"/></svg>${t('renameWord')}</button>
      ${p.smart ? `<button class="opt" data-pm="rules"><svg class="ico"><use href="#i-spark"/></svg>${t('smartEdit')}</button>` : ''}
      ${p.smart ? '' : `<button class="opt" data-pm="reorder"><svg class="ico"><use href="#i-queue"/></svg>${t('reorderTracks')}</button>`}
      <button class="opt" data-pm="delete" style="color:#e0674f"><svg class="ico" style="color:inherit"><use href="#i-trash"/></svg>${t('playlistDelete')}</button>`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        const btn = e.target.closest('[data-pm]');
        if (!btn) return;
        const { updatePlaylist, deletePlaylist } = await import('./library.js');
        if (btn.dataset.pm === 'reorder') { closeSheet(); openReorderSheet(p); return; }
        if (btn.dataset.pm === 'rules') { closeSheet(); openSmartSheet(p); return; }
        if (btn.dataset.pm === 'rename') {
          const name = await askName(t('playlistRename'), p.name, t('playlistName'));
          if (name) { p.name = name.trim(); await updatePlaylist(p); renderPlaylist(p.id); }
        } else {
          const yes = await confirmSheet(t('playlistDelete'), tf('playlistDeleteAsk', { name: p.name }));
          if (!yes) return;
          const gone = { ...p, trackIds: p.trackIds.slice() };
          await deletePlaylist(p.id);
          location.hash = '#/library';
          toastAction(tf('tPlaylistDeleted', { name: gone.name }), t('undo'), async () => {
            const { db } = await import('./db.js');
            await db.put('playlists', gone);
            toast(tf('tPlaylistRestored', { name: gone.name }));
            await renderLibrary();
          });
        }
        closeSheet();
      });
    },
  });
}

export function openAlbumMenu(a) {
  openSheet({
    title: a.album,
    body: `<button class="opt" data-am="queue"><svg class="ico"><use href="#i-queue"/></svg>${t('menuPlayNext')}</button>
      <button class="opt" data-am="shuffle"><svg class="ico"><use href="#i-shuffle"/></svg>${t('shuffleAlbum')}</button>`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        const btn = e.target.closest('[data-am]');
        if (!btn) return;
        closeSheet();
        if (btn.dataset.am === 'queue') { const { insertNext } = await import('./player.js'); await insertNext(a.tracks); toast(t('tAlbumQueued')); }
        else {
          const shuffled = a.tracks.slice().sort(() => Math.random() - 0.5);
          import('./player.js').then(async ({ setQueue, toggleShuffle }) => { if (!player.shuffle) await toggleShuffle(); await setQueue(shuffled, 0, a.album); });
        }
      });
    },
  });
}


// ---------- edit info sheet ----------
// What this file can really hold, said before he commits rather than after.
function writeCapNote(cap) {
  if (!cap.ok) return tf('efWriteNo', { format: cap.format });
  if (!cap.cover) return tf('efWriteWav', { format: cap.format });
  return tf('efWriteOkCover', { format: cap.format });
}

// A cover for a tag has to be a real image type: JPEG is what every player
// expects in an ID3 frame, so anything else is drawn through a canvas first.
async function coverForTag(blob) {
  try {
    if (/^image\/(jpeg|png)$/.test(blob.type || '')) {
      return { mime: blob.type, data: new Uint8Array(await blob.arrayBuffer()) };
    }
    const bmp = await createImageBitmap(blob);
    const scale = Math.min(1, 1000 / Math.max(bmp.width, bmp.height));
    const w = Math.max(1, Math.round(bmp.width * scale));
    const h = Math.max(1, Math.round(bmp.height * scale));
    const canvas = document.createElement('canvas');
    canvas.width = w; canvas.height = h;
    canvas.getContext('2d').drawImage(bmp, 0, 0, w, h);
    bmp.close?.();
    const out = await new Promise((res) => canvas.toBlob(res, 'image/jpeg', 0.9));
    if (!out) return null;
    return { mime: 'image/jpeg', data: new Uint8Array(await out.arrayBuffer()) };
  } catch { return null; }
}

// the first argument is the track whose write failed; naming it t shadowed the
// translation function and made every failure reason throw instead of explain
function writeReason(track, bad) {
  if (bad.code === 'unverified') return tf('efWriteUnverified', { got: bad.got || '' });
  if (bad.code === 'm4aReadOnly' || bad.code === 'oggReadOnly' || bad.code === 'formatReadOnly') return t('efReadOnly');
  if (bad.code === 'noPermission') return t('efNoPermission');
  if (bad.code === 'tooLarge') return t('efTooLarge');
  if (bad.code === 'noFile' || bad.code === 'unreadable') return t('efNoFile');
  if (bad.code === 'playing') return t('efPlaying');
  return tf('efWriteFailed', { reason: bad.detail || bad.code || '' });
}

export function openEditInfo(track) {
  const inAlbum = !!track.album || !!folderName(track);
  const cap = canWriteTrack(track);
  const field = (id, label, value, ph = '') => `
    <label class="ef">
      <span>${label}</span>
      <input class="ef-in" id="${id}" value="${esc(value || '')}" placeholder="${esc(ph)}" dir="auto" autocapitalize="words" spellcheck="false">
    </label>`;
  openSheet({
    title: t('sheetEdit'),
    body: `
      <div class="edit-form">
        ${field('efTitle', t('title'), track.title, t('phTrackTitle'))}
        ${field('efArtist', t('artist'), track.artist === 'Unknown artist' ? '' : track.artist, t('artist'))}
        ${field('efAlbum', t('album'), track.album, albumTitleOf(track))}
        ${field('efYear', t('year'), track.year, '')}
        <div class="ef-cover">
          <span class="ef-cover-art" id="efCover">${artBox(track, 'track-art')}</span>
          <div class="ef-cover-btns">
            <button class="opt sm" data-ef="pick"><svg class="ico"><use href="#i-upload"/></svg>${t('pickCover')}</button>
            <button class="opt sm" data-ef="search"><svg class="ico"><use href="#i-search"/></svg>${t('findCover')}</button>
          </div>
        </div>
        <div id="efResults"></div>
        ${inAlbum ? `<label class="ef-check"><input type="checkbox" id="efAll" checked><span>${tf('applyWholeAlbum', { album: albumTitleOf(track) })}</span></label>` : ''}
        <div class="ef-write">
          <p class="ef-write-head">${t('efWriteTitle')}</p>
          <p class="ef-write-note">${writeCapNote(cap)}</p>
          ${cap.ok ? `<label class="ef-check"><input type="checkbox" id="efWriteFile" checked><span>${t('efWriteToggle')}</span></label>` : ''}
        </div>
        <div class="ef-actions">
          <button class="btn-ghost" data-ef="cancel">${t('cancel')}</button>
          <button class="btn-primary" data-ef="save">${t('save')}</button>
        </div>
        <input type="file" id="efFile" accept="image/*" hidden>
      </div>`,
    onMount: (body) => {
      let pendingCover = null;
      const all = () => !!body.querySelector('#efAll')?.checked;
      body.addEventListener('click', async (e) => {
        const btn = e.target.closest('[data-ef]');
        if (!btn) return;
        const act = btn.dataset.ef;
        if (act === 'cancel') return closeSheet();
        if (act === 'pick') return body.querySelector('#efFile')?.click();
        if (act === 'search') {
          const q = [body.querySelector('#efArtist')?.value, body.querySelector('#efAlbum')?.value || albumTitleOf(track)].filter(Boolean).join(' ');
          const box = body.querySelector('#efResults');
          box.innerHTML = `<p class="ef-note">${t('searchingWord')}</p>`;
          const results = await searchCovers(q);
          if (!results.length) { box.innerHTML = `<p class="ef-note">${t('noCoversFound')}</p>`; return; }
          box.innerHTML = `<div class="ef-grid">${results.slice(0, 9).map((r, i) => `
            <button class="ef-hit" data-cover="${i}" title="${esc(artistLabel(r.artist))} — ${esc(r.album)}">
              <img src="${esc(r.url)}" alt="" loading="lazy">
            </button>`).join('')}</div>`;
          box._results = results;
          return;
        }
        if (act === 'save') {
          const patch = {
            title: body.querySelector('#efTitle')?.value.trim() || track.title,
            artist: body.querySelector('#efArtist')?.value.trim() || 'Unknown artist',
            album: body.querySelector('#efAlbum')?.value.trim() || '',
            year: body.querySelector('#efYear')?.value.trim() || '',
          };
          const whole = all();
          const writeFile = cap.ok && !!body.querySelector('#efWriteFile')?.checked;
          // the screen answers immediately; the file write is the slow half
          btn.disabled = true;
          if (writeFile) btn.textContent = t('saving');
          const n = await updateTrackInfo([track.id], patch, { wholeAlbum: whole });
          if (pendingCover) await setCoverFor([track.id], pendingCover, { wholeAlbum: whole });
          if (player.current) { renderPlayerBar(); syncButtons(); }
          if (!writeFile) {
            closeSheet();
            toast(tf(n === 1 ? 'savedOne' : n === 2 ? 'savedTwo' : (n >= 3 && n <= 10 ? 'savedFew' : 'savedTracks'), { n }));
            return;
          }
          const key = track.albumKey || albumKeyOf(track);
          const targets = whole
            ? lib.tracks.filter((x) => (x.albumKey || albumKeyOf(x)) === key)
            : [lib.tracks.find((x) => x.id === track.id) || track];
          const cover = pendingCover ? await coverForTag(pendingCover) : null;
          const { writeTrackTags } = await import('./library.js');
          const bad = [];
          let wrote = 0;
          for (const target of targets) {
            const res = await writeTrackTags(target, { ...patch, ...(cover ? { cover } : {}) });
            if (!res.ok) { bad.push({ title: target.title, code: res.code, detail: res.detail }); continue; }
            wrote += 1;
            if (!res.verified) bad.push({ title: target.title, code: 'unverified', got: res.readBack?.title || '' });
          }
          closeSheet();
          if (!bad.length) { toast(tf('efSavedPartial', { n: wrote, total: targets.length }), 3200); return; }
          openSheet({
            title: t('efWriteTitle'),
            body: `<div class="ef-results">${bad.map((b) => `<p><b dir="auto">${esc(b.title)}</b><span>${esc(writeReason(t, b))}</span></p>`).join('')}</div>
              <p class="ef-note">${wrote ? esc(tf('efSavedPartial', { n: wrote, total: targets.length })) : ''}</p>`,
          });
        }
      });
      body.querySelector('#efAlbum')?.addEventListener('input', (e) => {
        const label = body.querySelector('.ef-check span');
        if (label) label.textContent = `Apply to the whole album (${e.target.value.trim() || albumTitleOf(track)})`;
      });
      body.querySelector('#efFile')?.addEventListener('change', async (e) => {
        const file = e.target.files?.[0];
        if (!file) return;
        pendingCover = file;
        const url = URL.createObjectURL(file);
        body.querySelector('#efCover').innerHTML = `<span class="track-art art-box"><img src="${url}" alt=""></span>`;
      });
      body.querySelector('#efResults')?.addEventListener('click', async (e) => {
        const hit = e.target.closest('[data-cover]');
        if (!hit) return;
        const results = body.querySelector('#efResults')._results || [];
        const item = results[Number(hit.dataset.cover)];
        if (!item) return;
        body.querySelector('#efCover').innerHTML = `<span class="track-art art-box"><img src="${esc(item.url)}" alt=""></span>`;
        pendingCover = await coverBlobFromUrl(item.url);
        if (!pendingCover) toast(t('tCoverFailed'));
      });
    },
  });
}


// ---------- naming untagged folders, one group at a time ----------
export function openCleanupSheet() {
  const groups = folders()
    .map((g) => {
      const untagged = g.tracks.filter((t) => !t.album).length;
      return { key: g.key, name: folderName(g.tracks[0]) || g.folder || t('unknownFolder'), tracks: g.tracks, untagged };
    })
    .filter((g) => g.untagged > 0)
    .sort((a, b) => b.untagged - a.untagged);

  if (!groups.length) {
    openSheet({
      title: t('nothingToName'),
      body: `<p class="ef-note" style="padding:0 16px 18px">${t('everyTrackNamed')}</p>`,
    });
    return;
  }

  openSheet({
    title: t('nameUntagged'),
    body: `<p class="ef-note" style="padding:2px 16px 8px">${t('nameUntaggedNote')}</p>
      <div class="clean-list">
        ${groups.map((g) => `<button class="clean-row" data-clean="${esc(g.key)}">
          <span class="clean-meta">
            <b dir="auto">${esc(g.name)}</b>
            <span>${fmtCount(g.tracks.length, 'track')} · ${g.untagged} without a name</span>
          </span>
          <svg class="ico chev"><use href="#i-chevron-right"/></svg>
        </button>`).join('')}
      </div>`,
    onMount: (body) => {
      body.addEventListener('click', (e) => {
        const row = e.target.closest('[data-clean]');
        if (!row) return;
        const g = groups.find((x) => x.key === row.dataset.clean);
        if (g) openFolderNamer(g);
      });
    },
  });
}

function openFolderNamer(group) {
  const ids = group.tracks.map((t) => t.id);
  const guessArtist = group.tracks.map((t) => t.artist).find((a) => a && a !== 'Unknown artist') || '';
  openSheet({
    title: group.name,
    body: `
      <div class="edit-form">
        <label class="ef"><span>${t('albumName')}</span>
          <input class="ef-in" id="fnAlbum" value="${esc(group.name)}" dir="auto" autocapitalize="words" spellcheck="false"></label>
        <label class="ef"><span>${t('artist')}</span>
          <input class="ef-in" id="fnArtist" value="${esc(guessArtist)}" placeholder="${t('artist')}" dir="auto" autocapitalize="words" spellcheck="false"></label>
        <p class="ef-note">${tf('albumNameNote', { n: group.tracks.length })}</p>
        <div class="ef-actions">
          <button class="btn-ghost" data-fn="back">${t('back')}</button>
          <button class="btn-primary" data-fn="save">${t('save')}</button>
        </div>
      </div>`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        const btn = e.target.closest('[data-fn]');
        if (!btn) return;
        if (btn.dataset.fn === 'back') { openCleanupSheet(); return; }
        const album = body.querySelector('#fnAlbum')?.value.trim() || group.name;
        const artist = body.querySelector('#fnArtist')?.value.trim() || 'Unknown artist';
        const n = await updateTrackInfo(ids, { album, artist, albumArtist: artist }, { wholeAlbum: false });
        toast(tf(n === 1 ? 'namedOne' : n === 2 ? 'namedTwo' : (n >= 3 && n <= 10 ? 'namedFew' : 'namedTracks'), { n }));
        if (player.current) { renderPlayerBar(); syncButtons(); }
        openCleanupSheet();
      });
    },
  });
}


// ---------- equaliser ----------
const EQ_FREQS = [60, 230, 910, 3600, 14000];
// Phone speakers and ordinary headphones: presets have to be audible at normal
// listening volume, so the moves are bigger than a studio curve would be.
const EQ_PRESETS = {
  flat: [0, 0, 0, 0, 0],
  bass: [11, 7, 1, -2, -3],
  vocal: [-3, 1, 7, 5, 1],
  rock: [7, 3, -2, 4, 7],
  night: [-5, -2, 1, 4, 5],
};

export async function openEqualizerSheet() {
  const st = await getSettings();
  const eq = st.eq || { enabled: false, bands: [0, 0, 0, 0, 0], preset: 'flat' };
  const info = await native.equalizerInfo();
  const bands = (eq.bands && eq.bands.length ? eq.bands : [0, 0, 0, 0, 0]).slice(0, 5);
  // The sliders must never be a control that does nothing without saying so:
  // either the audio session is shaped, or the screen says plainly that it is not.
  const support = !canNative()
    ? `<p class="ef-note">${t('eqNoteBrowser')}</p>`
    : (info?.ok === false
      ? `<p class="ef-note">${t('eqNoteNoSession')}</p>`
      : '');
  openSheet({
    title: t('sheetEqualiser'),
    body: `
      <div class="eq-wrap">
        <label class="eq-toggle">
          <input type="checkbox" id="eqOn" ${eq.enabled ? 'checked' : ''}>
          <span>${t('eqTurnOn')}</span>
        </label>
        <div class="eq-bands">
          ${bands.map((v, i) => `
            <div class="eq-band">
              <span class="eq-freq">${EQ_FREQS[i] >= 1000 ? (EQ_FREQS[i] / 1000) + 'k' : EQ_FREQS[i]}</span>
              <input type="range" class="eq-slider" data-eq="${i}" min="-12" max="12" step="1" value="${v}"
                     aria-label="${esc(t('eqBand')(EQ_FREQS[i]))}">
              <span class="eq-db" id="eqDb${i}">${v > 0 ? '+' : ''}${v}</span>
            </div>`).join('')}
        </div>
        <div class="eq-presets">
          ${Object.keys(EQ_PRESETS).map((k) => `<button class="eq-preset ${eq.preset === k ? 'is-on' : ''}" data-eq-preset="${k}">${t('eqPreset_' + k)}</button>`).join('')}
        </div>
        ${support}
      </div>`,
    onMount: (body) => {
      const state = { enabled: eq.enabled, bands: bands.slice(), preset: eq.preset || 'flat' };
      const apply = async () => {
        await setSettings({ eq: state });
        if (canNative()) {
          const res = await native.setEqualizer(state.enabled, state.bands);
          import('./diag.js').then((d) => d.equalizer(res)).catch(() => {});
        }
      };
      const paint = () => {
        state.bands.forEach((v, i) => {
          const label = body.querySelector(`#eqDb${i}`);
          if (label) label.textContent = `${v > 0 ? '+' : ''}${v}`;
        });
        body.querySelectorAll('[data-eq-preset]').forEach((b) => b.classList.toggle('is-on', b.dataset.eqPreset === state.preset));
      };
      body.querySelector('#eqOn')?.addEventListener('change', (e) => { state.enabled = e.target.checked; apply(); });
      body.querySelectorAll('[data-eq]').forEach((slider) => {
        slider.addEventListener('input', (e) => {
          const i = Number(e.target.dataset.eq);
          state.bands[i] = Number(e.target.value);
          state.preset = 'custom';
          paint();
        });
        slider.addEventListener('change', apply);
      });
      body.querySelectorAll('[data-eq-preset]').forEach((btn) => {
        btn.addEventListener('click', async () => {
          const key = btn.dataset.eqPreset;
          state.preset = key;
          state.bands = EQ_PRESETS[key].slice();
          state.enabled = true;
          const on = body.querySelector('#eqOn');
          if (on) on.checked = true;
          body.querySelectorAll('[data-eq]').forEach((slider) => {
            const i = Number(slider.dataset.eq);
            slider.value = String(state.bands[i]);
          });
          paint();
          await apply();
        });
      });
      paint();
    },
  });
}


// ---------- multi select ----------
export function renderSelectBar() {
  let bar = document.getElementById('selectBar');
  if (!viewState.selectMode) { document.body.classList.remove('select-on'); bar?.remove(); return; }
  if (!bar) {
    bar = document.createElement('div');
    bar.id = 'selectBar';
    bar.className = 'select-bar';
    document.body.appendChild(bar);
  }
  document.body.classList.toggle('select-on', viewState.selectMode);
  const n = viewState.selected.size;
  bar.innerHTML = `
    <span class="sel-count">${t('selectedCount')(n)}</span>
    <div class="sel-acts">
      <button class="sel-act" data-select-act="queue" ${n ? '' : 'disabled'}><svg class="ico"><use href="#i-queue"/></svg><span>${t('addToQueue')}</span></button>
      <button class="sel-act" data-select-act="playlist" ${n ? '' : 'disabled'}><svg class="ico"><use href="#i-plus"/></svg><span>${t('sheetAddPlaylist')}</span></button>
      <button class="sel-act" data-select-act="tags" ${n ? '' : 'disabled'}><svg class="ico"><use href="#i-spark"/></svg><span>${t('fillTags')}</span></button>
      <button class="sel-act" data-select-act="edit" ${n ? '' : 'disabled'}><svg class="ico"><use href="#i-settings"/></svg><span>${t('editSelected')}</span></button>
      <button class="sel-act is-danger" data-select-act="delete" ${n ? '' : 'disabled'}><svg class="ico"><use href="#i-trash"/></svg><span>${t('delete')}</span></button>
    </div>
    <div class="sel-foot">
      <button class="btn btn-ghost" data-select-act="all">${t('selectAll')}</button>
      <button class="btn btn-ghost" data-select-act="cancel">${t('cancelSelect')}</button>
    </div>`;
}

export async function openBulkEditSheet() {
  const ids = [...viewState.selected];
  if (!ids.length) return;
  const { openSheet, closeSheet } = await import('./ui.js');
  openSheet({
    title: t('editSelected'),
    body: `<div class="bulk-edit">
      <label>${t('bulkArtist')}<input id="bulkArtist" type="text" dir="auto" placeholder=""></label>
      <label>${t('bulkAlbum')}<input id="bulkAlbum" type="text" dir="auto" placeholder=""></label>
      <button class="btn btn-primary" id="bulkApply">${t('bulkApply')} (${ids.length})</button>
      <div class="bulk-cover">
        <label>${t('bulkCover')}</label>
        <div class="cat-search">
          <input id="bulkCoverQuery" type="text" dir="auto" placeholder="${t('bulkCoverSearch')}">
          <button class="btn btn-ghost" id="bulkCoverGo">${t('catalogSearch')}</button>
        </div>
        <div id="bulkCoverResults" class="cover-grid"></div>
      </div>
    </div>`,
    onMount: (host) => {
      host.querySelector('#bulkCoverGo')?.addEventListener('click', async () => {
        const q = host.querySelector('#bulkCoverQuery').value.trim();
        const box = host.querySelector('#bulkCoverResults');
        if (!q) return;
        box.innerHTML = `<p class="muted">…</p>`;
        const hits = await searchCovers(q);
        box.innerHTML = hits.slice(0, 12).map((h) => `<button class="cover-pick" data-cover-url="${esc(h.url)}"><img src="${esc(h.url)}" alt=""></button>`).join('');
      });
      host.querySelector('#bulkCoverResults')?.addEventListener('click', async (ev) => {
        const btn = ev.target.closest('[data-cover-url]');
        if (!btn) return;
        btn.classList.add('is-busy');
        const blob = await coverBlobFromUrl(btn.dataset.coverUrl);
        if (!blob) { btn.classList.remove('is-busy'); return; }
        const n = await setCoverFor(ids, blob);
        closeSheet();
        viewState.selected.clear();
        toast(t('bulkCoverDone')(n));
        bus.emit('library', null);
      });
      host.querySelector('#bulkApply')?.addEventListener('click', async () => {
        const artist = host.querySelector('#bulkArtist').value.trim();
        const album = host.querySelector('#bulkAlbum').value.trim();
        const patch = {};
        if (artist) patch.artist = artist;
        if (album) patch.album = album;
        if (!Object.keys(patch).length) return;
        const { updateTrackInfo } = await import('./library.js');
        const n = await updateTrackInfo(ids, patch);
        closeSheet();
        viewState.selected.clear();
        toast(t('bulkDone')(n));
        bus.emit('library', null);
      });
    },
  });
}


// Backups kept on the phone. A backup he has to remember to make is one that
// does not exist, so these are made on their own once a day and the newest few
// are kept. Restoring one goes through the same validated path as a file.
export async function openBackupsSheet() {
  const { listSnapshots, readSnapshot, writeSnapshot } = await import('./snapshots.js');
  const { exportLibrary, prepareLibraryRestore, applyLibraryRestore } = await import('./library.js');
  const size = (n) => `${Math.max(1, Math.round((Number(n) || 0) / 1024))} KB`;
  const when = (ms) => {
    const d = new Date(ms);
    return d.toLocaleString(lang() === 'ar' ? 'ar-EG' : 'en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
  };
  const draw = (host, rows) => {
    const list = host.querySelector('#bkList');
    if (!list) return;
    list.innerHTML = rows.length
      ? rows.map((r) => `<div class="bk-row">
          <span class="bk-when"><b>${esc(when(r.at))}</b><span>${esc(tf('backupsRow', { tracks: r.tracks, playlists: r.playlists, size: size(r.bytes) }))}</span></span>
          <button class="btn btn-ghost bk-restore" data-bk="${esc(r.id)}">${esc(t('backupsRestore'))}</button>
        </div>`).join('')
      : `<p class="ef-note">${esc(t('backupsNone'))}</p>`;
  };
  const rows = await listSnapshots();
  openSheet({
    title: t('backupsTitle'),
    body: `<div class="bk-body">
      <p class="ef-note">${rows.length ? esc(tf(rows.length === 1 ? 'backupsCountOne' : 'backupsCount', { n: rows.length, size: size(rows.reduce((n, r) => n + r.bytes, 0)) })) : esc(t('backupsNone'))}</p>
      <div class="bk-list" id="bkList"></div>
      <button class="btn btn-primary bk-now" id="bkNow">${esc(t('backupsNow'))}</button>
      <p class="ef-note">${esc(t('backupsNote'))}</p>
    </div>`,
    onMount: (host) => {
      draw(host, rows);
      host.querySelector('#bkNow')?.addEventListener('click', async (e) => {
        const btn = e.currentTarget;
        btn.disabled = true;
        try {
          const data = await exportLibrary();
          if (!data?.tracks?.length) { toast(t('backupsEmpty')); return; }
          await writeSnapshot(data);
          draw(host, await listSnapshots());
          toast(t('backupsMade'));
        } finally { btn.disabled = false; }
      });
      host.querySelector('#bkList')?.addEventListener('click', async (e) => {
        const btn = e.target.closest('[data-bk]');
        if (!btn) return;
        const data = await readSnapshot(btn.dataset.bk);
        if (!data) { toast(t('restoreBad'), 4000); return; }
        const plan = await prepareLibraryRestore(data);
        if (!plan) { toast(t('restoreBad'), 4000); return; }
        const summary = plan.guidance === 'addFolderFirst'
          ? tf('restoreNoMatch', { wanted: plan.wanted })
          : tf('restoreChanges', { updated: plan.updated, unchanged: plan.unchanged, missing: plan.missing });
        const yes = await new Promise((resolve) => openSheet({
          title: t('backupsRestore'),
          body: `<div class="bulk-edit"><p>${esc(summary)}</p>
            <button class="btn btn-primary" id="bkYes">${esc(t('backupsRestore'))}</button></div>`,
          onMount: (h) => h.querySelector('#bkYes')?.addEventListener('click', () => { resolve(true); closeSheet(); }),
          onClose: () => resolve(false),
        }));
        if (!yes) return;
        const result = await applyLibraryRestore(plan);
        const main = await import('./main.js').catch(() => null);
        await main?.render?.().catch?.(() => {});
        // what the database says now, not what the plan hoped for
        const check = result.check || {};
        if (!result.applied && plan.guidance === 'addFolderFirst') toast(t('restoreAppliedNoTracks'), 6000);
        else if (check.verdict === 'match') toast(tf('restoreChecked', { matched: check.matched }), 5000);
        else if (check.verdict === 'partial') toast(tf('restorePartial', { matched: check.matched, bad: check.mismatchedCount }), 6000);
        else toast(tf('restoreSummary', { tracks: result.applied, playlists: result.playlists }), 4500);
      });
    },
  });
}

// The row and the sheet ask the same question of the same function, so the number
// beside the row and the list behind it can never disagree.
function dupSummary() {
  try { return findDuplicates(lib.tracks); } catch { return { groups: 0, copies: 0, bytes: 0 }; }
}

export async function openDuplicatesSheet() {
  // The finder decides what counts as the same recording; this screen only
  // shows what it found. A remaster folds into its original, a live take does
  // not, and the same title by two artists stays two songs.
  const found = dupSummary();
  const groups = found.groups.map((g) => g.rows);
  if (!groups.length) { toast(tf('dupNone', { count: lib.tracks.length }), 4000); return; }
  const score = (tr) => (tr.artId ? 4 : 0) + (tr.fav ? 3 : 0) + Math.min(3, (tr.playCount || 0)) + (tr.title && !/^\d+$/.test(tr.title) ? 2 : 0);
  const best = (group) => [...group].sort((x, y) => score(y) - score(x))[0]?.id;
  const keep = new Map(groups.map((g) => [g[0].id, best(g)]));
  // size, a rough bitrate and the length: the three numbers that settle which
  // copy is worth keeping, next to where each one actually lives
  const detail = (tr) => {
    const f = rowFacts(tr);
    return [
      f.mb,
      f.bitrate,
      f.length,
      tr.album || folderName(tr) || '',
      tr.src === 'native' ? t('dupOnDevice') : (tr.relPath || tr.name || ''),
    ].filter(Boolean).join(' · ');
  };
  const groupHtml = (g, i) => `
    <div class="dup-group" data-dup-group="${i}">
      <div class="dup-head">
        <b dir="auto">${esc(g[0].title || '')}</b>
        <span>${esc(g[0].artist || '')}${g[0].artist ? ' · ' : ''}${esc(t('dupCount')(g.length))}</span>
      </div>
      ${g.map((tr) => `
        <label class="dup-copy">
          <input type="radio" name="dup-${i}" value="${esc(tr.id)}" ${keep.get(g[0].id) === tr.id ? 'checked' : ''} data-dup-pick="${i}">
          <span class="dup-copy-text">
            <b dir="auto">${esc(tr.title || '')}</b>
            <span dir="auto">${esc(detail(tr))}</span>
          </span>
        </label>`).join('')}
      <button class="btn btn-ghost dup-remove" data-dup-apply="${i}">${esc(t('dupRemove')(g.length - 1))}</button>
    </div>`;
  openSheet({
    title: t('duplicates'),
    body: `<p class="dup-safe">${esc(t('dupSafe'))}</p>
      <div class="dup-list">${groups.slice(0, 30).map(groupHtml).join('')}</div>`,
    onMount: (host) => {
      host.addEventListener('change', (ev) => {
        const pick = ev.target.closest('[data-dup-pick]');
        if (!pick) return;
        keep.set(groups[Number(pick.dataset.dupPick)][0].id, pick.value);
      });
      host.addEventListener('click', async (ev) => {
        const btn = ev.target.closest('[data-dup-apply]');
        if (!btn) return;
        const group = groups[Number(btn.dataset.dupApply)];
        const chosen = keep.get(group[0].id);
        const drop = group.filter((tr) => tr.id !== chosen);
        if (!drop.length) { toast(t('dupKeepOne')); return; }
        btn.disabled = true;
        const removed = await hideTracks(drop.map((tr) => tr.id));
        closeSheet();
        toastAction(t('dupDone')(removed.length), t('dupUndo'), async () => {
          await unhideTracks(removed);
          await import('./main.js').then((m) => m.render?.({ keepScroll: true })).catch(() => {});
          toast(t('dupRestored')(removed.length));
        }, 8000);
        await import('./main.js').then((m) => m.render?.({ keepScroll: true })).catch(() => {});
      });
    },
  });
}

export async function openAutoPlaySheet() {
  const st = await getSettings();
  const ap = st.autoPlay || { wired: false, bluetooth: false };
  const row = (k, label, sub = '') => `<button class="set-row" data-ap="${k}">
      <span class="set-row-text"><b>${esc(label)}</b>${sub ? `<span data-ap-note="${k}">${esc(sub)}</span>` : ''}</span>
      <span class="switch ${ap[k] ? 'is-on' : ''}"></span>
    </button>`;
  openSheet({
    title: t('autoPlay'),
    body: `<p class="dup-safe">${esc(t('autoPlayHint'))}</p>
      ${row('wired', t('autoPlayWired'))}
      ${row('bluetooth', t('autoPlayBluetooth'), t('autoPlayBtWhy'))}`,
    onMount: (host) => {
      host.addEventListener('click', async (ev) => {
        const b = ev.target.closest('[data-ap]');
        if (!b) return;
        const k = b.dataset.ap;
        const cur = (await getSettings()).autoPlay || { wired: false, bluetooth: false };
        const next = { ...cur, [k]: !cur[k] };
        if (k === 'bluetooth' && next[k]) {
          // the prompt arrives with the switch, so the reason is obvious
          const res = await native.ensureBluetooth().catch(() => ({ granted: false }));
          const note = b.querySelector('[data-ap-note="bluetooth"]');
          if (!res?.granted && note) note.textContent = t('autoPlayBtLimited');
          if (res?.granted && note) note.textContent = t('autoPlayBtWhy');
        }
        await setSettings({ autoPlay: next });
        native.setAutoPlay(next).catch(() => {});
        b.querySelector('.switch')?.classList.toggle('is-on', next[k]);
      });
    },
  });
}


// A QR is the fastest way to get an address from a phone to a laptop; the code
// below it is for when the camera is not handy.
function drawQr(host, url) {
  if (!host || !url || typeof window.qrcode !== 'function') return;
  try {
    const qr = window.qrcode(0, 'M');
    qr.addData(url);
    qr.make();
    host.innerHTML = qr.createSvgTag({ cellSize: 4, margin: 0, scalable: true });
  } catch { host.innerHTML = ''; }
}

export async function openWifiSheet() {
  if (!canNative()) { toast(t('wifiUnavailable')); return; }
  let received = 0, id = null, closed = false, scan = Promise.resolve();
  const listeners = [];
  const register = (event, fn) => native.onWifiEvent(event, fn).then((handle) => {
    if (closed) handle?.remove(); else if (handle) listeners.push(handle);
  });
  openSheet({
    title: t('wifiTitle'),
    body: `<div class="wifi-body">
      <p class="wifi-lead" id="wifiState">${esc(t('wifiStopped'))}</p>
      <div class="wifi-qr" id="wifiQr" hidden></div>
      <div class="wifi-addr" id="wifiAddr" hidden>
        <div class="wifi-url" id="wifiUrl"></div>
        <div class="wifi-code" id="wifiCode"></div>
      </div>
      <p class="wifi-warn" id="wifiWarn" hidden></p>
      <button class="btn btn-primary wifi-btn" id="wifiToggle">${esc(t('wifiStart'))}</button>
      <p class="wifi-note">${esc(t('wifiSafeHint'))}</p>
      <p class="wifi-note" id="wifiCount"></p>
    </div>`,
    onMount: (host) => {
      const find = (key) => host.querySelector(key);
      const url = find('#wifiUrl'), code = find('#wifiCode'), qr = find('#wifiQr');
      const box = find('#wifiAddr'), state = find('#wifiState'), btn = find('#wifiToggle');
      const reset = (key = 'wifiStopped') => {
        id = null;
        btn.textContent = t('wifiStart');
        state.textContent = t(key);
        url.textContent = code.textContent = qr.textContent = '';
        qr.hidden = box.hidden = true;
      };
      const ready = Promise.all([
        register('wifiExpired', (ev) => { if (!closed && ev.id === id) reset('wifiExpired'); }),
        register('wifiUpload', (ev) => {
          if (closed || ev.id !== id) return;
          find('#wifiCount').textContent = t('wifiReceived')(++received);
          scan = scan.catch(() => {}).then(async () => {
            const { importNativeLibrary } = await import('./library.js');
            await importNativeLibrary();
          }).catch(() => { if (!closed) state.textContent = t('wifiScanFailed'); });
        }),
      ]);
      // The transfer is plain HTTP on the local network. If that network is not
      // one he controls, say so once; the next press starts it anyway.
      let warned = false;
      const warnBox = find('#wifiWarn');
      btn.onclick = async () => {
        btn.disabled = true;
        try {
          await ready;
          if (closed) return;
          if (id) { await native.stopWifiTransfer(id); if (!closed) reset(); return; }
          if (!warned) {
            const priv = await native.wifiPrivacy();
            if (!priv?.private) {
              warned = true;
              warnBox.textContent = t(priv?.open ? 'wifiOpenWarn' : 'wifiVpnWarn');
              warnBox.hidden = false;
              btn.textContent = t('wifiStartAnyway');
              return;
            }
          }
          // what arrives by transfer lands in the folder he last chose for downloads
          const { downloadTarget } = await import('./library.js');
          const result = await native.startWifiTransfer(await downloadTarget());
          if (closed) { if (result?.id) await native.stopWifiTransfer(result.id); return; }
          if (!result?.ok) {
            state.textContent = t(result?.reason === 'wifi' ? 'wifiNeedsNetwork' : result?.reason === 'version' ? 'wifiNeedsVersion' : 'wifiStartFailed');
            return;
          }
          id = result.id;
          btn.textContent = t('wifiStop');
          state.textContent = t('wifiRunning');
          qr.hidden = box.hidden = false;
          url.textContent = result.url;
          code.textContent = `${t('wifiCode')}: ${result.code}`;
          drawQr(qr, result.url);
        } finally { btn.disabled = false; }
      };
    },
    onClose: () => {
      closed = true;
      if (id) native.stopWifiTransfer(id);
      for (const listener of listeners) listener.remove();
    },
  });
}

// A sleep timer that cannot be seen is a timer people forget they set, so the
// player bar carries a quiet countdown while one is running.
export function updateSleepChip() {
  const el = document.getElementById('pbSleep');
  if (!el) return;
  const sl = player.sleep;
  if (!sl) { el.hidden = true; return; }
  el.hidden = false;
  if (sl.mode === 'track') { el.textContent = t('sleepEndOfTrack'); return; }
  const left = Math.max(0, sl.endsAt - Date.now());
  const m = Math.floor(left / 60000);
  const sec = Math.floor((left % 60000) / 1000);
  el.textContent = `${m}:${String(sec).padStart(2, '0')}`;
}
