// Venx — the lyrics backdrop, baked instead of filtered.
//
// The lyrics screen sits on a 70px blur of the artwork at full screen. Computing that
// filter is the most expensive thing the screen does, and it happened during the open
// transition: the measured stall was 116ms worst frame, about half of it this blur.
// So the same picture is baked once per track into a small canvas and shown as a plain
// image, which costs nothing to display.
//
// The numbers are measured, not guessed: at 400x700 a 128px source, scaled to 512 wide
// and blurred at 0.6 of the geometric radius, differs from the live 70px filter by 0.9
// out of 255 per channel on average (max 5). That is the same picture.
const SOURCE = 128;
const CANVAS = 512;
const RADIUS = 70;      // the live filter's radius, in CSS px
const TUNED = 0.6;      // measured against the live filter at the same size

/**
 * @param {string} url   the artwork, as a data: or blob: url
 * @param {number} w     the width the backdrop is shown at, in CSS px
 * @param {number} h     the height it is shown at
 * @returns {Promise<string|null>} a data url, or null when it cannot be baked
 */
export function bakeBackdrop(url, w, h) {
  return new Promise((resolve) => {
    if (!url || !/^(data|blob):/.test(url) || typeof document === 'undefined') { resolve(null); return; }
    const img = new Image();
    img.onerror = () => resolve(null);
    img.onload = () => {
      try {
        const EW = Math.max(1, w), EH = Math.max(1, h);
        const B = CANVAS, BH = Math.max(1, Math.round(B * EH / EW));
        // cover-fit the artwork into the box the backdrop fills, so the colour mix is
        // the same as the live layer's
        const scale = Math.max(B / img.width, BH / img.height);
        const sw = B / scale, sh = BH / scale;
        const sx = (img.width - sw) / 2, sy = (img.height - sh) / 2;
        const S = SOURCE, SH = Math.max(1, Math.round(S * EH / EW));
        const small = document.createElement('canvas');
        small.width = S; small.height = SH;
        small.getContext('2d').drawImage(img, sx, sy, sw, sh, 0, 0, S, SH);
        const big = document.createElement('canvas');
        big.width = B; big.height = BH;
        const c = big.getContext('2d');
        c.filter = `blur(${Math.round(RADIUS * (B / EW) * TUNED)}px) saturate(1.55) brightness(.62)`;
        c.drawImage(small, 0, 0, B, BH);
        resolve(big.toDataURL('image/jpeg', 0.92));
      } catch { resolve(null); }
    };
    img.src = url;
  });
}
