# f22 — Recent commits and the diff of a changed file on the Git page (planned and implemented 2026-12-04)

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

### 1. Reading the recent commits (pure parser + Git)  ☑
- The data shape first: `Commit(hash, shortHash, author, date, subject, pushed)`.
- `git log -n <count> -z --format=…` with fields split by NUL (any subject, UTF-8, a newline-free subject by
  `%s`); before the first commit: none. "Pushed" from the upstream (`git rev-list @{upstream}..HEAD`, D2); without
  an upstream nothing is marked.
- `GitCommands.log(root, count)` under the same rules as the status (fixed arguments, no shell, time and output
  limits, D34's working tree check).
- Tests: the parser on recorded output (UTF-8, odd subjects, an empty subject); `GitCommandsTest` on `@TempDir`
  repositories: no commits, fewer than the count, ahead of a bare remote (not pushed), a detached HEAD.
- *Done 2026-12-04:* `Commit(hash, shortHash, author, date, subject, notPushed)`; the mark is named for what is
  shown (D2), so "no upstream" is simply false. `GitLogParser` (pure) reads five NUL-ended fields per commit
  (`%H %h %an %aI %s`); output of another form is an error. `GitCommands.log(root, count)`: empty outside a working
  tree (D34), no commits before the first; `rev-list @{upstream}..HEAD` for the mark, none when Git refuses (no
  upstream, or gone). Tests: `GitLogParserTest` (5), `GitCommandsTest` (4 more).

### 2. Recent commits on the Git page, and in JSON  ☑
- The Git page: a section **Recent commits** (D1's count), newest first: short hash, date (as elsewhere in
  Mizoine), author, subject; "not pushed" marked. "No commits yet." before the first.
- JSON: `GET /{repository}/.git/log` (D3), with `count` (1–100, default D1's); 404 without Git access, 409 when
  not a Git working tree, as the status.
- OpenAPI as everywhere; `OpenApiDocumentationTest` first.
- Tests: page and JSON; marking after a commit and after a push; 404 for guest; the count's bounds (400).
- *Done 2026-12-04:* the Git page's section **Recent commits** (hash with the full one as its title, subject, date
  as everywhere, author, "not pushed"), only when there are commits. `GET /{repository}/.git/log` always answers
  JSON (no `produces`, as the actions: a client without `Accept` reaches it). Tests: `GitHistoryPageTest` (5): the
  page with 12 commits shows the last 10, the newest marked; JSON with `count` 1 and 100; 400 for 0, 101, -1, words;
  404 without Git access, 409 without Git.

### 3. The diff of one file (pure parser + Git)  ☑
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
- *Done 2026-12-04:* `FileDiff(path, renamedFrom, compared, hunks, notShown)`: shown or not, never both (the
  constructor refuses it). `DiffTarget.of(status, path, staged)` decides which files have a diff (D4). `GitDiffParser`
  (pure): hunks, line numbers, Git's notes ("No newline at end of file"), `--numstat` counts, "mode only".
  `GitDiffs` runs it: `--numstat` first (binary or over 2 000 lines end there), then the diff as bytes (over 512 KB:
  too large; strict UTF-8 check), always `--no-color --no-ext-diff --no-textconv`. The binary sizes from
  `git cat-file -s` (`HEAD:` and the index) and the file. `GitCommands` gives its output as bytes too (`output`); `run`
  decodes it as before.
  - No lines: "Only the file's mode changed.", "No lines to show: the file is empty." or "No difference in the
    content." (found by the mutator, below).
  - **Change from the plan:** a conflict is the working file against `HEAD` (`git diff HEAD`), Git's markers as
    added lines, not the combined diff (`diff --cc`, two columns of signs): one way of reading for every diff.
  - Tests: `GitDiffParserTest` (10), `GitCommandsTest` (12 more): staged and not staged at once, new (a name with
    "ü") and deleted, renamed, staged before the first commit, a conflict, binary (changed, new, deleted), 2 001
    lines (too large) and 2 000 (shown), 600 KB in 6 lines, Latin-1, mode only, an empty file, which paths have one.

### 4. The diff page  ☑
- `GET /{repository}/.git/diff/{*path}` (`?staged` for the staged side), D4: HTML (a server page like the Git page)
  or JSON (`FileDiff`). Back to the Git page; **Open the file** where the user may read it.
- The Git page: each changed file's name links to its diff (D6); the file itself stays one click away.
- The view (D7): one column, unified; line numbers before and after; added and removed lines by colour and by a
  `+` / `−` sign (not by colour alone); long lines wrap; the page itself scrolls on the phone.
- The gallery shows a diff and a "not shown" message (only classes the CSS defines, `GalleryPageTest`).
- OpenAPI as everywhere; tests: page and JSON for each kind of step 3; 404 for guest and for a path not changed;
  the Git page's links (staged and not staged); `IconButtonsTest`, `PageToolbarTest` as they apply.
- *Done 2026-12-04:* `git-diff.html`: the path, what is compared in words, **Git** (back) and **Open the file**
  (where the user may read it), the reason (a notice) or a table: per hunk Git's `@@` line, then each line with
  its numbers, sign and text (context lines without a class). JSON from the same address. On the Git page a file's
  name links to its diff (`?staged` in the staged list), and an icon link beside it opens the file where readable;
  `GitStatusView.Line` has both. Styles in `mizoine.css` (`ul.commits`, `table.diff`); the gallery shows both.
  Tests: `GitDiffPageTest` (8): staged and not staged of one file, a new file named with "ü", binary, JSON, Git
  access alone (the changes, no file link), 404 for an unchanged file, a missing one, the wrong side, a folder; 404
  without Git access, 409 without Git. `GitStatusPageTest` now pins the links (the name to the diff, the icon to the
  file; for Git access alone the diff only), `GitStatusViewTest` the side of each link,
  `GalleryPageTest.theGalleryShowsCommitsAndTheChangesOfAFile`.
- *Review with the tools (2026-12-04), steps 1–4:* crapper: all below 10 (highest `GitDiffs.sizes` and
  `GitDiffParser.Reading.add`, 8.0, a `switch` each). dryer: two pairs in `GitController`, both of f03 (the OpenAPI
  annotations of stage / unstage and of pull / push): left, each endpoint documents its own answers. mutator over the
  changed Git classes: 131 killed, 4 survived; the uncovered are the annotations' texts and f03's form actions
  (tested by other classes). The survivors and what was done:
  - **Two bugs found by the new tests:** a new file gone between the status and the diff was shown as "the file is
    empty" (with `--no-index`, Git exits with 1 for "differ" and for "cannot read" alike; now only without a message
    is it a difference); and a binary file in conflict, which Git leaves as this side's version, was "empty" too (now
    "No difference in the content."). Tests `aFileGoneSinceTheStatusIsAnErrorOfGit`, `aBinaryFileInConflict`.
  - New tests: a diff of exactly 512 KB (shown) and one byte more (not), a diff that starts with its hunk, a line of
    no known kind.
  - Left, equivalent: `GitDiffParser.counts` reads "-" in the first field only (Git writes it in both or neither).
  - Second run on `GitDiffParser` and `GitDiffs`: 54 killed, only that one left.

### 5. Live check  ☑
- On a real repository: commits before and after a push; diffs of a Markdown file edited in Mizoine (staged and not),
  an uploaded picture (binary), a new file, a large file; on the computer and on the phone.
- *Done 2026-12-04:* live check by the user: "works well".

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
