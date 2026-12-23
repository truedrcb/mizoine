# f29 — Migrating a repository of the old Mizoine (0.1) (planned 2026-12-23)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f29 step N", "f29 D…".*

*Requested 2026-12-23* by the user (from their ideas list): a script or Java program that turns a repository of the
old Mizoine issue tracker into Mizoine 1.0's plain structure: `description.md` → `README.md`; simpler folders,
`PROJ/issues/123/` → `PROJ/PROJ-123/`; comments and attachments named by date (and perhaps title),
`attachments/abc23/` → `2020-04-26 invoice.pdf`; and so on.

**The old layout** (from the old code on branch `mizoine0` and the sample `sample/test_repo1/` on `master`):
- `meta.json` at the root (the repository's settings and tags); `.mizoine/` with the old search index.
- `projects/<PROJ>/` with `description.md` and `meta.json` (`title`, `creationDate`, `creator`).
- `projects/<PROJ>/issues/<number>/`: `description.md`, `meta.json`, `tags/<tag>` and `status/<status>` (one empty
  file each), `comments/<id>/` (`description.md`, `meta.json`), `attachments/<shortId>/`.
- An attachment folder: the file (often named `file <name>`), and `meta/` with `meta.json` (`fileName`, `upload`:
  `originalFileName`, `contentType`, `size`; sometimes `title`, `creationDate`, `creator`), sometimes `description.md`
  (a note about the attachment), and previews (`preview.jpg`, `preview-<n>.png` …).
- Dates are written `13-12-2017 17:13:00`; a comment's id starts with its date (`2019-04-29-085918…`).

**What a user sees (the goal):** one command turns an old repository into folders and files that Mizoine 1.0 shows
well: a folder per project and issue with its `README.md`, tags in `.tags`, comments and attachments beside it named
by date, nothing lost (the rest in the folder's `meta.yaml`, f28, or in the text). First it shows what it would do; then it does it.

**Scope now:** the old layout as above. **Not now:** the old settings file (`mizoine-config.json`: repositories are
described anew in YAML), old users, the old search index (dropped; Mizoine 1.0 builds its own).

### 1. The plan of a migration (dry run)  ☐
- Reads an old repository and computes every move, rename and new file, without touching anything (D1, D2).
- The rules: D3–D6. The report lists each change, the names it had to number, links it cannot rewrite, and anything
  it does not know (kept as it is, named in the report).
- Tests: the sample repository `sample/test_repo1/` (copied from `master` into the test resources) → the expected
  plan; a repository already migrated → an empty plan.

### 2. Carry it out  ☐
- Moves files (D7), writes `README.md`, `.tags` and `meta.yaml` entries, rewrites links inside the Markdown files (D8),
  removes what D6 drops. Never overwrites; stops at the first error and says how far it got; a second run continues.
- Tests (`@TempDir`, a Git repository): after the run the tree is as planned; `git log --follow` of an attachment goes
  back to its old name; a second run changes nothing.

### 3. The command  ☐
- `java -jar mizoine.jar migrate-0.1 <folder> [--apply]` (D1): without `--apply` the dry run's report.
- README: how to migrate (back up, dry run, apply, review, commit).
- Tests: the command's arguments and exit codes.

### 4. Review and live check  ☐
- Tools, Done notes, CHANGELOG; the user: one of their real old repositories, on a copy first.

## Decisions

- **D1 — the form:** *Proposed:* a command of the Mizoine jar, like `hash-password`: nothing else to install, and it
  shares the name rules of uploads. Alternative: a separate script (Python or shell: another tool to keep up).
- **D2 — dry run first:** *Proposed:* the default is the report; only `--apply` changes files.
- **D3 — projects and issues:** *Proposed:* `projects/PROJ/` → `PROJ/`; `projects/PROJ/issues/123/` →
  `PROJ/PROJ-123 <title>/` with the title made plain and short (at most 60 characters), so the list says what each
  issue is. Alternative: `PROJ/PROJ-123/` as the user first wrote (shorter, but the list shows only numbers).
- **D4 — texts and tags:** *Proposed:* every `description.md` → `README.md`, with `# <title>` from `meta.json` on top
  when the text has no heading; `tags/x` → tag `x`, `status/y` → tag `status:y` in the folder's `.tags` (f06).
- **D5 — comments and attachments:** *Proposed:* a comment → `YYYY-MM-DD HHMM comment.md` in the issue's folder; an attachment → `YYYY-MM-DD <original name>` in the issue's folder, the date from
  `creationDate`, else the file's Git date; its own `description.md` → `YYYY-MM-DD <original name>.md` beside it. The
  same name rule as mail import and pasted files (f19 D2), clashes numbered ` (2)`. A comment's author goes into its
  file as the first line (`*Alice, 2019-04-29 08:59*`), as `meta.yaml` is about a whole folder (f28 D2).
- **D6 — kept and dropped:** *Proposed:* a project's or issue's `meta.json` (title, creator, created) goes into its
  folder's `meta.yaml` (f28, a whole folder's facts), so f29 comes after f28; the creator, a person, as `author` (in
  f28 `creator` is a PDF's creating program; `author` shows on the folder's card); an attachment's original name lives on in
  its new name, its creator and content type are dropped (named in the report); dropped: previews (`preview*`, `original.*` duplicates), `.mizoine/`, the
  emptied old folders. The root `meta.json` is kept, renamed `mizoine-0.1-meta.json`, and named in the report.
- **D7 — Git:** *Proposed:* with `git mv` when the folder is a Git working tree, so history follows the files; no
  commit (the user commits, as always). Alternative: plain moves (Git usually finds renames itself, but less surely
  for files that also changed).
- **D8 — links:** *Proposed:* Markdown links and pictures that point to old paths (`…/issues/123/attachments/abc23/…`,
  also the old UI's addresses) are rewritten to the new relative paths; the report lists the ones it cannot resolve.
