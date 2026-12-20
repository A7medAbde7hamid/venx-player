// Venx — the seek surface. Six styles, one behaviour: the whole band under
// the title is the drag surface, so every style has the same generous hit area.
// Changing style never touches the audio element, so playback carries on.
import { seekFraction, player, position, duration } from './player.js';
import { getSettings, setSettings, db } from './db.js';
import { $, fmtTime, clamp, openSheet } from './ui.js';
import { t } from './i18n.js';
import { STYLES, controlMarkup, paintControl, paintWave as drawWave, mmss, isStyle } from './seekstyles.js';

export const SHAPES = STYLES.map((s) => [s.id, s.label, '']);

const state = { kind: 'bar', drag: false, peaks: [], pct: 0 };

export const seekUI = {
  async mount() {
    const s = await getSettings();
    const saved = isStyle(s.seek) ? s.seek : 'bar';
    // a style that no longer exists is not left in the settings: the stored
    // value becomes bar, so what is saved is what is on screen
    if (s.seek && !isStyle(s.seek)) setSettings({ seek: 'bar' }).catch(() => {});
    state.kind = saved;
    build();
  },
  set(t, d) {
    const pct = d ? clamp(t / d, 0, 1) : 0;
    state.pct = pct;
    const host = $('#seekHost');
    paintControl(state.kind, host, t, d, state.drag);
    if (state.kind === 'wave') paintWave(pct);
    if (state.kind === 'ring') paintRing(pct);
    const cur = $('#npCur'); const dur = $('#npDur');
    if (cur) cur.textContent = fmtTime(t);
    // elapsed and total, both positive, the same everywhere
    if (dur) dur.textContent = d > 0 ? fmtTime(d) : '0:00';
    const pbCur = $('#pbCur'); const pbDur = $('#pbDur');
    if (pbCur) pbCur.textContent = fmtTime(t);
    if (pbDur) pbDur.textContent = fmtTime(d);
  },
  async cycle(kind) {
    await setSettings({ seek: kind });
    state.kind = kind;
    build();
    document.documentElement.dataset.seek = kind;
  },
  async openChooser() {
    const s = await getSettings();
    const cur = state.kind || s.seek || 'bar';
    const dur = duration() || 214;
    openSheet({
      title: t('seekControl'),
      body: `<div class="seek-preview"><div class="sp-stage" id="spStage">${phoneMarkup(cur)}</div></div>
        <div class="seek-grid">
          ${STYLES.map(({ id, label }) => `<button class="seek-tile ${cur === id ? 'is-on' : ''}" data-seek-set="${id}">
            <span class="st-prev">${controlMarkup(id, dur * 0.35, dur, { preview: true })}</span>
            <span class="st-label">${t(label)}</span></button>`).join('')}
        </div>`,
      onMount: (host) => {
        // The wave tile carries a canvas, and a canvas draws nothing until someone
        // paints it. In the player the ticker does that; in the picker nobody did,
        // so four of the six tiles showed an empty box.
        const paintTiles = () => {
          for (const c of host.querySelectorAll('.st-prev canvas')) drawWave(c, 0.35, null);
        };
        paintTiles();
        requestAnimationFrame(paintTiles);
        host.addEventListener('click', async (e) => {
          const tile = e.target.closest('[data-seek-set]');
          if (!tile) return;
          const k = tile.dataset.seekSet;
          await seekUI.cycle(k);
          host.querySelectorAll('.seek-tile').forEach((x) => x.classList.toggle('is-on', x.dataset.seekSet === k));
          const stage = host.querySelector('#spStage');
          if (stage) stage.innerHTML = phoneMarkup(k);
          paintTiles();
        });
      },
    });
  },
};

// The Settings preview is the real control at real scale inside a miniature of
// the player: same markup, same CSS, so a tile cannot promise something the
// player does not do.
function phoneMarkup(kind) {
  const art = document.querySelector('#npArt');
  const artHtml = art ? art.innerHTML : '';
  const title = document.querySelector('#npTitle')?.textContent?.trim() || '';
  const artist = document.querySelector('#npArtist')?.textContent?.trim() || '';
  const dur = duration() || 214;
  const cur = dur * 0.35;
  return `<div class="sp-mini" data-kind="${kind}">
    <div class="sp-mini-artwrap"><div class="sp-mini-art">${artHtml}</div></div>
    <div class="sp-mini-titles"><b dir="auto">${escHtml(title)}</b><span dir="auto">${escHtml(artist)}</span></div>
    ${kind === 'ring' ? '' : `<div class="sp-mini-ctl">${controlMarkup(kind, cur, dur)}</div>`}
    <div class="sp-mini-times"><span>${mmss(cur)}</span><span>${mmss(dur)}</span></div>
    <div class="sp-mini-play"><svg class="ico"><use href="#i-play"/></svg></div>`;
}

function escHtml(v) {
  return String(v).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
}

function build() {
  const host = $('#seekHost');
  if (!host) return;
  const wrap = $('.np-art-wrap');
  wrap?.querySelector('.seek-ring-cover')?.remove();
  host.innerHTML = '';
  host.className = `seek-host is-${state.kind}`;
  document.documentElement.dataset.seek = state.kind;
  const np = document.getElementById('np');
  if (np) np.dataset.art = state.kind === 'ring' ? 'circle' : 'square';

  const dur = duration();
  host.innerHTML = controlMarkup(state.kind, position(), dur);

  if (state.kind === 'ring') {
    if (wrap) {
      const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      svg.setAttribute('class', 'seek-ring-cover');
      svg.setAttribute('viewBox', '0 0 100 100');
      svg.innerHTML = `<circle class="sk-ring-track" cx="50" cy="50" r="48" fill="none"/>
        <circle id="seekRingProg" class="sk-ring-prog" cx="50" cy="50" r="48" fill="none" transform="rotate(-90 50 50)" stroke-linecap="round"/>
        <circle id="seekRingKnob" class="sk-ring-knob" r="2.6"/>
        <circle class="sk-ring-hit" cx="50" cy="50" r="48" fill="none"/>`;
      wrap.appendChild(svg);
      // The ring belongs to the artwork, not to the row: the wrap is as wide as the
      // screen and the art is not, so sizing the ring to the wrap drew it far outside
      // the picture. Measured from the art, it sits 9 dp clear of the edge.
      const art = document.getElementById('npArt');
      const sizeToArt = () => {
        if (!art) return;
        const wr = wrap.getBoundingClientRect();
        const a = art.getBoundingClientRect();
        if (!a.width || !wr.width) return;
        const gap = 9;
        const box = a.width + gap * 2;
        svg.style.left = `${a.left - wr.left - gap}px`;
        svg.style.top = `${a.top - wr.top - gap}px`;
        svg.style.width = `${box}px`;
        svg.style.height = `${box}px`;
      };
      sizeToArt();
      requestAnimationFrame(sizeToArt);
      window.addEventListener('resize', sizeToArt, { passive: true });
      wireRing(svg);
    }
  } else if (state.kind === 'wave') {
    loadPeaks();
    wireLinear(host);
  } else {
    wireLinear(host);
  }
  seekUI.set(position(), dur);
}

// ---------- shared interaction: the band is the target ----------
function fractionFrom(clientX, el) {
  const r = el.getBoundingClientRect();
  return clamp((clientX - r.left) / r.width, 0, 1);
}

function wireLinear(host) {
  const move = (e) => {
    if (!state.drag) return;
    const x = e.touches ? e.touches[0].clientX : e.clientX;
    const p = fractionFrom(x, host);
    seekUI.set(p * duration(), duration());
  };
  const down = (e) => {
    state.drag = true;
    host.classList.add('is-dragging');
    host.setPointerCapture?.(e.pointerId);
    move(e);
  };
  const up = (e) => {
    if (!state.drag) return;
    state.drag = false;
    host.classList.remove('is-dragging');
    const x = e.changedTouches ? e.changedTouches[0].clientX : e.clientX;
    seekFraction(fractionFrom(x, host));
  };
  host.addEventListener('pointerdown', down);
  host.addEventListener('pointermove', move);
  host.addEventListener('pointerup', up);
  host.addEventListener('pointercancel', () => { state.drag = false; host.classList.remove('is-dragging'); });
  host.addEventListener('touchstart', down, { passive: true });
  host.addEventListener('touchmove', move, { passive: true });
  host.addEventListener('touchend', up, { passive: true });
}

// The ring's hit zone is an invisible 26px band around the stroke, so the
// button itself still plays and pauses.
function wireRing(svg) {
  const angleTo = (e) => {
    const r = svg.getBoundingClientRect();
    const x = ((e.touches ? e.touches[0].clientX : e.clientX) - r.left) / r.width * 100;
    const y = ((e.touches ? e.touches[0].clientY : e.clientY) - r.top) / r.height * 100;
    let a = Math.atan2(y - 50, x - 50) + Math.PI / 2;
    if (a < 0) a += Math.PI * 2;
    return a / (Math.PI * 2);
  };
  svg.addEventListener('pointerdown', (e) => { e.stopPropagation(); state.drag = true; seekUI.set(angleTo(e) * duration(), duration()); });
  svg.addEventListener('pointermove', (e) => { if (state.drag) seekUI.set(angleTo(e) * duration(), duration()); });
  svg.addEventListener('pointerup', (e) => { if (!state.drag) return; state.drag = false; seekFraction(angleTo(e)); });
  svg.addEventListener('touchstart', (e) => { e.stopPropagation(); state.drag = true; seekUI.set(angleTo(e) * duration(), duration()); }, { passive: true });
  svg.addEventListener('touchmove', (e) => { if (state.drag) seekUI.set(angleTo(e) * duration(), duration()); }, { passive: true });
  svg.addEventListener('touchend', (e) => { if (!state.drag) return; state.drag = false; seekFraction(angleTo(e)); }, { passive: true });
}

function paintRing(pct) {
  const circle = document.getElementById('seekRingProg');
  if (circle) {
    // The dash used to be a full-length dash shifted backwards by the offset. At the
    // very start of a track that shift lands on the pattern seam, and the renderer
    // then paints a stray arc on the far side of the ring - the extra orange he saw
    // at 0%. A dash that starts at the path start and a gap that follows it cannot
    // wrap: the fill only ever grows clockwise from twelve o'clock.
    const C = 2 * Math.PI * 48;
    const len = Math.max(0, Math.min(1, pct)) * C;
    circle.style.strokeDashoffset = '0';
    circle.style.strokeDasharray = `${len.toFixed(3)} ${C.toFixed(3)}`;
    circle.style.strokeLinecap = len < C * 0.03 ? 'butt' : 'round';
    circle.style.opacity = len < 0.05 ? '0' : '1';
  }
  const knob = document.getElementById('seekRingKnob');
  if (knob) {
    const a = -Math.PI / 2 + pct * Math.PI * 2;
    knob.setAttribute('cx', String(50 + Math.cos(a) * 48));
    knob.setAttribute('cy', String(50 + Math.sin(a) * 48));
  }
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
  drawWave(document.querySelector('#seekHost .sk-wave-c'), pct, state.peaks);
}
