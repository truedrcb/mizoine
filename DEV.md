# Mizoine 1.0 — Development Plan

**Status** (updated: 2026-12-24): 1882 Java and 245 JavaScript tests green. Done: f00–f03, f05–f18, f20–f25, f28–f30, except
the live checks below (f15, the mail import, live-checked and security-reviewed 2026-12-03; f17, unpacking mails, f18,
pasting HTML as Markdown, and f20, the mail page, on 2026-12-04; f21, a page shown large from its preview, waits for
its live check; f22, recent commits and diffs on the Git page, live-checked 2026-12-04; f24, the login page in
Mizoine's look, switches and checkboxes, and f23, the header menu, system pages in the breadcrumbs and links on the
search page, and f25, the mail list step by step, built 2026-12-21, wait for their live checks; f28, facts in a
folder's `meta.yaml` and unpacking pictures and PDFs, built 2026-12-23 (steps 1–6), and f29, migrating a repository of the old Mizoine with a tools jar of its own,
built 2026-12-24 (steps 1–3), and f30, paths through folders with nothing in them, built 2026-12-24 (steps 1–3), wait for their live checks). Released: 1.0.1 (2026-12-24; f28, f29 and f30 in it before their live checks); before it 1.0.0.echo (2026-12-24). Planned: f19 (paste
files into the editor; decided); f26, f27 (2026-12-23; decisions proposed): the converter against the old Mizoine's cases, Mermaid diagrams. Fixed 2026-12-21: agents' versions without quotes were refused
(f02 step 42). Changed 2026-12-24: libraries updated (f00), plain version numbers ([how releases are made](docs/dev/README.md#versions-and-releases)). Changed 2026-12-21: libraries updated (f00), the logo and the favicon redrawn (f12 step 89). Fixed 2026-12-24 after a review of the whole code: pages when Git fails (f02 step 36), `If-Match` of a move (f02 step 41), a pull holding up other repositories (f03 step 48), slow folder pages (f14 step 103), refusals in the folder page's dialog (f13 step 93), failed uploads (f07 step 72). Refactored 2026-12-24 after that review: one place for the access rule, shared code of the MCP tools (f02 step 35), the folder page's script and template in parts (f11 step 86). Postponed: f04, stable URLs.

This plan builds the first slice of the "minimal server" from [BACKLOG.md §7](BACKLOG.md):
a web server that only configured users can access. Later features (file access, Git, AI roles)
are built on top of it.

Every step follows TDD:
**Red** (write a failing test and run it) → **Green** (write the least code that makes it pass) →
**Refactor** (clean up while tests stay green). A step is done only when `mvn verify` passes.

How the plan is kept (one file per feature, naming steps and decisions, Done notes): [docs/dev/README.md](docs/dev/README.md).

## Features

| Id | Feature | Steps | Decisions | State |
|---|---|---|---|---|
| [f00](docs/dev/f00-foundation.md) | Foundation: server, users, login, HTTPS, limits | 0–13 | (unnumbered) | done |
| [f01](docs/dev/f01-repositories.md) | Repositories, access, listing, OpenAPI | 14–27 | D1–D9 | done |
| [f02](docs/dev/f02-files.md) | Files: read and write, MCP with OAuth, browser UI, editor, Markdown page | 28–42 | D10–D32, D90–D97, D101 | done except 35 |
| [f03](docs/dev/f03-git.md) | Git in the browser | 43–48 | D33–D38 | done |
| [f04](docs/dev/f04-stable-urls.md) | Stable URLs | 49–54 | D39–D46 | postponed |
| [f05](docs/dev/f05-search.md) | Search | 55–60 | D47–D63 | done |
| [f06](docs/dev/f06-tags.md) | Tags and statuses | 61–65 | D64–D72 | done |
| [f07](docs/dev/f07-uploads.md) | Uploads and editable files | 66–74 | D73–D81 | done |
| [f08](docs/dev/f08-upload-links.md) | Upload links | 75–78 | D82–D89 | done |
| [f09](docs/dev/f09-remember-login.md) | Remember login | 79 | D98–D100 | done |
| [f10](docs/dev/f10-inbox-sorting.md) | Inbox sorting | 80–82 | D102–D108 | done, live check open |
| [f11](docs/dev/f11-folder-page.md) | Folder page: the default layout | 83–87 | D109–D116 | done, live check open |
| [f12](docs/dev/f12-icons.md) | Icons and logo | 88–89 | — | done |
| [f13](docs/dev/f13-ui-review.md) | UI review and responsive layout | 90–98 | D117–D131 | done, live check open |
| [f14](docs/dev/f14-thumbnails.md) | Thumbnails of pictures and PDFs | 99–106 | D132–D141 | done, live check open |
| [f15](docs/dev/f15-mail-import.md) | Mail import into the inbox | 107–113 | D142–D151 | done |
| [f16](docs/dev/f16-drop-upload.md) | Drop files and folders onto a folder page | f16 1–3 | f16 D1–D5 | done, live check open |
| [f17](docs/dev/f17-unpack-mail.md) | Unpack a mail into a folder | f17 1–6 | f17 D1–D9 | done |
| [f18](docs/dev/f18-paste-html.md) | Paste HTML as Markdown in the editor | f18 1–4 | f18 D1–D5 | done |
| [f19](docs/dev/f19-paste-files.md) | Paste pictures and files into the editor | f19 1–3 | f19 D1–D5 | planned |
| [f20](docs/dev/f20-mail-page.md) | A page of its own for the mail import | f20 1–3 | f20 D1–D3 | done |
| [f21](docs/dev/f21-lightbox.md) | A page shown large from its preview | f21 1–4 | f21 D1–D5 | done, live check open |
| [f22](docs/dev/f22-git-history-diff.md) | Recent commits and the diff of a changed file on the Git page | f22 1–5 | f22 D1–D8 | done |
| [f23](docs/dev/f23-navigation.md) | Navigation: the header menu, system pages in the breadcrumbs, links on the search page | f23 1–4 | f23 D1–D4 | done, live check open |
| [f24](docs/dev/f24-login-page.md) | The login page in Mizoine's look; switches and checkboxes | f24 1–3 | f24 D1–D4 | done, live check open |
| [f25](docs/dev/f25-mail-progress.md) | The mail list appears step by step | f25 1–4 | f25 D1–D4 | done, live check open |
| [f26](docs/dev/f26-converter-old-cases.md) | The HTML-to-Markdown converter checked against the old Mizoine's cases | f26 1–3 | f26 D1–D4 | planned |
| [f27](docs/dev/f27-mermaid.md) | Mermaid diagrams in Markdown pages | f27 1–3 | f27 D1–D5 | planned |
| [f28](docs/dev/f28-file-facts.md) | Facts in a folder's `meta.yaml`, found by search | f28 1–7 | f28 D1–D10 | done, live check open |
| [f29](docs/dev/f29-migrate-old-mizoine.md) | Migrating a repository of the old Mizoine (0.1) | f29 1–4 | f29 D1–D10 | done, live check open |
| [f30](docs/dev/f30-folder-paths.md) | Folder list: paths through folders with nothing in them | f30 1–4 | f30 D1–D7 | done, live check open |

Technology decisions (T1–T5): [docs/technology-decisions.md](docs/technology-decisions.md).

## Open

- **Live checks by the user:**
  - f02 step 35: Connect Claude from the phone. It works from the phone; the first Connect was fixed at the root
    (the login ends on its own page, CSP `form-action 'self'` only, 2026-11-27); the re-check is open.
  - f02 step 36: the browser UI, in the browser and on the phone.
  - f00: the editor with the CodeMirror libraries of 2026-12-24 (a `.md` and a `.yaml` file: highlighting, typing, Save).
  - f10 step 82 (inbox sorting), f11 step 87 (folder page), f13 step 98 (the responsive UI; the Git page and the
    frame's band fixed 2026-12-03; a refusal in the dialog, e.g. deleting a folder that is not empty), f14 step 105 (previews of pictures and PDFs), f16 step 3 (dropping files and
    folders; one large file checked 2026-12-04), f21 step 4 (a page shown large: photo, scanned letter,
    long PDF; computer and phone), f23 step 4 (the breadcrumbs, the search page's
    links, the phone; the menu checked on the computer 2026-12-21), f24 step 3 (the login page on the phone, checked on the computer 2026-12-21; the
    checkboxes on the Git page, the mail page and "From inbox"), f25 step 4 (the mail list step by step, behind nginx;
    the times in the log), f28 step 7 (unpacking photos from the phone, a scanned PDF, a mail; search and the map on
    the phone; Update previews on folders unpacked before),
    f29 step 4 (a real old repository, on a copy first), f30 step 4 (the paths in the folder list, on the computer and
    the phone, and as a user with a grant to a subfolder only).
- **Postponed:** f04 steps 49–54 (stable URLs; proposals D39–D46 kept as a draft); f02 D101 (the Git count in the
  frame).
- **Open decisions:** D26 (which small UI library), in [docs/technology-decisions.md](docs/technology-decisions.md);
  f00: roles, ending the sessions of removed users, the dependency check (see its decisions).
- **Later, not planned yet:** copy, live Markdown preview in the editor, Obsidian `[[wiki links]]`, links relative to the repository root (`/…`), syntax highlighting of code blocks in the page, per-grant read-only permissions, the text of pictures and PDFs as Markdown (OCR, a PDF's text in its unpacked folder; BACKLOG §4), simpler installation, updates and configuration (with Docker revisited), offline access, a demo repository and demo image (all BACKLOG §4).

## Glossary

| Term | Meaning |
|---|---|
| Repository | A folder on disk described by `<name>.yaml` in the repositories folder; the name is the first URL segment. |
| Root | The repository's folder (`path` in its file). Nothing outside it is ever reachable. |
| Grant | A folder a user may read and write, with everything below it (`access` in the repository file). `/` = whole repository. |
| Above a grant | Folders on the way down to a grant: may be entered, show only the way down, no files, read-only (D4). |
| Hidden name | Starts with `.` or contains `%`: never listed, read or written (D3, `FolderNames`). The one exception is a folder's tags file `.tags`, a text file like any other; a folder may not have that name (D81). |
| Text format | A file name the editor opens: a known extension or whole name in `ui/editor/text-formats.json`, the one list for the server and the editor (D73). Everything else is not editable. |
| Editable / writable | In a folder listing: the files of a text format, and whether the user may write in the folder (steps 68, 71). |
| Upload link | `/.upload/<token>/`: takes files into one folder without login, as the user who made it, for 15 minutes and at most 10 files; never reads or overwrites (D82–D89). |
| Plain name | A single visible name: not hidden, not empty, no separator, no NUL (`FolderNames.isPlain`). |
| Folder URL / file URL | Ends with `/` / does not (D5). |
| Version | Size + modification time of a file (`FileVersion`); changes with every write, also outside Mizoine. |
| ETag | The version as HTTP header; `If-Match` with it protects against lost updates (D13). |
| Target | What a URL below a repository leads to: problem page, redirect, folder or file (`RepositoryController.Target`). |
| Agent | A user in `users.yaml` with grants to a few folders, used by an AI (BACKLOG §7). |
| Move | A file or folder to a new path in the same repository, in one atomic step; never overwrites (D29–D31). |
| Git access | The grant `.git` (or `/`): the Git page and API of a repository, for the whole repository (D33). Never the `.git` folder as files. |
| Git page | `/{repository}/.git/`: status, stage / unstage, commit, pull, push (steps 43–48); the recent commits (f22). |
| Diff | The changes of one changed file, `/{repository}/.git/diff/{path}` (`?staged`): staged, not staged, new or in conflict; its lines, or why they are not shown (binary, too large, not UTF-8, no lines) (f22). |
| Git action | Stage, unstage, commit, pull or push from the Git page or its JSON API (`GitActions`): starts from the status, so it names only files of the status; done, or refused with the reason. |
| Short ID | 5 characters `0-9a-z` at the start of a file or folder name, followed by the end, `.`, a space, `-` or `_` (steps 49–54, D39–D41). |
| Permalink | `/{repository}/.id/{id}`: leads to the object with this short ID, wherever it is now (step 50). |
| Search index | Lucene's index of one repository's files, outside the repositories; derived from the files, may be deleted, built anew on request (D48, D60). |
| Index state | `not-indexed`, `needs-reindexing`, `reindexing`, `indexed` or `failed`, with the dates of the index, the newest file and the last commit (D49, D59). On the pages in words: "Not indexed yet", "Needs reindexing", "Being rebuilt", "Up to date" or "Out of date" (newest file later than the last change), "Failed" (step 96). |
| Search area | Where a user may search in a repository: the granted folders, inside which everything may be read (`RepositoryFiles.SearchArea`, D54). |
| Strictness | How a search found its results: `all-words`, else `any-word`, else `similar-spelling`, else `none` (D53). |
| Tag | A word given to a folder, kept in its `.tags` file (D64–D66); `key:value` tags such as `status:open` hold one value per key (D67). Tags of files: later (D72). |
| `.tags` | The hidden plain-text file of a folder with the folder's own tags (D64, D65). |
| Description | A folder's `README.md` (any case), shown rendered at the top of its folder page; its heading is the folder's title on cards (D109, steps 83, 97). "Add description" creates it. |
| Inbox | The folder `mizoine.inbox-folder` (default `inbox`) directly below a repository's root, where new things land unsorted (D102). "From inbox" moves items out of it. |
| Upload from phone | The folder page's button that makes an upload link for the folder, shown as QR code (step 36g, D130). |
| Toolbar | The row of a page's actions under its heading, the primary one first (step 92, D120). |
| Primary action | The main action of a toolbar: filled with the accent, keeps its word at every width (D117). |
| Card | The preview of a note, a subfolder or a repository; opens as a whole (step 95). |
| Badge | A small count or state beside a link or in a table (step 90). |
| Notice | The one message area of a page, `role="status"` (step 90). |
| Thumbnail | The JPEG of one page of one file, 320 px high, kept in `mizoine.thumbnails.dir` outside the repositories; may be deleted (D134, D137). |
| Preview | What the folder page shows of a picture, PDF or picture folder: its thumbnails in a line, or in words why there are none (step 103). |
| Lightbox | A page of a preview shown large over the folder page, with previous and next through the document's pages; its image is the page's large image (at most 1600 px), made with the thumbnail and served at the thumbnail's address with `?size=large` (f21). |
| Picture folder | A subfolder of only pictures (besides `.tags`), at least one, no subfolders: shown as one document, its pictures as pages (D140). |
| Mail account | One IMAP mailbox a user may import from: a line in their own file `<username>.yaml` in `mizoine.mail.accounts-dir` (outside every repository), with its password; TLS or STARTTLS only (D143, D144). |
| Drop field | On a folder page where the user may write, on a computer: files and folders dropped on it are uploaded into the folder as with Upload (f16). |
| Mail import | **Mail** on the inbox page opens the mail page (f20): the user's mails of all their accounts in one list; the chosen ones are written into the inbox as `.eml` files, named by date and subject; all imported, the inbox opens. The mailbox stays unchanged (D147–D150). |
| Paste HTML | The editor's switch **Paste: Text \| HTML** (Markdown files): with HTML, a paste is converted to Markdown by the server (`POST /.markdown`, the converter of unpacked mails) and inserted at the cursor (f18). |
| Unpack | The action on a mail, picture or PDF: the file becomes a folder beside it, named as the file without its ending, with its `meta.yaml`, the file moved in and the tag `unpacked:email`, `unpacked:picture` or `unpacked:pdf`; a mail also gets `README.md` (the text as Markdown), `headers.yaml` and its attachments as files; all or nothing (f17, f28). |
| Facts | A folder's `meta.yaml`: flat keys about the folder as a whole (`taken`, `camera`, `from`, `position`, …). Mizoine only adds missing keys (f28 D4); search finds the folder by their values; its page shows them, a position with a map link (f28). |
| Bare folder | A subfolder without a file this user may see (`.tags` and `meta.yaml` are files too): `"bare": true` in the listing. On its parent's page the paths to its subfolders stand in its place (`ShownFolders`, f30); an empty one, a symbolic link and the inbox keep their own card. |
| Tools jar | `mizoine-tools-<version>.jar`, made beside the server's jar from the same sources, without Spring Boot: `hash-password` and `migrate-0.1` (f29 D9, D10). |
| Migration | `migrate-0.1`: a repository of the old Mizoine (0.1) turned into plain folders and files; a dry run with a report unless `--apply` is given (f29). |
| Thumbnail job | Making the missing thumbnails of a file or folder in the background, one job at a time for the server; "Update previews" starts one (D133). |
