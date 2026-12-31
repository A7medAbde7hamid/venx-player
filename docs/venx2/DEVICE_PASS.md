# What is on main without a frame

The frame rule is: nothing lands without a green run and a picture of the screen, looked at. This
file is the exception list, and it exists so that the exception is written down rather than
remembered. Every row here is a slice that is on `main`, whose core rules are proven by tests that
need no device, and whose picture is still owed.

The device pass on 17 January is where each of these is photographed and struck off.

| Slice | On main at | What is proven | What is owed |
|---|---|---|---|
| Backup and restore | 31 December | The file's shape, the reader, and what a restore would add are proven without a phone (`BackupFileTest`, `RestoreTest`, `BackupKeepsAnEntryWhoseFileIsGone`); both device tests passed in run 52969424621, where all 75 instrumented tests were green. | Frame 50 - the Settings Data section with a restore plan waiting to be applied. Owed because the instrumented job loses the app from the device before the screenshots are pulled, which is a harness fault and not a failure of this slice. |

Nothing yet. Every slice on `main` so far has a frame that was looked at before it landed; the
frames are delivered as pictures rather than committed here, because a repository that carries a
copy of every screenshot stops being a repository of the app.
