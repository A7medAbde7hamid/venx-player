// YouTube search, the half of the download feature that is ours and that does not
// change shape: a plain JSON search. No player response, no cipher, nothing that the
// site has to keep up with.
import { native } from './native.js';

const ENDPOINT = 'https://www.youtube.com/youtubei/v1/search?prettyPrint=false';
const CONTEXT = { client: { clientName: 'WEB', clientVersion: '2.20240726.00.00', hl: 'ar', gl: 'EG' } };

function walk(node, out) {
  if (!node || typeof node !== 'object') return out;
  if (node.videoRenderer) {
    const v = node.videoRenderer;
    const runs = (o) => (o?.runs || []).map((r) => r.text).join('') || o?.simpleText || '';
    const id = v.videoId;
    if (id) {
      out.push({
        id,
        title: runs(v.title),
        channel: runs(v.ownerText) || runs(v.longBylineText),
        duration: v.lengthText?.simpleText || '',
        thumb: v.thumbnail?.thumbnails?.slice(-1)[0]?.url || '',
        views: runs(v.shortViewCountText),
      });
    }
    return out;
  }
  for (const k of Object.keys(node)) {
    const v = node[k];
    if (v && typeof v === 'object') walk(v, out);
  }
  return out;
}

export async function searchYoutube(query, limit = 20) {
  const q = String(query || '').trim();
  if (!q) return [];
  const body = JSON.stringify({ context: CONTEXT, query: q });
  const res = await native.httpPost(ENDPOINT, body, { origin: 'https://www.youtube.com', referer: 'https://www.youtube.com/' });
  if (!res?.ok) throw new Error(`search ${res?.status || 0}`);
  let data = res.data;
  if (typeof data === 'string') data = JSON.parse(data);
  const found = walk(data, []);
  // the same video shows up twice (with and without a caption track); keep the first
  const seen = new Set();
  return found.filter((r) => (seen.has(r.id) ? false : seen.add(r.id))).slice(0, limit);
}

export const CONVERTERS = [
  // verified: loads, the video is submitted by the fragment, and the download fires
  { id: 'ytmp3m', url: (v) => `https://ytmp3m.yt/#u=${encodeURIComponent(`https://youtu.be/${v}`)}`, verified: true },
];
