# f28 — Facts in a folder's `meta.yaml`, found by search (planned and decided 2026-12-23)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f28 step N", "f28 D…".*

*Requested 2026-12-23* by the user (from their ideas list): Mizoine should keep useful facts in `meta.yaml` files, and
the search should find them: the EXIF of pictures, the attributes of PDFs and mails, the original file name when a name
was made safe. As much useful information as possible. Where there are coordinates, a way to open a map.

**Why:** today such facts are hidden inside binary files (when a photo was taken, where, the sender of a mail) or lost.
In `meta.yaml` they are plain text in Git: readable, editable by hand or by an agent, and searchable.

**What exists (read in the code):**
- Mail unpack makes a folder for one mail and writes every header to `headers.yaml` (f17 D5).
- `thumbnails/ExifOrientation` reads only the orientation from a JPEG; PDFBox (previews) can read a PDF's attributes.
- A folder's tags live in its `.tags` (f06 D64); the search already indexes each folder as a document of its own
  (`search/IndexDocuments`), with its tags.

**What a user sees (the goal):**
- An unpacked mail, picture or PDF is a folder whose `meta.yaml` says what it is: the date taken or written, the
  sender and subject, the camera, the position, the PDF's title and author, the original file name.
- Searching for a camera, a sender, a PDF's title finds that folder.
- The folder's page shows its facts above the files, with "Map" where there is a position; a folder list shows the
  main ones under the folder's name.
- `meta.yaml` can be edited like any text file, and can be written by hand for any folder; Mizoine keeps what a person
  or agent wrote.

**Scope now:** `meta.yaml` of a folder (D1, D2); filled by unpacking a mail, a picture or a PDF (D7, D10).
**Not now:** facts of single files in a folder, keyed by file name (the user: maybe later), so the original name of a
plain upload is not kept yet; OCR and the text of PDFs (BACKLOG §4); office documents; editing facts in a form.

### 1. `meta.yaml`: read and write  ☑
- One file per folder, about the folder as a whole, flat keys (D2). Read and written atomically; a key already there
  is never changed (D4). It moves with its folder by itself.
- Tests (`@TempDir`): write and read back; hand-written keys kept; a broken `meta.yaml` is reported and left
  untouched, never overwritten.
- *Done 2026-12-23:* `facts.Facts` (flat keys in order; empty values left out) and `facts.MetaFile` (read, parse, add):
  missing keys are appended as lines at the end, so a file written by hand keeps its comments and layout byte for byte;
  text that YAML would read as another type is quoted (`"yes"`, `"12"`). A file over 1 MB, not UTF-8 or not keys and
  values is reported and never added to. `repositories.FolderFacts` adds through the one writer, over the version it
  read (a new file: create only), in the folder where the user may write.
  - Untested: the second and third attempt when the file changes between reading and writing (a race).

### 2. Facts read from files  ☑
- PDFs (PDFBox): title, author, subject, keywords, created, creator, producer, pages.
- Pictures (D5): taken on, camera, lens, exposure, size, position (D3).
- Mails: subject, from, to, cc, date (the parser of f15/f17).
- Each reader is pure: bytes in, flat facts out. Tests with small sample files (D6).
- *Done 2026-12-23:* `facts.PdfFacts`, `facts.PictureFacts` and `mail.MailFacts`, each a file (a mail: its bytes) in,
  facts or nothing out. Keys: `type` first; a PDF's `title`, `author`, `subject`, `keywords`, `created`, `creator`,
  `producer`, `pages`; a picture's `taken` (with the camera's offset where it wrote one, else its clock as it was),
  `camera` (maker and model, the maker once), `lens`, `exposure` (`1/120 sec, f/1.7, ISO 100`), `width` and `height`
  (from the picture's own header, never EXIF's, which may be a thumbnail's), `position` (6 decimals, about 10 cm;
  `0, 0` is none); a mail's `subject`, `from`, `to`, `cc`, `date` (in the server's zone, as its README).
  metadata-extractor 2.22.0 is the new dependency (D5). The test pictures get their EXIF written byte by byte
  (`ExifJpeg`), the PDFs are made with PDFBox: no outside samples needed (D6).

### 3. Unpack writes `meta.yaml`  ☑
- Mail unpack: the mail's facts and its original file name in the new folder's `meta.yaml`; `headers.yaml` stays (D7).
- "Unpack" for pictures and PDFs (D10): a folder named as the file, the file moved into it, `meta.yaml` with its
  facts, the tag `unpacked:picture` or `unpacked:pdf` (as f17 D3); the same action on the folder page and HTTP API.
- Tests through the HTTP API: unpack a photo with EXIF, a PDF, a mail; then the folder and its `meta.yaml`.
- *Done 2026-12-23:* a mail's folder gets `meta.yaml` (`original-name` and the mail's facts) beside `headers.yaml`; an
  attachment named `meta.yaml` becomes `meta (2).yaml`, so the limit of 100 files now leaves room for 97 attachments.
  `unpack.FileUnpack` unpacks a picture or PDF: a PDF by its ending, read by PDFBox; a picture is any file
  metadata-extractor reads as `image/…`, whatever its name says; anything else, or a file that is not what its name
  claims, is refused (400). The common part (make the folder, write its files, tag it, move the file in, all or
  nothing) moved from the mail unpack to `repositories.FolderUnpack`, the answers to `repositories.Unpacked`.
  `unpack.UnpackController` replaces `mail.MailUnpackController`: one `?unpack` for all three, dispatched by the
  ending. The ⋯ menu offers Unpack on `.eml`, `.pdf` and the picture endings (`folder.js` `unpacks()` says which
  kind; the dialog says what the folder will hold). Tests: `FileUnpackTest`, `UnpackWebTest` (a PNG through the HTTP
  API), `UnpackControllerTest`, `MailFolderTest`, `MailUnpackTest`, `folder.test.mjs`.
  - Untested: in `FolderUnpack`, a file that cannot be written into the folder just made (a race); the mutant
    "create only" → "may exist" is equivalent (an existing folder is refused either way).

### 4. Folders already unpacked  ☑
- "Update previews" (the thumbnail job) adds `meta.yaml` to unpacked folders that have none (the mail, picture or
  PDF inside them); nothing is rewritten that is there (D4).
- Tests: the job on unpacked folders with and without `meta.yaml`.
- *Done 2026-12-23:* `unpack.UnpackedFacts` finds, in what a folder's page shows (the folder and its subfolders, as
  far as previews go), the folders tagged `unpacked:…` without `meta.yaml` where the user may write, and adds the facts
  of the file named as the folder (D4: only missing keys). A thumbnail job's item now says its work (`THUMBNAILS` or
  `FACTS`); a folder counts as one item, named as its `meta.yaml`, and one without such a file, or whose file tells
  nothing, is listed as failed. The page offers Update previews also where only facts are missing (an inbox of mails
  unpacked earlier has no pictures). `meta.yaml` no longer stops a folder of pictures from being shown as one
  (D140 skips it as `.tags`): else every unpacked photo would lose its preview card. `RepositoryFiles.child` is
  public now; the private copies in `Thumbnails` and `UploadLinkService` are gone. Tests: `UnpackedFactsTest`,
  `ThumbnailsApiTest.theJobAddsTheFactsOfAnUnpackedFolder` and its scans folder with `meta.yaml`,
  `FolderPreviewsPageTest.aFolderUnpackedWithoutFactsOffersUpdatePreviews`.
  - Untested: the file gone or replaced by a link between listing the folder and reading it (a race; a link is not
    listed).

### 5. Found by search  ☑
- The facts go into the folder's own search document (D8); `meta.yaml` itself is not a hit of its own.
- Tests: find an unpacked photo by its camera, a PDF by its author, a mail by its sender; the hit is the folder.
- *Done 2026-12-23:* `meta.yaml` is a folder's own file like `.tags`: no entry of its own. Its values (not its keys,
  which would find every folder) are the folder document's text, and each also a field of its key (`fact.camera`),
  ready for a later search by key. A folder's hit shows passages of its `meta.yaml`; one that is a link is neither
  indexed nor shown (a test where it links to a file the guest may not read). The folder's version is that of its
  `.tags` and `meta.yaml` together (sizes added, the latest change), so an update sees facts changed by hand; a folder
  with only `.tags` keeps its old version, and no index is rebuilt for it. A change of `meta.yaml` through Mizoine
  takes only the folder's entry anew, as for `.tags`. Tests: `RepositoryIndexTest` (`foldersAreFoundByTheirFacts`,
  `factsChangedByMizoineAtOnceByHandAfterAnUpdate`), `SearchTest` (`foldersByTheirFactsWithAPassageOfThem`,
  `aLinkedMetaFileIsNotShown`).

### 6. Shown on the folder page, with a map link  ☑
- On the folder's page: its facts above the files; in a folder list: the date and the sender or author under the
  name; "Map" where there is a position (D9).
- Tests: the page's HTML; the link's address; nothing shown for a folder without `meta.yaml`.
- *Done 2026-12-23:* `repositories.PageFacts`: the facts as written, each key with its value as text (never HTML); a
  `position` of two numbers of a place on earth (also written by hand as `54.1, 12.0`) gets "Map" (OpenStreetMap, at
  zoom 17, in a new tab) and "Maps app" (`geo:`). The page shows them as a list above its notes and files; a folder
  card, also a picture folder's, shows the day (`date`, `taken` or `created`; an ISO time shortened to its day, other
  text as written) and who wrote it (`from` or `author`). A broken `meta.yaml`, or one that is a link, shows nothing.
  Tests: `PageFactsTest`, `FolderFactsPageTest`.
- *Review with the tools (2026-12-23, steps 1–6):* crapper: all below 10 (highest 8.1, `PictureFacts`; then
  `MetaFile.added` and `PreviewsInterceptor.postHandle` 8.0); dryer: one duplicate (the two `Facts.time` methods),
  joined into one; mutator on every changed class with its tests: all killed but the races named above, one equivalent
  mutant (`FolderUnpack`, create only) and older code only reformatted (`IndexDocuments.indexable`, the description's
  `more` in `FolderPage`, the space and cleanup in `PreviewsInterceptor` and `ThumbnailsController`, tested by other
  classes); JavaScript: all 186 mutants of `folder.js` killed. The consistency check (2026-12-24) found the API
  answers of `?unpack` without their JSON media type (added) and stale notes in f17, f29, DEV.md and BACKLOG (fixed).

### 7. Review and live check  ☐
- Tools, Done notes, README (the format), CHANGELOG; the user: unpacking photos from the phone, a scanned PDF, a mail;
  search and the map on the phone.

## Decisions

- **D1 — where:** **Decided by the user (2026-12-23):** one `meta.yaml` per folder first; a meta file per file maybe
  later, with very low priority. *Proposed with it, decided 2026-12-23 as proposed:* the name `meta.yaml`, listed like any other file (plain files
  are the source of truth). Alternative: `.meta.yaml`, hidden like `.tags` (tidier lists, but hidden from people
  browsing the repository elsewhere).
- **D2 — the format:** **Decided by the user (2026-12-23):** the file is about its whole folder, no map from file
  names to their facts (that may come later); a simple structure. *Proposed with it:* flat keys, in English, dates in
  ISO 8601, a position as two numbers:
  ```yaml
  original-name: IMG_20260714_153201.jpg
  type: image/jpeg
  taken: 2026-07-14T15:32:01+02:00
  camera: Pixel 9
  position: [54.1234, 12.0567]
  ```
  Anything else (notes, amounts, people) may be added by hand.
- **D3 — privacy:** **Decided by the user (2026-12-23):** everything goes into Git, GPS positions too; the repository
  must be a private one. (README says so where it describes `meta.yaml`.)
- **D4 — machine and hand:** **Decided 2026-12-23 as proposed:** Mizoine adds missing keys and never changes or removes a value that is there;
  to read a file again, a person deletes the keys. Alternative: refresh Mizoine's keys on every pass (would overwrite
  corrections made by hand).
- **D5 — reading EXIF and similar:** **Decided 2026-12-23 as proposed:** the library metadata-extractor (Apache 2.0, pure Java, JPEG, HEIC,
  PNG, WebP, also XMP), a new dependency. Alternative: extend our own `ExifOrientation` (JPEG only, much work for
  less).
- **D6 — sample files:** **Decided 2026-12-23 as proposed:** small own pictures and PDFs made for the tests (no personal data); the old
  Mizoine's samples (branch `mizoine0`) where their license is clear.
- **D7 — mail unpack:** **Decided 2026-12-23 as proposed:** `headers.yaml` stays as it is (every header, for the curious); `meta.yaml` gets
  the few facts worth searching. Alternative: move all headers into `meta.yaml` (one file, but long and noisy).
- **D8 — search:** **Decided 2026-12-23 as proposed:** the values go into the folder's own search document, in its text and as fields, so a
  later search syntax such as `from:alice` can use them; `meta.yaml` is not a hit of its own. Alternative: index
  `meta.yaml` as text only (hits point to `meta.yaml`, not to the folder).
- **D9 — the map:** **Decided 2026-12-23 as proposed:** a plain link to OpenStreetMap with the position, and a `geo:` link on the phone (opens
  its maps app); no map inside Mizoine (tiles from elsewhere would break the Content-Security-Policy).
- **D10 — Unpack for pictures and PDFs:** **Decided 2026-12-23 as proposed:** now, as the way facts of one file get a folder of their own
  (D2): folder, file moved in, `meta.yaml`, tag; no `README.md` yet (the PDF's text and OCR come with the BACKLOG item
  "Text from pictures and PDFs", which will add it to the same folder). Alternative: only mail unpack fills
  `meta.yaml` now, pictures and PDFs wait for that BACKLOG item.
