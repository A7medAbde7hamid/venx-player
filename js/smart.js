// Smart playlists: a rule set instead of a list of ids. The list is worked out
// from the library every time it is read, so it is current by construction -
// there is no second copy to keep in step.
import { t } from './i18n.js';

export const SMART_DEFAULTS = {
  genre: '', artist: '', album: '',
  yearMin: null, yearMax: null,
  minPlays: null, addedWithinDays: null, playedWithinDays: null, notPlayedDays: null,
  favOnly: false,
  // order matters as much as the filter: "most played" that lists alphabetically
  // is not what the name says
  sort: '',
};

// The four a person actually wants, one tap each. They are ordinary rule sets,
// so he can open one afterwards and change it.
export const PRESETS = [
  { id: 'recent', rules: { playedWithinDays: 14, sort: 'recent' } },
  { id: 'most', rules: { minPlays: 2, sort: 'plays' } },
  { id: 'rest', rules: { notPlayedDays: 90, sort: 'recent' } },
  { id: 'added', rules: { addedWithinDays: 30, sort: 'added' } },
];

function yearOf(t) {
  const y = Number(t.year);
  return Number.isFinite(y) && y > 1800 ? y : null;
}

export function matches(track, rules = {}) {
  const r = { ...SMART_DEFAULTS, ...rules };
  if (r.genre && !String(track.genre || '').toLowerCase().includes(String(r.genre).toLowerCase())) return false;
  if (r.artist) {
    const names = String(track.artist || '').toLowerCase();
    if (!names.includes(String(r.artist).toLowerCase())) return false;
  }
  if (r.album) {
    const album = String(track.album || '').toLowerCase();
    if (!album.includes(String(r.album).toLowerCase())) return false;
  }
  if (r.yearMin != null || r.yearMax != null) {
    const y = yearOf(track);
    if (y == null) return false;
    if (r.yearMin != null && y < r.yearMin) return false;
    if (r.yearMax != null && y > r.yearMax) return false;
  }
  if (r.minPlays != null && (track.playCount || 0) < r.minPlays) return false;
  if (r.addedWithinDays != null) {
    const days = (Date.now() - (track.added || 0)) / 86400000;
    if (!(days <= r.addedWithinDays)) return false;
  }
  if (r.playedWithinDays != null) {
    // the mirror of "not played lately": a track that was never played cannot
    // be recent, so it is left out here rather than counted as very old
    const last = Number(track.playedAt) || 0;
    if (!last) return false;
    const days = (Date.now() - last) / 86400000;
    if (days > r.playedWithinDays) return false;
  }
  if (r.notPlayedDays != null) {
    // a track that has never been played is the strongest case of "not played
    // lately", so it belongs in the result rather than being left out
    const last = Number(track.playedAt) || 0;
    if (last) {
      const days = (Date.now() - last) / 86400000;
      if (days < r.notPlayedDays) return false;
    }
  }
  if (r.favOnly && !track.fav) return false;
  return true;
}

// A rule set that says nothing must not quietly mean "everything": an empty
// playlist is a visible answer, a playlist holding the whole library is a lie.
export function hasRules(rules) {
  const r = { ...SMART_DEFAULTS, ...(rules || {}) };
  return Boolean(r.genre) || Boolean(r.artist) || Boolean(r.album)
    || r.yearMin != null || r.yearMax != null
    || r.minPlays != null || r.addedWithinDays != null
    || r.playedWithinDays != null || r.notPlayedDays != null || r.favOnly === true;
}

export function evaluate(tracks, rules) {
  if (!hasRules(rules)) return [];
  const out = tracks.filter((t) => matches(t, rules));
  const sort = String(rules?.sort || '');
  if (sort === 'plays') out.sort((a, b) => (b.playCount || 0) - (a.playCount || 0) || (b.playedAt || 0) - (a.playedAt || 0));
  else if (sort === 'recent') out.sort((a, b) => (b.playedAt || 0) - (a.playedAt || 0));
  else if (sort === 'added') out.sort((a, b) => (b.added || 0) - (a.added || 0));
  else if (sort === 'title') out.sort((a, b) => String(a.title || '').localeCompare(String(b.title || '')));
  return out;
}

// what the rules mean, in words, so the card can say why it holds what it holds
export function describe(rules) {
  const r = { ...SMART_DEFAULTS, ...rules };
  const bits = [];
  if (r.genre) bits.push(`${t('ruleGenre')}: ${r.genre}`);
  if (r.artist) bits.push(`${t('ruleArtist')}: ${r.artist}`);
  if (r.album) bits.push(`${t('ruleAlbum')}: ${r.album}`);
  if (r.yearMin != null && r.yearMax != null) bits.push(`${r.yearMin}-${r.yearMax}`);
  else if (r.yearMin != null) bits.push(`${t('ruleYearFrom')} ${r.yearMin}`);
  else if (r.yearMax != null) bits.push(`${t('ruleYearTo')} ${r.yearMax}`);
  if (r.minPlays != null) bits.push(`${t('rulePlays')} ${r.minPlays}`);
  if (r.addedWithinDays != null) bits.push(`${t('ruleAdded')} ≤ ${r.addedWithinDays} ${t('days')}`);
  if (r.playedWithinDays != null) bits.push(`${t('rulePlayedWithin')} ${r.playedWithinDays} ${t('days')}`);
  if (r.notPlayedDays != null) bits.push(`${t('ruleNotPlayed')} ${r.notPlayedDays} ${t('days')}`);
  if (r.favOnly) bits.push(t('ruleFav'));
  if (r.sort === 'plays') bits.push(t('sortByPlays'));
  else if (r.sort === 'recent') bits.push(t('sortByRecent'));
  else if (r.sort === 'added') bits.push(t('sortByAdded'));
  else if (r.sort === 'title') bits.push(t('sortByTitle'));
  return bits.length ? bits.join(' · ') : t('ruleNoRules');
}
