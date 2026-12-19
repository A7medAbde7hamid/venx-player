const endpoint = 'https://translate.googleapis.com/translate_a/single';

export async function translateLines(lines, to = 'ar', { active = () => true } = {}) {
  const { lookupsEnabled } = await import('./db.js');
  if (!(await lookupsEnabled())) return Array(lines.length).fill(null);
  const translated = Array(lines.length).fill(null);
  const pending = new Map();
  let next = 0;
  const worker = async () => {
    while (active() && next < lines.length) {
      const i = next++;
      const line = lines[i].trim();
      if (!line) continue;
      if (!pending.has(line)) pending.set(line, translateLine(line, to).catch(() => null));
      translated[i] = await pending.get(line);
    }
  };
  await Promise.all(Array.from({ length: Math.min(3, lines.length) }, worker));
  return translated;
}

async function translateLine(text, to) {
  const url = new URL(endpoint);
  url.search = new URLSearchParams({ client:'gtx', sl:'auto', tl:to, dt:'t', q:text });
  const response = await fetch(url, {
    credentials: 'omit', referrerPolicy: 'no-referrer', cache: 'no-store',
    signal: AbortSignal.timeout(7000),
  });
  if (!response.ok) return null;
  const data = await response.json();
  if (!Array.isArray(data?.[0])) return null;
  const result = data[0].map((s) => typeof s?.[0] === 'string' ? s[0] : '').join('').trim();
  return result && (to !== 'ar' || /\p{Script=Arabic}/u.test(result)) ? result : null;
}
