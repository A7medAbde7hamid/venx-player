// Adopting a live session on a cold start: the mini player, the transport and the
// seek bar all come from this. A wrong index is a skip that plays the wrong track, so
// every case he can hit is pinned here.
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
const here = dirname(fileURLToPath(import.meta.url));
const { adoptFromSession } = await import(join(here, '../../js/session.js'));

let bad = 0;
const check = (label, ok, extra = '') => { if (!ok) { bad++; console.log(`FAIL ${label}${extra ? ': ' + extra : ''}`); } };

const tracks = [
  { id: 'a', uri: 'content://media/audio/1', title: 'One', artist: 'X', duration: 200 },
  { id: 'b', uri: 'content://media/audio/2', title: 'Two', artist: 'Y', duration: 180 },
  { id: 'c', uri: 'content://media/audio/3', title: 'Three', artist: 'Z', duration: 240 },
];
const session = (over = {}) => ({
  queue: [
    { uri: 'content://media/audio/1', title: 'One', artist: 'X' },
    { uri: 'content://media/audio/2', title: 'Two', artist: 'Y' },
    { uri: 'content://media/audio/3', title: 'Three', artist: 'Z' },
  ],
  index: 1, position: 42.5, duration: 180, playing: true, shuffle: false, repeat: 'off',
  ...over,
});

// an empty session opens clean: nothing adopted, no mini player
{
  check('empty session adopts nothing', adoptFromSession({ queue: [] }, tracks) === null);
  check('missing state adopts nothing', adoptFromSession(null, tracks) === null);
  check('no queue key adopts nothing', adoptFromSession({ index: 0 }, tracks) === null);
}

// playing: the track, the index, the position and the playing state all come back
{
  const a = adoptFromSession(session(), tracks);
  check('current is the session track', a.current.id === 'b', a.current?.id);
  check('index kept', a.index === 1);
  check('position kept', a.position === 42.5);
  check('duration kept', a.duration === 180);
  check('playing kept', a.playing === true);
  check('queue length kept', a.queue.length === 3);
}

// paused from the notification while the app was closed: the app must open paused
{
  const a = adoptFromSession(session({ playing: false }), tracks);
  check('paused session opens paused', a.playing === false);
  check('paused still shows the track', a.current.id === 'b');
}

// a track the library no longer has keeps its place, so skips still line up
{
  const s = session({ index: 2 });
  s.queue[1] = { uri: 'content://media/audio/gone', title: 'Deleted', artist: 'Q' };
  const a = adoptFromSession(s, tracks);
  check('deleted track stays in the queue', a.queue.length === 3);
  check('deleted track keeps its slot', a.queue[1].sessionOnly === true && a.queue[1].title === 'Deleted');
  check('index still points at the same item', a.index === 2 && a.current.id === 'c', a.current?.id);
  check('known tracks still resolve', a.queue[0].id === 'a' && a.queue[2].id === 'c');
}

// an index the page cannot use is clamped, never NaN and never -1
{
  check('index past the end clamps', adoptFromSession(session({ index: 99 }), tracks).index === 2);
  check('index below zero clamps', adoptFromSession(session({ index: -3 }), tracks).index === 0);
  check('index missing means first', adoptFromSession(session({ index: undefined }), tracks).index === 0);
  check('index not a number means first', adoptFromSession(session({ index: 'x' }), tracks).index === 0);
}

// shuffle and repeat come back with the session, so the toggles tell the truth
{
  const a = adoptFromSession(session({ shuffle: true, repeat: 'all' }), tracks);
  check('shuffle kept', a.shuffle === true);
  check('repeat kept', a.repeat === 'all');
  check('unknown repeat falls back to off', adoptFromSession(session({ repeat: 'weird' }), tracks).repeat === 'off');
}

// a one-track session still shows the track
{
  const a = adoptFromSession({ queue: [tracks[0]], index: 0, playing: false }, tracks);
  check('single item session shows it', a.current.id === 'a' && a.queue.length === 1);
}

if (bad) { console.log(`${bad} failures`); process.exit(1); }
console.log('session: all cases pass');
