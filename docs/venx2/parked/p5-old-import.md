# Parked: importing the browser build's backup

**Branch.** `p5-old-import`. Nothing of it is on `main`. The parity row for this feature says
**planned**, not in, because it is not in.

**What is built.** The reader for that app's own document - `app: "venx"`, version 1, rows keyed by
the path the browser saw, playlists as lists of those keys, settings as short enum names - with
`OldBackupTest` over it. The Settings row that offers the file, the picker that reads it, and a
device test that imports a row and asserts the playlist entry landed on this phone's own id.

**Where it stopped.** One assertion, four runs:

`theOldAppsFileBringsItsPlaylistAcrossByName` - "the row is found by name, not by the old path:
title='No Cover Art' artist='Test Fixture' plan=[]".

The importer is handed a document naming that row, and the plan comes back empty. It is not the
JSON: the parse succeeds and the assertion before this one would have failed otherwise. It is not
the matching rule in isolation: a JVM test builds the same document against the same row - title
only, no length - and resolves it (`RestoreTest`, "a row with no length is found by title and
artist alone"). And it is not the row being filtered out as already a favourite: the test picks a
row that is not flagged.

**What to do next.** The next step is not another guess: the assertion should print the size of the
library the plan was given and how many of those rows carry that title. Either the plan is being
handed a different library than `graph.rows()` returns, or the row is being filtered for a reason
the message does not show. One run with that in the message answers it.
