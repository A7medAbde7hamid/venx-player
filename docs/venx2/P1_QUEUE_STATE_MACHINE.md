# P1 Queue State Machine

**Document 19 · the specification the queue machine was written against**

Status: specification. The P1 implementation and its tests are written against this document.

Each rule below is paraphrased from the technical manager's wording; the requirements and the test expectations are unchanged. Under each rule are the observable cases a test can fail against (what the user does, what the app does, in what order), the state the rule requires to be persisted, and how the rule interacts with others. The requirements are normative; the cases make them testable.

## Queue state and restore

### R1 - Restore on launch

> On launch, restore the queue, the current row, the playback position, the shuffle order and the repeat mode exactly as saved. Restore paused. Playback starts only when the user presses Play. With no saved session, open the library with nothing loaded.

Persisted state:
- the queue (its rows and their order)
- the current row
- the playback position within the current row
- the shuffle order
- the repeat mode
- whether a saved session exists at all

Cases:
1.1 Saved session restores in full.
Given a saved session: queue A, B, C, D in that order; current row C; position 1:12; a saved shuffle order; repeat mode all.
When the app launches.
Then the queue shows A, B, C, D in the saved order, row C is marked as the current row, the position reads 1:12, the shuffle order and the repeat mode are the saved ones, the transport shows Play, and no audio is playing.

1.2 Nothing plays until Play is pressed.
Given the app has just launched from a saved session, paused at 1:12 in row C.
When the user does nothing.
Then no audio plays and the position stays at 1:12.
When the user presses Play.
Then row C plays from 1:12, and only then does the position advance.

1.3 No saved session.
Given there is no saved session.
When the app launches.
Then the library opens, nothing is loaded, no row is marked current, the position is 0, and the transport shows Play.

Interactions:
- R1 with R2: a session saved at the end of the last row with repeat off restores paused at that end position with Play showing; pressing Play restarts that row from the beginning, as R2 requires.
- R1 with R3: the restored position is the position Previous evaluates against the 3 second threshold on the first press after launch.
- R1 with R5: the restored shuffle order is the order the state machine owns and hands to the engine, so the engine is not asked to reproduce it.
- R1 with R7: the repeat mode is restored as one of the three states and is displayed as that state in the app, the widget and the notification.

## Next and Previous

### R2 - Next on the last row with repeat off

> With repeat off, Next on the last row pauses at the end of that track and keeps the end position. It does not rewind to 0:00. The button shows Play, and pressing it restarts that same track from the beginning.

Persisted state:
- the current row (unchanged: still the last row)
- the playback position, saved at the end of that track
- the paused transport state

Cases:
2.1 Next on the last row stops at the end.
Given queue A, B, C; current row C; C playing; repeat off.
When the user presses Next.
Then playback pauses, the position is the end of C (not 0:00), row C remains the current row, and the transport shows Play.

2.2 Play after 2.1 restarts the same track from the beginning.
Given the state after 2.1.
When the user presses Play.
Then row C plays from 0:00. It does not resume from the end position.

2.3 The end position survives a relaunch.
Given the state after 2.1, then the app is closed and launched again.
When the app launches.
Then row C is current, the position is the end of C, the transport shows Play, and pressing Play starts C from 0:00.

2.4 The button label is the observable.
Given the state after 2.1.
Then the transport shows Play, not Pause. A test fails if the button shows Pause or if the position reads 0:00.

### R3 - Previous

> Previous restarts the current track if more than 3 seconds have played. At exactly 3 seconds or less it plays the previous row. On the first row it always restarts that row and never wraps, whatever the repeat mode. With shuffle on, Previous walks the shuffle order backwards. The threshold is 3 seconds, not the legacy 3.5.

Persisted state:
- the current row after the transition
- the playback position (0:00 after either branch)

Cases:
3.1 More than 3 seconds played: restart the current row.
Given current row B, position 3.001, not the first row.
When the user presses Previous.
Then B plays from 0:00 and the current row stays B.

3.2 Exactly 3 seconds: previous row.
Given current row B, position 3.000.
When the user presses Previous.
Then the previous row plays from 0:00.

3.3 Less than 3 seconds: previous row.
Given current row B, position 2.999.
When the user presses Previous.
Then the previous row plays from 0:00.

3.4 The threshold is 3 seconds, not 3.5.
Given current row B, position 3.2.
When the user presses Previous.
Then B restarts from 0:00. A 3.5 second threshold would have played the previous row; a test at 3.2 fails if the previous row plays.

3.5 First row restarts, whatever the repeat mode.
Given current row is the first row, position 10.0, repeat all.
When the user presses Previous.
Then that first row restarts from 0:00 and the last row does not play.
The same case holds with repeat off and with repeat one: the current row restarts and there is no wrap.

3.6 First row under the threshold.
Given current row is the first row, position 1.0.
When the user presses Previous.
Then that first row restarts from 0:00. No row before it plays and nothing wraps.

3.7 Shuffle on, more than 3 seconds.
Given shuffle on, current row A, position 5.0.
When the user presses Previous.
Then A restarts from 0:00.

3.8 Shuffle on, 3 seconds or less.
Given shuffle order C, A, D, B with A current, position 2.0.
When the user presses Previous.
Then C plays from 0:00: the row before A in the shuffle order, not the row before A in the backing array.

Interactions:
- R3 with R5: the backwards walk follows the shuffle order the state machine owns, because the state machine decides every transition.
- R3 with R1: after a restore the position is the restored one, so a restored position above 3 seconds restarts the row and one at or below 3 seconds plays the previous row.
- R3 with R7: on the first row the repeat mode makes no difference; the row restarts in all three states.

## Controller policy

### R4 - Controller commands and permissions

> Any connected controller may play, pause, next, previous and seek. Shuffle and speed are app-only: accept them only from the app's own process or its own media notification. Refuse other callers with a permission error and count the rejection. Decide using the system-provided caller UID and the platform's media-notification controller flag, never package names. Check permission when the command is invoked; do not narrow the command set at connection time.

State:
- a rejection count, incremented once per refused command, observable to a test

Cases:
4.1 Any connected controller gets the transport commands.
Given a connected controller that is neither the app process nor its media notification.
When it sends play, pause, next, previous or seek.
Then each command is accepted and takes effect: play starts playback, pause stops it, next and previous move as R2 and R3 define, seek moves the position to the requested point.

4.2 A foreign caller is refused shuffle.
Given a caller whose UID is not the app's and which is not the app's media notification.
When it sends shuffle.
Then the call returns a permission error, the play order does not change, and the rejection count increases by exactly 1.

4.3 A foreign caller is refused speed.
Given the same caller as 4.2.
When it sends speed.
Then the call returns a permission error, the playback speed does not change, and the rejection count increases by exactly 1.

4.4 The app's own process may set shuffle and speed.
Given a command issued from the app's own process.
When it sends shuffle or speed.
Then the command is accepted and the change takes effect, and the rejection count does not increase.

4.5 The app's own media notification may set shuffle and speed.
Given a command issued from the app's media notification, identified by the platform's media-notification controller flag.
When it sends shuffle or speed.
Then the command is accepted and the change takes effect, and the rejection count does not increase.

4.6 The decision uses the caller UID, not the package name.
Given a caller whose package name is the app's package name but whose UID differs from the app's UID, and which is not the media notification.
When it sends shuffle.
Then the call is refused with a permission error and the rejection count increases by 1.

4.7 Permission is checked at invocation, not at connection.
Given a controller connects.
When the connection is established.
Then the connection succeeds and the controller holds the full command set: play, pause, next, previous, seek, shuffle, speed.
When that controller then sends shuffle.
Then the decision is made at that invocation: accepted if the caller is the app process or the media notification, refused with a permission error and counted otherwise.

4.8 A permitted caller is not refused because of how it connected.
Given the app's media notification acquires control after the media session was already connected.
When it sends shuffle.
Then the command is accepted, because the check runs when the command is invoked.

4.9 Repeat is app-only, alongside shuffle and speed (A-27).
Given a caller whose UID is not the app's and which is not the app's media notification.
When it sends a repeat change.
Then the call returns a permission error, the repeat mode does not change, and the rejection count increases by exactly 1.
Given the same repeat change sent from the app's own process, or from the app's media notification identified by the platform's media-notification controller flag.
Then the command is accepted, the repeat mode changes, and the rejection count does not increase.

Interactions:
- R4 with R7: repeat is app-only under 4.9, so the three-state repeat control in the notification can set it, because the notification is the app's own controller; a foreign media app cannot.
- R4 with R3 and R2: next and previous from any connected controller produce exactly the transitions R2 and R3 define.

## Order ownership

### R5 - The state machine owns play order

> The queue state machine owns play order. Give the engine the queue already ordered and keep the engine's own shuffle mode off. The state machine decides every transition: Next, Previous, track end and wrapping. The Galaxy A23 shuffle capture is therefore optional legacy comparison, not a dependency.

Cases:
5.1 The engine receives an ordered queue and does not shuffle it.
Given shuffle on with state machine order C, A, D, B.
When the queue is handed to the engine.
Then the engine receives C, A, D, B in that order with its own shuffle mode off, and plays C, then A, then D, then B.

5.2 The engine's own order is never the source of the next row.
Given the same hand-off, playing C, and the engine reporting the end of C.
When the state machine advances.
Then the next row played is A, the second row of the state machine order, whatever the backing array holds in its second position.

5.3 The state machine decides wrapping.
Given repeat all and the last row of the state machine order playing.
When that row ends.
Then the state machine selects the first row of its order and the engine plays it.

5.4 No test depends on the Galaxy A23 capture.
A test that asserts a play order passes with no capture present.

Interactions:
- R5 with R10: the queue is permuted once by the state machine and handed over in that order; the engine is not asked to permute again.
- R5 with R3: Previous walks backwards through the same order the state machine handed over.
- R5 with R6: an insertion changes the state machine's order, which is what the engine receives next.
- R5 with R11: the sheet renders the state machine's order, which is the order the engine plays.

## Additional rules

### R6 - Adding a track while shuffle is on

> Adding a track while shuffle is on inserts it immediately after the current row in the shuffle order.

Cases:
6.1 Insertion position.
Given shuffle on with order C, A, D, B and current row A.
When the user adds track E.
Then the shuffle order becomes C, A, E, D, B, and E plays immediately after A.

6.2 The insertion is in the order, not at the end of the backing array.
Given the state after 6.1.
When A ends.
Then E plays next. A test fails if D plays next or if E is placed at the end of the shuffle order.

6.3 Insertion while the current row is the last row of the order.
Given shuffle on with order C, A, D, B and current row B.
When the user adds E.
Then the order becomes C, A, D, B, E.

Interactions:
- R6 with R5: the insertion is a state machine change; the ordered queue handed to the engine is the new order.
- R6 with R11: the sheet shows E immediately after the current row.
- R6 with R10: the insertion does not permute the order again; it places one row and leaves the rest of the order as it was.

### R7 - Repeat has three states everywhere

> Repeat has three states everywhere, including the widget and the notification.

Persisted state:
- the repeat mode, one of off, all, one, saved with the session

Cases:
7.1 Three distinct states.
Given the app with the queue loaded.
When the user cycles repeat.
Then it passes through off, all and one in that cycle and the app shows which of the three is active.

7.2 The widget and the notification show the same state.
Given repeat is one.
When the widget and the notification are read.
Then both show one, matching the app. After a change to all, all three show all.

7.3 The state is restored.
Given repeat is one when the app closes.
When the app launches.
Then the app, the widget and the notification all show one.

Interactions:
- R7 with R1: the repeat mode is part of the restored session.
- R7 with R3: on the first row Previous restarts the row in all three states.

### R8 - Top up threshold

> Top up the queue when five or fewer rows remain ahead of the current one, and define that threshold in exactly one place.

Cases:
8.1 Five rows ahead triggers a top-up.
Given five rows ahead of the current row.
When the queue is evaluated.
Then a top-up is requested.

8.2 Six rows ahead does not.
Given six rows ahead of the current row.
When the queue is evaluated.
Then no top-up is requested.

8.3 Four rows ahead triggers a top-up.
Given four rows ahead of the current row.
Then a top-up is requested.

8.4 Exactly one named constant, read by the trigger.
The top-up threshold is defined once, as a single named constant, and the top-up trigger reads that constant instead of repeating the number. A test fails if the trigger carries its own literal 5, and fails if a second definition of the threshold exists. The requirement is about the trigger and its constant, not about the digit 5 appearing elsewhere in the file.

Interactions:
- R8 with R6: a row added while shuffle is on counts in the rows ahead of the current one, at the position R6 places it.

### R9 - Track end is never suppressed by elapsed time

> Never use elapsed time to suppress a track-end event. A real end advances regardless of track length; suppress only a duplicate end reported by the same track.

Cases:
9.1 A short track advances at its real end.
Given a track of 3 seconds playing, with rows after it.
When the engine reports its end.
Then the queue advances to the next row. No elapsed-time guard blocks it.

9.2 A long track advances at its real end.
Given a track of 9 minutes playing.
When the engine reports its end.
Then the queue advances.

9.3 A duplicate end from the same track is suppressed.
Given row B playing and the engine reporting the end of B.
When the same track reports its end a second time.
Then the queue has advanced exactly once: the next row plays once and no second advance happens.

9.4 A real end after a suppressed duplicate still advances.
Given the state after 9.3, playing the next row C.
When the engine reports the end of C.
Then the queue advances to the row after C. Suppression applies only to the duplicate of the same track.

Interactions:
- R9 with R5: the state machine receives the end event and decides the transition.
- R9 with R2: an end on the last row with repeat off produces the same state R2 defines for Next on the last row.

### R10 - Shuffle permutes once

> Shuffle permutes once. Do not permute again when handing the queue to the engine.

Cases:
10.1 One permutation.
Given shuffle off with queue A, B, C, D and current row A.
When the user turns shuffle on.
Then the state machine produces one order, and the order the engine receives is that same order with the engine's shuffle off.

10.2 The order does not change at hand-off.
Given the order produced in 10.1.
When the queue is handed to the engine.
Then the order the engine plays equals the order the state machine holds, row for row. A second permutation at hand-off fails the test.

10.3 The order is stable across transitions.
Given the state after 10.1.
When the user presses Next several times within the order.
Then the order is unchanged and each press moves one position in it.

Interactions:
- R10 with R5: the engine's shuffle is off, so the only permutation is the state machine's.
- R10 with R6: an insertion places one row and does not permute the rest.

### R11 - The queue sheet shows play order

> The queue sheet shows actual play order with the current row marked, not the order of the backing array.

Cases:
11.1 The sheet lists play order.
Given shuffle on, backing array A, B, C, D, play order C, A, D, B, current row A.
When the user opens the queue sheet.
Then the sheet lists C, A, D, B in that order with A marked as the current row.

11.2 The marker follows playback.
Given the state in 11.1.
When the user presses Next.
Then the sheet lists C, A, D, B with D marked as the current row.

11.3 The sheet follows an insertion.
Given the state in 6.1.
When the user opens the queue sheet.
Then the sheet lists C, A, E, D, B with A marked current.

Interactions:
- R11 with R5: the sheet renders the order the state machine owns and the engine plays.
- R11 with R6: an inserted row appears immediately after the current row.
