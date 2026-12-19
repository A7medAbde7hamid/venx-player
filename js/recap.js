// Venx — the month story. A short sequence of screens that builds the month
// one fact at a time and ends on a card worth screenshotting. Every number is
// measured listening; nothing here is padded to look fuller.
import { t, tf, lang } from './i18n.js';
import { artUrl, ensureArt } from './ui.js';
import { lib } from './library.js';
import { listeningStats, listenReports, cairoMonth } from './library.js';

const MONTHS_AR = ['يناير', 'فبراير', 'مارس', 'أبريل', 'مايو', 'يونيو', 'يوليو', 'أغسطس', 'سبتمبر', 'أكتوبر', 'نوفمبر', 'ديسمبر'];
const MONTHS_EN = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];

function monthWords(month) {
  const [y, m] = String(month || '').split('-').map(Number);
  if (!y || !m) return month || '';
  const ar = (document.documentElement.getAttribute('lang') || 'en').startsWith('ar');
  return ar ? `${MONTHS_AR[m - 1]} ${y}` : `${MONTHS_EN[m - 1]} ${y}`;
}

function liveReport() {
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

function splitTime(ms) {
  const mins = Math.round(ms / 60000);
  return { hours: Math.floor(mins / 60), mins: mins % 60, total: mins };
}

export async function storyReport(month) {
  if (month) return (await listenReports()).find((r) => r.month === month) || null;
  return liveReport();
}

// The screens are built from whatever is real: a thin month simply has fewer
// things to say, and says that instead of inventing a highlight.
export function buildScreens(report) {
  const time = splitTime(report.listenMs || 0);
  const screens = [];
  screens.push({ kind: 'open', month: report.month });
  screens.push({ kind: 'time', time });
  screens.push({ kind: 'plays', plays: report.plays || 0, tracks: report.tracks || 0 });
  if ((report.topTracks || []).length) screens.push({ kind: 'track', track: report.topTracks[0], time });
  if ((report.topArtists || []).length) screens.push({ kind: 'artists', artists: report.topArtists.slice(0, 3) });
  screens.push({ kind: 'card', time });
  return screens;
}

const big = (n) => Number(n || 0).toLocaleString(lang === 'ar' ? 'ar-EG' : 'en-GB');

async function artFor(report) {
  const top = (report.topTracks || [])[0];
  if (!top) return null;
  const track = lib.tracks.find((x) => x.title === top.title && (x.artist || '') === (top.artist || ''))
    || lib.tracks.find((x) => x.title === top.title);
  if (!track?.artId) return null;
  try { return artUrl(track.artId) || await ensureArt(track.artId); } catch { return null; }
}

function body(screen, report, total, art) {
  const month = monthWords(report.month);
  if (screen.kind === 'open') {
    return `<div class="st-open">
      <span class="st-kicker">${esc(t('stKicker'))}</span>
      <h1 class="st-month">${esc(month)}</h1>
      <span class="st-rule" aria-hidden="true"></span>
      <p class="st-line">${esc(t('stIntro'))}</p>
    </div>`;
  }
  if (screen.kind === 'time') {
    const hero = screen.time.hours
      ? `<span class="st-num">${big(screen.time.hours)}</span><span class="st-unit">${esc(t('recapHour'))}</span>
         <span class="st-num is-second">${big(screen.time.mins)}</span><span class="st-unit">${esc(t('recapMinute'))}</span>`
      : `<span class="st-num">${big(screen.time.mins)}</span><span class="st-unit">${esc(t('recapMinute'))}</span>`;
    // a second real number, derived from the first: how much that is per day
    const days = new Date(Number(String(report.month).slice(0, 4)), Number(String(report.month).slice(5, 7)), 0).getDate() || 30;
    const perDay = Math.round(screen.time.total / days);
    return `<div class="st-time">
      <span class="st-kicker">${esc(t('stTimeKicker'))}</span>
      <span class="st-mark-month">${esc(month)}</span>
      <div class="st-hero">${hero}</div>
      <p class="st-line">${esc(tf('stPerDay', { n: perDay }))}</p>
      <p class="st-line">${esc(t('stTimeLine'))}</p>
    </div>`;
  }
  if (screen.kind === 'plays') {
    return `<div class="st-plays">
      <span class="st-kicker">${esc(t('stPlaysKicker'))}</span>
      <div class="st-pair">
        <div><b>${big(screen.plays)}</b><span>${esc(t('recapPlays'))}</span></div>
        <div><b>${big(screen.tracks)}</b><span>${esc(t('recapTracks'))}</span></div>
      </div>
      <p class="st-line">${esc(t('stPlaysLine'))}</p>
    </div>`;
  }
  if (screen.kind === 'track') {
    // the song owns the screen: its artwork is the ground, the title sits on it
    return `<div class="st-track${art ? ' has-art' : ''}"${art ? ` style="--art:url('${art}')"` : ''}>
      <span class="st-kicker">${esc(t('stTrackKicker'))}</span>
      <div class="st-track-body">
        <h2 class="st-song" dir="auto">${esc(screen.track.title)}</h2>
        <p class="st-artist" dir="auto">${esc(screen.track.artist || '')}</p>
        <span class="st-count">${big(screen.track.plays)} ${esc(t('recapPlays'))}</span>
      </div>
    </div>`;
  }
  if (screen.kind === 'artists') {
    return `<div class="st-artists">
      <span class="st-kicker">${esc(t('stArtistsKicker'))}</span>
      ${screen.artists.map((a, i) => `<div class="st-artist-row" style="--i:${i}">
        <span class="st-rank">${big(i + 1)}</span>
        <span class="st-name" dir="auto">${esc(a.name)}</span>
        <span class="st-plays-n">${big(a.plays)}</span></div>`).join('')}
    </div>`;
  }
  const time = screen.time;
  const timeText = time.hours ? `${big(time.hours)} ${t('recapHour')} ${big(time.mins)} ${t('recapMinute')}` : `${big(time.mins)} ${t('recapMinute')}`;
  return `<div class="st-card${art ? ' has-art' : ''}" id="stCard"${art ? ` style="--art:url('${art}')"` : ''}>
    <span class="st-mark">Venx</span>
    <span class="st-card-month">${esc(month)}</span>
    <div class="st-card-hero">${esc(timeText)}</div>
    <div class="st-card-line"><b>${big(report.plays || 0)}</b> ${esc(t('recapPlays'))} · <b>${big(report.tracks || 0)}</b> ${esc(t('recapTracks'))}</div>
    ${(report.topTracks || []).slice(0, 3).map((tr, i) => `<div class="st-card-row"><span>${big(i + 1)}</span><b dir="auto">${esc(tr.title)}</b><i dir="auto">${esc(tr.artist || '')}</i></div>`).join('')}
    ${(report.topArtists || []).slice(0, 2).map((a) => `<div class="st-card-row is-artist"><span></span><b dir="auto">${esc(a.name)}</b><i>${big(a.plays)}</i></div>`).join('')}
    <span class="st-card-foot">${esc(t('recapFoot'))}</span>
  </div>`;
}

function esc(v) {
  return String(v == null ? '' : v).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

export async function renderStory(mount, month, { onClose } = {}) {
  const report = await storyReport(month);
  if (!report) {
    mount.innerHTML = `<div class="empty"><h3>${esc(t('recapMissing'))}</h3><p>${esc(t('recapMissingHint'))}</p></div>`;
    return;
  }
  const screens = buildScreens(report);
  const art = await artFor(report);
  let index = 0;
  const draw = () => {
    const s = screens[index];
    mount.innerHTML = `
      <div class="story" data-kind="${s.kind}">
        <div class="st-progress">${screens.map((_, i) => `<span class="${i < index ? 'is-done' : i === index ? 'is-now' : ''}"></span>`).join('')}</div>
        <div class="st-stage">${body(s, report, screens.length, art)}</div>
        <div class="st-tap" data-st-next aria-hidden="true"></div>
        ${s.kind === 'card'
          ? `<div class="st-actions">
               <button class="btn btn-primary" data-st-copy>${esc(t('recapCopy'))}</button>
               <button class="btn btn-ghost" data-st-restart>${esc(t('stAgain'))}</button>
             </div>`
          : `<div class="st-hint">${esc(t('stTap'))}</div>`}
      </div>`;
    requestAnimationFrame(() => mount.querySelector('.story')?.classList.add('is-in'));
  };
  mount.onclick = async (e) => {
    if (e.target.closest('[data-st-copy]')) {
      const card = mount.querySelector('#stCard');
      try { await navigator.clipboard.writeText((card?.innerText || '').trim()); } catch { /* clipboard refused */ }
      mount.querySelector('[data-st-copy]')?.classList.add('is-done');
      return;
    }
    if (e.target.closest('[data-st-restart]')) { index = 0; draw(); return; }
    if (e.target.closest('[data-st-next]')) {
      if (index < screens.length - 1) { index += 1; draw(); }
      else if (onClose) onClose();
    }
  };
  draw();
}
