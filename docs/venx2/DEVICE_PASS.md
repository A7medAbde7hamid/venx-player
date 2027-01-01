# What is on main without a frame

The frame rule is: nothing lands without a green run and a picture of the screen, looked at. This
file is the exception list, and it exists so that the exception is written down rather than
remembered. Every row here is a slice that is on `main`, whose core rules are proven by tests that
need no device, and whose picture was owed when it landed.

Two of them were paid on 1 January, when the fault behind the missing frames was found and
fixed: the emulator runner does not run its `script:` as one shell, it runs each line through
its own `sh -c`, so the device script was a syntax error before it started and no run since had
reached the point where the screenshots are pulled. The rows below say what was paid.

The device pass on 17 January is where each of these is photographed and struck off.

| Slice | On main at | What is proven | What is owed |
|---|---|---|---|
| Artwork colour as the accent | 31 December | The rule - which pixels count, which colour wins, the range the answer is held to - is proven without a phone (`AccentTest`), the cache on disk by `AccentBookTest`, and all 77 instrumented tests were green in run 52985210942, including the device test that reads a real cover out of an MP3 and asserts the colour the theme then draws in. | **Paid 1 January.** Frame 49 - the player drawing in the cover's colour - was looked at in run 674d84a. |
| Backup and restore | 31 December | The file's shape, the reader, and what a restore would add are proven without a phone (`BackupFileTest`, `RestoreTest`, `BackupKeepsAnEntryWhoseFileIsGone`); both device tests passed in run 52969424621, where all 75 instrumented tests were green. | **Paid 1 January.** Frame 50 - the Settings Data section with a restore plan waiting to be applied - was looked at in run 674d84a. |

Nothing yet. Every slice on `main` so far has a frame that was looked at before it landed; the
frames are delivered as pictures rather than committed here, because a repository that carries a
copy of every screenshot stops being a repository of the app.
