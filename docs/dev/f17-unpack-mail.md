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

### 1. A mail read into its parts  ☐
- A pure reader (Jakarta Mail's `MimeMessage`, already used by f15, D142): headers, the text part, the HTML part,
  the attachments (name, type, bytes), inline pictures with their `Content-ID`, a mail inside the mail.
- Tests with sample mails in the test resources: plain text; HTML only; both (multipart/alternative); attachments
  with names in other alphabets (RFC 2231 / encoded words); an inline picture; a forwarded mail; an unknown
  character set; a part that cannot be decoded.

### 2. HTML to Markdown, `README.md` and `headers.yaml`  ☐
- Choose the converter (D6): check its licence, size, dependencies and last release first; record it in the Done
  note.
- The text of `README.md` and `headers.yaml` from the parts (pure). `cid:` pictures lead to their files. The
  Markdown is then shown as every Markdown file (f02 D24: HTML in it as text), so nothing from the mail runs.

### 3. Unpacking in the repository  ☐
- `RepositoryFiles`: the new folder, the files through the one writer (size limit, change events, search index),
  the tag (f06), the mail moved in last; access as for writing in the mail's folder.
- Refusals: not an `.eml`, the folder exists, the mail cannot be read, too large; a failure halfway leaves no
  half-made folder (D8).

### 4. HTTP  ☐
- `POST /{repository}/…/name.eml?unpack`: the new folder's address, or the reason; OpenAPI as everywhere.

### 5. The Unpack action on the folder page  ☐
- On `.eml` items where the user may write, beside the other actions; after it, the new folder opens.
- Tests: page test (only on `.eml`, only where writable), JS for the pure part.

### 6. Live check  ☐
- With mails from the f15 import: plain, HTML newsletter, with photos, with a PDF, a forwarded mail, names in
  other alphabets; on the phone.
- A security review (`/security-review`) before committing: the mail is untrusted (names, HTML, attachments).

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
