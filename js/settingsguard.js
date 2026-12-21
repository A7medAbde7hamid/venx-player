// Settings are one row in the meta store. A write that is interrupted, or a row that is
// damaged, used to be indistinguishable from "he never chose anything": reads merged the
// bad value over the defaults and every preference was quietly gone. The row now carries
// a checksum, and the previous good copy is kept beside it, so damage is detected and
// recovered instead of being mistaken for a fresh install.

/** FNV-1a over the serialised settings. Cheap, dependency-free, and enough to notice a
 *  truncated or mangled row; it is a corruption check, not a security measure. */
export function settingsHash(value) {
  let s;
  try { s = JSON.stringify(value); } catch { return null; }
  if (typeof s !== 'string') return null;
  let h = 0x811c9dc5;
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 0x01000193) >>> 0;
  }
  return h.toString(16);
}

/** The settings a row carries, or null if the row is missing or damaged.
 *  A row written before the checksum existed has no `h` and is accepted: an older
 *  settings blob must keep working, not be discarded as corrupt. */
export function settingsFromRow(row) {
  if (!row || typeof row !== 'object') return null;
  const v = row.v;
  if (!v || typeof v !== 'object' || Array.isArray(v)) return null;
  if (typeof row.h === 'string' && row.h.length > 0) {
    const want = settingsHash(v);
    if (want !== null && want !== row.h) return null;
  }
  return v;
}
