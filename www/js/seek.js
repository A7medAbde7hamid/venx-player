// Venx — the seek surface. Seven shapes, one behaviour: drag to scrub, tap to
// jump, elapsed and remaining time always visible. Changing shape never touches
// the audio element, so playback carries on.
import { seekFraction, player, position, duration } from './player.js';
import { getSettings, setSettings, db } from './db.js';
import { $, fmtTime, clamp, openSheet, closeSheet } from './ui.js';
import { t } from './i18n.js';

export const SHAPES = [
  ['edge', 'seekEdge', 'A hairline that hugs the bottom of the cover'],
  ['bar', 'seekBar', 'The plain straight line'],
  ['arc', 'seekArc', 'A shallow arc under the cover'],
  ['wave', 'seekWave', 'A waveform band you drag through'],
  ['segments', 'seekSegments', 'A rail of blocks that fill one by one'],
  ['playring', 'seekPlayring', 'Progress on the play button itself'],
  ['side', 'seekSide', 'A vertical rail inside the cover edge'],
];

const state = { kind: 'edge', drag: false, peaks: [], pct: 0 };

export const seekUI = {
  async mount() {
    const s = await getSettings();
    const layout = document.getElementById('np')?.dataset.layout;
    // 'ring' was the old spinner-around-the-cover style; it is gone
    const saved = (s.seek || 'edge') === 'ring' ? 'edge' : (s.seek || 'edge');
    state.kind = (layout === 'console' && saved === 'edge') ? 'bar' : saved;
    build();
  },
  set(t, d) {
    const pct = d ? clamp(t / d, 0, 1) : 0;
    state.pct = pct;
    const host = $('#seekHost');
    if (host) host.style.setProperty('--p', `${pct * 100}%`);
    if (state.kind === 'playring') {
      const circle = $('#seekPlayProgress');
      if (circle) {
        const C = 2 * Math.PI * Number(circle.getAttribute('r'));
        circle.style.strokeDasharray = String(C);
        circle.style.strokeDashoffset = String(C * (1 - pct));
      }
      const knob = $('#seekPlayKnob');
      if (knob) {
        const a = -Math.PI / 2 + pct * Math.PI * 2;
        knob.setAttribute('cx', String(50 + Math.cos(a) * 43));
        knob.setAttribute('cy', String(50 + Math.sin(a) * 43));
      }
    }
    if (state.kind === 'arc') {
      const path = $('#seekArcProgress');
      if (path) {
        const L = path.getTotalLength();
        path.style.strokeDasharray = String(L);
        path.style.strokeDashoffset = String(L * (1 - pct));
        const pt = path.getPointAtLength(L * pct);
        const knob = $('#seekArcKnob');
        if (knob) knob.style.transform = `translate(${pt.x}px, ${pt.y}px)`;
      }
    }
    if (state.kind === 'wave') paintWave(pct);
    if (state.kind === 'segments') {
      const blocks = document.querySelectorAll('#seekSegments i');
      const on = Math.round(pct * blocks.length);
      blocks.forEach((b, i) => {
        b.classList.toggle('is-on', i < on);
        b.classList.toggle('is-head', i === on - 1);
      });
    }
    if (state.kind === 'edge') {
      const fill = $('#seekEdgeFill');
      if (fill) fill.style.width = `${pct * 100}%`;
      const dot = $('#seekEdgeDot');
      if (dot) dot.style.left = `${pct * 100}%`;
    }
    if (state.kind === 'side') {
      const bar = $('#seekSideFill');
      if (bar) bar.style.height = `${pct * 100}%`;
      const th = $('#seekSideThumb');
      if (th) th.style.top = `${pct * 100}%`;
    }
    const cur = $('#npCur'); const dur = $('#npDur');
    if (cur) cur.textContent = fmtTime(t);
    if (dur) dur.textContent = d > 0 ? `-${fmtTime(Math.max(0, d - t))}` : '0:00';
    const pbCur = $('#pbCur'); const pbDur = $('#pbDur');
    if (pbCur) pbCur.textContent = fmtTime(t);
    if (pbDur) pbDur.textContent = fmtTime(d);
  },
  async cycle(kind) {
    await setSettings({ seek: kind });
    state.kind = kind;
    build();
    document.documentElement.dataset.seek = kind;
    // the cover shape follows the control: a ring wants a record, not a card
    const np = document.getElementById('np');
    if (np) np.dataset.art = 'square';
  },
  async openChooser() {
    const s = await getSettings();
    // what is on screen right now, not just what is stored: a layout can
    // override the style, and the highlight must not lie about it
    const cur = state.kind || s.seek || 'edge';
    openSheet({
      title: t('seekControl'),
      body: `<div class="seek-preview">
          <div class="sp-stage" id="spStage">${phoneMarkup(cur)}</div>
        </div>
        <div class="seek-grid">
          ${SHAPES.map(([k, key]) => `<button class="seek-tile ${cur === k ? 'is-on' : ''}" data-seek-set="${k}">
            <span class="st-prev">${previewMarkup(k, false)}</span><span class="st-label">${t(key)}</span></button>`).join('')}
        </div>`,
      onMount: (host) => {
        host.addEventListener('click', async (e) => {
          const tile = e.target.closest('[data-seek-set]');
          if (!tile) return;
          const k = tile.dataset.seekSet;
          await seekUI.cycle(k);
          host.querySelectorAll('.seek-tile').forEach((t) => t.classList.toggle('is-on', t.dataset.seekSet === k));
          const stage = host.querySelector('#spStage');
          if (stage) stage.innerHTML = phoneMarkup(k);
        });
      },
    });
  },
};

// The Settings preview is a miniature of the real player: the current track's
// artwork, its real accent, and the chosen control running in motion. No
// wireframe, no placeholder square.
function phoneMarkup(kind) {
  const art = document.querySelector('#npArt');
  const artHtml = art ? art.innerHTML : '';
  const phH = art ? art.style.getPropertyValue('--ph-h') : '';
  const artStyle = phH ? ` style="--ph-h:${phH}"` : '';
  const artCls = art && art.classList.contains('art-ph') ? ' art-ph' : '';
  const title = document.querySelector('#npTitle')?.textContent?.trim() || '';
  const artist = document.querySelector('#npArtist')?.textContent?.trim() || '';
  const ctl = miniCtl(kind);
  const under = ['bar', 'arc', 'wave', 'segments'].includes(kind);
  const inCover = kind === 'edge' || kind === 'side';
  const onPlay = kind === 'playring';
  return `<div class="sp-mini" data-kind="${kind}">
    <div class="sp-mini-artwrap">
      <div class="sp-mini-art${artCls}"${artStyle}>${artHtml}</div>
      ${inCover ? ctl : ''}
    </div>
    <div class="sp-mini-titles"><b dir="auto">${escHtml(title)}</b><span dir="auto">${escHtml(artist)}</span></div>
    ${under ? `<div class="sp-mini-ctl">${ctl}</div>` : ''}
    <div class="sp-mini-times"><span>1:12</span><span>-2:20</span></div>
    <div class="sp-mini-play">${onPlay ? ctl : '<svg class="ico"><use href="#i-play"/></svg>'}</div>
  </div>`;
}

function escHtml(v) {
  return String(v).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
}

// the control as it actually behaves, drawn small: the movement is the style's
// real progress, not a decorative pulse
function miniCtl(kind) {
  switch (kind) {
    case 'edge': return `<div class="m-edge"><i></i><span></span></div>`;
    case 'arc': return `<div class="m-arc"><svg viewBox="0 0 120 26">
        <path d="M4 22 Q60 0 116 22" pathLength="100" class="m-track"/>
        <path d="M4 22 Q60 0 116 22" pathLength="100" class="m-fill m-dash"/>
      </svg></div>`;
    case 'wave': return `<div class="m-wave">${Array.from({ length: 20 }, (_, i) => `<i style="--i:${i}"></i>`).join('')}</div>`;
    case 'segments': return `<div class="m-seg">${Array.from({ length: 14 }, (_, i) => `<i style="--i:${i}"></i>`).join('')}</div>`;
    case 'playring': return `<div class="m-play"><svg viewBox="0 0 100 100">
        <circle cx="50" cy="50" r="46" pathLength="100" class="m-fill m-dash-round" transform="rotate(-90 50 50)"/></svg>
        <svg class="ico"><use href="#i-play"/></svg></div>`;
    case 'side': return `<div class="m-side"><i></i><span></span></div>`;
    default: return `<div class="m-bar"><i></i><span></span></div>`;
  }
}

// Every preview is drawn at the same point in the song (35%) and shows the
// handle, so a tile cannot promise something the player does not do.
function previewMarkup(kind, live) {
  const cls = live ? 'pv is-live' : 'pv';
  switch (kind) {
    case 'edge':
      return `<div class="${cls} pv-edge"><i></i><span></span></div>`;
    case 'arc':
      return `<div class="${cls} pv-arc"><svg viewBox="0 0 120 34">
        <path d="M6 28 Q60 -4 114 28" pathLength="100" class="pv-track"/>
        <path d="M6 28 Q60 -4 114 28" pathLength="100" class="pv-fill pv-at35"/>
        <circle cx="43" cy="13" r="3.2" class="pv-dot"/></svg></div>`;
    case 'wave':
      return `<div class="${cls} pv-wave">${Array.from({ length: 18 }, (_, i) => `<i style="--i:${i}" class="${i < 7 ? 'on' : ''}"></i>`).join('')}</div>`;
    case 'segments':
      return `<div class="${cls} pv-seg">${Array.from({ length: 12 }, (_, i) => `<i class="${i < 4 ? 'on' : ''} ${i === 4 ? 'edge' : ''}"></i>`).join('')}</div>`;
    case 'playring':
      return `<div class="${cls} pv-play"><span></span><svg viewBox="0 0 100 100">
        <circle cx="50" cy="50" r="43" pathLength="100" class="pv-fill pv-at35" transform="rotate(-90 50 50)"/>
        <circle cx="50" cy="7" r="3.4" class="pv-dot"/></svg></div>`;
    case 'side':
      return `<div class="${cls} pv-side"><i></i><span></span></div>`;
    default:
      return `<div class="${cls} pv-bar"><i></i><span></span></div>`;
  }
}

function build() {
  const host = $('#seekHost');
  if (!host) return;
  const wrap = $('.np-art-wrap');
  wrap?.querySelector('.seek-ring')?.remove();
  wrap?.querySelector('.seek-edge')?.remove();
  const play = $('#npPlay');
  play?.querySelector('.seek-playring')?.remove();
  $('#seekSide')?.remove();
  document.documentElement.dataset.seek = state.kind;
  host.className = `seek-host is-${state.kind}`;

  if (state.kind === 'bar') {
    host.innerHTML = `<div class="seek-bar"><i class="seek-fill"></i><span class="seek-thumb"></span></div>`;
    wireLinear(host, () => host.querySelector('.seek-bar'));
  } else if (state.kind === 'edge') {
    host.innerHTML = '';
    if (wrap) {
      const line = document.createElement('div');
      line.className = 'seek-edge';
      line.id = 'seekEdge';
      line.innerHTML = `<i id="seekEdgeFill"></i><span class="seek-edge-dot" id="seekEdgeDot"></span>`;
      wrap.appendChild(line);
      wireLinear(host, () => $('#seekEdge'));
    }
  } else if (state.kind === 'arc') {
    host.innerHTML = `<svg class="seek-arc" viewBox="0 0 300 58">
        <path class="arc-track" d="M 10 50 Q 150 4 290 50"/>
        <path id="seekArcProgress" d="M 10 50 Q 150 4 290 50"/>
        <circle id="seekArcKnob" r="5.5"/>
      </svg>`;
    wireLinear(host, () => host.querySelector('.seek-arc'));
  } else if (state.kind === 'wave') {
    host.innerHTML = `<canvas class="seek-wave" id="seekWave"></canvas>`;
    loadPeaks();
    wireLinear(host, () => $('#seekWave'));
  } else if (state.kind === 'segments') {
    host.innerHTML = `<div class="seek-segments" id="seekSegments">${Array.from({ length: 40 }, () => '<i></i>').join('')}</div>`;
    wireLinear(host, () => host.querySelector('#seekSegments'));
  } else if (state.kind === 'playring') {
    host.innerHTML = hintHtml();
    if (play) {
      const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      svg.setAttribute('class', 'seek-playring');
      svg.setAttribute('viewBox', '0 0 100 100');
      svg.style.cssText = 'position:absolute;left:50%;top:50%;width:96px;height:96px;margin:-48px 0 0 -48px;transform:none;overflow:visible;';
      svg.innerHTML = `<circle cx="50" cy="50" r="43" fill="none" stroke="rgba(255,255,255,.13)" stroke-width="3"/>
        <circle id="seekPlayProgress" cx="50" cy="50" r="43" fill="none" stroke="rgb(var(--a1))" stroke-width="3"
          stroke-linecap="round" transform="rotate(-90 50 50)"/>
        <circle id="seekPlayKnob" r="3.2" cx="50" cy="7" fill="var(--text)"/>`;
      play.appendChild(svg);
      wireRing(svg, true);
    }
  } else if (state.kind === 'side') {
    host.innerHTML = hintHtml();
    const rail = document.createElement('div');
    rail.className = 'seek-side';
    rail.id = 'seekSide';
    rail.innerHTML = `<i id="seekSideFill"></i><span class="seek-side-thumb" id="seekSideThumb"></span>`;
    // the rail belongs to the artwork band, not to the whole screen: it starts
    // where the cover starts and ends where the cover ends
    const art = document.querySelector('#npArt')?.getBoundingClientRect();
    const npBox = document.getElementById('np')?.getBoundingClientRect();
    if (art && npBox) {
      rail.style.top = `${Math.round(art.top - npBox.top + 18)}px`;
      rail.style.height = `${Math.round(art.height - 36)}px`;
      rail.style.right = `${Math.round(npBox.right - art.right + 6)}px`;
      rail.style.bottom = 'auto';
    }
    $('#np').appendChild(rail);
    wireVertical(rail);
  }
  const t = position();
  seekUI.set(t, duration());
}

// No instruction lines on the player: a ring with a handle, a bar, an arc are
// self-evident. Anything that needs explaining belongs in Settings.
function hintHtml() {
  return '';
}

function progressFrom(clientX, el) {
  const r = el.getBoundingClientRect();
  return clamp((clientX - r.left) / r.width, 0, 1);
}

function wireLinear(host, getEl) {
  const el = getEl();
  if (!el) return;
  const move = (e) => {
    if (!state.drag) return;
    const x = e.touches ? e.touches[0].clientX : e.clientX;
    const p = progressFrom(x, el);
    seekUI.set(p * (duration()), duration());
  };
  const down = (e) => { state.drag = true; el.classList?.add('is-dragging'); el.setPointerCapture?.(e.pointerId); move(e); };
  const up = (e) => {
    if (!state.drag) return;
    state.drag = false;
    el.classList?.remove('is-dragging');
    const x = e.changedTouches ? e.changedTouches[0].clientX : e.clientX;
    seekFraction(progressFrom(x, el));
  };
  el.addEventListener('pointerdown', down);
  el.addEventListener('pointermove', move);
  el.addEventListener('pointerup', up);
  el.addEventListener('pointercancel', () => { state.drag = false; });
  el.addEventListener('touchstart', down, { passive: true });
  el.addEventListener('touchmove', move, { passive: true });
  el.addEventListener('touchend', up, { passive: true });
}

function wireVertical(el) {
  const move = (e) => {
    if (!state.drag) return;
    const r = el.getBoundingClientRect();
    const y = (e.touches ? e.touches[0].clientY : e.clientY) - r.top;
    const p = clamp(y / r.height, 0, 1);
    seekUI.set(p * (duration()), duration());
  };
  const up = (e) => {
    if (!state.drag) return;
    state.drag = false;
    el.classList?.remove('is-dragging');
    const r = el.getBoundingClientRect();
    const y = (e.changedTouches ? e.changedTouches[0].clientY : e.clientY) - r.top;
    seekFraction(clamp(y / r.height, 0, 1));
  };
  el.addEventListener('pointerdown', (e) => { state.drag = true; move(e); });
  el.addEventListener('pointermove', move);
  el.addEventListener('pointerup', up);
  el.addEventListener('touchstart', (e) => { state.drag = true; move(e); }, { passive: true });
  el.addEventListener('touchmove', move, { passive: true });
  el.addEventListener('touchend', up, { passive: true });
}

function wireRing(svg, small = false) {
  const cx = small ? 50 : 140, cy = small ? 50 : 140, size = small ? 100 : 280;
  const angleTo = (e) => {
    const r = svg.getBoundingClientRect();
    const x = ((e.touches ? e.touches[0].clientX : e.clientX) - r.left) / r.width * size;
    const y = ((e.touches ? e.touches[0].clientY : e.clientY) - r.top) / r.height * size;
    let a = Math.atan2(y - cy, x - cx) + Math.PI / 2;
    if (a < 0) a += Math.PI * 2;
    return a / (Math.PI * 2);
  };
  const move = (e) => { if (state.drag) seekUI.set(angleTo(e) * (duration()), duration()); };
  svg.addEventListener('pointerdown', (e) => { state.drag = true; move(e); });
  svg.addEventListener('pointermove', move);
  svg.addEventListener('pointerup', (e) => { if (!state.drag) return; state.drag = false; seekFraction(angleTo(e)); });
  svg.addEventListener('touchstart', (e) => { state.drag = true; move(e); }, { passive: true });
  svg.addEventListener('touchmove', move, { passive: true });
  svg.addEventListener('touchend', (e) => { if (!state.drag) return; state.drag = false; seekFraction(angleTo(e)); }, { passive: true });
}

// ---------- waveform ----------
const PEAKS = 64;

async function loadPeaks() {
  const track = player.current;
  if (!track) return;
  const cached = await db.get('lyrics', `peaks_${track.id}`).catch(() => null);
  if (cached?.peaks) { state.peaks = cached.peaks; paintWave(); return; }
  state.peaks = pseudoPeaks(track.id);
  paintWave();
  try {
    const { fileForTrack } = await import('./library.js');
    const file = await fileForTrack(track);
    if (!file) return;
    const buf = await file.arrayBuffer();
    const ctx = new (window.AudioContext || window.webkitAudioContext)();
    const audio = await ctx.decodeAudioData(buf.slice(0));
    const ch = audio.getChannelData(0);
    const block = Math.floor(ch.length / PEAKS) || 1;
    const peaks = [];
    for (let i = 0; i < PEAKS; i++) {
      let max = 0;
      for (let j = 0; j < block; j += 40) max = Math.max(max, Math.abs(ch[i * block + j] || 0));
      peaks.push(max);
    }
    const norm = Math.max(...peaks) || 1;
    state.peaks = peaks.map((p) => Math.max(0.06, p / norm));
    ctx.close();
    await db.put('lyrics', { id: `peaks_${track.id}`, peaks: state.peaks });
    paintWave();
  } catch { /* keep the placeholder */ }
}

function pseudoPeaks(seed) {
  let h = 0;
  for (let i = 0; i < seed.length; i++) h = (h * 31 + seed.charCodeAt(i)) >>> 0;
  return Array.from({ length: PEAKS }, (_, i) => {
    h = (h * 1103515245 + 12345) >>> 0;
    const v = ((h >>> 8) % 100) / 100;
    return 0.18 + 0.82 * Math.abs(Math.sin(i / 5) * 0.6 + v * 0.5);
  });
}

function paintWave(pct = state.pct) {
  const c = $('#seekWave');
  if (!c) return;
  const dpr = Math.min(2, window.devicePixelRatio || 1);
  const w = c.clientWidth || 300;
  const h = c.clientHeight || 46;
  if (c.width !== Math.round(w * dpr) || c.height !== Math.round(h * dpr)) {
    c.width = Math.round(w * dpr); c.height = Math.round(h * dpr);
  }
  const ctx = c.getContext('2d');
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.clearRect(0, 0, w, h);
  const n = state.peaks.length || 1;
  const bw = w / n;
  const accent = getComputedStyle(document.documentElement).getPropertyValue('--a1').trim() || '206 158 96';
  const rgb = accent.replace(/ /g, ',');
  const mid = h / 2;
  for (let i = 0; i < n; i++) {
    const bh = Math.max(3, state.peaks[i] * (h - 8));
    const x = i * bw;
    const played = (x + bw / 2) / w <= pct;
    ctx.fillStyle = played ? `rgba(${rgb}, .95)` : 'rgba(255,255,255,.18)';
    const y = mid - bh / 2;
    const r = Math.min(1.5, bw / 3);
    ctx.beginPath();
    if (ctx.roundRect) ctx.roundRect(x + bw * 0.18, y, Math.max(1.4, bw * 0.64), bh, r);
    else ctx.rect(x + bw * 0.18, y, Math.max(1.4, bw * 0.64), bh);
    ctx.fill();
  }
  const px = Math.max(1, Math.min(w - 1, w * pct));
  ctx.fillStyle = 'rgba(255,255,255,.9)';
  ctx.fillRect(px - 1, 3, 2, h - 6);
}
