// Venx — the seek family, one geometry.
//
// Every style draws inside the same band under the title: 56px tall, full
// width, and the whole band is the drag surface. A style changes what you see,
// never where you touch, so a thumb learns the control once.
//
// Two rules the family keeps, because the first version broke both:
//   * nothing is drawn on the artwork. The band lives under the title, and the
//     only control that leaves the band (the ring on the play button) has an
//     invisible ring-shaped hit zone, not a hairline.
//   * the times read elapsed / total, both positive, always in that order.

export const STYLES = [
  { id: 'bar', label: 'seekBar', group: 'base' },
  { id: 'edge', label: 'seekEdge', group: 'base' },
  { id: 'arc', label: 'seekArc', group: 'base' },
  { id: 'wave', label: 'seekWave', group: 'base' },
  { id: 'segments', label: 'seekSegments', group: 'base' },
  { id: 'playring', label: 'seekPlayring', group: 'base' },
  { id: 'ruler', label: 'seekRuler', group: 'new' },
  { id: 'lens', label: 'seekLens', group: 'new' },
  { id: 'grip', label: 'seekGrip', group: 'new' },
  { id: 'split', label: 'seekSplit', group: 'new' },
  { id: 'bubble', label: 'seekBubble', group: 'new' },
  { id: 'tape', label: 'seekTape', group: 'new' },
  { id: 'ghost', label: 'seekGhost', group: 'new' },
  { id: 'dial', label: 'seekDial', group: 'new' },
];

export const STYLE_IDS = STYLES.map((s) => s.id);

export function isStyle(id) { return STYLE_IDS.includes(id); }

export function mmss(sec) {
  const v = Math.max(0, Math.round(Number(sec) || 0));
  const h = Math.floor(v / 3600);
  const m = Math.floor((v % 3600) / 60);
  const s = v % 60;
  const two = (n) => String(n).padStart(2, '0');
  return h ? `${h}:${two(m)}:${two(s)}` : `${m}:${two(s)}`;
}

// label spacing for the styles that print time on the rail
function tickStep(dur) {
  const mins = Math.max(1, dur / 60);
  const steps = [1, 2, 5, 10, 15, 30];
  return steps.find((s) => mins / s <= 6) || 30;
}

function pctOf(cur, dur) {
  return dur > 0 ? Math.max(0, Math.min(1, cur / dur)) : 0;
}

export function controlMarkup(kind, cur = 0, dur = 0) {
  const p = pctOf(cur, dur);
  const P = `${(p * 100).toFixed(3)}%`;
  switch (kind) {
    case 'bar':
      return `<div class="sk sk-bar"><i class="sk-t"></i><i class="sk-f" style="width:${P}"></i><span class="sk-h" style="left:${P}"></span></div>`;

    case 'edge':
      return `<div class="sk sk-edge"><i class="sk-f" style="width:${P}"></i><span class="sk-h" style="left:${P}"></span></div>`;

    case 'arc': {
      const y = 38 - 72 * p + 72 * p * p;
      return `<div class="sk sk-arc">
        <svg viewBox="0 0 300 44" preserveAspectRatio="none" aria-hidden="true">
          <path class="sk-arc-t" d="M4 38 Q150 -14 296 38"/>
          <path class="sk-arc-f" d="M4 38 Q150 -14 296 38" pathLength="100" style="stroke-dasharray:100;stroke-dashoffset:${(100 - p * 100).toFixed(3)}"/>
        </svg>
        <span class="sk-h" style="left:${P};top:${(y / 44 * 100).toFixed(2)}%"></span>
      </div>`;
    }

    case 'wave':
      return `<div class="sk sk-wave"><canvas class="sk-wave-c"></canvas></div>`;

    case 'segments': {
      const n = 40;
      return `<div class="sk sk-seg">${Array.from({ length: n }, (_, i) =>
        `<i class="${i < Math.round(p * n) ? 'on' : ''}${i === Math.round(p * n) - 1 ? ' head' : ''}"></i>`).join('')}</div>`;
    }

    case 'playring':
      // lives on the play button; the band is empty and collapses
      return `<div class="sk sk-playring-note" aria-hidden="true"></div>`;

    case 'ruler': {
      const step = tickStep(dur);
      const total = Math.max(1, Math.floor(dur / 60));
      const ticks = [];
      for (let m = step; m <= total; m += step) {
        const at = dur > 0 ? (m * 60) / dur : 0;
        if (at >= 0.97) break;
        ticks.push(`<b style="left:${(at * 100).toFixed(2)}%"><u></u><s>${m}:00</s></b>`);
      }
      return `<div class="sk sk-ruler">
        <i class="sk-t"></i><i class="sk-f" style="width:${P}"></i>
        <span class="sk-h" style="left:${P}"></span>
        <div class="sk-ticks">${ticks.join('')}</div>
      </div>`;
    }

    case 'lens':
      return `<div class="sk sk-lens">
        <i class="sk-t"></i><i class="sk-f" style="width:${P}"></i>
        <span class="sk-h" style="left:${P}"></span>
        <span class="sk-lens-b" style="left:${P}"><b>${mmss(cur)}</b><span class="sk-lens-w"><i></i><i></i><i></i><i></i><i></i></span></span>
      </div>`;

    case 'grip':
      return `<div class="sk sk-grip"><i class="sk-t"></i><i class="sk-f" style="width:${P}"></i><span class="sk-h" style="left:${P}"></span></div>`;

    case 'split':
      return `<div class="sk sk-split"><i class="sk-f" style="width:${P}"></i><i class="sk-r" style="left:${P}"></i><span class="sk-h" style="left:${P}"></span></div>`;

    case 'bubble':
      return `<div class="sk sk-bubble"><i class="sk-t"></i><i class="sk-f" style="width:${P}"></i><span class="sk-h" style="left:${P}"></span><span class="sk-bub" style="left:${P}">${mmss(cur)}</span></div>`;

    case 'tape': {
      const step = tickStep(dur);
      const total = Math.max(1, Math.floor(dur / 60));
      const marks = [];
      for (let m = 0; m <= total; m += step) {
        const at = dur > 0 ? (m * 60) / dur : 0;
        marks.push(`<b style="left:${(at * 100).toFixed(2)}%"><u></u><s>${m}:00</s></b>`);
      }
      return `<div class="sk sk-tape">
        <div class="sk-strip"><i class="sk-tape-f" style="width:${P}"></i>${marks.join('')}</div>
        <span class="sk-needle"></span>
      </div>`;
    }

    case 'ghost':
      return `<div class="sk sk-ghost">
        <i class="sk-t"></i><i class="sk-f" style="width:${P}"></i>
        <i class="sk-g" style="left:${P};width:0"></i>
        <span class="sk-h" style="left:${P}"></span>
        <span class="sk-g-t" style="left:${P}"></span>
      </div>`;

    case 'dial':
      return `<div class="sk sk-dial">
        <span class="sk-dial-face">
          <span class="sk-dial-ticks">${Array.from({ length: 12 }, (_, i) => `<i style="transform:rotate(${i * 30}deg)"></i>`).join('')}</span>
          <span class="sk-dial-dot" style="transform:rotate(${p * 360}deg)"><u></u></span>
          <b class="sk-dial-t">${mmss(cur)}</b>
        </span>
      </div>`;

    default:
      return `<div class="sk sk-bar"><i class="sk-t"></i><i class="sk-f" style="width:${P}"></i><span class="sk-h" style="left:${P}"></span></div>`;
  }
}

// Paint one frame. Everything that moves is driven from here, so a style can
// never drift from the value the player actually has.
export function paintControl(kind, host, cur, dur, dragging = false) {
  if (!host) return;
  const p = pctOf(cur, dur);
  const P = `${(p * 100).toFixed(3)}%`;
  host.style.setProperty('--p', P);
  const q = (s) => host.querySelector(s);

  switch (kind) {
    case 'bar':
    case 'edge':
    case 'grip':
      q('.sk-f')?.style.setProperty('width', P);
      q('.sk-h')?.style.setProperty('left', P);
      break;
    case 'split':
      q('.sk-f')?.style.setProperty('width', P);
      q('.sk-r')?.style.setProperty('left', P);
      q('.sk-h')?.style.setProperty('left', P);
      break;
    case 'bubble':
      q('.sk-f')?.style.setProperty('width', P);
      q('.sk-h')?.style.setProperty('left', P);
      if (q('.sk-bub')) q('.sk-bub').textContent = mmss(cur);
      q('.sk-bub')?.style.setProperty('left', P);
      break;
    case 'lens': {
      q('.sk-f')?.style.setProperty('width', P);
      q('.sk-h')?.style.setProperty('left', P);
      const b = q('.sk-lens-b');
      if (b) {
        b.style.setProperty('left', P);
        const t = b.querySelector('b');
        if (t) t.textContent = mmss(cur);
      }
      break;
    }
    case 'arc': {
      const f = q('.sk-arc-f');
      if (f) f.style.strokeDashoffset = String(100 - p * 100);
      const h = q('.sk-h');
      if (h) {
        h.style.setProperty('left', P);
        h.style.setProperty('top', `${((38 - 72 * p + 72 * p * p) / 44 * 100).toFixed(2)}%`);
      }
      break;
    }
    case 'segments': {
      const blocks = host.querySelectorAll('.sk-seg i');
      const on = Math.round(p * blocks.length);
      blocks.forEach((b, i) => {
        b.classList.toggle('on', i < on);
        b.classList.toggle('head', i === on - 1);
      });
      break;
    }
    case 'ruler': {
      q('.sk-f')?.style.setProperty('width', P);
      q('.sk-h')?.style.setProperty('left', P);
      break;
    }
    case 'tape': {
      const strip = q('.sk-strip');
      const needle = q('.sk-needle');
      if (strip) {
        // the strip slides so the current time sits under the fixed needle
        const w = host.clientWidth || 320;
        const sw = strip.offsetWidth || w * 3;
        strip.style.transform = `translateX(${(w / 2 - p * sw).toFixed(2)}px)`;
      }
      if (needle) needle.classList.toggle('is-drag', dragging);
      q('.sk-tape-f')?.style.setProperty('width', P);
      break;
    }
    case 'ghost': {
      q('.sk-f')?.style.setProperty('width', P);
      q('.sk-h')?.style.setProperty('left', P);
      if (!dragging) {
        const g = q('.sk-g'); const gt = q('.sk-g-t');
        if (g) { g.style.left = P; g.style.width = '0'; }
        if (gt) { gt.style.left = P; gt.textContent = ''; }
      }
      break;
    }
    case 'dial': {
      q('.sk-dial-dot')?.style.setProperty('transform', `rotate(${p * 360}deg)`);
      const t = q('.sk-dial-t');
      if (t) t.textContent = mmss(cur);
      break;
    }
    case 'playring':
      break;
    default:
      break;
  }
}

// The waveform is part of the style, not of the player: the app and any preview
// draw it from the same function.
export function paintWave(canvas, pct, peaks) {
  if (!canvas) return;
  const dpr = Math.min(2, window.devicePixelRatio || 1);
  const w = canvas.clientWidth || 300;
  const h = canvas.clientHeight || 56;
  if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
    canvas.width = Math.round(w * dpr);
    canvas.height = Math.round(h * dpr);
  }
  const ctx = canvas.getContext('2d');
  if (!ctx) return;
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.clearRect(0, 0, w, h);
  const list = peaks && peaks.length ? peaks : Array.from({ length: 64 }, (_, i) =>
    0.25 + 0.75 * Math.abs(Math.sin(i / 4.3) * 0.6 + Math.sin(i / 11) * 0.4));
  const n = list.length;
  const bw = w / n;
  const accent = getComputedStyle(document.documentElement).getPropertyValue('--a1').trim() || '206 158 96';
  const rgb = accent.replace(/ /g, ',');
  const mid = h / 2;
  for (let i = 0; i < n; i++) {
    const bh = Math.max(4, list[i] * (h - 18));
    const x = i * bw;
    const played = (x + bw / 2) / w <= pct;
    ctx.fillStyle = played ? `rgba(${rgb}, .95)` : 'rgba(255,255,255,.17)';
    const y = mid - bh / 2;
    const r = Math.min(2, bw / 3);
    ctx.beginPath();
    if (ctx.roundRect) ctx.roundRect(x + bw * 0.18, y, Math.max(1.6, bw * 0.64), bh, r);
    else ctx.rect(x + bw * 0.18, y, Math.max(1.6, bw * 0.64), bh);
    ctx.fill();
  }
  const px = Math.max(1, Math.min(w - 1, w * pct));
  ctx.fillStyle = 'rgba(255,255,255,.92)';
  ctx.fillRect(px - 1, 6, 2, h - 12);
}

// The ghost style's preview: called while a finger is down, before it commits.
export function paintGhost(host, from, to, dur) {
  const g = host.querySelector('.sk-g');
  const gt = host.querySelector('.sk-g-t');
  if (!g || !gt) return;
  const a = pctOf(Math.min(from, to), dur);
  const b = pctOf(Math.max(from, to), dur);
  g.style.left = `${(a * 100).toFixed(3)}%`;
  g.style.width = `${((b - a) * 100).toFixed(3)}%`;
  const d = Math.round(to - from);
  gt.style.left = `${(b * 100).toFixed(3)}%`;
  gt.textContent = `${d >= 0 ? '+' : '−'}${mmss(Math.abs(d))}`;
}
