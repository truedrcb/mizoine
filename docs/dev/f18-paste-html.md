# f18 — Paste HTML as Markdown in the editor (planned 2026-12-04)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f18 step N", "f18 D…".*

*Requested 2026-12-04* by the user: an HTTP API that turns HTML into Markdown, used by the file editor when HTML is
pasted. As in Mizoine 0.1, a switch in the editor says in advance how a paste is taken: as text, or as HTML turned
into Markdown at once.

**What a user sees (the goal):**
- In the editor of a Markdown file, a switch in the toolbar: **Paste: Text | HTML**.
- With **HTML**, text copied from a web page or a mail and pasted keeps its headings, lists, links, emphasis and
  tables, as Markdown at the cursor. Nothing of the HTML stays active (f02 D24).
- With **Text** (the default), a paste is plain text, as now.
- If the clipboard holds no HTML, or the conversion fails, the paste is plain text and the editor says why.

**Scope now:** the HTTP API, the editor of `.md` files. **Not now:** MCP, pictures inside the pasted HTML as files
(f19 pastes files; `data:` pictures are left out), other target formats.

### 1. The converter for everyone  ☐
- f17's `HtmlMarkdown` (our own on jsoup, f17 D6) moves out of the mail package to a package of its own, so the
  mail, the API and later imports share one converter (D1). Its tests move with it; behaviour unchanged.

### 2. The API  ☐
- `POST /.markdown` (D2): body `text/html`, answer `text/markdown`; any logged-in user (no repository is read or
  written); the size limit of an upload (D3); CSRF as every `POST`. 400 for an empty body, 413 too large, 401.
- OpenAPI as everywhere; `OpenApiDocumentationTest` first.

### 3. The switch and the paste in the editor  ☐
- `editor.html` / `editor/page.js`: the switch only for Markdown files; its setting remembered in the browser (D4).
- Pure JS (`node --test`): which paste is converted (HTML mode and `text/html` in the clipboard), the request, the
  fallback to the text.
- `page.js`: the `paste` event of CodeMirror: prevent the default only when converting; insert the answer at the
  cursor (one undo step).
- Tests: page test (the switch on `.md`, not on other text files), JS for the pure part.

### 4. Live check  ☐
- Pasting from a web page, a Gmail mail, a Word document, a spreadsheet (a table); on the phone (the switch fits).

## Decisions

- **D1 — where it converts:** *Proposed:* on the server, with the converter f17 builds (one converter, tested once,
  usable by MCP later). Alternative: in the browser (Turndown as a vendor library): no request, but a second
  converter with other results than the mail unpack.
- **D2 — the address:** *Proposed:* `POST /.markdown`, outside any repository (a dot name is never a repository's,
  as `/.mail`… is inside one). Alternative: `POST /{repository}/…/file.md?markdown` (ties it to a file it does not
  need).
- **D3 — limits:** *Proposed:* the upload size limit for the body; no repository access needed, only a login.
  Alternative: a smaller limit of its own (e.g. 1 MB), as pasted HTML is rarely larger.
- **D4 — the switch:** *Proposed:* a two-state toggle in the editor's toolbar, only for `.md` files, default
  **Text**, its last state kept in the browser (`localStorage`), so a user who pastes HTML often sets it once.
  Alternatives: per file opened (always Text at first, as 0.1); a second paste key (Ctrl+Shift+V as text, Ctrl+V
  converted), without a switch.
