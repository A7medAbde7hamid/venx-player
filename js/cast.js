// Venx — casting to a TV on the same network. The phone serves the track and
// the TV plays that address, so the Cast parts live on the phone side; this is
// the thin layer the app talks to, plus the sentences it says when it cannot.
import { t } from './i18n.js';
import { toast } from './ui.js';

const plugin = () => window.Capacitor?.Plugins?.VenxCast;

export function castAvailable() {
  return !!plugin();
}

export async function castState() {
  if (!plugin()) return { available: false, state: 'unsupported', device: '' };
  try { return await plugin().state(); } catch { return { available: false, state: 'unsupported', device: '' }; }
}

// What to say about the state, in his words, never as a greyed-out button.
export function castSentence(state) {
  if (state === 'unsupported') return t('castUnsupported');
  if (state === 'no-devices') return t('castNoDevice');
  if (state === 'connecting') return t('castConnecting');
  return '';
}

// The chooser is the real control: it lists the devices on the network and
// connects to the one he picks.
export async function openCastDialog() {
  if (!plugin()) { toast(t('castUnsupported'), 3600); return { ok: false, reason: 'unsupported' }; }
  const before = await castState();
  if (before.state === 'unsupported') { toast(t('castUnsupported'), 3600); return { ok: false, reason: 'unsupported' }; }
  let res;
  try { res = await plugin().showDialog(); } catch (err) { res = { ok: false, reason: 'dialog-failed' }; }
  if (before.state === 'no-devices') toast(t('castNoDevice'), 4200);
  return res || { ok: false };
}

// Serve the track from the phone and ask the TV to play it.
export async function castTrack(track, path) {
  if (!plugin()) return { ok: false, reason: 'unsupported' };
  const ext = String(path || '').toLowerCase().split('.').pop();
  const mime = ext === 'flac' ? 'audio/flac' : ext === 'wav' ? 'audio/wav'
    : ext === 'ogg' || ext === 'opus' ? 'audio/ogg' : ext === 'm4a' || ext === 'aac' ? 'audio/mp4' : 'audio/mpeg';
  try {
    return await plugin().castTrack({ path, title: track?.title || '', artist: track?.artist || '', contentType: mime });
  } catch (err) {
    return { ok: false, reason: 'load-failed', message: String(err?.message || err) };
  }
}

export async function stopCast() {
  if (!plugin()) return { ok: false };
  try { return await plugin().stopCast(); } catch { return { ok: false }; }
}

// One entry point for the menu row, so the sentences live in one place.
export async function castCurrent(track, path) {
  const st = await castState();
  if (st.state === 'unsupported') { toast(t('castUnsupported'), 3600); return { ok: false, reason: 'unsupported' }; }
  if (st.state === 'connected') {
    if (!path) { toast(t('castNoFile'), 3600); return { ok: false, reason: 'no-file' }; }
    const res = await castTrack(track, path);
    toast(res?.ok ? t('castSent') : t('castFailed'), 3600);
    return res;
  }
  return openCastDialog();
}
