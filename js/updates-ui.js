// The two surfaces the update check is allowed to use: one line in Settings, and
// a sheet that only appears when there is genuinely a newer build.
import { t, tf } from './i18n.js';
import { $, openSheet, closeSheet, toast, escapeHtml as esc } from './ui.js';
import { checkForUpdate, downloadAndInstall, isNewer, updateSentence, versionCodeOf, versionNameOf, rememberDismissed } from './updates.js';

export async function showUpdateReady(info) {
  if (!isNewer(info)) return false;
  openSheet({
    title: t('updateReady'),
    body: `<div class="name-sheet">
      <p class="confirm-msg">${esc(tf('updateReadyBody', { version: info.versionName || info.versionCode, current: versionNameOf() || versionCodeOf() }))}</p>
      ${info.notes ? `<p class="dup-safe">${esc(String(info.notes).slice(0, 400))}</p>` : ''}
      <p class="dup-safe" id="updateProgress" style="padding:6px 0 0"></p>
      <div class="name-actions">
        <button class="btn btn-ghost" data-update-later>${esc(t('notNow'))}</button>
        <button class="btn btn-primary" data-update-go>${esc(t('updateInstall'))}</button>
      </div></div>`,
    onMount: (body) => {
      body.addEventListener('click', async (e) => {
        if (e.target.closest('[data-update-later]')) { await rememberDismissed(info); closeSheet(); return; }
        if (!e.target.closest('[data-update-go]')) return;
        const go = body.querySelector('[data-update-go]');
        const line = body.querySelector('#updateProgress');
        go.disabled = true;
        go.textContent = t('updateDownloading');
        const res = await downloadAndInstall(info, {
          onProgress: (p) => { if (line) line.textContent = `${Math.round(p * 100)}%`; },
        }).catch(() => ({ ok: false, reason: 'offline' }));
        if (res.ok) {
          closeSheet();
          // the installer is opening; the app itself does not change
          toast(t('updateHandedOver'), 4000);
        } else {
          go.disabled = false;
          go.textContent = t('updateInstall');
          if (line) line.textContent = updateSentence(res.reason);
        }
      });
    },
  });
  return true;
}

// The Settings row: says what it knows, and checks again when he taps it.
export async function openUpdateSheet() {
  openSheet({
    title: t('updateCheck'),
    body: `<div class="name-sheet">
      <p class="confirm-msg">${esc(tf('updateCurrent', { version: versionNameOf() || versionCodeOf() }))}</p>
      <p class="dup-safe" id="updateStatus">${esc(t('updateChecking'))}</p>
      <div class="name-actions">
        <button class="btn btn-ghost" data-update-close>${esc(t('close'))}</button>
        <button class="btn btn-primary" data-update-again>${esc(t('updateCheckAgain'))}</button>
      </div></div>`,
    onMount: (body) => {
      const status = body.querySelector('#updateStatus');
      const look = async () => {
        if (status) status.textContent = t('updateChecking');
        const info = await checkForUpdate().catch(() => null);
        if (!info) { if (status) status.textContent = t('updateNone'); return; }
        if (!isNewer(info)) { if (status) status.textContent = tf('updateUpToDate', { version: info.versionName || info.versionCode }); return; }
        closeSheet();
        showUpdateReady(info);
      };
      body.addEventListener('click', (e) => {
        if (e.target.closest('[data-update-close]')) { closeSheet(); return; }
        if (e.target.closest('[data-update-again]')) look();
      });
      look();
    },
  });
}
