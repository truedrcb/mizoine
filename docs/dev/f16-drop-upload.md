# f16 — Drop files and folders onto a folder page (planned 2026-12-04)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f16 step N", "f16 D…".*

*Requested 2026-12-04* (the user's ideas list): a drop field on the inbox page, to upload files into the inbox
quickly by dragging them from the computer. On a computer only, not on the phone. *Widened 2026-12-04 by the user:*
every folder the user may write in, the inbox too (D1), and folders with their contents as well as files (D3).

**What a user sees (the goal):**
- On every folder page where the user may write, on a computer, a field "Drop files or folders here" below the
  toolbar.
- Files dragged over the window highlight the field; dropped on it, they are uploaded into that folder one by one,
  exactly as with **Upload**: the same size limit, "Replace?" asked for a name that exists, each file's result in
  the same list, the folder shown anew when done.
- A dropped folder arrives as a folder of the same name with everything in it, subfolders too (D3, D5).
- Dropped anywhere else on the page, a file is not opened by the browser in place of the page.
- On the phone there is no field; **Upload** stays the way there (it offers the camera and the gallery).

**Scope now:** every writable folder page, files and folders. **Not now:** a progress bar, pausing or cancelling a
long upload.

This changes f07 D77 ("no drag and drop") for computers; the upload itself stays the one of D77.

### 1. The drop field, for files  ☑
- `folder.html`: the field on every folder page where the user may write (as the toolbar's write actions). Hidden
  on the phone by the same rule as "Upload from phone" (f13 D130).
- `folder.js` (pure, `node --test`): the dropped files to upload; the same `uploadOne` as Upload, so "Replace?" and
  the results are shared.
- `page.js`: `dragenter`/`dragover`/`dragleave`/`drop` on the window (highlight, no file opened in place of the
  page), the upload on a drop on the field.
- Tests: the field on a writable folder page and the inbox, not without write access (page test); the pure
  functions (JS); the CSS rule for the phone (as D130's test).
- *Done 2026-12-04:* the logic in a module of its own, `ui/folder/drop.js` (read, plan, upload), on `folder.js`'s
  `uploadOne` and name checks; `page.js` only connects it. Differs from the plan: the page reloads at once only when
  everything went in; otherwise the lines stay to be read (also why a file was left out), with "Show the folder".
  The gallery shows the field, plain and highlighted. Tests:
  `PageToolbarTest.aFolderPageWhereTheUserMayWriteHasTheDropFieldUnderTheToolbar`, `RepositoryListingTest` (none
  without write access),
  `GalleryPageTest.theDropFieldIsForAComputerOnly`, `src/test/js/drop.test.mjs`. Untested (browser only, no
  test runs the page script): the drag events and the highlight (`watchDrags`), the question before many files,
  the reload and the lines (`uploadPlan`).

### 2. Dropped folders  ☑
- `folder.js` (pure): from the dropped folders' entries (the browser reads them, `webkitGetAsEntry`), the list of
  folders to make and files to upload, by D5: hidden names left out and named, the names checked as for every
  file, folders that exist used as they are.
- `page.js`: make the folders (as **New folder**), then upload the files into them, one by one, as in step 1; a
  question before more than 100 files.
- Tests (JS): a folder with subfolders, an empty folder, hidden files (`.DS_Store`, `.git/`), a name that is not
  allowed, a folder that exists, files and folders dropped together, more than 100 files.
- *Done 2026-12-04:* `readDropped` reads a folder's entries in all their batches (Chrome gives at most 100 at a
  time); `FolderActions.within(names)` reaches a folder below. Below a folder that could not be made nothing is
  sent; its files are named with the reason. A `.tags` file in a dropped folder is left out as hidden (it would set
  that folder's tags). A *file* with a dropped folder's name counts as "exists" for the folder; its files then fail
  with the server's answer. Tools: crapper `drop.js` all under 10 at 100 % coverage (highest `add` 6.0; node's
  LCOV written to `target/coverage/js/lcov.info` for it), mutator 23 of 23 killed (one survivor first: a made
  empty folder as a change, now tested); dryer reads no JavaScript; the page glue's highest complexity 9
  (`watchDrags`, untested as above). 1465 Java and 197 JavaScript tests.

### 3. Live check  ☐
- On a computer, in a folder and in the inbox: drop one file, several, a folder with subfolders, a folder that
  exists, a name that exists (Replace? both answers), a file too large, a folder with hidden files; drop beside
  the field (the page stays). On the phone: no field. Both colour schemes. Chrome and Firefox.
- *Live check 2026-12-04 by the user, in part:* "drop for one large file worked". Not yet reported: several files,
  folders (with subfolders, one that exists, hidden files), a name that exists (Replace?), a file too large, a drop
  beside the field, the phone, the colour schemes and browsers.

## Decisions

- **D1 — where:** **Decided 2026-12-04 by the user:** every folder page where the user may write, like **From
  inbox** (f10), and the inbox too. Proposed was the inbox page only.
- **D2 — the field:** **Decided 2026-12-04 as proposed:** a visible field below the toolbar, always there on a
  computer, so it can be found without knowing that dragging works; highlighted while files are dragged over the
  window. Alternative: no field, the whole page takes the drop and shows a layer while dragging (less space, but
  nothing tells the user before).
- **D3 — what may be dropped:** **Decided 2026-12-04 by the user:** several files at once, and folders with their
  contents. Proposed was to refuse a dropped folder (its files only after opening it). How a folder arrives: D5.
- **D4 — how the files are uploaded:** **Decided 2026-12-04 as proposed:** as Upload (f07 D77): one `PUT` per
  file, never over a file without asking, results in the upload list. No new endpoint.
- **D5 — a dropped folder in detail:** **Decided 2026-12-04 as proposed:**
  - It arrives as a folder of the same name in the page's folder, subfolders kept, empty folders too.
  - A folder of that name that exists is used as it is: the new files go into it; a file that exists asks
    "Replace?" as any upload.
  - Hidden names (starting with `.`, such as `.DS_Store` or `.git/`, f01 D3) are left out and named in the list;
    any other name Mizoine does not allow is refused and named, the rest is uploaded.
  - More than 100 files: asked first ("Upload 523 files into …?").
  - The folders are made with the existing **New folder** request, the files with Upload's: no new endpoint.

  Alternative: a folder that exists is refused as a whole (no merging; safer, but a second drop after a failure
  could not complete the first).
