// Every line on the Device check screen, in one place and in the app's own
// language. They used to be written inline in the sheet, half of them in
// Arabic, which read as a broken screen in an English app.
import { t, tf } from './i18n.js';
import { lib } from './library.js';
import { getSettings } from './db.js';
import { entries } from './diag.js';

export async function diagLines(d, sum) {
  const L = [];
  const push = (s) => { if (s) L.push(s); };

  // The three numbers he is asked for when he says "it is slow": how long the first
  // frame took, how long the app took to be ready, and how long the last ten taps
  // took from the finger to the sound. Labelled in the app's own language so he can
  // read two of them out without hunting.
  try {
    const boot = (typeof window !== 'undefined' && window.__venxBoot && window.__venxBoot.steps) || null;
    // a real paint number, not the render call: the browser tells us when the first
    // content reached the screen
    let paint = null;
    try {
      const fcp = performance.getEntriesByType('paint').find((e) => e.name === 'first-contentful-paint');
      if (fcp) paint = Math.round(fcp.startTime);
    } catch { paint = null; }
    if (paint === null && boot && Number.isFinite(boot.render)) paint = Math.round(boot.render);
    if (paint !== null) push(tf('diagFirstFrame', { ms: paint }));
    if (boot && Number.isFinite(boot.total)) push(tf('diagBootTotal', { ms: Math.round(boot.total) }));
    const diag = await import('./diag.js');
    const taps = diag.entries('playback')
      .filter((e) => e.action === 'started' && Number.isFinite(e.ms))
      .slice(-10)
      .map((e) => Math.round(e.ms));
    if (taps.length) push(tf('diagLastTaps', { list: taps.join(' · ') }));
    // the other half of the same tap: how long until the queue was in place behind the
    // sound. The first number small and this one large is the fix working, and it says
    // what it cost.
    const queued = diag.entries('playback')
      .filter((e) => e.action === 'queue-ready' && Number.isFinite(e.ms))
      .slice(-10)
      .map((e) => Math.round(e.ms));
    if (queued.length) push(tf('diagQueueReady', { list: queued.join(' · ') }));
    // The number that decides whether Android offers a next button at all: how many
    // items the session holds and where in them the current track sits.
    const tl = diag.entries('playback').filter((e) => e.action === 'timeline').slice(-4);
    if (tl.length) {
      push(tf('diagTimeline', {
        list: tl.map((e) => `${e.where}: ${e.items} · ${Number(e.index) + 1} · ${e.next ? t('diagNextYes') : t('diagNextNo')}`).join('  |  '),
      }));
    }
  } catch { /* the screen still works without them */ }

  // what the phone says about the player itself
  if (d.session && d.session !== 'no service') {
    let s = tf('diagPlayback', { state: d.session });
    if (d.notificationPosted === true) s += `, ${t('diagNotifShown')}`;
    else if (d.notificationPosted === false) s += `, ${t('diagNoNotification')}`;
    if (d.musicActive === true) s += `, ${t('diagSoundLive')}`;
    else if (d.musicActive === false) s += `, ${t('diagNoSound')}`;
    push(s);
  } else {
    push(tf('diagServiceNotRunning', { error: d.serviceError ? ` (${d.serviceError})` : '' }));
  }

  // the home-screen widget: its last tap and its last rebuild, straight from
  // the phone. A card that stopped updating says so here.
  if (d.widget) push(tf('diagWidget', { state: d.widget }));
  // where the time goes when he presses play
  if (d.playServiceMs >= 0) {
    push(tf('diagPlayTime', {
      service: d.playServiceMs,
      total: d.playTotalMs >= 0 ? d.playTotalMs : -1,
    }));
  }
  // what the app used to fail at silently: covers, resume state, timers
  if (d.native) push(tf('diagNative', { state: d.native }));
  // Notes are not failures: the shade row, which buttons the player offers. Shown on
  // their own line so a count of the line above cannot read as a count of faults.
  if (d.nativeNotes) push(tf('diagNativeNotes', { state: d.nativeNotes }));
  // the last keyed message and whether it was taken back: a toast that is gone from
  // the screen leaves nothing else behind, so the retraction is recorded too
  if (sum.toast) push(tf('diagToast', { state: `${sum.toast.key} ${sum.toast.state}` }));
  // What Android itself has indexed against what the library holds. A scan that skipped a
  // folder was only caught a launch later, by the upgrade snapshot's count, and even then
  // it said a number had dropped without saying what was missing.
  if (Number(d.mediaRows) >= 0 && Number.isFinite(sum.library)) {
    push(tf('diagMediaRows', { android: Number(d.mediaRows), library: Number(sum.library) }));
  }

  // the app's own record of itself
  const self = sum.self;
  if (self.last) {
    const when = self.last.reason === 'launch' ? t('diagAtLaunch') : t('diagOnReturn');
    push(tf('diagSelf', {
      count: self.count,
      when,
      tail: tf('diagSelfTail', {
        session: self.last.session,
        notification: self.last.notification === true ? t('diagPosted')
          : self.last.notification === false ? t('diagMissing') : t('diagUnknown'),
        sound: self.last.musicActive === true ? t('diagLive')
          : self.last.musicActive === false ? t('diagSilent') : t('diagUnknown'),
      }),
    }));
  } else {
    push(t('diagSelfNone'));
  }

  const lastErr = sum.lastError;
  push(lastErr
    ? tf('diagLastFailure', {
      where: lastErr.where,
      message: String(lastErr.message).slice(0, 140),
      track: lastErr.track ? ` (${lastErr.track})` : '',
    })
    : t('diagNoFailure'));

  if (d.notificationsAllowed === false) push(t('diagNotifBlocked'));
  else if (d.notificationsAllowed === true) push(t('diagNotifAllowed'));

  // the library upgrade
  const up = sum.upgrade;
  push(!up || up.verdict === 'first'
    ? t('diagUpgradeFirst')
    : up.verdict === 'kept'
      ? tf('diagUpgradeKept', { tracks: up.after.tracks, covers: up.after.covers, timed: up.after.timedLyrics })
      : tf('diagUpgradeLost', { dropped: up.dropped.join(', ') }));

  // pause and resume
  const play = sum.play;
  if (play.pauses || play.resumes) {
    let s = tf('diagPause', { pauses: play.pauses, resumes: play.resumes, bg: play.backgrounds });
    if (play.worstDrift != null) s += tf('diagWorstDrift', { drift: play.worstDrift.toFixed(1) });
    push(s);
  } else push(t('diagPauseNone'));

  // equaliser
  const eqs = sum.eq;
  if (eqs.applied || eqs.refused) {
    let s = tf('diagEq', { applied: eqs.applied, refused: eqs.refused });
    if (eqs.last && !eqs.last.ok && eqs.last.error) s += ` (${eqs.last.error})`;
    push(s);
  } else push(t('diagEqNone'));

  // how long the library took to load on this phone, with its size
  if (sum.load && sum.load.ms >= 0) {
    // Three different numbers for the same library is what he saw: 473 in the header,
    // 475 rows read here, 505 at the upgrade. They are three different things and the
    // screen now says which is which instead of leaving him to guess.
    push(tf('diagLibraryLoad', { ms: sum.load.ms, tracks: sum.load.tracks, usable: lib.tracks.length }));
  }

  // the join between tracks: counted by the phone, not claimed by us
  const joins = typeof d.transitions === 'number' ? d.transitions : 0;
  if (joins > 0) {
    const rebuffers = d.rebufferJoins || 0;
    const dropouts = d.audioUnderruns || 0;
    let s = tf('diagJoin', { joins, rebuffers, dropouts });
    if (!rebuffers && !dropouts) s += t('diagJoinClean');
    push(s);
  } else push(t('diagJoinNone'));

  // calls and other apps taking the audio
  const fp = typeof d.focusPauses === 'number' ? d.focusPauses : 0;
  const fr = typeof d.focusResumes === 'number' ? d.focusResumes : 0;
  push(fp === 0 ? t('diagInterruptNone') : tf('diagInterruptSome', { pauses: fp, resumes: fr }));

  // settings that change what plays
  const st = await getSettings();
  push(tf('diagSettings', {
    lang: st.lang === 'ar' ? t('arabic') : 'English',
    hidden: lib.hiddenCalls || 0,
    norm: st.normalise === false ? t('diagOff') : t('diagOpen'),
  }));
  push(st.crossfade ? tf('diagFadeOn', { sec: st.crossfade }) : t('diagFadeOff'));

  // Counts only. The sheet is read off a screenshot and pasted into reports, so it
  // says how many, never which folder: those names are people's names.
  // The library count, in the open: visible rows, rows hidden as recordings, and the
  // total the database holds. A drop between two builds shows up as a number here
  // instead of as a mystery in the library.
  try {
    const { db } = await import('./db.js');
    const all = await db.getAll('tracks');
    push(tf('diagLibraryCount', {
      visible: lib.tracks.length, hidden: lib.hiddenCalls || 0, total: all.length,
    }));
  } catch { /* a missing count is not worth a broken sheet */ }

  const hiddenFolders = (lib.hiddenFolders || []).length;
  const hiddenFiles = (lib.hiddenFolders || []).reduce((n, h) => n + (Number(h.n) || 0), 0);
  push(hiddenFolders ? tf('diagHiddenCount', { files: hiddenFiles, folders: hiddenFolders }) : t('diagNoHidden'));

  push(tf('diagCard', {
    next: d.hasNext ? t('diagNextYes') : t('diagNextNo'),
    prev: d.hasPrev ? t('diagPrevYes') : t('diagPrevNo'),
  }));

  // Whether the phone got the rest of the queue. Without this line the only symptom
  // of a failed hand-off is that playback stops after the window, which is the very
  // thing that was reported - so it is named here instead of guessed at.
  try {
    const tails = entries('playback').filter((e) => e.action === 'tail');
    const last = tails[tails.length - 1];
    if (last) push(last.ok ? tf('diagTailOk', { rows: Number(last.count) || 0 }) : t('diagTailFailed'));
  } catch { /* a missing line is not worth a broken sheet */ }

  const lat = typeof d.loadLatencyMs === 'number' ? d.loadLatencyMs : -1;
  push(lat >= 0 ? tf('diagLatency', { ms: lat }) : t('diagLatencyNone'));

  return L;
}
