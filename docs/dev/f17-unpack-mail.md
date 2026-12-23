# f17 — Unpack a mail into a folder (planned 2026-12-04)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f17 step N", "f17 D…".*

*Requested 2026-12-04* (the user's ideas list): an **Unpack** button on `.eml` files (such as those the mail import,
f15, writes into the inbox) that turns a mail into a folder: the mail itself moved into it, every attachment a file
of its own, a `README.md` with the subject, the people, the date and the text in Markdown, the technical headers as
YAML, and a folder tag saying it was unpacked. Later the same for other documents (`.doc` and the like).

**What a user sees (the goal):**
- On a folder page, an `.eml` file the user may write offers **Unpack**.
- Unpacking `2026-11-30 0915 Holiday photos.eml` makes the folder `2026-11-30 0915 Holiday photos` beside it, with:
  - `README.md`: the subject as heading; from, to, cc and the date; links to the attachments; the mail's text as
    Markdown (the plain text part as written, else the HTML part converted);
  - every attachment as a file (`photo.jpg`, `invoice.pdf`); pictures shown in the text link to their files;
  - `headers.yaml`: all headers, decoded;
  - the mail itself, `2026-11-30 0915 Holiday photos.eml`, moved in;
  - the tag `unpacked:email`.
- The page then shows the new folder (pictures and PDFs with their previews, f14).
- If the folder's name is taken, or the mail cannot be read, nothing is changed and the reason is said.

**Scope now:** `.eml` files, the folder page and HTTP. **Not now:** MCP (as f15 D151), other kinds of documents,
unpacking a whole folder of mails at once, "pack" back.

### 1. A mail read into its parts  ☑
- A pure reader (Jakarta Mail's `MimeMessage`, already used by f15, D142): headers, the text part, the HTML part,
  the attachments (name, type, bytes), inline pictures with their `Content-ID`, a mail inside the mail.
- Tests with sample mails in the test resources: plain text; HTML only; both (multipart/alternative); attachments
  with names in other alphabets (RFC 2231 / encoded words); an inline picture; a forwarded mail; an unknown
  character set; a part that cannot be decoded.
- *Done 2026-12-04:* `mail/MailReader` reads the bytes into `MailParts` (headers in order, decoded; subject,
  people, date; the first plain-text and HTML body parts; every other part with its decoded name, type,
  `Content-ID` and bytes; the types of parts that could not be read). Not a mail: no header at all. A body part is
  one without a file name and not marked as an attachment, so an attached `.txt` stays a file. The decoding of
  header texts is shared with f15 (`MailText`). Six sample mails in `src/test/resources/mails/`. Tests:
  `MailReaderTest`.

### 2. HTML to Markdown, `README.md` and `headers.yaml`  ☑
- Choose the converter (D6): check its licence, size, dependencies and last release first; record it in the Done
  note.
- The text of `README.md` and `headers.yaml` from the parts (pure). `cid:` pictures lead to their files. The
  Markdown is then shown as every Markdown file (f02 D24: HTML in it as text), so nothing from the mail runs.
- *Done 2026-12-04:* D6 checked on 2026-12-04: flexmark-html2md-converter's last release is 0.64.8 (May 2023), and
  it brings flexmark's core, its emoji extension and an old jsoup; copy-down's last release is 1.1 (August 2022).
  Both are unmaintained, so the converter is D6's own alternative: `mail/HtmlMarkdown`, our own on **jsoup 1.24.1**
  (MIT, no runtime dependencies, November 2026). It converts headings, paragraphs, line breaks, emphasis, code,
  links (`[t](<url>)`), pictures, lists (nested), quotes, `pre`, rules, and tables (as a line per row). Script, style
  and head are left out, and text Markdown would read as markup is escaped. `mail/MailFolder` makes the files
  (pure): `README.md`, `headers.yaml` (Jackson YAML, quoted values) and `mail.html` (only when the text came from the
  HTML). Every part gets a plain name: `MailFileName.plain`, no dot first, at most 80 characters with the extension
  kept, a clash numbered case-insensitively, `part-N.ext` by its type, a nameless forwarded mail named by its
  subject. `cid:` pictures lead to their files. Tests: `HtmlMarkdownTest`, `MailFolderTest`.
- *Reported 2026-12-04 by the user:* pictures from the web (`![](<https://…>)`) were kept, and the Markdown had
  too many backslashes. Cause: every `src` was taken as a picture, and every character Markdown might use was
  escaped everywhere. Fix: only the mail's own (`cid:`) pictures; a link that held only a picture from elsewhere is
  left out with it. A character is escaped only where Markdown would read it as markup (`*`, `~` unless between
  spaces, `_` unless inside a word, `]` before `(`, `[` or `:`, `<` before a letter, `&` of an entity, a backslash
  before punctuation, a backtick), and at a line's start only a list, rule, underline, quote or heading mark. Tests:
  `HtmlMarkdownTest.linksAndNoPicturesFromElsewhere`, `plainTextKeepsItsCharactersWithoutBackslashes`,
  `whatALineStartsWithStaysText`. To check again: unpack a newsletter.

### 3. Unpacking in the repository  ☑
- `RepositoryFiles`: the new folder, the files through the one writer (size limit, change events, search index),
  the tag (f06), the mail moved in last; access as for writing in the mail's folder.
- Refusals: not an `.eml`, the folder exists, the mail cannot be read, too large; a failure halfway leaves no
  half-made folder (D8).
- *Done 2026-12-04:* `mail/MailUnpack` checks write access beside the mail and that the file can be read. A mail
  larger than the largest file is refused before it is read; more than 100 files are refused (D7). Then it makes
  the folder (create only), writes each file create-only through `RepositoryFiles.write` (size limit, change
  events), sets the tag and moves the mail in last. On any failure it sets the tags empty, deletes what was written
  and then the folder (D8). Tests: `MailUnpackTest`, including the rollback (a change event that fails after a file
  is on disk). Untested (no honest test without breaking the disk or racing another writer): a read error of the
  mail; the folder's parent gone between the check and the creation; a file appearing in the new folder, or the mail
  moved away, while it is filled; a failure of the rollback itself (it is logged). Mutation testing: two survivors are
  equivalent: creating the folder create-only or not (an existing folder is "not created" either way), and
  `dot > 0` vs `>= 0` in a part name's ending (a plain name never starts with a dot).

### 4. HTTP  ☑
- `POST /{repository}/…/name.eml?unpack`: the new folder's address, or the reason; OpenAPI as everywhere.
- *Done 2026-12-04:* `MailUnpackController`: `POST …/name.eml?unpack` (JSON). It answers 201 with
  `Location` and `{"url"}`, else `{"message"}`: 400 not a mail (also for a folder URL), 404 where the user may not
  write, 409 a folder of that name exists, 413 too large or too many files, 500 failed. The operation is hidden and
  described on the move, as `?upload-link`. Tests: `MailUnpackWebTest`, `MailUnpackControllerTest` (every
  outcome), `OpenApiDocumentationTest` (the move's description names `?unpack`).
- *Replaced 2026-12-23* by `unpack.UnpackController`, for mails, pictures and PDFs (f28 step 3); the tests are now
  `UnpackWebTest` and `UnpackControllerTest`. `meta.yaml` is a reserved name in the mail's folder too (f28).

### 5. The Unpack action on the folder page  ☑
- On `.eml` items where the user may write, beside the other actions; after it, the new folder opens.
- Tests: page test (only on `.eml`, only where writable), JS for the pure part.
- *Done 2026-12-04:* `folder.js`: `unpacks(name)` (`.eml`, any case) and `FolderActions.unpack` (the server's
  reason as the message). `page.js`: **Unpack** (`fa-box-open`) in an `.eml` item's **⋯** menu, after a question;
  then the new folder opens. The menus are made only on pages where the user may write (as Rename, Move, Delete),
  which `RepositoryListingTest` already covers, so no new page test was needed: the page holds no markup of its
  own for it. Tests: `src/test/js/folder.test.mjs`, `IconButtonsTest` (the icon exists). Untested (browser only):
  the menu entry and opening the folder.

### 6. Live check  ☑
- With mails from the f15 import: plain, HTML newsletter, with photos, with a PDF, a forwarded mail, names in
  other alphabets; on the phone.
- A security review (`/security-review`) before committing: the mail is untrusted (names, HTML, attachments).
- *Live check 2026-12-04 by the user:* several mails unpacked, among them mails with PDF attachments: "works well".
  The problems of the HTML conversion were the ones reported under step 2 (pictures from the web, backslashes),
  fixed there.
- *Security review 2026-12-04 (`/security-review`):* no finding. Checked: names from the mail (no separator,
  dot first, `%` or control character; the writer refuses any other name again), no file overwritten (the folder
  and every file created only), the checks of reading the mail and writing beside it, CSRF on `POST ?unpack`, the
  mail page only for a user with accounts who may write in the inbox, `README.md` rendered with HTML escaped and
  unsafe links removed, `mail.html` and HTML or SVG attachments downloaded in a sandbox and never shown,
  `textContent` in the page scripts, `headers.yaml` only written, no XML parsed (no XXE).
- *Review with the tools (2026-12-04):*
  - The mail is untrusted and up to 100 MB. Parts nested deeper than 50 levels are listed as "could not be read"
    (the reader had recursed without a limit: a stack overflow). The number of files is counted before any part is
    named: a flood of parts of one name had made the numbering take minutes. Both have a test.
  - `<pre>` holding three backticks keeps its fence, a longer one. `1. `, `- `, `#` and the like at a line's start
    stay text. `&copy;` written as text stays text.
  - A *file* of the folder's name is refused as a folder is, and the message says "a folder or a file of that name".
  - crapper: all under 10 (`MailReader.Walk.part` split, the multipart part in `nested`). dryer: nothing in the new
    code; old duplicates in `Tag`/`Tags` and `GitController` are left for their own review.
  - mutator (each file with its own test classes): `MailReader` 100 %; `HtmlMarkdown` 97.6 %; `MailFolder` with
    `MailUnpackController` 91.9 % before `MailFolderTest.theCountIsKnownBeforeTheFilesAreMade`, which kills the
    four survivors in `count` (only `MailUnpackTest` had checked it). Equivalent, left: `HtmlMarkdown.fenced`'s
    `orElse(0)` → `1` (the fence is at least three backticks either way) and `MailFolder.extension`'s `dot > 0` →
    `>=` (no name reaches it with a dot first: `plain` strips it, or it is `part-N`).
  - `MailUnpack` 88.2 %: the mail's folder as the write check's folder survived (every test user could write at the
    root); `MailUnpackTest.aUserWhoMayWriteOnlyInTheMailsFolder` kills it (checked by hand with the mutant).
    Equivalent: `createFolder`'s `createOnly` `true` → `false` (an existing folder is then `Exists`, not
    `PreconditionFailed`; both are "is there already"). Untested: the message of a part the writer refuses (line
    141): the folder is new and no part is larger than the mail, which is within the limit, so only a disk error or
    a race reaches it.

## Decisions

- **D1 — where and how it is started:** **Decided 2026-12-04 as proposed:** an **Unpack** action on `.eml` files on the folder page, and
  its HTTP endpoint (`POST …?unpack`: a plain `POST` on a file is its move, f02 D29, so the action is named by
  its query, as `POST …/?upload-link`, f08). MCP later. Alternative: also
  an MCP tool now.
- **D2 — the folder's name and place:** **Decided 2026-12-04 as proposed:** beside the mail, named as the mail file without `.eml`. If that
  name is taken, nothing is done ("a folder of that name exists"). Alternative: a free name by a number
  (`… (2)`), which hides that the mail was unpacked before.
- **D3 — the tag:** **Decided 2026-12-04 as proposed:** `unpacked:email`: a `key:value` tag (f06 D67), so `unpacked:doc` and the like can
  follow, and all unpacked folders are found by the key. Alternatives from the idea: `unpacked`, `email:unpacked`.
- **D4 — `README.md`:** **Decided 2026-12-04 as proposed:** `# Subject`; a short list (From, To, Cc, Date in the server's time zone, the
  attachments as links); then the text. The plain text part is taken as written when there is one (mails are
  mostly written as plain text alongside the HTML), else the HTML part converted (D6). Alternative: always the HTML
  part converted, when there is one (closer to what the sender saw, but more conversion noise).
- **D5 — the headers and the original text parts:** **Decided 2026-12-04 as proposed:** all headers in `headers.yaml` (in order, decoded,
  a header that occurs several times as a list), so `README.md` stays readable. When the text came from HTML, the
  HTML part is kept as `mail.html` (a download, never rendered by Mizoine; the conversion may lose things). The mail
  itself holds everything else. Alternative: the headers as YAML front matter in `README.md` (one file, but the
  page would show them unless front matter gets its own rendering).
- **D6 — HTML to Markdown:** **Decided 2026-12-04 as proposed:** a pure Java library, checked in step 2; first candidate
  flexmark-html2md-converter (BSD-2, mature; its recent releases to be checked). Alternatives: copy-down (a port of
  Turndown, on jsoup); a small converter of our own on jsoup (headings, paragraphs, lists, links, pictures,
  emphasis, tables as text); html-to-markdown with a Rust core (not pure Java: rejected unless the others fail).
- **D7 — attachments:** **Decided 2026-12-04 as proposed:** each part with a file name becomes a file of that name made plain (the rules
  of f15's mail file names: no separators, `%`, control or Windows-forbidden characters); a clash, also with
  `README.md`, `headers.yaml`, `mail.html` or the mail, gets ` (2)`, ` (3)` before the extension. A part without a
  name: `part-N` with the extension of its type. A mail inside the mail: an `.eml` file, which can be unpacked in
  turn. At most 100 files; the same size limit per file as every upload.
- **D8 — all or nothing:** **Decided 2026-12-04 as proposed:** the folder is made and filled first, the mail moved in last; if anything
  fails, the new folder is removed and the mail stays where it was. Unpacking again later is refused by D2.
  Alternative: keep what was written and say what failed (simpler, but leaves half-made folders).
- **D9 — which mails:** **Decided 2026-12-04 as proposed:** any `.eml` file the user may write beside, not only imported ones. A mail that
  cannot be parsed at all is refused; a part that cannot be decoded is listed in `README.md` as "could not be read"
  and the rest is unpacked.
