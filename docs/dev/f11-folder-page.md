# f11 — Folder page: the default layout (planned 2026-12-01)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f11 step N", "f11 D…".*

*Requested 2026-12-01:* plan the next UI feature. From the display concept (BACKLOG §4, decided 2026-11-27) the first piece is the **default layout** of a folder page, the one every folder has; the root's tree, thumbnails and special layouts (`layout:…`) build on it and are planned after it (order below).

**The page, top to bottom** (BACKLOG §4, "Default layout"):

```
frame (title / menu, 36a)               — as now
tags, actions (New file, Upload, …)     — as now
------------------------------------------------------------
description: README.md rendered          — step 83
------------------------------------------------------------
previews of the other .md files, by name — step 84
------------------------------------------------------------
previews of the subfolders, by name      — step 85
------------------------------------------------------------
pictures, documents, other files: one line each (36e) — step 86; thumbnails later
------------------------------------------------------------
```

**Principles kept:** rendered on the server in the page itself (works without JavaScript, nothing new in the API: the page is the view, the files stay plain); the same renderer as the Markdown page (step 38: HTML in the files escaped, unsafe links dropped, D24); every entry still has its URL, its Edit link and its "⋯" (Rename, Delete) where the user may write; order by name everywhere.

### 83. The description: README.md on the folder page  ☑
- A folder's `README.md` (D109) is rendered below the tags, as the Markdown page renders it (step 38), with a title line: its name, Edit (where the user may write), "⋯".
- Relative links and pictures in it work as on its own page: the folder URL ends with '/', the same base.
- It is not repeated in the file list.
- No `README.md` and the user may write: "Add description" creates it (`PUT` create-only, as New file, D76) and opens it in the editor (D115).
- A `README.md` too large (over the editor's 2 MB, D73) or not UTF-8: a line with its name and size instead, as now.
- Tests: rendered on the page (heading, escaped HTML, a relative picture link); not in the list; "Add description" only where the user may write and there is none; none above a grant (D4); a large one is a line.

### 84. Previews of the Markdown files  ☑
- Each other `.md` file (by name) as a **preview, not a bare link** (BACKLOG §4): a title line (name as link to its page, date, Edit, "⋯"), then its **first lines rendered** (D110), then "…" when there is more.
- Only the start of each file is read (D110), so a folder of many large notes stays fast.
- Tests: the first lines rendered, the rest not; "…" only when there is more; a fenced code block or list cut in the middle still gives valid HTML; HTML in the file escaped; a file that is not UTF-8 is a line, not a preview.

### 85. Previews of the subfolders  ☑
- Each subfolder (by name) as a preview (BACKLOG §4: "a folder of comments reads like a thread"): its name as link, the title of its `README.md` (first heading) when there is one, its first lines rendered (as 84), its tags (as now).
- Relative links in a subfolder's lines are resolved against that subfolder (D111), so they point where they would on its own page.
- A subfolder without `README.md`: its name and tags, as now; above a grant (D4): the way down only, as now.
- Tests: the title and lines from the subfolder's `README.md`; a relative link resolved to the subfolder; without `README.md` as now; nothing below a subfolder the user may not read.

### 86. The other files  ☑
- Pictures, PDFs and other files stay one compact line each, as now (36e: name, size, date, kind, Edit, "⋯"), after the previews.
- Pictures get no preview yet (D112): thumbnails are the next feature (BACKLOG §4, "Thumbnails").
- With 83–85 the list holds only these files; a folder with nothing but subfolders and Markdown has no list.
- Tests: the order of the parts; Markdown files and `README.md` only once on the page.

- *Done 2026-12-01 (steps 83–86, ub-mode):*
  - **Data first:** `FolderPage` (record, built in one place for the template): `description`, `addDescription`, `notes`, `folders`, `files`; each shown entry a `Part(link, title, html, more)` around the list's `Link`, so name, URL, Edit and details come from where they came before (36e, step 71). The controller puts `page` into the model instead of `links` and `fileLinks`.
  - **Reading:** `TextFile.start` reads at most 16 KB (`START_BYTES`) as strict UTF-8, leaving out a letter cut at the end, never the whole file (D110); the description is read whole as on its own page (`TextFile.read`, 2 MB). `Preview` (pure): the first five lines with text and the empty lines between them, and whether there is more; for a subfolder a leading heading is the title (`MarkdownRenderer.heading`), not one of its lines.
  - **Links (D111):** `MarkdownRenderer.preview` renders as the page does (escaped HTML, unsafe links dropped, D24) and moves every relative `href` and `src` into the file's folder (`sub/p.png`); `#topic` and `?…` lead to the file itself (`sub/README.md#topic`); absolute, root and scheme URLs stay.
  - **The README (D109):** the first file named `README.md` in any case. It is never a note: when it cannot be the description (over 2 MB, not text) it stays a line, and no "Add description" is offered (there is one).
  - **Template:** `<section class="description">` with its title line (`data-file` where the user may write, so `page.js` adds "⋯"), `<ul class="notes">`, `<ul class="folders">`, `<ul class="files">`; the forms stay at the end as before (the plan's sketch had the actions above the description; unchanged for now). `page.js`: the "⋯" of a preview goes into its title line; "Add description" (D115) is New file with `README.md` (create-only, D76), then the editor. CSS for the parts.
  - **API description:** the folder endpoint's text says what the HTML page shows; `docs/openapi.yaml` changed by that text only. README: "Folder pages" under "Markdown in the browser".
  - Tests (red first: compile errors for the missing `start`, `Preview`, `preview`; then 7 of 11 page tests failing): `PreviewTest` (6), `TextFileTest` (+4: a small file whole, a large one cut before an incomplete letter, no text, any byte after the start means cut), `MarkdownRendererTest` (+4: relative references into the folder, absolute ones kept, anchors to the file, as safe as the page), `FolderPageTest` (11: description rendered with title line and Edit, only once; any case; "Add description" only where writable and none; a README too large is a line; nothing above a grant; note previews with their first lines and "…"; a note that is no text is a line; a subfolder with title, tags, its links leading into it; one without README; the way down shows only what guest may read; the order and each file once). `RepositoryListingTest`, `InboxTest` unchanged and green.
  - Not tested automatically: `page.js` (the "⋯" in the title lines, Add description): step 87 checks it live; the request itself (`createFile`) is tested in `folder.test.mjs`.
  - Tools: crapper all below 10 (highest `Preview.take` 7, `MarkdownRenderer.relocate` 6; `page.js` at most 8); dryer nothing new (the 4 known pairs); the same strict UTF-8 decoder of `TextFile.read` and `start` moved into one `strictUtf8()` first. mutator on `FolderPage`, `Preview`, `TextFile`, `MarkdownRenderer`: 7 of 43 survived at first; 4 killed by new tests (a NUL as the first byte; a NUL as the one byte after the start, still cut; an empty or blank README; no "…" for a subfolder without README), so 28 of 29 on the second run. The survivor is the description's `more = false`, which the template never shows (equivalent).
  - Known and accepted: heading ids of previews can repeat those of the description (`id="topic"` twice); a jump to `#topic` goes to the first, the description's.
- *Refactored 2026-12-24 (after the review of the whole code; nothing changes for a user):*
  - **`page.js` in parts,** one module per feature: `items.js` (the "⋯"), `uploads.js` (picker, drop, phone), `tags.js`,
    `inbox.js`; shared by them `elements.js` (notice, buttons), `dialog.js` and `reload.js`. `page.js` (650 → 130 lines)
    keeps the toolbar's forms and connects the rest.
  - **`fragments/item.html`** has what `folder.html` repeated in each list: name with icon, details, Edit, a subfolder's
    tags and facts, a thumbnail, the state.
  - **Compared, before and after:** the HTML of seven folders byte for byte, and a click script in Chrome through
    the page's actions (40 states, refusals too), except creating a file with New file (Add description, the same
    request, is in it) and real files dropped from the computer, which a script cannot make. A page of 600 entries takes as long as before.
  - New: `folder-page.test.mjs` loads the page's modules, so a wrong import fails the build. `IconButtonsTest` reads the
    icons of all of them.
  - Tools: complexity of every function in the scripts below 10; dryer nothing.
- *Fixed 2026-12-24 (found in the same review):* f02 steps 36f and 36g, f07 step 72, f13 step 93.

### 87. Live check  ☐
- A real folder with a `README.md`, notes and subfolders like comments, on the computer and the phone: readable, fast, the actions on each entry.

**Next, after these steps (to plan on their own, in this order, D116):**
1. **Thumbnails and document previews** (BACKLOG §4, "Previews", "Thumbnails"; the API proposal there): pictures, PDFs, a subfolder of pictures as one document.
2. **The root's layout:** `README.md` and the expandable tree with create, move, delete, rename.
3. **Special layouts** by the folder's `layout:…` tag, e.g. `layout:issue`: all Markdown files in full, the `README.md` of each subfolder in full (comments).

## Decisions

### Folder page: the default layout (steps 83–87) — decided 2026-12-01
- **D109 — which file is the description:** **Decided 2026-12-01 as proposed:** `README.md`, upper or lower case alike (`readme.md`, `Readme.md`), as GitHub and Forgejo show it; the first one by name if several. Alternatives: `README.md` exactly; also `index.md`; the folder's only Markdown file.
- **D110 — how much a preview shows:** **Decided 2026-12-01 as proposed:** the first **5 non-empty lines** of the file's text, rendered (BACKLOG §4: 3–5 lines), read from the file's first 16 KB at most; a block cut in the middle is closed by the renderer (CommonMark). A first heading counts as a line. Alternatives: the first paragraph or block; up to 3 lines; a number of characters.
- **D111 — links in a subfolder's preview:** **Decided 2026-12-01 as proposed:** relative links and pictures are rewritten to the subfolder (`photo.jpg` in `comment-1/README.md` → `comment-1/photo.jpg`), in the renderer, so they work on the parent's page. Alternative: the preview as plain text without links (simpler, but no pictures or links in comments).
- **D112 — pictures before thumbnails exist:** **Decided 2026-12-01 as proposed:** no preview, the line as now; thumbnails are the next feature. Alternative: the original picture, shrunk by the browser (`loading="lazy"`): works at once on the computer, but a phone downloads every photo in full (several MB each).
- **D113 — many entries:** **Decided 2026-12-01 as proposed:** no limit: every Markdown file and subfolder of the folder gets its preview (each read only at its start, D110). Alternative: at most e.g. 50 previews, the rest as lines.
- **D114 — the Markdown files in the list:** **Decided 2026-12-01 as proposed:** each Markdown file only once on the page: as the description (83) or as its preview (84), with its Edit and "⋯" in the title line; the list holds the other files. Alternative: previews and the full list as now.
- **D115 — a folder without description:** **Decided 2026-12-01 as proposed:** "Add description" where the user may write: creates `README.md` and opens the editor. Alternative: nothing (New file with the name `README.md` does the same).
- **D116 — the order of the next features:** **Decided 2026-12-01 as proposed:** default layout (83–87), then thumbnails and document previews, then the root's tree, then special layouts. Alternative: the root's tree before the thumbnails (managing folders before seeing pictures).
