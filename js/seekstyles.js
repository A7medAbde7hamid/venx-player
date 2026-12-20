// Venx — the seek family, one geometry. Six styles, each a different idea.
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
  { id: 'bar', label: 'seekBar' },
  { id: 'arc', label: 'seekArc' },
  { id: 'wave', label: 'seekWave' },
  { id: 'blocks', label: 'seekSegments' },
  { id: 'ring', label: 'seekRing' },
  { id: 'tape', label: 'seekTape' },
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

export function controlMarkup(kind, cur = 0, dur = 0, { preview = false } = {}) {
  const p = pctOf(cur, dur);
  const P = `${(p * 100).toFixed(3)}%`;
  switch (kind) {
    case 'bar':
      return `<div class="sk sk-bar"><i class="sk-t"></i><i class="sk-f" style="width:${P}"></i><span class="sk-h" style="left:${P}"></span></div>`;

    case 'arc': {
      // The thumb sits ON the path, from the path's own equation. It used to be
      // placed with 38 - 72p + 72p^2 while the path is a quadratic Bezier from
      // (4,38) through (150,-14) to (296,38), whose height is 38 - 104p(1-p): the two
      // disagree by up to 8 units at the middle, which is the kink and the floating
      // thumb he saw. x is linear in the same parameter, so the parameter is p.
      const y = 38 - 104 * p * (1 - p);
      // the path runs from x=4 to x=296 inside a 300-wide box, so the thumb's left is
      // that same span, not 0..100%: four units of inset at each end was the rest of
      // the gap between the handle and the line
      const left = (4 + 292 * p) / 300 * 100;
      return `<div class="sk sk-arc">
        <svg viewBox="0 0 300 44" preserveAspectRatio="none" aria-hidden="true">
          <path class="sk-arc-t" d="M4 38 Q150 -14 296 38"/>
          <path class="sk-arc-f" d="M4 38 Q150 -14 296 38" pathLength="100" style="stroke-linecap:${p > 0.002 ? 'round' : 'butt'};stroke-dasharray:${(p * 100).toFixed(3)} 200"/>
        </svg>
        <span class="sk-h" style="left:${left.toFixed(3)}%;top:${(y / 44 * 100).toFixed(2)}%"></span>
      </div>`;
    }

    case 'wave':
      return `<div class="sk sk-wave"><canvas class="sk-wave-c"></canvas></div>`;

    case 'blocks': {
      const n = 22;
      const on = Math.round(p * n);
      return `<div class="sk sk-blocks">${Array.from({ length: n }, (_, i) =>
        `<i class="${i < on ? 'on' : ''}${i === on - 1 ? ' head' : ''}"></i>`).join('')}</div>`;
    }

    case 'ring':
      // The note is a style-picker preview, not a control: the real ring is drawn
      // around the artwork. Emitting it into the player put a fixed 35% arc on top
      // of the cover, which is the second orange segment he saw.
      return preview ? `<div class="sk sk-ring-note" aria-hidden="true"></div>` : '';

    case 'tape': {
      const step = tickStep(dur);
      const total = Math.max(1, Math.floor(dur / 60));
      const marks = [];
      for (let m = 0; m <= total; m += step) {
        const at = dur > 0 ? (m * 60) / dur : 0;
        marks.push(`<b style="left:${(at * 100).toFixed(2)}%"></b>`);
      }
      return `<div class="sk sk-tape">
        <div class="sk-strip"><i class="sk-tape-f" style="width:${P}"></i>${marks.join('')}</div>
        <span class="sk-needle"></span>
      </div>`;
    }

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
      q('.sk-f')?.style.setProperty('width', P);
      q('.sk-h')?.style.setProperty('left', P);
      break;
    case 'arc': {
      const f = q('.sk-arc-f');
      // dash = the played length, gap = the whole path: the fill starts at the left
      // end and ends exactly at the thumb. The old dasharray 100 with a shifting
      // offset drew the LAST portion instead, which is the orange that appeared at the
      // far end beyond the thumb.
      if (f) {
        // a gap longer than the whole path: one dash, no repeat, no sliver at the far end
        f.style.strokeDasharray = `${(p * 100).toFixed(3)} 200`;
        f.style.strokeDashoffset = '0';
        f.style.strokeLinecap = p > 0.002 ? 'round' : 'butt';
      }
      const h = q('.sk-h');
      if (h) {
        h.style.setProperty('left', `${((4 + 292 * p) / 300 * 100).toFixed(3)}%`);
        h.style.setProperty('top', `${((38 - 104 * p * (1 - p)) / 44 * 100).toFixed(2)}%`);
      }
      break;
    }
    case 'blocks': {
      const items = host.querySelectorAll('.sk-blocks i');
      const on = Math.round(p * items.length);
      items.forEach((b, i) => {
        b.classList.toggle('on', i < on);
        b.classList.toggle('head', i === on - 1);
      });
      break;
    }
    case 'tape': {
      const strip = q('.sk-strip');
      const needle = q('.sk-needle');
      if (strip) {
        const w = host.clientWidth || 320;
        const sw = strip.offsetWidth || w * 3;
        strip.style.transform = `translateX(${(w / 2 - p * sw).toFixed(2)}px)`;
      }
      if (needle) needle.classList.toggle('is-drag', dragging);
      q('.sk-tape-f')?.style.setProperty('width', P);
      break;
    }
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
  // the head is a bar of the wave, taller and lit, so it belongs to the shape
  const head = Math.max(0, Math.min(n - 1, Math.floor(pct * n)));
  const hx = head * bw;
  ctx.fillStyle = `rgba(${rgb}, 1)`;
  const hh = h - 8;
  ctx.beginPath();
  if (ctx.roundRect) ctx.roundRect(hx + bw * 0.18, mid - hh / 2, Math.max(2, bw * 0.64), hh, Math.min(2, bw / 3));
  else ctx.rect(hx + bw * 0.18, mid - hh / 2, Math.max(2, bw * 0.64), hh);
  ctx.fill();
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
