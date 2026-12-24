# f30 — Folder list: paths through folders with nothing in them (planned and decided 2026-12-24)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f30 step N", "f30 D…".*

*Requested 2026-12-24* by the user (from their ideas list): where a folder in the list has nothing interesting in it
(no files, only subfolders), show the paths to its subfolders instead: `projects/house`, not `projects`. As useful
where the user may not see the parent folder, only a subfolder of it.

**Why:** it saves clicks through empty levels. A user with a grant deep in the tree (`projects/shared/`) today opens
folder after folder with a single entry each.

**What is there today (read in the code):**
- `FolderListing` names the direct subfolders and files the user may see. A folder above a grant lists no files and no
  tags, only the way to the grant (f01 D4). `.tags` and `meta.yaml` are files in it like any other. So one rule covers
  every case: "no files in it that this user may see".
- `FolderPage` makes a card for each subfolder (README title and first lines, facts); the tags on a card come from the
  listing's `folderTags`, the previews from `thumbnails.Thumbnails.folder` (a folder of only pictures is one document,
  f14 D140). All three know direct subfolders only, by name.
- Rename, Move and Delete take a card's folder from its `data-folder`, a single name in the listed folder, and show
  only where the user may write in the listed folder.

**What a user sees (the goal):** the root of a repository with `projects/` (no files) holding `house/` and `garden/`
shows the cards `projects/garden` and `projects/house`, each with its own title, tags and facts; a click opens that
folder. The skipped `projects/` is reached by the breadcrumbs.

API clients and agents get the direct subfolders as today, each with a hint when there is nothing in it, so they can
decide to look one level deeper with their next request (D6).

**Scope now:** the folder page in the browser, and the hint in the JSON listing and MCP `list_folder`. **Not now:**
the start page, the folder choice when moving, search.

### 1. Which folders are skipped, and what stands in their place  ☑
- A plain rule, without the page: from a subfolder to the paths shown for it (D1–D4), by what this user may see.
- The repository's inbox (`mizoine.inbox-folder`) is never skipped (D7).
- The paths stand in the list by name (BACKLOG §4, "Order: by name"): `projects/…` where `projects` stood.
- Tests: no files and one or several subfolders; with a file, only `.tags`, only `meta.yaml`; entirely empty; other
  hidden files only; several levels; the way to one and to two grants; an inbox
  with only folders in it. A folder that has files the user may not see is skipped like an empty one, and nothing on
  the page says that it holds more.
- *Done 2026-12-24:* `ShownFolders`, one rule for the page, its previews and its missing facts. Not in the plan: **a
  symbolic link is never passed**, it keeps its own line: a link up would make a path without an end. Whether a folder
  has a visible file ends at the first one found (`RepositoryPaths.hasChildFile`), so large folders cost little.

### 2. The hint for API clients and agents  ☑
- `FolderListing.Entry` gets `bare: true` for a subfolder with nothing of its own that this user may see (D3), by the
  rule of step 1; left out for the others (D6). The same in the JSON listing and in MCP `list_folder`.
- Its description in the API and in the tool says what it means and what to do: list that folder next.
- Tests: the JSON and the tool's answer for a folder with files, one with only subfolders, an empty one, and one above
  a grant; the folder names stay as they are; `docs/openapi.yaml`.
- *Done 2026-12-24:* as planned. The inbox has the hint like any other folder when only folders are in it (D7).

### 3. The paths on the folder page  ☑
- The card shows the path, links to its last folder, and has that folder's title, first lines, tags and facts.
- Previews: a picture folder below a skipped one is a document as well. So `Thumbnails.folder` goes by the paths of
  step 1 instead of the direct subfolders, and with it **Update previews** (also for missing facts, `UnpackedFacts`) and
  `GET`/`POST /{repo}/.thumbnails/{folder}/`, which stand for "what the folder's page shows": such an entry's key is
  its path (`projects/scans`). f14's "nothing deeper" then means: nothing deeper than what is shown.
- The inbox's card has the inbox icon instead of the folder's (D7); a folder of the same name deeper down does not.
- Rename, Move and Delete on such a card (D5); after a change the page is back at the changed card, by its path.
- Tests: the page's HTML for a user with the whole repository and for one with a deep grant (no actions there); tags,
  facts and previews on a path's card; the inbox's icon; the previews' JSON; the actions' addresses (JavaScript).
- *Done 2026-12-24:* a card's tags come from its folder (`FolderPage.Part.tags`), no longer from the listing's
  `folderTags`, which knows direct subfolders only. Rename's field holds the last name alone. After a move the address
  names the new path also when the page has no card for it; it then opens at the top. Looked at in Chrome with made-up
  data (1100 and 500 px wide); a rename through a path tried on the running server.
  Untested: Rename's first value in the dialog (`page.js` has no tests; its decisions are in `folder.js`).

### 4. Review and live check  ☐
- Tools, Done notes, CHANGELOG; the glossary (a bare folder). README: the folder page and the listing's JSON in
  "Repositories" (its example lacks `details` altogether today), "Markdown in the browser" (the preview of each
  subfolder), "Previews". The user: their repositories on the computer and the phone, and as a user with a grant to a
  subfolder only.
- *Review with the tools (2026-12-24, steps 1–3):* crapper: all at most 9.0 (`RepositoryController.Link.icon`); dryer:
  no duplicates; mutator on `ShownFolders`, `RepositoryPaths`, `UnpackedFacts` and `FolderPage`: one survivor in new
  code led to `RepositoryPathsTest.hasAChildFileOnlyWhereThereIsOne`, two are in older lines (a folder gone meanwhile;
  "more" of the description, which the page does not use); the changed JavaScript: all 15 killed. The wiring in
  `RepositoryFiles`, `RepositoryController` and `Thumbnails` by its tests, without the mutator (each run starts Spring).
  Open: the live check.
- *Consistency check (2026-12-24):* Move's dialog starts with the whole path, and typed names are composed (NFC): a
  folder on the way stored in the decomposed form (often from a Mac) was not found. It keeps its stored name now
  (`folder.js`, `target`).

## Decisions

- **D1 — several subfolders:** **Decided 2026-12-24 by the user:** all first-level subfolders of a skipped folder are
  shown, one line each (`projects/house`, `projects/garden`), with no limit on their number.
- **D2 — deeper levels:** **Decided 2026-12-24 as proposed:** when a shown subfolder has nothing in it either, go on
  only while it has exactly one subfolder (`a/b/c`), so the list does not grow with every level; on the way to a grant
  always down to the granted folder, also where the way forks. From the granted folder on, the same rule as everywhere.
  Alternative: every level in full, or only one level.
- **D3 — what counts as something in it:** **Decided 2026-12-24 as proposed:** a file, tags of its own or a
  `meta.yaml`, as far as the user may see them: such a folder stays a line of its own, else its tags and facts would no
  longer show in the list. In the code this is one test, "has a visible file", as tags and facts are files too.
- **D4 — an entirely empty folder:** **Decided 2026-12-24 as proposed:** stays in the list as it is; there is nothing
  to show in its place, and a folder just created must not vanish.
- **D5 — Rename, Move, Delete:** **Decided 2026-12-24 as proposed:** they act on the last folder of the path (`house`
  of `projects/house`): Rename changes only its name, within `projects/`. The skipped folder's own actions are on its
  page, by the breadcrumbs. Alternative: no actions on such cards. For the plan: Move's dialog starts with the whole
  path, and what is typed counts from the folder the page shows, as the dialog says today.
- **D6 — API and agents:** **Decided 2026-12-24 by the user:** the JSON listing and MCP `list_folder` keep the direct
  subfolders, and give a folder a hint that it may be empty (not interesting), so that the client may decide to go
  deeper with its next request. (Proposed was: no change at all.) Chosen for the plan: the field `"bare": true` in that
  folder's entry of `details`, only where it is true. It means "no files in it that you may see (tags and `meta.yaml`
  are files too); at most subfolders", so an entirely empty folder has it as well. It says "that you may see" on
  purpose: the hint must not tell that a folder holds more than that.
- **D7 — the inbox:** **Decided 2026-12-24 as proposed, with an addition by the user:** the inbox always stays one line,
  and its icon shows that it is special. Found in the review of the plan: once its mails and photos are unpacked, it
  holds only folders, and by D1 the repository's root would show each of them as a card of its own, often dozens. For
  the plan: the icon is the one of **Inbox** in the top bar and of "From inbox" (`fa-inbox`), instead of the folder's;
  for everyone who sees the inbox in the list, whatever is in it. The hint for the API is not affected: it says what is
  in the folder. Alternative: the inbox like every other folder.
