# f29 — Migrating a repository of the old Mizoine (0.1) (planned 2026-12-23, decided 2026-12-24)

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

### 1. The plan of a migration (dry run)  ☑
- Reads an old repository and computes every move, rename and new file, without touching anything (D1, D2).
- The rules: D3–D6. The report lists each change, the names it had to number, links it cannot rewrite, and anything
  it does not know (kept as it is, named in the report).
- Tests: the sample repository `sample/test_repo1/` (copied from `master` into the test resources) → the expected
  plan; a repository already migrated → an empty plan.
- *Done 2026-12-24:* package `com.gratchev.mizoine.tools.migrate`, no Spring: `MigrationPlanner` makes a
  `MigrationPlan` of `Step`s (their order: step 2), notes and conflicts; `LinkRewriter` and `OldPlaces`
  the links (D8), `NewText` the texts, `OldMeta` the old `meta.json`. The name rule moved from the mail import to
  `files.FileNames`, used by both. The sample is in `src/test/resources/migrate/test_repo1/`. What the plan had left
  open:
  - **A comment's time** comes from its folder's name first, `creationDate` second: early versions wrote
    `creationDate` in UTC on a 12-hour clock (the sample has 14:11 as `01:11`).
  - **An issue without a title** takes its first heading; without one, its folder is only `PROJ-123`.
  - **Nothing lost:** other keys of an issue's `meta.json` go into `meta.yaml`; a comment's (a mail's sender …), and
    a title its text does not show, are a list at its end; an attachment's own title is a note beside it.
  - **Several statuses:** a folder has one `status:`, so they become plain tags, named in the report. Characters a
    tag cannot have become `-`.
  - **Old projects** are recognized by `description.md`, `meta.json`, `issues`, `tags` or `status` in them: a folder
    `projects/` of today is left alone. Unknown files in old projects move along and are named.
  - **A picture link to something that is no picture** (the old pages showed its preview) becomes a plain link.

### 2. Carry it out  ☑
- Moves files (D7), writes `README.md`, `.tags` and `meta.yaml` entries, rewrites links inside the Markdown files (D8),
  removes what D6 drops. Never overwrites; stops at the first error and says how far it got; a second run continues.
- Tests (`@TempDir`, a Git repository): after the run the tree is as planned; `git log --follow` of an attachment goes
  back to its old name; a second run changes nothing.
- *Done 2026-12-24:* `Migration` and `WorkingTree` (`git mv` for what Git tracks, a plain move for the rest; the day
  of a file's first commit from one `git log`). A plan with conflicts changes nothing. `MigrationTest` cuts the sample's
  migration off after every single change and lets a second run finish: always the same tree. That found two errors
  in the plan: a rewritten `../` was read as an old link again, and a status already in `.tags` counted as a second
  one. A repository Git refuses to read is an error, no plain folder.
- *Fixed 2026-12-24 (a consistency check):* "always the same tree" held only for the sample, which has no previews,
  copies or files beside an attachment. Cut off after an attachment had moved, the next run took what was left in its
  folder for the attachment (a second `… (2).pdf`), or moved previews along. Also: one of several statuses left became
  `status:`, and a cache or an unknown file could stay behind in `projects/`. Now the order is: texts; caches and
  unknown files; then one thing after the other, an attachment's own file after what is beside it, its `meta.json`
  last. `MigrationTest.goesOnAfterBeingCutOff` has all of these now, cut off after every change. And a comment without
  a text, or an attachment without a file, is named in the report with all its `meta.json` said (author and date were
  dropped as "now in the comment"). The tools on the five changed classes: crapper at most 9.0
  (`AttachmentPlan.others`), no duplicates, all 163 mutants killed.
- *Checked 2026-12-24 without Git* (the user's question): a plain folder, without the `git` program, with nothing
  committed, and untracked inside another repository: the same result. *Fixed:* a text rewritten before the run was
  cut off had today's date, by which the next run named a comment without a time; it keeps the file's date now
  (`MigrationTest.aRewrittenTextKeepsItsFilesDate`). The messages speak of a commit only where there is Git. README:
  copy with `cp -a`, as `cp -r` makes every file today's.

### 3. The command  ☑
- `java -jar mizoine-tools.jar migrate-0.1 <folder> [--apply]` (D1): without `--apply` the dry run's report.
- The tools jar is built and released beside the server jar (D9); `hash-password` in it (D10).
- README: how to migrate (back up, dry run, apply, review, commit).
- Tests: the command's arguments and exit codes.
- *Done 2026-12-24:* `MigrateCommand` (exit codes 0, 1 for a conflict or an error, 2 for wrong arguments) and
  `tools.Tools`. The shade plugin makes `target/mizoine-tools-1.0.0.jar` (3.3 MB) with a list of the shared classes and
  libraries. It is not minimized class by class (D9), as that starts from all of the server's classes and would keep
  nearly everything. `ToolsJarIT` (failsafe plugin, in `mvn verify`) starts both finished jars. *Found on the way:*
  README's `target/mizoine-*.jar` and `docs/mizoine.sh` would have taken the tools jar for the server; both fixed
  (`StartScriptTest`).
  Untested: a file whose date cannot be read (a disk error); `hash-password` and the arguments' way through
  `tools.Tools` only by `ToolsJarIT`, which JaCoCo and the mutator do not see.
- *Review with the tools (2026-12-24, steps 1–3):* crapper: all at most 8.0 (`AttachmentPlan.others`,
  `LinkRewriter.byId`); dryer: no duplicates; mutator on every new class with its tests: all killed but two equivalent
  mutants (`NewFiles.add`: no path begins with `/`) and one in `Tools` that only `ToolsJarIT` kills. The survivors of
  the first run led to tests for a name one character too long, a preview without a named file, links already
  rewritten, and the first file of a commit. `MailFolder` and `MailFileName`, which only call `FileNames` now, by
  their own tests, without the mutator.

### 4. Review and live check  ☐
- Tools, Done notes, CHANGELOG; the user: one of their real old repositories, on a copy first.

## Decisions

- **D1 — the form:** **Decided by the user (2026-12-24): B, a separate Java application,** a tools jar of its own
  (`mizoine-tools.jar`), into which `hash-password` can be extracted too (the user's suggestion); how it is built and
  where `hash-password` lives: D9, D10. *The comparison (2026-12-24, at the user's request):* What the migration needs: read JSON (`meta.json`), write `meta.yaml` by f28's rules (only missing keys,
  quoting) and `.tags` by f06's, make plain names with ` (2)` for clashes (as mail import and uploads), reformat dates,
  rewrite Markdown links (D8), call `git mv` (D7), and a dry run with a report (D2). Run once per old repository, by the
  person who runs the server.

  | Form | To install | The rules (names, `meta.yaml`, `.tags`) | Tests and tools (AGENTS.md) | Against it |
  |---|---|---|---|---|
  | **A. A command of the Mizoine jar** (`migrate-0.1`, as `hash-password`) | nothing: Java 25 and the jar are there | the same classes as the server (`MetaFile`, `TagsFile`, `MailFileName`): one place for each rule | JUnit, `@TempDir`, crapper, dryer, mutator, as every step | a one-time tool in every release's 49 MB jar; `main` grows a second command |
  | **B. A separate Java application** (a second, small jar, e.g. `mizoine-tools.jar`) | a second download (a few MB: Jackson, BCrypt, the shared classes) | the same classes, if the build makes both jars from one source (a second jar from the same `pom.xml`, or a shared module) | as A | a build that makes and releases two jars; with `hash-password` moved there, every new installation needs both jars (`users.yaml` needs a hash first), against "simpler installation" (BACKLOG §4) |
  | **C. Python script** | Python 3 on the server; YAML needs PyYAML (not in the standard library) or YAML written by hand | written a second time: two rules that drift apart | `unittest`; the ub tools support Python, but a second test setup in the build | a second language and runtime for one tool; Windows needs Python too |
  | **D. Node.js script** | Node.js on the server (here only for the build's JavaScript tests) | written a second time; no YAML in Node either | `node --test` exists in the build already | Mizoine's users do not have Node; the same drift as C |
  | **E. Shell (bash, `jq`, `git mv`)** | `jq`; bash (not on Windows) | written a second time, hardest here: plain names, numbering, link rewriting | hardly testable (no `bats` here) | fragile for names with spaces, quotes and non-ASCII, which the old repositories have |

  **Recommended: Java (A or B), not a script:** only Java reuses the rules instead of copying them, needs nothing new
  on the server, and is tested like the rest. **Between A and B:** the user's suggestion holds: `hash-password` has no
  Spring in it (only BCrypt) and would move to a tools jar easily; so would the migration. But B costs a second
  artifact in every release and a second download at installation, while the gain is a smaller server jar for tools
  run a few times. Proposed then: A now, built so that B stays easy. The user chose B.
- **D2 — dry run first:** **Decided by the user (2026-12-24) as proposed:** the default is the report; only
  `--apply` changes files.
- **D3 — projects and issues:** **Decided 2026-12-24 as proposed:** `projects/PROJ/` → `PROJ/`; `projects/PROJ/issues/123/` →
  `PROJ/PROJ-123 <title>/` with the title made plain and short (at most 60 characters), so the list says what each
  issue is. Alternative: `PROJ/PROJ-123/` as the user first wrote (shorter, but the list shows only numbers).
- **D4 — texts and tags:** **Decided 2026-12-24 as proposed:** every `description.md` → `README.md`, with `# <title>` from `meta.json` on top
  when the text has no heading; `tags/x` → tag `x`, `status/y` → tag `status:y` in the folder's `.tags` (f06).
- **D5 — comments and attachments:** **Decided 2026-12-24 as proposed:** a comment → `YYYY-MM-DD HHMM comment.md` in the issue's folder; an attachment → `YYYY-MM-DD <original name>` in the issue's folder, the date from
  `creationDate`, else the file's Git date; its own `description.md` → `YYYY-MM-DD <original name>.md` beside it. The
  same name rule as mail import and pasted files (f19 D2), clashes numbered ` (2)`. A comment's author goes into its
  file as the first line (`*Alice, 2019-04-29 08:59*`), as `meta.yaml` is about a whole folder (f28 D2).
- **D6 — kept and dropped:** **Decided 2026-12-24 as proposed:** a project's or issue's `meta.json` (title, creator, created) goes into its
  folder's `meta.yaml` (f28, a whole folder's facts), so f29 comes after f28; the creator, a person, as `author` (in
  f28 `creator` is a PDF's creating program; `author` shows on the folder's card); an attachment's original name lives on in
  its new name, its creator and content type are dropped (named in the report); dropped: previews (`preview*`, `original.*` duplicates), `.mizoine/`, the
  emptied old folders. The root `meta.json` is kept, renamed `mizoine-0.1-meta.json`, and named in the report.
- **D7 — Git:** **Decided 2026-12-24 as proposed:** with `git mv` when the folder is a Git working tree, so history follows the files; no
  commit (the user commits, as always). Alternative: plain moves (Git usually finds renames itself, but less surely
  for files that also changed).
- **D8 — links:** **Decided 2026-12-24 as proposed:** Markdown links and pictures that point to old paths (`…/issues/123/attachments/abc23/…`,
  also the old UI's addresses) are rewritten to the new relative paths; the report lists the ones it cannot resolve.
- **D9 — how the tools jar is built:** **Decided 2026-12-24 as proposed:** from the same `pom.xml` and the same sources: a second jar,
  `mizoine-tools-<version>.jar`, made by the shade plugin with its own `main` (`com.gratchev.mizoine.tools.Tools`:
  `hash-password`, `migrate-0.1`), holding only the tools' package, the plain classes they share with the server
  (`facts`, `tags`, the name rules) and their libraries (Jackson YAML, BCrypt), minimized (*built without:* step 3's Done note): a few MB, no Spring Boot.
  `mvn verify` makes and tests both; a release uploads both. A test checks that the tools jar starts and that it holds
  no Spring Boot. Alternative: Maven modules (`core`, `server`, `tools`): a cleaner border, but the whole build and
  its tool runs (JaCoCo, the ub tools, the OpenAPI file) restructured for it.
- **D10 — `hash-password`:** **Decided 2026-12-24 as proposed:** in the tools jar, and kept in the server jar too, one class used by both:
  a new installation needs a hash before anything else, and should still need one download (BACKLOG §4, simpler
  installation); README names both ways. Alternative: only in the tools jar (the server jar is a server only, but
  every installation downloads two jars).
