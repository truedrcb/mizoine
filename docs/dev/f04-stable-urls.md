# f04 — Stable URLs (planned 2026-11-25)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f04 step N", "f04 D…".*

**Postponed 2026-11-25:** steps 49–54 and D39–D46 wait; to be taken up later. The plan below stays as a draft.
*Requested 2026-11-25* (BACKLOG §3, "Every object has an address"): a URL saved elsewhere must lead to the object, like a permalink, also after the object was moved or renamed.

**Today:** the URL is the object's path. It stays valid until the file or folder is moved or renamed, by Mizoine or by hand. Already true and kept:
- every file, folder and view has its own URL;
- after a login the browser lands on the URL asked for;
- several windows work independently; a save over someone else's change is refused (D13, D20).

**The idea: the ID is part of the name** (D39). Names may start with a short ID, as in the old Mizoine: `ab3k9 Meeting notes.md`, `ab3k9-budget/`. The ID moves with the object, also when it is moved by hand or in another tool. A permalink names only the ID; Mizoine finds the object by it.

```
/notes/.id/ab3k9          → 302 → /notes/projects/2026/ab3k9 Meeting notes.md
/notes/.id/ab3k9?raw      → 302 → /notes/projects/2026/ab3k9 Meeting notes.md?raw
/notes/.id/ab3k9#costs    → the browser keeps #costs after the redirect
```

**Principles kept (BACKLOG):**
- Plain files stay the truth: the ID is visible in the name, readable and typeable by hand. No index file, no database (D45).
- Changes without the tool: moving a file by hand keeps its permalink, as long as the ID stays in the name.
- An independent layer: names without an ID work as before; nothing has to be renamed.
- Access as everywhere: an ID outside the user's grants is "not found" (D2).

### 49. IDs in names  ☐
- A value type `ShortId`: 5 characters `0-9a-z`, minutes since 2017-01-01 00:00 UTC in base 36, sortable as text (D40, the old Mizoine's `ShortIdGenerator`, compatible with its data).
- `ShortId.of(name)`: the ID of a file or folder name, if it starts with one followed by the end of the name, `.`, a space, `-` or `_` (D41). `ab3k9 Notes.md` and `ab3k9.md` have one; `ab3k9x.md` and `Notes ab3k9.md` have none.
- `ShortId.next(time, used)`: the ID of this minute, else the next free one.
- Plain unit tests: format and parse, sort order, the name rule, the edge of the range, clashes.

### 50. Permalink: `/{repository}/.id/{id}`  ☐
- `GET` (and `HEAD`) finds the files and folders in the repository whose name has this ID, among those the user may read: granted, not hidden, symbolic links by the same real-path rules as reading (D42).
  - one → 302 to its current URL (folders with `/`), the query string kept (D44);
  - none, or only outside the user's grants → 404, the same as anything not visible (D2);
  - several → 300 with the list of their URLs, HTML or JSON (D43).
- `.id` is a hidden name, so no real file or folder can take this address (as `.git`, D3). Every other path under `.id` is 404.
- Tests:
  - found at the top, deep in folders, a folder with an ID;
  - after a move by Mizoine and after a move by hand (`Files.move` in the test): the same permalink;
  - outside the grants, in a hidden folder, behind a link out of the grants: 404;
  - query kept; not logged in → login → the object.
- OpenAPI: `@Operation` with summary, 302, 300, 401, 404, 500.
- README: a section "Links that last".

### 51. Showing the permalink  ☐
- The document page and the folder page show "Permalink" for a name with an ID, linking to `/{repository}/.id/{id}`.
- The folder listing in JSON gives each entry with an ID its permalink.
- Nothing is shown for names without an ID.

### 52. The editor with a permalink  ☐
- `/ui/editor.html?file=/notes/.id/ab3k9` loads through the redirect. It saves to the path the redirect led to; the address bar keeps the permalink, so a bookmark of the editor lasts too.
- If the file was moved while open: Save says so (412 or 404 at the old path); Reload finds it again by its ID.
- JavaScript tests (`node --test`) for the URL handling.

### 53. New IDs  ☐
- `GET /{repository}/.id/` (JSON or text): a new ID, the current minute or the next one not used in the repository. Not reserved: the name made with it is the reservation (D45).
- MCP tool `new_id`, so that agents name new notes with IDs. Its description says how a name with an ID looks.
- README: how to name a file with an ID by hand: take a new ID from Mizoine, put it at the start of the name.

### 54. Old paths after a move (Git history)  ☐
- For a path that is not found, in a repository with Git (D34): look in the committed history for a rename of that path (`git log -M --diff-filter=R --name-status`), follow the chain to today's path. If it exists and the user may read it: 302 there; else 404 as before (D46).
- So even links to names without an ID survive a move, once the move is committed.
- Only renames Git detects (similar content); uncommitted moves are not known yet.
- Tests on real repositories (as `GitCommandsTest`): one rename, a chain of two, a rename into a folder without grant (404), a deleted file (404).

## Decisions

### Stable URLs (steps 49–54) — postponed 2026-11-25 (proposals kept as a draft)
- **D39 — where the identity lives:** *Proposed:* in the name, as a short ID at its start: visible, moves with the file in every tool, works for every file type. Not chosen: an `id:` in Markdown front matter (only Markdown, every file must be read to find one); an index file of IDs (a second truth that goes stale when files are moved by hand); Git history alone (only committed moves, see D46).
- **D40 — the ID's form:** *Proposed:* the old Mizoine's short ID (5 characters `0-9a-z`, minutes since 2017-01-01 UTC, sortable): short to type, IDs of old data stay valid. Not chosen: a readable date-time `2026-11-25-1432` (15 characters, also sortable); a random ID (not sortable).
- **D41 — which names have an ID:** *Proposed:* 5 ID characters at the start, followed by the end of the name, `.`, a space, `-` or `_`. Not chosen: an ID anywhere in the name (more false matches); a fixed separator only.
- **D42 — the address:** *Proposed:* `/{repository}/.id/{id}`: a dot name is never a real file or folder (D3), so it cannot clash, like `.git`. Not chosen: `/{repository}/@{id}` (a real folder could be named `@…`); one address for all repositories, `/.id/{id}` (IDs are unique per repository only, and the repository name tells where to search).
- **D43 — several objects with one ID:** *Proposed:* 300 with the list (HTML or JSON); the user chooses. Not chosen: the first found (which one depends on the file system's order); an error.
- **D44 — the redirect:** *Proposed:* 302, the query string kept. Not chosen: 301 (browsers keep it forever, but the target moves); answering with the object itself on the permalink (relative links in a Markdown page and in folder pages need the real path).
- **D45 — finding an ID:** *Proposed:* search the folders on each request, no index (plain files, nothing to go stale); an index only if a real repository proves too slow, and then rebuilt from the files. New IDs are not reserved.
- **D46 — old paths from Git history:** *Proposed:* yes, as its own step (54) after the ID steps, independent of them: it serves links to names without an ID. Only committed renames.
- **Not planned:** stable URLs across a renamed repository (its name is the first part of every URL: keep repository names stable); rewriting links in other files after a move (D32 stays).
