# f07 — Uploads and editable files (planned 2026-11-26)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f07 step N", "f07 D…".*

*Requested 2026-11-26:*
- MCP and the HTTP API upload pictures, documents and other files of any kind.
- The browser UI uploads files to the current folder.
- *Added 2026-11-26:* the browser UI renames and deletes files; uploading works from the phone; agents use MCP's standard way for binary content.
- Every text file can be edited in the browser (XML, HTML, SVG, Java, sh, bat, YAML, properties, …).
- The folder page has an **Edit** button for such files. It opens the editor, with syntax highlighting where there is a highlighter for the file's type.

**What there is already (checked 2026-11-26):**
- **HTTP:** `PUT /{repository}/{path}` already stores any bytes (step 30): streamed, atomic, up to `mizoine.max-file-size` (100 MB), whatever the `Content-Type`. Uploading over the API works; it is only not described as such.
- **MCP:** `write_file` takes text only (a JSON string); `read_file` gives text only.
- **Editor:** it opens whatever `?file=` names and never checks that it is text. **A picture opened in the editor and saved is destroyed** (decoded as UTF-8, written back with replacement characters).
- **Folder page:** no Edit anywhere. Only the rendered Markdown page has one. A click on a text file's name downloads it (D10: HTML, SVG, XML, JavaScript, unknown types such as `.java`, `.sh`) or shows it as plain text.
- **Highlighting:** Markdown, JSON, YAML, HTML, CSS, JavaScript/TypeScript, XML/SVG, Java, properties and shell (step 39). The installed `@codemirror/legacy-modes` also has PowerShell, Python, TOML, SQL, Dockerfile, diff, C/C++/C#/Kotlin/Scala (`clike`), Groovy, Go, Rust, Ruby, Perl, Lua, nginx and LaTeX. **No mode for Windows batch** (`.bat`, `.cmd`).

**Principles kept (BACKLOG):** plain files, nothing besides them; one way to write (`PUT` on the file's URL) for curl, the editor, the upload and the MCP tools; the same access, names and size rules for every way in.

### 66. The editor never creates a file (security)  ☑
*Requested 2026-11-26 (D76):* the editor must not be able to create a file that does not exist; creating a file is a separate, explicit action (step 71).
- **Why:** checked 2026-11-26, today the editor opens a missing file empty ("New file: not saved yet") and its Save creates it (`PUT` with `If-None-Match: *`; pinned by `editor.test.mjs`, "missing file opens empty, as new" and "a new file is created only if it still does not exist"). So a link from anywhere, e.g. `/ui/editor.html?file=/notes/projects/run.sh`, opens a logged-in user's editor at a path someone else chose, and one Save puts a file there.
- **Change:**
  - a missing file (404) shows "This file does not exist", with a link to its folder, and no Save; the text field stays read-only;
  - the editor has no request that creates: every Save is a `PUT` with `If-Match` of the version it loaded. The code path with `If-None-Match: *` is removed;
  - the page's texts and the "new file" state are removed.
- **Red first:**
  1. JavaScript (fake `fetch`): a 404 on load → "does not exist", Save disabled, and `save()` sends no request at all; the two tests above are replaced by these.
  2. JavaScript: no request the editor sends has `If-None-Match` (checked over all tests' requests).
  3. **End to end** (`EditorEndToEndTest`, the real `editor.js` in Node against the real server, logged in with a browser's session and CSRF header):
     - open the editor on a path that does not exist and try to save → no `PUT` is sent, **the file does not exist on disk afterwards**;
     - open an existing file, delete it on the server, then Save → 412 and **the file is not created again** (an `If-Match` on a missing file never creates; checked against `RepositoryWriter`, with a Java test if it is not already pinned).
  4. Java: a `PUT` with `If-Match` on a missing path → 412, nothing written.
- Docs: steps 37 and 39 get a note "changed in step 66"; README (editor section) says how files are created.
- *Done 2026-11-26 (ub-mode):*
  - **Reproduced end to end first** (red, against the real server with a browser's session): a link to a missing `run.sh` created it on Save (`load new`, `save-1 saved`), and a file deleted by another client while open was created again on the next Save after Reload (`reload new`, `save-2 saved`).
  - **A second way to the same hole, found while designing the fix:** after a load that failed (401, server error, no answer), the session had no file either, and Save sent `If-None-Match: *`. Logging in and pressing Save, as the page told the user to, would have created a missing file.
  - **The cause, removed:** `FileSession` treated "nothing loaded" as "a new file". Now "nothing loaded" means nothing to save: `save()` returns `not-loaded` without a request, `isChanged` is false, and every `PUT` carries the `If-Match` of the loaded version. The `If-None-Match: *` path is gone.
  - **The page:** a missing file says "This file does not exist. The editor does not create files.", the text field is hidden, Save stays disabled. Not logged in while loading → Reload is offered as well (before, the page said only "press Save again").
  - **Tests:**
    - JavaScript: missing → `missing`, and Save sends nothing; the same after a load with 401, 500 or no answer; a file deleted elsewhere gives `conflict` on Save, then `missing`, then nothing; an `after` check over every request of the file: none has `If-None-Match`. The two tests that pinned creating are removed.
    - End to end (`EditorEndToEndTest`, `editor-flow.mjs` with scenarios `edit`, `missing`, `deleted`, counting the `PUT`s): `aLinkToAMissingFileCreatesNothing` (no `PUT`, no file on disk), `aFileDeletedWhileOpenIsNotCreatedAgain` (one `PUT`, 412, no file on disk).
    - Java, already pinned: `RepositoryWriterTest.ifMatchOnAMissingFileFails` (an `If-Match` on a missing file never creates).
  - **Tools:**
    - crapper (complexity only: JaCoCo does not cover JavaScript): highest CC 6 (`parseFileParam`).
    - dryer over `ui/` and `src/test/js/`: nothing.
    - mutator on `editor.js` with `node --test src/test/js/`: first 24 of 27 killed; the 3 survivors were in `languageFor` (step 39), two killed with the names `a.md` and `.md`; left, equivalent: `?? → ||` (no language name is empty). `page.js` has no unit tests by design (step 37: no decisions, only shows them).
  - Until step 71 there is no way to create a file in the browser; the API (`PUT`) and MCP (`write_file`) still create files.

### 67. Uploads over HTTP: pinned and described  ☑
- Tests pin what step 30 gives for binary content:
  - all 256 byte values round-trip exactly;
  - a picture (PNG bytes) is stored as sent and downloaded with `image/png`;
  - the request's `Content-Type` changes nothing (`image/png`, `multipart/form-data`, none);
  - over the limit → 413; a new file with `If-None-Match: *` over an existing one → 412.
- OpenAPI and README: the `PUT` creates or replaces "any file, text or binary"; a curl example for a picture (`curl -T photo.jpg …`).
- No production change is expected. If a test turns red, that is a bug found, fixed test-first.
- *Done 2026-11-26 (ub-mode):* nothing to fix: step 30 already stores any bytes. Pinned by `FileWriteTest.binaryContentIsStoredAndReadExactly` (512 bytes, every value twice) and `aPictureIsServedByItsNamesType` (PNG with `image/png`, `multipart/form-data` or no `Content-Type`: stored as sent, served as `image/png`). 413 and `If-None-Match: *` were pinned since step 30. The `PUT` description (OpenAPI) and README say "any file, text or binary".

### 68. Text or not: one rule  ☑
- **By name only (D73, decided):** a file is editable when its name is a known text format; all others are not, and are never read to decide.
- **One list, in one place:** `ui/editor/text-formats.json`, file extension or whole name (`Makefile`, `Dockerfile`) → editor language (`text` for plain text without highlighting). The server reads it from the classpath for the listing; the editor imports it for its language and for what it opens. Adding a format is one line there.
- The folder listing (JSON and page) gains:
  - `editable`: the visible files with a known text format;
  - `writable`: whether the user may write in this folder (D74).
  - Both are new fields; `files` stays as it is.
- Plain unit tests for the rule:
  - known extensions, in any case (`Plan.MD`), and known whole names (`Makefile`);
  - unknown or missing extensions are not editable (`photo.png`, `data.bin`, `LICENSE` unless listed);
  - the last extension counts (`archive.tar.gz` is not, `config.yaml.example` only if `example` is listed);
  - no file is read: the rule is a function of the name.
- Permission tests: `writable` false above a grant (D4) and for read-only places.
- *Done 2026-11-26 (ub-mode):*
  - `ui/editor/text-formats.json`: `maxBytes` (2 MB, D21), `extensions` and whole `names` → highlighting (`text` for none). Read by `files.TextFormats` (Java, from the classpath, once: `TextFormats.STANDARD`) and by the editor (fetched from `/ui/editor/text-formats.json`, public). `TextFile.MAX_BYTES` comes from it too: one number for both.
  - The rule: a whole name first (`Makefile`), else the last extension in any case; a name starting with its only dot (`.md`) has none. Unit tests: 66 names.
  - Listing: `editable` (files of a text format) and `writable` (`RepositoryAccess.canWriteIn`); `files` unchanged; also in MCP `list_folder`. The listing test was written first but not run red on its own before the code (the fields could not have matched).

### 69. The editor: only text formats  ☑
- **The editor opens only known text formats** (red first, JavaScript tests with a fake `fetch`):
  - a name not in `text-formats.json` makes no request: "not a text format: download it", with a link;
  - **a guard, not a second rule:** a file with a text name that does not hold text (not strict UTF-8 by `TextDecoder` with `fatal`, a NUL, over 2 MB) is shown as "cannot be edited" without Save, so a misnamed picture is never destroyed;
  - a Java test checks that the listing and the editor read the same list (both from `text-formats.json`).
- **The formats and their highlighting** (in `text-formats.json`, D75, decided: simple):
  - **highlighted**, with the highlighters the editor already has (step 39), no new ones and no rebuild of the bundle:
    - `md`, `json`, `yaml`/`yml`, `html`/`htm`, `css`, `js`/`mjs`/`ts`, `xml`, `svg`, `java`, `properties`, `sh`;
    - the same highlighters for close relatives: `xsd`, `xsl`, `xslt`, `xhtml` → XML; `cjs` → JavaScript; `bash` → shell;
  - **plain text** (editable, not highlighted): `txt`, `csv`, `tsv`, `log`, `adoc`, `rst`, `bat`, `cmd`, `ps1`, `py`, `toml`, `ini`, `cfg`, `conf`, `sql`, `c`, `h`, `cpp`, `cs`, `kt`, `gradle`, `go`, `rs`, `rb`, `tex`; by whole name `Dockerfile`, `Makefile`.
- The editor still works for a file without a mode: plain text.
- *Done 2026-11-26 (ub-mode):*
  - `textFormat(formats, name)` replaces `languageFor`; the page fetches the list and refuses a name not on it before any request ("Not a text format … Open it from its folder").
  - The guard: `FileSession` reads bytes (`arrayBuffer`) and decodes them strictly (`TextDecoder` `fatal`); not UTF-8, a NUL or more than `maxBytes` → `not-text`, nothing loaded, so no Save. A byte order mark is now kept (`ignoreBOM`): before, `response.text()` dropped it, so a save removed it.
  - No new highlighters, no rebuild of the bundle (D75); only comments in `tools/codemirror/entry.js` changed (esbuild drops them).

### 70. `.tags` as a visible text file  ☑
*Requested 2026-11-26:* `.tags` is text and must be editable in the browser like any text file. D81 (decided, the user's proposal): one exception where hidden names are decided.
- **The one exception, in `FolderNames`:** `.tags` (`TagsFile.NAME`, exactly, in this case) is not a hidden name. Everything that asks "hidden?" then treats it as a plain name: listing, reading, writing, deleting, moving, the editor, MCP `list_folder`/`read_file`/`write_file`. No other place gets its own rule. All other names starting with `.` stay hidden (D3).
- **What stays special about it** (each one line where it already is):
  - **Only as a file:** a folder may not be named `.tags` (creating or moving to one → refused as a hidden name would be), so it cannot block a folder's tags. A `.tags` folder made by hand stays as it is: its parent shows no tags (as now, "cannot be read").
  - **The index** keeps `.tags` out as a file of its own: its words are already the folder's tags (`IndexDocuments.visitFile`, one condition). A write of `.tags` through any API refreshes the folder's entry, as now.
  - **Viewing as is:** `*.tags` is served as `text/plain`, inline (`FileDownload`'s own types), and later also fits the sidecar files of D72 (`plan.md.tags`).
  - **Editing:** `.tags` is in the list of text formats (step 68), as plain text; the folder page gets its Edit link with the other files (step 71).
  - **Checked or not:** `?tags` and MCP `set_tags` stay the checked way (each tag checked, 400 with the reason). An edit of the file itself is an edit by hand: the file is stored as written, words that are no tags are skipped and logged when read (D65), as for an edit outside Mizoine. Deleting `.tags` removes the folder's tags; a folder that holds only `.tags` still counts as empty (D70).
  - The narrow writer methods `writeTags`/`deleteTags` stay for `?tags`: they refuse a `.tags` that is a link, where a normal file write writes through a link to a visible file (step 30).
- **Access:** as for any file in that folder (D68 unchanged): read in a granted folder, write where the user may write; above a grant (D4) no files are shown, so no `.tags` either; the root's `.tags` needs `/`.
- **Tests, red first:**
  - `FolderNames`: `.tags` is not hidden; `.Tags`, `.tags2`, `.tagsx`, `.git`, `.env` stay hidden.
  - Listing (JSON, page, MCP): `.tags` is among the files where there is one; not above a grant.
  - `GET …/.tags` → 200, `text/plain`, inline, with ETag; `PUT …/.tags` writes it, `If-Match` honoured, and `GET …/?tags` shows the new tags at once; search finds the folder by them at once (`RepositoryChange`).
  - A word that is no tag, written into the file → stored as written, `?tags` leaves it out.
  - `PUT …/.tags/` (a folder) and a move to `…/.tags/` → refused.
  - The index has no entry for the `.tags` file itself.
  - The tests that pinned `.tags` as hidden (`TagsSearchPageTest.withoutAnIndexOrAGrant`: `GET …/.tags` → 404, and the like) change with it: each one named in the step notes.
- Docs: README "Tags" (the file can be edited like any text file; `?tags` checks), the glossary entry "Hidden name", D3.
- *Done 2026-11-26 (ub-mode):*
  - `FolderNames.isHidden`: exactly `.tags` is not hidden; `isPlainFolder`: a folder may not be named `.tags` (the writer's `folderParentOf`, for creating and moving folders; HTTP 404, MCP "Not found").
  - Index: `visitFile` skips `.tags` (its words are the folder's tags); a write or delete of the file refreshes the folder at once, as before (`RepositoryIndex.apply` already took paths ending with `.tags`).
  - `FileDownload`: `*.tags` is `text/plain`, inline. `text-formats.json`: `.tags` as plain text.
  - Tests that pinned `.tags` as hidden and changed with D81: `FolderTagsTest.notVisibleFilesAndTheTagsFileItself` (now `notVisibleFoldersAndFiles`: the file is 200), `TagsSearchPageTest.withoutAnIndexOrAGrant` (the file is 200). New: `FolderNamesTest.theTagsFileIsNotHidden` (and `.Tags`, `.tags2`, `.env`, … stay hidden), `FolderTagsWriteTest` (edited like any text file, `If-Match`, delete; not above a grant; no folder of that name), `TagsSearchPageTest.aTagsFileWrittenAsAFileIsFoundAtOnce` (found at once, no hit of its own, delete takes effect at once), `FileDownloadTest` (type), `McpToolsTest` (no folder `.tags`).
  - `writeTags`/`deleteTags` stay for `?tags` (they refuse a link).

### 71. Edit on the folder page  ☑
- Each file in `editable` gets an **Edit** link next to its name, to `/ui/editor.html?file=…`. The same URL as the Markdown page's Edit, built in one place (`RepositoryController.EDITOR`).
- A click on the name stays as it is: rendered Markdown, inline or download (D10).
- Only where `writable` (D74): a file that is not editable, or in a place the user may not write, gets no editor link. Viewing is opening the file itself, as is (the click on its name).
- **New file, an explicit action (D76):** in a writable folder, a field for the name and a **Create** button.
  - It sends one `PUT` of the new file's URL with an empty body and `If-None-Match: *` (an existing name → "exists already", nothing changed); then it opens the editor on the file, which now exists.
  - Only names of a known text format (D73); others are refused before any request, with the reason. Hidden names, `%`, `/` as for uploads.
  - The CSRF token is required, as for every browser write (D27); it is on Mizoine's own page, so no link from elsewhere can create a file.
  - Tests: a file is created only by Create; an existing name is not overwritten; a name of an unknown format and a hidden name are refused; no Create above a grant.
- Tests: the page has Edit for text files only, with the right encoded URL (non-ASCII and spaces in names); none for pictures; none above a grant.
- *Done 2026-11-26 (ub-mode):*
  - The page: `Link` has `edit` (the editor's URL, built once in `RepositoryController.editor`, also for the document page's Edit) for editable files where `writable`. The document page needs no check: every readable file lies inside a grant, and every grant may write.
  - New file: a form `#new-file` with `data-folder`, hidden until the script shows it; `ui/folder/folder.js` (`checkNewFileName`: NFC, the server's name rules, a known text format; `FolderActions.createFile`: one `PUT` with `If-None-Match: *` and an empty body), then the editor opens on the file. `ui/folder/page.js` only shows.
  - `editor.js` now exports `send` (the one request wrapper: no answer → status 0) and `SCRIPT`, used by the editor and the folder page.

### 72. Upload in the browser  ☑
Replaces the upload part of step 36.
- **As simple as possible, and from the phone (D77):** on the folder page, where `writable`, one **Upload** button: a plain `<input type="file" multiple>`. On the phone it offers the camera, the gallery and files by itself. No drag and drop, no progress bar.
- Each file is a `PUT` of its URL in this folder with `fetch`, the same request as curl, one after the other:
  - `If-None-Match: *`: nothing is overwritten silently; a name that exists → "Replace?"; yes → `PUT` with the `If-Match` of the current version;
  - the CSRF header from the cookie (D27);
  - a line per file: "uploading", "done", or the error; when all are done, the listing reloads.
- **Names (D78):** normalised to NFC, then checked before any request, with the reason shown: hidden (`.…`), `%`, `/`, empty. The server checks them again anyway.
- Errors per file: 413 (too large, with the limit), 409 (folder gone), 404 (no access), 0 (no answer); the other files go on.
- Plain JavaScript modules, no library (D79): `ui/folder/folder.js` holds the decisions (names, requests, answers) and is tested in Node with a fake `fetch`; `ui/folder/page.js` only connects it to the page. The folder page keeps working without JavaScript (links only).
- Java: the folder page loads its module under the strict CSP; the cookie token works for the page's `PUT`.
- Checked in a real browser, and on the phone: a camera picture into a folder.
- *Done 2026-11-26 (ub-mode):*
  - `#upload` with `<input type="file" multiple>`; `uploadOne`: name checked (NFC), `PUT` with `If-None-Match: *`; "exists" → `confirm` → `PUT` without a condition (simplified from the plan: the user has just said yes; an `If-Match` from a request right before would protect almost nothing). A line per file; the listing reloads after a change (`reloads`).
- *Fixed 2026-12-24 (found in a review of the folder page's script, checked in Chrome):* the listing also reloaded when
  only some of the files went in, so the reasons of the others were lost. Now it reloads at once only when all went in;
  else the lines stay, with "Show the folder", as for dropped files (f16). `uploadsEnd` in `folder.js` decides it for
  both.

### 73. Rename and delete in the browser  ☑
*Requested 2026-11-26 (with D78).* Takes the delete of step 36 here.
- On the folder page, where `writable`, each file gets **Rename** and **Delete** (in the same module as step 72).
- **Rename:** asks for the new name (NFC, the same name checks as step 72); a move in the same folder with the existing API (step 41: `POST` with `Destination`, `If-Match` of the version shown). An existing name is never overwritten (412, D30): "exists already".
- **Delete:** asks first ("Delete plan.md?"); `DELETE` with `If-Match` (step 32). Changed since the page was shown → 412: "changed meanwhile, reload".
- After either, the listing reloads.
- Tests, JavaScript with a fake `fetch`: the requests and their headers; a refused name makes no request; 412 and 404 answers are shown. Java: no Rename or Delete above a grant or in a read-only place (`writable`).
- Folders: renaming and deleting empty folders use the same requests; they stay in step 36 unless wanted here.
- *Done 2026-11-26 (ub-mode):*
  - `li[data-file]` where `writable`; `page.js` adds Rename (`prompt`, `renameTo`: cancelled or the same name after NFC → nothing; else checked) and Delete (`confirm`). Requests: `POST` with `Destination` (never overwrites, D30: 412 → "exists") and `DELETE`, both without `If-Match` (simplified, as for replace).
  - End to end (`FolderEndToEndTest`, `e2e/folder-flow.mjs`, the browser's session from the shared `e2e/browser.mjs`, which the editor flow uses too): the folder page gives the CSRF cookie; New file, again (exists), upload, again (exists), replace, rename, rename onto an existing name (exists), delete; on disk only the replaced picture remains.

### 74. Binary files for agents (MCP)  ☑
In the standard MCP way (D80):
- **Reading:** `read_file` returns what MCP defines for content of a tool result:
  - text: `text` content, as now;
  - pictures: `image` content, base64 `data` with its `mimeType`, so that the model can look at them;
  - any other file: an embedded `resource` with a base64 `blob`, its `uri` (the file's URL) and `mimeType`;
  - the structured result keeps the version (`if_match`) and the size, as now.
- **Writing:** a new tool `upload_file(repository, path, content, mime_type?, if_match?)`. MCP has no binary type for a tool's input, so `content` is a base64 string, declared in the input schema as `"contentEncoding": "base64"` (JSON Schema).
  - The same rules as `write_file`: folder must exist, `if_match`, review note.
  - At most 10 MB decoded, for reading and writing (D80); more → an error with the limit, and the HTTP URL to use instead. Checked where it comes in (valid base64, size), before anything is written.
  - The description says when to use it ("pictures, PDFs, office documents; for text use write_file").
- `write_file` stays text only; its description points to `upload_file`.
- Tests: bytes round-trip exactly (upload, then HTTP `GET`, then `read_file`); a PNG comes back as `image` content, a PDF as a `blob` resource; invalid base64 and too large are refused, nothing written; only in the agent's folders; `McpEndpointTest` tool list.
- README: the MCP tool list.
- *Done 2026-11-26 (ub-mode):*
  - `RepositoryFiles.readContent` (sealed `FileContent`: `Text`, `Bytes` with the type from the name as for a download, `TooLarge`) replaces `readText`; `FileText` and `NotTextException` are gone.
  - `read_file`: text as before; otherwise a first text line (name, type, size, version) and `image` content for `image/*`, else an embedded resource with a base64 `blob`, `uri` the file's URL path; structured: `mimeType`, `size`, `version`. More than 10 MB → an error with the HTTP URL.
  - `upload_file(repository, path, content, if_match?)`: `content` declared `contentEncoding: base64`; its length is checked before decoding, then strict base64, then the size; the write answers are shared with `write_file` (`written`). No `mime_type` argument (simplified from the plan: the type always comes from the name).
  - SDK builders (`ImageContent.builder`, `BlobResourceContents.builder`), the constructors are deprecated (`-Werror`).
  - `McpEndpointTest.theLargestUploadGoesThroughTheEndpointAndBack`: 10 MB through the real endpoint and back (about 13 MB of JSON): the endpoint sets no lower limit.

- *Tools for steps 67–74:*
  - crapper: all below 10. `RepositoryWriter.createFolder` and `move` were at 10 with the `.tags` folder check: moved into `folderParentOf`, the lookup both already did. JavaScript (no coverage tool): the folder page's dialogs made decisions (`renameAndDelete` CC 8, `upload` CC 7): moved into `folder.js` (`renameTo`, `uploadOne`, `reloads`, tested); `page.js` only shows them (highest CC 5), as the editor's page (step 37).
  - dryer: nothing new (the `GitController` pairs, step 48; `Tag`/`Tags` `equals`/`hashCode`, step 65).
  - mutator: no survivors in any group (`folder.js` 17, `editor.js` 30, `TextFormats`/`TextFile` 8, `FolderNames`/`RepositoryWriter` 64, `McpTools` 107, `RepositoryFiles` 17, `RepositoryController`/`FileDownload` 21, `IndexDocuments` 19). "Uncovered": annotation texts, and `McpTools`' create-only and delete-version cases MCP never sends (step 59); the one newly reachable case, `create_folder` "Not found" for a folder named `.tags`, got a test.

- *Review with the tools (2026-11-26, after the commit):*
  - **Fixed:** `read_file` gave every `image/*` as MCP image content. Clients take only the types models read (Claude: PNG, JPEG, GIF, WebP); a BMP, TIFF or icon there can make the client refuse the whole answer. Now only those four are images, every other picture a base64 resource like any file (`McpToolsTest.onlyCommonPictureTypesAreImages`, red first at `a.bmp`). Tool description and README say which.
  - crapper all below 10; dryer nothing new; mutator on `McpTools` 107 of 108 killed, the survivor is the known equivalent of step 59 (`create_folder`'s create-only `false`).
  - **Found in use (2026-11-26):** an agent in a chat app cannot upload a photo through `upload_file`: it would have to write the photo's base64 itself, millions of characters, and the chat app does not give it the bytes of an attached photo anyway. Planned: upload links (steps 75–78).

## Decisions

### Uploads and editable files (steps 66–74) — decided 2026-11-26
- **D73 — what counts as a text file for the editor:** **Decided 2026-11-26 (simplified on request):** by name only. Only known text formats are editable: a list of extensions and whole names (`Makefile`), in one file that the server and the editor share (step 68); all other files are not, and no file is read to decide. A text file with an unknown name is downloaded; adding its format is one line in the list. The editor's check on load (step 69) only guards against a misnamed file being destroyed. Not chosen: by name, else by the first 8 KB of content (finds unknown text files, but reads files for a listing and is a second rule).
- **D74 — what the listing says, and read-only places:** **Decided 2026-11-26:** new fields `editable` (file names) and `writable` (this folder); `files` unchanged, so API clients keep working. An editor link only for editable files where the user may write; no link otherwise. Viewing needs no editor: the file opens as is from its name. Not chosen: a **View** link to the editor without Save.
- **D75 — highlighting:** **Decided 2026-11-26 (simplified on request):** the editor's highlighters of step 39 for a limited list of types, also for their close relatives (`xsd`, `xslt` as XML, `bash` as shell, …); every other text format is edited as plain text. No new highlighters, no own mode for `.bat`, no rebuild of the bundle. Not chosen: more CodeMirror modes (legacy modes for Python, SQL, PowerShell, …), an own mode for `.bat`.
- **D76 — creating files:** **Decided 2026-11-26 (on request, a security fix):** the editor never creates a file: a missing file is shown as missing, without Save, and every save needs the loaded version (`If-Match`), so a link from elsewhere cannot make a user create a file at a chosen path (step 66, tested end to end). A new file is created only by an explicit **New file** action on the folder page (name + Create, step 71), then edited. Not chosen: the editor creating a missing file on Save (step 37's behaviour until now).
- **D77 — how the browser uploads:** **Decided 2026-11-26:** the simplest that works from the phone: one file picker (`<input type="file" multiple>`, which offers the camera and the gallery there), one `PUT` per file on its URL with `fetch`, never overwriting without asking ("Replace?"). No drag and drop, no progress bar. Not chosen: a `multipart/form-data` `POST` endpoint (a second way to write; `POST` on a URL is already the move, D29).
- **D78 — file names from the browser:** **Decided 2026-11-26:** normalised to NFC before an upload or a rename; macOS may give decomposed names (`u` + `¨`), which on Linux would be another name than the same word typed. The server stores names as given, as now. **Also requested:** rename and delete files in the browser (step 73), with the existing move and delete requests.
- **D79 — UI library (was D26):** **Decided 2026-11-26 as proposed:** none. Plain JavaScript modules, as the editor (step 37 showed that a page needs no library). This closes D26. Preact + htm stays the choice if a page ever needs components with state.
- **D80 — binary files for agents:** **Decided 2026-11-26: the standard MCP way** (step 74). Reading: `read_file` returns MCP's own content types: `image` (base64 with `mimeType`) for pictures, an embedded resource with a base64 `blob` for other files. Writing: a tool `upload_file` with base64 `content`, declared `contentEncoding: base64` in its input schema; MCP has no binary input type, so base64 in the arguments is what MCP servers do. At most 10 MB decoded either way (base64 adds a third; chat apps limit a tool call's size anyway; HTTP stays 100 MB). Not chosen: an `encoding` parameter on `write_file` (one tool doing two things); Mizoine downloading a URL the agent names (it would reach addresses on the server's own network for whoever controls the agent); MCP resources (`resources/read`) for files (fewer clients support them than tools).
  - Not chosen: an `encoding` parameter on `write_file` (one tool doing two things is easier to get wrong); Mizoine downloading a URL the agent names (Mizoine would reach addresses on the server's own network for whoever controls the agent).

- **D81 — `.tags` visible and editable:** **Decided 2026-11-26 (proposed by the user, with these details):** `FolderNames` treats exactly `.tags` as not hidden, the one exception; so it is listed, read, written, edited and moved like any text file. It stays special only where it already is: not as a folder name; not a file of its own in the search index (its words are the folder's tags); served as `text/plain`; `?tags`/`set_tags` remain the checked way, an edit of the file counts as an edit by hand (D65). Not chosen: a separate "show hidden files" switch (shows `.git`, `.env`, …: D3); an editor page of its own for tags (a second editor).
