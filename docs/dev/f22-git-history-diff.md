# f22 — Recent commits and the diff of a changed file on the Git page (planned 2026-12-04)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f22 step N", "f22 D…".*

*Requested 2026-12-04* by the user, as new features for the Git page (f03): "show a short history of recent git
commits" and "show simple git diff, when clicking on the just changed file (may be on the new gitdiff page), when not
appropriate (binary files, too large, etc.) show an appropriate message".

**What a user sees (the goal):**
- The Git page (`/{repository}/.git/`) shows, below the changes, **Recent commits**: the last ones of the current
  branch, each with its short hash, date, author and subject; those not pushed yet are marked "not pushed".
- A click on a changed file's name (in **Staged**, **Not staged** or **Conflicts**) opens **its diff** on a page of
  its own: the lines removed and added, with a few lines around them, and the line numbers before and after.
  A staged file shows what is staged; a file not staged shows what is not staged yet; a new (untracked) file all its
  lines as added; a deleted file all its lines as removed; a renamed file its old name too.
- Where a diff is not useful, the page says why instead: "Binary file: not shown (12 KB → 15 KB).", "Too large to
  show here: 4 210 lines added, 3 980 removed.", "Not UTF-8 text: not shown.", "No change in the content (only the
  file's mode)."; and offers **Open the file** where the user may read it.
- Like the Git page: a server page, without JavaScript, readable on the phone, under the strict CSP; JSON for API
  clients at the same addresses.

**Scope now:** the last commits of the current branch; the diff of one changed file against the index or `HEAD`.
**Not now:** the diff of a commit (a click on a commit), older commits page by page, a side-by-side view, changes
inside a line highlighted, pictures shown before and after, diffs ignoring whitespace, other branches.

**Principles kept:** Git stays the truth: Mizoine runs `git log` and `git diff` as a human would (T4), read only,
and keeps nothing of its own. Access as for the Git page (f03 D33).

### 1. Reading the recent commits (pure parser + Git)  ☐
- The data shape first: `Commit(hash, shortHash, author, date, subject, pushed)`.
- `git log -n <count> -z --format=…` with fields split by NUL (any subject, UTF-8, a newline-free subject by
  `%s`); before the first commit: none. "Pushed" from the upstream (`git rev-list @{upstream}..HEAD`, D2); without
  an upstream nothing is marked.
- `GitCommands.log(root, count)` under the same rules as the status (fixed arguments, no shell, time and output
  limits, D34's working tree check).
- Tests: the parser on recorded output (UTF-8, odd subjects, an empty subject); `GitCommandsTest` on `@TempDir`
  repositories: no commits, fewer than the count, ahead of a bare remote (not pushed), a detached HEAD.

### 2. Recent commits on the Git page, and in JSON  ☐
- The Git page: a section **Recent commits** (D1's count), newest first: short hash, date (as elsewhere in
  Mizoine), author, subject; "not pushed" marked. "No commits yet." before the first.
- JSON: `GET /{repository}/.git/log` (D3), with `count` (1–100, default D1's); 404 without Git access, 409 when
  not a Git working tree, as the status.
- OpenAPI as everywhere; `OpenApiDocumentationTest` first.
- Tests: page and JSON; marking after a commit and after a push; 404 for guest; the count's bounds (400).

### 3. The diff of one file (pure parser + Git)  ☐
- The data shape first: `FileDiff(path, renamedFrom, Shown | NotShown)`; shown = hunks of lines
  (`kind` context/added/removed, old and new line number, text); not shown = the reason (binary with the sizes,
  too large with the counts, not UTF-8, mode only), D5.
- Which diff (D4): staged = `git diff --cached -M` (index against `HEAD`; before the first commit against
  nothing); not staged = `git diff` (working tree against the index); an untracked file read as all added
  (`git diff --no-index -- /dev/null <file>`); a conflict as Git shows it (`git diff`, combined).
- First `--numstat` for the same diff: binary (`-	-`) or over the limits (D5) end there, without reading the diff.
  Always `--no-color --no-ext-diff --no-textconv`, `--literal-pathspecs`, the path after `--`.
- Only a path in the current status, in that list (staged / not staged / conflict); anything else is 404 (D4).
- Tests: the parser on recorded output (several hunks, "\ No newline at end of file", a rename, a mode change,
  UTF-8, a line that looks like a header); `GitCommandsTest` on `@TempDir` repositories: modified, staged and not
  staged at once, new, deleted, renamed, binary, too large, not UTF-8, a conflict, a path not in the status.

### 4. The diff page  ☐
- `GET /{repository}/.git/diff/{*path}` (`?staged` for the staged side), D4: HTML (a server page like the Git page)
  or JSON (`FileDiff`). Back to the Git page; **Open the file** where the user may read it.
- The Git page: each changed file's name links to its diff (D6); the file itself stays one click away.
- The view (D7): one column, unified; line numbers before and after; added and removed lines by colour and by a
  `+` / `−` sign (not by colour alone); long lines wrap; the page itself scrolls on the phone.
- The gallery shows a diff and a "not shown" message (only classes the CSS defines, `GalleryPageTest`).
- OpenAPI as everywhere; tests: page and JSON for each kind of step 3; 404 for guest and for a path not changed;
  the Git page's links (staged and not staged); `IconButtonsTest`, `PageToolbarTest` as they apply.

### 5. Live check  ☐
- On a real repository: commits before and after a push; diffs of a Markdown file edited in Mizoine (staged and not),
  an uploaded picture (binary), a new file, a large file; on the computer and on the phone.

## Decisions

- **D1 — how many commits:** **Decided 2026-12-04 as proposed** (the user: "f22 D1–D8 - yes"): the last 10 on the Git page, no paging (a short history, as asked; the full
  history stays `git log` on the server). JSON up to 100 with `count`. Alternative: 20 with an **Older** link, page by
  page.
- **D2 — "not pushed":** **Decided 2026-12-04 as proposed:** mark the commits ahead of the upstream (one more `git rev-list`, cheap), the same
  number the page already shows as "ahead"; without an upstream nothing is marked (the page says "no upstream"
  already). Alternative: no mark.
- **D3 — the history's address for API clients:** **Decided 2026-12-04 as proposed:** `GET /{repository}/.git/log` (JSON), so the status's
  JSON stays as it is. Alternative: a field `commits` in the status's JSON (`GET /{repository}/.git/`).
- **D4 — the diff's address and which files:** **Decided 2026-12-04 as proposed:** `GET /{repository}/.git/diff/{*path}`, with `?staged` for
  the staged side, only for a path in the current status (else 404): it shows what is about to be committed, not
  any file's history, and cannot be used to read files that have not changed. Alternative: any path, against `HEAD`.
- **D5 — when a diff is not shown:** **Decided 2026-12-04 as proposed:** binary as Git sees it (`--numstat` "-"), with the sizes before and
  after; too large over 2 000 changed lines or 512 KB of diff, with the counts; not UTF-8; mode change only. Each
  with **Open the file**. Alternatives: other limits; non-UTF-8 text shown with replacement characters.
- **D6 — what a file's name opens on the Git page:** **Decided 2026-12-04 as proposed:** its diff (as asked: "when clicking on the just
  changed file"); the file itself from the diff page (**Open the file**) or a small icon link beside the name.
  Alternative: the name keeps opening the file, and a **Diff** button beside it.
- **D7 — the view:** **Decided 2026-12-04 as proposed:** unified, one column, 3 lines of context (Git's default), line numbers, `+` / `−`
  and colour; no JavaScript. Alternatives: side-by-side (too wide for the phone); changes inside a line highlighted
  (later).
- **D8 — access:** **Decided 2026-12-04 as proposed:** Git access alone, as the status (f03 D33): a `.git` grant is given only to someone who
  may see the whole repository's changes, and a commit takes them all anyway. Alternative: also the read access to
  the file (a diff of a file outside the user's grants: "not shown").
