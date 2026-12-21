// Venx — the Android bridge. When the app runs inside the Capacitor wrapper
// there is no folder picker that can hand back a durable handle, so the
// native side reads Android's media database instead (SAF-free, no copies of
// the library) and stages the single track being played in app cache.

import { t } from './i18n.js';
const cap = () => window.Capacitor;
const plugin = () => cap()?.Plugins?.VenxMedia;

export const native = {
  available() {
    const c = cap();
    if (!c?.isNativePlatform?.()) return false;
    if (plugin()) return true;
    try { return !!c.isPluginAvailable?.('VenxMedia'); } catch { return false; }
  },

  async ringtoneAccess() {
    try { return await plugin().ringtoneAccess(); }
    catch { return { ok: false, reason: 'unavailable' }; }
  },

  async openRingtoneAccess() {
    try { return await plugin().openRingtoneAccess(); }
    catch { return { ok: false, reason: 'settings' }; }
  },

  async setTrackRingtone(track) {
    try { return await plugin().setTrackRingtone({ id: String(track.nativeId), title: track.title || '' }); }
    catch { return { ok: false, reason: 'unavailable' }; }
  },

  async diagnostics() {
    if (!this.available()) return { available: false, native: !!cap()?.isNativePlatform?.() };
    try {
      const d = await plugin().diagnostics();
      return { available: true, ...d };
    } catch (e) {
      return { available: true, error: String(e?.message || e) };
    }
  },

  // The phone copies a shared file into its own cache before answering, so the
  // bytes are ours and the sender's permission cannot expire under us.
  async takeIncomingFile() {
    if (!this.available()) return { uri: '', name: '', path: '' };
    try { return (await plugin().takeIncomingFile()) || { uri: '', name: '', path: '' }; }
    catch { return { uri: '', name: '', path: '' }; }
  },

  // A download goes straight into the folder he picked, under Music.
  async downloadUrl(url, name, folder) {
    if (!this.available()) return { ok: false, reason: 'unavailable' };
    try { return (await plugin().downloadUrl({ url, name, folder })) || { ok: false }; } catch (e) { return { ok: false, reason: 'network', error: String(e?.message || e) }; }
  },

  async wifiPrivacy() {
    try { return (await plugin().wifiPrivacy()) || { private: true }; } catch { return { private: true }; }
  },

  async startWifiTransfer(folder) {
    if (!this.available()) return { ok: false, error: t('notAndroid') };
    try { return (await plugin().startWifiTransfer({ folder: folder || '' })) || { ok: false }; } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  async stopWifiTransfer(id) {
    if (!this.available()) return { ok: false };
    try { return (await plugin().stopWifiTransfer({ id })) || { ok: true }; } catch { return { ok: false }; }
  },

  async onWifiEvent(event, cb) {
    if (!this.available() || (event !== 'wifiUpload' && event !== 'wifiExpired')) return null;
    try { return await plugin().addListener(event, cb); } catch { return null; }
  },

  async setSleepTimer(endsAt) {
    if (!this.available()) return { ok: false };
    try { return (await plugin().setSleepTimer({ endsAt: endsAt || 0 })) || { ok: true }; } catch { return { ok: false }; }
  },

  async ensureBluetooth() {
    if (!this.available()) return { granted: false };
    try { return (await plugin().ensureBluetooth()) || { granted: false }; } catch { return { granted: false }; }
  },

  async setAutoPlay(prefs = {}) {
    if (!this.available()) return { ok: false };
    try { return (await plugin().setAutoPlay({ wired: !!prefs.wired, bluetooth: !!prefs.bluetooth })) || { ok: true }; } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  async watchAudioDevices() {
    if (!this.available()) return { ok: false, error: t('notAndroid') };
    try { await plugin().watchAudioDevices(); return { ok: true }; } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  onAudioDevice(cb) {
    if (!this.available()) return;
    plugin().addListener('audioDevice', (data) => cb(data));
  },

  async shareFile({ name, data, base64, mime, title }) {
    if (!this.available()) return { ok: false, error: t('notAndroid') };
    try {
      const res = await plugin().shareFile({ name, data, base64, mime, title });
      return res || { ok: false };
    } catch (e) {
      return { ok: false, error: String(e?.message || e) };
    }
  },

  async analyseLoudness(path, maxSeconds = 25) {
    if (!this.available()) return { ok: false, error: t('notAndroid') };
    try {
      const res = await plugin().analyseLoudness({ path, maxSeconds });
      return res || { ok: false };
    } catch (e) {
      return { ok: false, error: String(e?.message || e) };
    }
  },

  async requestPermission() {
    if (!this.available()) return { ok: false, message: t('notAndroid') };
    try {
      const res = await plugin().requestPermission();
      return res || { ok: false };
    } catch (e) {
      return { ok: false, message: String(e?.message || e) };
    }
  },

  // Android stops showing the permission dialog after a second refusal. The only way
  // back is the app's own settings page, so the button has to lead there.
  async openAppSettings() {
    if (!this.available()) return { ok: false, message: t('notAndroid') };
    try {
      const res = await plugin().openAppSettings();
      return res || { ok: true };
    } catch (e) {
      return { ok: false, message: String(e?.message || e) };
    }
  },

  async hasPermission() {
    if (!this.available()) return 'unavailable';
    try {
      const res = await plugin().hasPermission();
      return res?.granted ? 'granted' : 'prompt';
    } catch { return 'prompt'; }
  },

  async httpGet(url) {
    if (!this.available()) return null;
    const Http = cap()?.Plugins?.CapacitorHttp;
    if (!Http) return null;
    try {
      const res = await Http.get({ url, headers: { Accept: 'text/html,application/json' }, connectTimeout: 12000, readTimeout: 12000 });
      return { ok: res.status >= 200 && res.status < 400, status: res.status, data: typeof res.data === 'string' ? res.data : JSON.stringify(res.data) };
    } catch (e) {
      return { ok: false, status: 0, data: '' };
    }
  },

  // POST through the OS, the same route httpGet uses: the page cannot make this
  // request itself (CORS), the native client is not subject to it.
  async httpPost(url, body, headers = {}) {
    if (!this.available()) return null;
    const Http = cap()?.Plugins?.CapacitorHttp;
    if (!Http) return null;
    try {
      const res = await Http.post({ url, data: body, headers: { 'content-type': 'application/json', ...headers }, connectTimeout: 12000, readTimeout: 15000 });
      return { ok: res.status >= 200 && res.status < 400, status: res.status, data: typeof res.data === 'string' ? res.data : JSON.stringify(res.data) };
    } catch (e) {
      return { ok: false, status: 0, data: '' };
    }
  },

  // Removes the copy the browser left behind, once the song is safely in the library.
  async removeSharedSource(uri) {
    if (!this.available() || !uri) return { ok: false };
    try { return await plugin().removeSharedSource({ uri }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  // Hands a page to the phone's own browser, where a challenge can be solved.
  async openExternal(url) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().openExternal({ url }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  // Hands a converter page to a hidden WebView in the app and waits for the file.
  async fetchAudio({ pageUrl, videoUrl, name, timeoutMs }) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().fetchAudio({ pageUrl, videoUrl: videoUrl || '', name, timeoutMs }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  async audioStatus(id) {
    if (!this.available()) return { state: 'web' };
    try { return await plugin().audioStatus({ id }); } catch (e) { return { state: 'error', error: String(e?.message || e) }; }
  },

  async equalizerInfo() {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().equalizerInfo(); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  async updateFetch(url) {
    if (!this.available()) return null;
    try { return await plugin().updateFetch({ url: String(url) }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  async updateDownload(url, name) {
    if (!this.available()) return null;
    try { return await plugin().updateDownload({ url: String(url), name: String(name) }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  async saveUpdate(name, buffer) {
    if (!this.available()) return null;
    try {
      const bytes = new Uint8Array(buffer);
      let bin = '';
      const CH = 0x8000;
      for (let i = 0; i < bytes.length; i += CH) bin += String.fromCharCode.apply(null, bytes.subarray(i, i + CH));
      return await plugin().saveUpdate({ name, base64: btoa(bin) });
    } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  async installApk(path) {
    if (!this.available()) return null;
    try { return await plugin().installApk({ path: String(path) }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  async measureLoudness(path) {
    if (!this.available()) return null;
    try { return await plugin().measureLoudness({ path: String(path) }); } catch { return null; }
  },

  async setLoudness(gainDb) {
    if (!this.available()) return null;
    try { return await plugin().setLoudness({ gainDb: Number(gainDb) || 0 }); } catch { return null; }
  },

  async setEqualizer(enabled, bands) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().setEqualizer({ enabled: !!enabled, bands }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },

  async scan() {
    if (!this.available()) return [];
    try {
      const res = await plugin().scan();
      if (res?.needsPermission) return { needsPermission: true };
      return res?.tracks || [];
    } catch (e) {
      console.warn('native scan failed', e);
      return [];
    }
  },

  async getArtwork(albumId, trackId) {
    if (!this.available()) return null;
    try {
      const args = {};
      if (trackId != null) args.trackId = String(trackId);
      if (albumId != null && albumId !== '') args.albumId = String(albumId);
      if (!Object.keys(args).length) return null;
      const res = await plugin().getArtwork(args);
      return res?.dataUrl || null;
    } catch { return null; }
  },

  async load({ uri, title, artist, album, artUrl, position = 0, gen = 0 }) {
    if (!this.available()) return false;
    try {
      const res = await plugin().load({ uri, title, artist, album, artUrl: artUrl || null, position, gen });
      if (res && res.error) {
        this.lastError = res.message || res.error;
        return { ok: false, message: this.lastError };
      }
      return { ok: true };
    } catch (e) { console.warn('native load failed', e); return false; }
  },
  async play() { try { await plugin().play(); } catch {} },
  async pause() { try { await plugin().pause(); } catch {} },
  async seek(position) { try { await plugin().seek({ position }); } catch {} },
  async setVolume(volume) { try { await plugin().setVolume({ volume }); } catch {} },
  // Bring the playback session up before it is needed.
  async warmService() { try { await plugin().warmService(); } catch {} },

  // What the session is holding: the queue, the current index, and where it is in the
  // track. Used on a cold start so the app can show what the service is still playing.
  async getState() { try { return await plugin().getState(); } catch { return null; } },
  // Android's own strings follow the app's language, not the phone's
  async setAppLocale(tag) { try { await plugin().setAppLocale({ tag }); } catch {} },
  // the cover arrives after the sound does
  async setArt(artUrl) { try { await plugin().setArt({ artUrl }); } catch {} },
  // shuffle and repeat are the session's, so the app and the widget write the same
  // flag. Each returns the mode the phone actually holds afterwards, or null when
  // there is no native side to ask.
  async setShuffleMode(on) {
    try { return (await plugin().setShuffleMode({ on: !!on })) || null; } catch { return null; }
  },
  async setRepeatMode(mode) {
    try { return (await plugin().setRepeatMode({ mode })) || null; } catch { return null; }
  },
  // the fade at the join is applied on the phone, not in the page: the page's
  // timers stop the moment Android throttles it, which is exactly when a fade
  // with the screen off has to keep going
  async setCrossfade(seconds) { try { await plugin().setCrossfade({ seconds: Number(seconds) || 0 }); } catch {} },

  // Reading a media-library file for a tag edit. The phone hands over the bytes
  // itself; nothing is written until the whole new file has been built and
  // checked in the page.
  async readBytes(uri) {
    if (!this.available()) return null;
    try {
      const res = await plugin().readFile({ uri });
      if (!res?.data) return null;
      const bin = atob(res.data);
      const out = new Uint8Array(bin.length);
      for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
      return out;
    } catch { return null; }
  },

  // The phone builds the new file, copies the original aside, writes, then reads
  // the tags back from the file with Android's own reader before answering.
  async writeTags(uri, data, expect) {
    if (!this.available()) return { ok: false, reason: t('notAndroid') };
    try { return (await plugin().writeTags({ uri, data, expect: expect || {} })) || { ok: false }; }
    catch (e) { return { ok: false, reason: String(e?.message || e), code: e?.code || null }; }
  },
  async setRate(rate) { try { await plugin().setRate({ rate }); } catch {} },
  onModes(cb) {
    try { plugin().addListener('modes', (data) => cb(data || {})); } catch { /* no native */ }
  },

  onProgress(cb) {
    if (!this.available()) return;
    plugin().addListener('progress', (data) => cb(data));
  },
  onError(cb) {
    if (!this.available()) return;
    plugin().addListener('error', (data) => cb(data?.message || 'playback error'));
  },
  async stageFile(uri) {
    if (!this.available()) return null;
    try {
      const res = await plugin().stageFile({ uri });
      return res?.path || null;
    } catch { return null; }
  },
  async appendCrash(text) {
    if (!this.available()) return;
    try { await plugin().appendCrash({ text: String(text).slice(0, 4000) }); } catch {}
  },
  async crashLog() {
    if (!this.available()) return null;
    try {
      const res = await plugin().getCrashLog();
      return res?.log || null;
    } catch { return null; }
  },
  async clearCrashLog() {
    if (!this.available()) return;
    try { await plugin().clearCrashLog(); } catch {}
  },
  async setPlaylist(items, startIndex = 0, position = 0, tapAt = 0, gen = 0, full = false) {
    if (!this.available()) return { ok: false, error: 'web' };
    // full means "this is the whole queue": the phone can then drop any tail it was
    // still holding for this selection instead of appending those rows again at the end.
    try { return await plugin().setPlaylist({ items, startIndex, position, t0: tapAt, gen, full: !!full }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  async takeOpenRequest() {
    if (!this.available()) return null;
    try { const r = await plugin().takeOpenRequest(); return r?.open || null; } catch { return null; }
  },
  async moveQueueItem(from, to) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().moveQueueItem({ from, to }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  async removeQueueItem(index) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().removeQueueItem({ index }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  /** The rows the page will not hand over in the first window. The service keeps them
   *  and appends them itself as the player nears the end of what it holds, so playback
   *  continues with the page asleep - which is the whole point of the window. */
  async setTail(items, gen = 0) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().setTail({ items, gen }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  /** Whether one row's file is still on the phone. Asked per row, never assumed from a
   *  scan that came back short. */
  async exists(uri) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().exists({ uri }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  /** More rows for the same selection, behind the ones the phone already holds. */
  async extendTail(items, gen = 0) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().extendTail({ items, gen }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  /** A new order for the same selection, without touching what already plays. */
  async resetTail(items, gen = 0) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().resetTail({ items, gen }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  /** Rows added to the end of the phone's timeline. No index to race with. */
  async appendQueueItems(items, gen = 0) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().appendQueueItems({ items, gen }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  async insertQueueItems(index, items, gen = 0) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().insertQueueItems({ index, items, gen }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  async skipToIndex(index) {
    if (!this.available()) return { ok: false, error: 'web' };
    try { return await plugin().skipToIndex({ index }); } catch (e) { return { ok: false, error: String(e?.message || e) }; }
  },
  onItemChanged(cb) {
    if (!this.available()) return;
    plugin().addListener('itemChanged', (data) => cb(data));
  },
  onEnded(cb) {
    if (!this.available()) return;
    plugin().addListener('ended', () => cb());
  },
  // The session needs a real picture: the launcher scales what it is given, so a
  // thumbnail arrives on the home screen as a thumbnail. A cover the app fetched
  // lives in the app, not inside the audio file, so the file lookup alone is not
  // enough - fall back to the stored cover and hand it over at 512px.
  async artDataUrl(track) {
    if (!this.available() || !track) return null;
    let url = null;
    try {
      const res = await plugin().getArtwork({ trackId: String(track.nativeId), albumId: String(track.albumId || '') });
      url = res?.dataUrl || null;
    } catch { /* no embedded artwork */ }
    if (url) return url;
    if (!track.artId) return null;
    try {
      const { db } = await import('./db.js');
      const row = await db.get('art', track.artId);
      if (!row?.blob) return null;
      return await this.blobToDataUrl(row.blob, 512);
    } catch { return null; }
  },

  async blobToDataUrl(blob, size = 512) {
    try {
      const bmp = await createImageBitmap(blob);
      const scale = Math.min(1, size / Math.max(bmp.width, bmp.height));
      const w = Math.max(1, Math.round(bmp.width * scale));
      const h = Math.max(1, Math.round(bmp.height * scale));
      const canvas = document.createElement('canvas');
      canvas.width = w; canvas.height = h;
      canvas.getContext('2d').drawImage(bmp, 0, 0, w, h);
      if (bmp.close) bmp.close();
      return canvas.toDataURL('image/jpeg', 0.9);
    } catch { return null; }
  },

  // A folder made in the app is a folder on the phone, under Music.
  async createMusicFolder(name) {
    if (!this.available()) return { ok: false, reason: 'unavailable' };
    try { return (await plugin().createMusicFolder({ name })) || { ok: false }; }
    catch (e) { return { ok: false, reason: 'error', error: String(e?.message || e) }; }
  },

  async prepareTrack(track) {
    if (!this.available()) return null;
    try {
      const res = await plugin().prepareTrack({ id: String(track.nativeId), title: track.title });
      if (!res?.url) return null;
      return cap().convertFileSrc(res.url);
    } catch (e) {
      console.warn('prepareTrack failed', e);
      return null;
    }
  },
};
