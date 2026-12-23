# f28 — Facts about files in `meta.yaml`, found by search (planned 2026-12-23)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f28 step N", "f28 D…".*

*Requested 2026-12-23* by the user (from their ideas list): Mizoine should keep useful facts about files in
`meta.yaml` files, and the search should find them: the EXIF of pictures, the attributes of PDFs and mails, the
original file name when a name was made safe. As much useful information as possible. Where a file has coordinates,
a way to open a map.

**Why:** today such facts are lost on upload (the original name) or hidden inside binary files (when a photo was taken,
where, the sender of a mail). In `meta.yaml` they are plain text in Git: readable, editable by hand or by an agent,
and searchable.

**What exists (read in the code):**
- Upload makes names plain (`FolderNames`), and the original name is lost.
- Mail unpack writes every header to `headers.yaml` (f17 D5); mail import names the file from the date and subject.
- `thumbnails/ExifOrientation` reads only the orientation from a JPEG; PDFBox (previews) can read a PDF's attributes.
- Folder tags live in the folder's `.tags` (f06 D64); the search indexes one document per file and folder
  (`search/IndexDocuments`).

**What a user sees (the goal):**
- Uploading a photo, a PDF or a mail adds its facts to `meta.yaml` in the same folder: the original name, the type,
  when taken or written, the camera, the position, the PDF's title and author, the mail's sender and subject.
- Searching for a camera, a sender, a PDF's title or a place's coordinates finds the file itself, not `meta.yaml`.
- A folder page shows the main facts under a file's name (taken on, from), and "Map" where there is a position.
- `meta.yaml` can be edited like any text file; Mizoine keeps what a person or agent wrote.

**Scope now:** pictures (JPEG, HEIC, PNG, WebP as far as the library reads them), PDFs, mails (`.eml`), the
original name of any upload. **Not now:** one meta file per file (the user: later, very low priority); "Unpack" of
pictures and OCR (BACKLOG §4); office documents; editing facts in a form.

### 1. `meta.yaml`: read, write, carried along  ☐
- One file per folder (D1), an entry per file (D2). Read and written atomically, one writer per folder at a time; a
  hand-written key is never lost (D4).
- A file's entry moves with it on move and rename (also into another folder), and goes away when the file is deleted.
- Tests (`@TempDir`): write and read back; unknown keys kept; move, rename, delete; a broken `meta.yaml` is reported and
  left untouched, never overwritten.

### 2. Facts read from files  ☐
- PDFs (PDFBox): title, author, subject, keywords, created, creator, producer, pages.
- Pictures (D5): taken on, camera, lens, exposure, size, orientation, position (D3).
- Mails: subject, from, to, cc, date (the parser of f15/f17).
- Each reader is pure: bytes in, facts out. Tests with small sample files (D6).

### 3. Facts on arrival  ☐
- Upload, drop, paste, upload links and mail import write the facts of the new file, with its original name when it
  was changed.
- Mail unpack: the mail's facts in the new folder's `meta.yaml`; `headers.yaml` stays (D7).
- Tests through the HTTP API: upload a photo with EXIF and an odd name, then `meta.yaml`.

### 4. Facts of files already there  ☐
- "Update previews" (the thumbnail job) also adds the facts of files that have no entry yet; nothing is rewritten
  that is there (D4).
- Tests: the job on a folder with and without entries.

### 5. Found by search  ☐
- The facts of a file go into that file's own search document (D8); `meta.yaml` itself is not shown as a hit.
- Tests: find a photo by its camera, a PDF by its author, a mail by its sender; the hit is the file.

### 6. Shown on the folder page, with a map link  ☐
- Under a file's name: the date taken or written and the sender or author; "Map" where there is a position (D9).
- Tests: the page's HTML; the link's address; nothing shown for a file without facts.

### 7. Review and live check  ☐
- Tools, Done notes, README (the format), CHANGELOG; the user: photos from the phone, a scanned PDF, a mail; search
  and the map on the phone.

## Decisions

- **D1 — where:** **Decided by the user (2026-12-23):** one `meta.yaml` per folder first; a meta file per file maybe
  later, with very low priority. *Proposed with it:* the name `meta.yaml`, listed like any other file (plain files
  are the source of truth). Alternative: `.meta.yaml`, hidden like `.tags` (tidier lists, but hidden from people
  browsing the repository elsewhere).
- **D2 — the format:** *Proposed:* a map from file name to its facts, a section per source, so a machine knows which
  part it may refresh:
  ```yaml
  2026-07-14 1532 beach.jpg:
    original-name: IMG_20260714_153201.jpg
    type: image/jpeg
    picture: { taken: 2026-07-14T15:32:01+02:00, camera: Pixel 9, position: { lat: 54.1234, lon: 12.0567 } }
  ```
  Keys in English, dates in ISO 8601. Anything else (notes, amounts, people) may be added by hand.
- **D3 — privacy:** **Decided by the user (2026-12-23):** everything goes into Git, GPS positions too; the repository
  must be a private one. (README says so where it describes `meta.yaml`.)
- **D4 — machine and hand:** *Proposed:* Mizoine adds a missing entry or section and never changes or removes a
  value that is there; to re-read a file, a person deletes its section. Alternative: refresh machine sections on every
  pass (would overwrite corrections made by hand).
- **D5 — reading EXIF and similar:** *Proposed:* the library metadata-extractor (Apache 2.0, pure Java, JPEG, HEIC,
  PNG, WebP, also XMP), a new dependency. Alternative: extend our own `ExifOrientation` (JPEG only, much work for
  less).
- **D6 — sample files:** *Proposed:* small own pictures and PDFs made for the tests (no personal data); the old
  Mizoine's samples (branch `mizoine0`) where their license is clear.
- **D7 — mail unpack:** *Proposed:* `headers.yaml` stays as it is (every header, for the curious); `meta.yaml` gets
  the few facts worth searching. Alternative: move all headers into `meta.yaml` (one file, but long and noisy).
- **D8 — search:** *Proposed:* the facts' values go into the described file's own document, in its text and in a
  field per section, so a later search syntax such as `from:alice` can use them; `meta.yaml` is not a hit of its own.
  Alternative: index `meta.yaml` as text only (hits point to the wrong file).
- **D9 — the map:** *Proposed:* a plain link to OpenStreetMap with the position, and a `geo:` link on the phone (opens
  its maps app); no map inside Mizoine (tiles from elsewhere would break the Content-Security-Policy).
