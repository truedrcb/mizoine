# f14 — Thumbnails of pictures and documents (planned 2026-12-02)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f14 step N", "f14 D…".*

*Requested 2026-12-02:* plan image and document thumbnails. The concept was decided in [BACKLOG.md](../../BACKLOG.md) §4
("Previews", "Thumbnails", 2026-11-27): made on the server ahead of time and kept on disk outside the repositories
as a cache; made by an action you start, in the background; one kind of thumbnail, the image of one page of one
file; the HTTP API has the operations, MCP none; access as for the file. Its open points are the decisions
D132–D141 below, decided 2026-12-02 as proposed.

**What a user sees (the goal):**
- A folder page shows its **pictures as thumbnails** and each **PDF as the line of its pages**, wrapping, so a
  document is seen at a glance; a subfolder of only pictures (the scanned pages of a letter) is shown the same way,
  as one document. Every thumbnail opens its file (a PDF at its page).
- All thumbnails of a line have **the same height**; the width follows each page (portrait and landscape side by
  side), never stretched.
- Where thumbnails are missing or out of date the preview says so; **Update previews** in the folder's toolbar
  makes them in the background, with progress, and the previews appear when ready.
- Pictures and PDFs leave the list of "other files"; that list keeps everything else.

**Scope now:** pictures that Java reads itself (JPEG, PNG, GIF, BMP, TIFF) and PDF. Not now: WebP and HEIC (no
reader in Java; they keep their icon), office documents (a converter such as LibreOffice, later, BACKLOG),
cleanup of thumbnails of files that are gone (nice to have, step 106).

### 99. One thumbnail of a picture  ☑
- A pure thumbnail maker, without Spring or files: picture bytes in, a JPEG of the set height (D134) out, with
  the page's width and height. The ratio kept, never enlarged (a small picture stays small).
- **Phone photos upright (D136):** the EXIF orientation of a JPEG is applied (a phone stores a photo sideways
  with a note to turn it; Java's reader ignores that note).
- **Limits against bombs (D138):** a picture larger than its limit in pixels is read subsampled (never fully in
  memory) or refused; a broken file is refused with a reason, never a crash of the job.
- Tests: pictures made in the test (each orientation, portrait, landscape, tiny, huge in pixels, broken bytes).
- *Done 2026-12-02:* `thumbnails.ThumbnailMaker` (a record of the limits, `STANDARD` = 320 px, 50 megapixels,
  50 pages, 30 s), `Thumbnail`, `ThumbnailException` (the reason in words), `ExifOrientation` (D136: reads only tag
  0x0112 from the JPEG's APP1, both byte orders; 2–8 as turns and mirrors). A picture larger than the limit is read
  with subsampling `ceil(sqrt(pixels / limit))`, never whole. Kinds by extension: jpg, jpeg, png, gif, bmp, tif,
  tiff. Tests: `PictureThumbnailTest` (`TestPictures` makes the pictures). Untested branches: the `IOException` of
  reading a JPEG's first bytes and of encoding into memory (neither happens without a broken disk or JDK).

### 100. The cache  ☑
- One folder for all thumbnails, `mizoine.thumbnails.dir` (default `thumbnails`), set like the search index and
  **never inside a repository** (checked at start, as `mizoine.search.index-dir`). Deleting it is always safe.
- Laid out by repository and the file's path (D137), each file with its pages and a small description:
  the source's size and last change, and each page's width and height.
- **States of a file's thumbnails:** missing, ready, **out of date** (the file's size or last change differ from
  what was recorded: found by comparing, without reading the file), failed (with the reason).
- Tests with `@TempDir`: written, read, out of date after a change, a path that leaves the cache refused.
- *Done 2026-12-02:* `ThumbnailCache`, `mizoine.thumbnails.dir` (`MizoineProperties.Thumbnails`). Changes from the
  plan: the cache's own files are named `.1.jpg`, …, `.pages.json` (D137 said `1.jpg`, `pages.json`): names with a
  dot never appear in a repository (D3), so a file's cache folder never clashes with a folder's of the same name.
  The version recorded is the file's ETag (size and last change, `FileVersion`). "Never inside a repository" is
  checked per file, not at start: a file of a repository that holds the thumbnails folder gets none, failed with
  the reason "the thumbnails folder lies inside this repository: none are made" (`ThumbnailLimitsTest`); the
  search index's own rule is unchanged. The description is written beside and moved in place (a reader never sees
  half of it). States: missing, ready, out of date, failed (`out-of-date` in JSON, `ApiCode`, now public). Tests:
  `ThumbnailCacheTest`.

### 101. Pages of a PDF  ☑
- Apache PDFBox (D135) draws each page at the set height. At most the first 50 pages (D138); the preview says
  "first 50 of 312 pages".
- An encrypted or broken PDF: failed, with the reason; the other files of the job go on.
- Tests: PDFs made in the test with PDFBox (one page, portrait and landscape mixed, more pages than the limit,
  broken bytes).
- *Done 2026-12-02:* PDFBox 3.0.8 (`pdfbox.version`), its memory on temporary files. Each page is drawn at the set
  height; a turned page (`/Rotate`) drawn turned; a width PDFBox rounds down is drawn again to the rounded width.
  Reasons: "the PDF is protected by a password", "the PDF is broken or of a kind this server cannot read", "a page
  took too long to draw" (the drawing given up after 30 s keeps running in its virtual thread until it ends: Java
  cannot stop it). Tests: `DocumentThumbnailTest`. Untested branch: an interrupted wait for a page (only on
  shutdown).

### 102. The API: making and showing thumbnails  ☑
- The addresses of BACKLOG §4 (D139), each in the API description:
  - `GET /{repo}/.thumbnails/{file}`: the file's state and pages (address, width, height of each);
  - `GET /{repo}/.thumbnails/{folder}/`: all previews of that folder's page in one answer;
  - `GET /{repo}/.thumbnail/{page}/{file}`: the image (`image/jpeg`; 404 when not made); cached by the browser
    with an `ETag` from the source's size and last change;
  - `POST /{repo}/.thumbnails/{file or folder/}`: start making them in the background, 202 with the job's address;
  - `GET /{repo}/.thumbnail-jobs/{id}`: the job's state, done of total, the files that failed.
- **Who may start a job:** whoever may read the file (D132). Access checked on every request, anything else 404
  (D2). The job runs with the access of the user who started it, checked again for each file.
- **One job at a time** for the whole server, the others queued (D133); jobs in memory (a restart ends them; the
  thumbnails made stay). A folder job covers what its page shows: its own pictures and PDFs, and its picture
  subfolders, nothing deeper (since f30: nothing deeper than what the page shows, which may be a path).
- Tests: `@WebMvcTest`/`@SpringBootTest` for access (other user, no grant, `.git`, a path outside: 404), the
  states, a job from start to done.
- *Done 2026-12-02:* `Thumbnails` (the service: access, kinds, picture folders, making one file), `ThumbnailJobs`
  (one worker thread for the server, the jobs in memory, the last 100 kept; a job is seen only by its starter),
  `ThumbnailsController`, `ThumbnailsConfig`. Answers: JSON with the explicit content type (the server's default is
  HTML without `Accept`); the image with `ETag` and `Cache-Control: no-cache, private`, 304 on `If-None-Match`;
  `POST` 202 with `Location`. Job states `queued`, `running`, `done` (failed files are listed in a done job, not a
  state of their own). Readers: there are no read-only grants, so "whoever may read" is tested with a user above a
  grant (404 there, as for every file). Tests: `ThumbnailsApiTest`, `ThumbnailLimitsTest` (file size limit),
  `OpenApiDocumentationTest`. Untested branch: a job's unexpected `RuntimeException` (logged, the next job runs).

### 103. The folder page shows them  ☑
- Pictures, PDFs and picture subfolders (D140) as previews after the notes and subfolders: a card with the name,
  size and date, and a line of page thumbnails (`<img>` with `width` and `height` from the description, so nothing
  jumps while they load; `loading="lazy"`; `alt` the file's name and page).
- Missing or out of date: the preview says so in words, with the icon of its kind meanwhile.
- **Update previews** in the toolbar where there is something to make: starts the folder's job, shows progress in
  the notice ("Previews: 3 of 12"), and fills the previews in when done, without reloading the page.
- Without JavaScript: thumbnails that exist still show (server-rendered `<img>`), the button does not.
- The gallery gets a line of thumbnails. Tests: page markup in Java; the progress and states as pure functions
  in `folder.js` (Node).
- *Done 2026-12-02:* `PreviewsInterceptor` adds `previews` (`FolderPreviews`) to the folder page from outside, as the
  frame's parts are added: the folder page knows nothing of thumbnails (BACKLOG §3). Cards `li.card.document` in
  `ul.documents`; a PDF's page opens the file at `#page=N`; the words "No preview yet.", "Preview out of date.",
  "No preview: <reason>.", "The first 50 of 312 pages.". The toolbar shows for readers too when there is something
  to make. `folder.js`: `makePreviews` (start, follow every second), `previewsSaid` (the notice's words);
  `ui/folder/previews.js` wires the button. Change from the plan: when the job is done the page **reloads** instead
  of filling in the previews (the server renders them; one way of showing them). Tests: `FolderPreviewsPageTest`,
  `FolderPageTest` (pictures now as documents), `previews.test.mjs`.
- *Faster 2026-12-24 (found in a review of the whole code):* a page with 200 subfolders of 21 files took 2.5 s, its JSON
  0.1 s: to ask "only pictures?" (D140) and "facts missing?" (f28 D4), every subfolder was listed in full, twice. Now
  the first looks no further than the first other file (`RepositoryFiles.filesIfAll`), the second at the tags and
  `meta.yaml` only. In every listing, only a link is resolved to where it leads (`RepositoryPaths.isSafe`), and each
  file once instead of three times. Measured with the jar, the pages the same byte for byte in size: that page 0.55 s,
  a folder of 500 pictures 0.25 s (was 0.57), the start page 0.07 s (was 0.14). `PictureFolderTest` pins the rule of D140,
  links and hidden names included.
  - *Tools (all fixes of 2026-12-24 from this review):* crapper highest 8.2; dryer nothing at 0.8; mutator with the fast
    test classes: nothing left in the new code (`RepositoryFiles.items` is killed by `InboxTest`); what survives is
    older code tested by page tests that run did not include, and known equivalents.

### 104. Previews after Mizoine's own uploads  ☑
- After an upload through Mizoine (browser, upload link, MCP), its thumbnails are made in the background, as the
  search index takes Mizoine's own writes at once (D141). Files changed by hand or by `git pull` still need
  **Update previews**.
- *Done 2026-12-02:* `ThumbnailsConfig.Updates` listens to `RepositoryChange` (as the search index does) and
  queues a job without a user for the written file. Tests: `ThumbnailsAfterUploadTest` (browser upload, upload
  link).

### 105. Live check  ☐
- On the phone and the computer: a folder with photos (upright?), a long PDF, a scanned letter as a picture
  folder, a broken file; Update previews and its progress; a guest without access sees nothing of it.

### 106. Cleanup (nice to have)  ☑
- On the search index page (the repository's technical page): how much space the repository's thumbnails take,
  and **Remove unused**: thumbnails whose file is gone.
- *Done 2026-12-02:* "Thumbnails of 12 files, 1.4 MB. 2 of them for files that are gone." and **Remove unused** on
  the search index page, for users with the whole repository (as reindexing); JSON `GET /{repo}/.thumbnail-cache`
  and `POST /{repo}/.thumbnail-cache/cleanup`. The page exists only with search enabled; the JSON always.
  `FileSizes.words` moved from `RepositoryController` to `files` (used by both). Tests: `ThumbnailCleanupTest`.
- *Tools (99–106, 2026-12-03):* crapper: all below 10 (highest `ExifOrientation.transform` 9.0; `Thumbnails.make`
  and `ThumbnailMaker.page` split). dryer: no duplication in the new code. mutator (thumbnail test classes): 61
  survivors at first; killed with `ExifOrientationTest` (segments, byte orders, cut data), the whole turned picture
  compared pixel by pixel, stripes made an even grey, subsampling seen in the thumbnail's size, the file size limit
  exactly, made only once, the 100 jobs kept (`ThumbnailJobsTest`); code with no effect removed (length checks
  replaced by one bounds catch, the cancel that cannot stop PDFBox, the reader's flags, a height check PDFBox never
  needs). Left: `ThumbnailMaker.scaled` `>=` → `>` (equivalent: when half the width is the target, one more halving
  is the last drawing); `Thumbnails.make`'s log branch for an `IOException` writing the cache (untested); the
  "uncovered" sites in `ThumbnailsController` are its annotations' texts. JS: `folder.js` all killed except
  `checkMove`'s `??` → `||` (older code, equivalent). The tests that upload pictures without a thumbnails folder
  make them in `./thumbnails` (as `./search-index`): git-ignored.
- *Review with the tools (2026-12-03, after commit 3a000ec):*
  - crapper over all production code: all below 10 (highest 9: `ExifOrientation.transform` and five older methods).
  - dryer over all production code found what the run above missed (it looked only at the changed files):
    `ThumbnailCache` turned a cache folder into names as `IndexDocuments` turns an indexed file into names. Both
    ways between a path and its names below a base are now one class, `files.PathSegments` (`below`, `resolve`),
    used by `IndexDocuments`, `ThumbnailCache` and `RepositoryPaths.resolveFolder` (`PathSegmentsTest`). Left: the
    four known pairs (`GitController`, step 48; `Tag`/`Tags`, step 65).
  - By hand:
    - `Thumbnails` had its own `".tags"`: it uses `TagsFile.NAME`, so the picture-folder rule (D140) follows the
      tag file's name.
    - `previewsSaid` in `folder.js` returned an `over` flag that only its tests read (the page stops on the job's
      state in `makePreviews`): removed.
    - README: the space and **Remove unused** are on the search index page, so without search the way is to delete
      `mizoine.thumbnails.dir`. BACKLOG §4: the API as built (states, the folder's answer, job states) noted under
      its table of D139.
  - mutator (`PathSegments`, `Thumbnails`, `ThumbnailCache`, `ThumbnailMaker` with `PathSegmentsTest` and the
    thumbnail test classes): 98 of 101 killed; left the known two of `ThumbnailMaker.scaled` (`>=` → `>`, equivalent)
    and `Thumbnails.make`'s log branch (untested, above). `folder.js`: 109 of 110, the known `checkMove` `??` → `||`.

## Decisions

### Thumbnails (steps 99–106) — decided 2026-12-02
- **D132 — who may make thumbnails:** **Decided 2026-12-02 as proposed:** whoever may read the file: it only fills a cache, and the users are few and known. Costs are bounded by D133 and D138. Alternative: write access (safer against a reader who keeps the server busy, but a guest could never see previews unless someone else made them).
- **D133 — how many jobs at once:** **Decided 2026-12-02 as proposed:** one for the whole server, the rest queued in order; one file at a time inside it. Drawing a PDF takes memory and processor; Mizoine runs on small machines. Alternative: one per repository (faster with several repositories, more memory at once).
- **D134 — size and format:** **Decided 2026-12-02 as proposed:** JPEG (built into Java), 320 px high, quality 0.8: shown 10em high (160 px), sharp on high-density screens. Alternatives: PNG (sharper for text, much larger for photos); WebP (smaller, but needs a native library).
- **D135 — the PDF library:** **Decided 2026-12-02 as proposed:** Apache PDFBox 3 (Apache license, pure Java, the usual choice; about 3 MB), with its memory on temporary files rather than the heap. Alternatives: an external program such as `pdftoppm` (faster, but one more thing to install, against BACKLOG principle 6); pdf.js in the browser (no cache, every visit draws every page).
- **D136 — phone photos:** **Decided 2026-12-02 as proposed:** read the orientation from the JPEG's EXIF data with a small reader of our own (only that one value, tested with made pictures). Alternative: the library metadata-extractor (complete, one more dependency for one value).
- **D137 — the cache's layout:** **Decided 2026-12-02 as proposed:** `<thumbnails dir>/<repository>/<path of the file>/<page>.jpg` with `pages.json` beside them (source size and last change, each page's size). Readable by eye, deleted per file or folder by hand; a moved or renamed file is "missing" at its new place, and its old thumbnails are left for cleanup (step 106). Alternative: by a hash of the content (survives a move, but every check must read the whole file). *Step 100:* the cache's own names start with a dot (`.1.jpg`, `.pages.json`), see there.
- **D138 — limits:** **Decided 2026-12-02 as proposed:** at most 50 pages per PDF; pictures over 50 megapixels read subsampled; files over `mizoine.max-file-size` skipped; one page may take at most 30 seconds, then the file is failed. Alternative: no limits (a single bad file could hold the queue or the memory).
- **D139 — the addresses:** **Decided 2026-12-02 as proposed:** as in BACKLOG §4: `.thumbnails` for the descriptions and for starting a job, `.thumbnail/{page}/{file}` for the images (page number first, so any file name works), `.thumbnail-jobs/{id}` for a job. Alternative: query parameters on the file (`?thumbnail=1`), shorter but mixed with the file's own address, as `?tags` is.
- **D140 — when a subfolder is a picture document:** **Decided 2026-12-02 as proposed:** when it holds only pictures (besides `.tags`), at least one, and no subfolders: shown as one document, its pictures as pages in the order of their names. A `README.md` makes it an ordinary subfolder again (with its preview as now). Alternative: pictures besides a `README.md` count too (the README as the document's description).
- **D141 — thumbnails after Mizoine's own uploads:** **Decided 2026-12-02 as proposed:** made at once in the background, as the search index takes Mizoine's own writes. BACKLOG §4 said "only as an action"; this keeps an upload from the phone from showing "missing" every time. Alternative: only on request (BACKLOG as written; then step 104 falls away).
