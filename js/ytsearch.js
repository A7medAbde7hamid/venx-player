// Search that returns music, not everything YouTube has. The music client answers
// with songs, videos and artists only, which is what a player should show; the
// general search is kept as the fallback for the obscure thing music does not carry.
import { native } from './native.js';

const MUSIC = 'https://music.youtube.com/youtubei/v1/search?prettyPrint=false';
const GENERAL = 'https://www.youtube.com/youtubei/v1/search?prettyPrint=false';
const MUSIC_CTX = { client: { clientName: 'WEB_REMIX', clientVersion: '1.20240725.01.00', hl: 'ar', gl: 'EG' } };
const GENERAL_CTX = { client: { clientName: 'WEB', clientVersion: '2.20240726.00.00', hl: 'ar', gl: 'EG' } };
// the music client's own "songs" tab: audio tracks, no clips, no commentary
const SONGS = 'EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D';

const runs = (o) => (o?.runs || []).map((r) => r.text).join('') || o?.simpleText || '';
const norm = (s) => String(s || '').toLowerCase().replace(/[\u064B-\u0652\u0640]/g, '').replace(/[^\p{L}\p{N}]+/gu, '');

function collect(node, hit, out) {
  if (!node || typeof node !== 'object') return out;
  if (node[hit]) { out.push(node[hit]); }
  for (const k of Object.keys(node)) {
    const v = node[k];
    if (v && typeof v === 'object') collect(v, hit, out);
  }
  return out;
}

function parseMusic(data, query) {
  const rows = collect(data, 'musicResponsiveListItemRenderer', []);
  const out = [];
  for (const r of rows) {
    const cols = (r.flexColumns || []).map((c) => runs(c.musicResponsiveListItemFlexColumnRenderer?.text));
    const title = cols[0] || '';
    const meta = cols.slice(1).join(' • ');
    const id = r.playlistItemData?.videoId || r.overlay?.musicItemThumbnailOverlayRenderer?.content?.musicPlayButtonRenderer?.playNavigationEndpoint?.watchEndpoint?.videoId;
    // artists, albums and playlists carry no video to download; they are not rows here
    if (!id || !title) continue;
    const dur = (meta.match(/\b\d{1,2}:\d{2}(?::\d{2})?\b/) || [''])[0];
    const parts = meta.split('•').map((s) => s.trim()).filter(Boolean);
    const kind = parts.find((p) => /^(أغنية|فيديو|مقطع|song|video)$/i.test(p)) || '';
    const artist = parts.find((p) => p !== kind && p !== dur && !/مشاهدة|تشغيل|views|plays/i.test(p)) || '';
    // the artist's own channel id: the same singer under two scripts is one artist
    const first = r.flexColumns?.[1]?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.[0];
    const artistId = first?.navigationEndpoint?.browseEndpoint?.browseId || '';
    out.push({ id, title, channel: artist, artistId, duration: dur, kind });
  }
  return out;
}

function parseGeneral(data, query) {
  const rows = collect(data, 'videoRenderer', []);
  const out = [];
  for (const v of rows) {
    if (!v.videoId) continue;
    out.push({
      id: v.videoId,
      title: runs(v.title),
      channel: runs(v.ownerText) || runs(v.longBylineText),
      duration: v.lengthText?.simpleText || '',
      kind: '',
    });
  }
  return out;
}

// When one artist fills the list, repeating their name on every row is noise: he
// searched for them. When the list is mixed, the artist is what tells the rows
// apart and it stays. Decided per result set so a list never mixes both.
function clean(rows, query) {
  const q = norm(query);
  const counts = new Map();
  for (const r of rows) {
    const key = r.artistId || norm(r.channel);
    if (key) counts.set(key, (counts.get(key) || 0) + 1);
  }
  let dominant = '';
  let best = 0;
  for (const [k, n] of counts) if (n > best) { best = n; dominant = k; }
  if (best * 2 < rows.length) dominant = '';
  const seen = new Set();
  return rows
    .map((r) => {
      const a = norm(r.channel);
      const key = r.artistId || a;
      const same = a && ((q && (a.includes(q) || q.includes(a))) || (dominant && key === dominant));
      const { artistId, ...rest } = r;
      return { ...rest, channel: same ? '' : r.channel };
    })
    .filter((r) => (seen.has(r.id) ? false : seen.add(r.id)));
}

async function call(url, ctx, query, params) {
  const body = { context: ctx, query };
  if (params) body.params = decodeURIComponent(params);
  const res = await native.httpPost(url, JSON.stringify(body), {
    origin: 'https://music.youtube.com',
    referer: 'https://music.youtube.com/',
  });
  if (!res?.ok) return null;
  try { return typeof res.data === 'string' ? JSON.parse(res.data) : res.data; } catch { return null; }
}

export async function searchYoutube(query, limit = 20) {
  const q = String(query || '').trim();
  if (!q) return [];
  const songs = await call(MUSIC, MUSIC_CTX, q, SONGS);
  if (songs) {
    const rows = clean(parseMusic(songs, q), q);
    if (rows.length) return rows.slice(0, limit);
  }
  // nothing in the music catalogue: everything the music client knows, then YouTube itself
  const music = await call(MUSIC, MUSIC_CTX, q);
  if (music) {
    const rows = clean(parseMusic(music, q), q);
    if (rows.length) return rows.slice(0, limit);
  }
  const general = await call(GENERAL, GENERAL_CTX, q);
  if (!general) throw new Error('search failed');
  return clean(parseGeneral(general, q), q).slice(0, limit);
}

// The one he already uses by hand: it takes the video in the address, so the app can
// hand it to his browser with the song already in it.
export const BROWSER_SITE = {
  id: 'ytmp3m',
  url: (v) => `https://ytmp3m.yt/#u=${encodeURIComponent(`https://youtu.be/${v}`)}`,
};

// The chain, tried inside the app in this order. Each one loads and takes a link in
// its own box, which the hidden page fills in for it. None of them is verified end to
// end - the last step is a download the site decides on - so the chain is a chance,
// never a promise, and it never blocks the browser handoff.
export const CHAIN = [
  { id: 'ytmp3.la', page: 'https://ytmp3.la/', seen: 'loads, converter box present' },
  { id: 'y2mate.nu', page: 'https://y2mate.nu/', seen: 'loads, converter box present' },
  { id: 'mp3yt.is', page: 'https://mp3yt.is/', seen: 'loads, converter box present' },
];
