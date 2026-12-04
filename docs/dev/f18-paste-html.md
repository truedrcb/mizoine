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

### 1. The converter for everyone  ☑
- f17's `HtmlMarkdown` (our own on jsoup, f17 D6) moves out of the mail package to a package of its own, so the
  mail, the API and later imports share one converter (D1). Its tests move with it; behaviour unchanged.
- *Done 2026-12-04:* `com.gratchev.mizoine.markdown.HtmlMarkdown` (public `of` and `escaped`), `HtmlMarkdownTest`
  moved with it; `MailFolder` uses it from there. No change in behaviour: its 16 tests and the mail's tests pass
  unchanged. Pictures stay as f17 made them: only a mail's own (`cid:`) ones, so a paste keeps none (`data:` and
  pictures from the web left out).

### 2. The API  ☑
- `POST /.markdown` (D2): body `text/html`, answer `text/markdown`; any logged-in user (no repository is read or
  written); the size limit of an upload (D3); CSRF as every `POST`. 400 for an empty body, 413 too large, 401.
- OpenAPI as everywhere; `OpenApiDocumentationTest` first.
- *Done 2026-12-04:* `HtmlMarkdownController` (`POST /.markdown`, tag "Markdown"): 200 with `text/markdown;
  charset=UTF-8`, 400 empty or blank, 413 over `mizoine.max-file-size` (a body of exactly the limit passes), 415 not
  `text/html` (none, another type or one that cannot be read), 401. The body is read as UTF-8.
  - **Change from the plan:** no CSRF token (D5), so curl and scripts can use it as an API.
  - **Found on the way:** a mapping with `consumes`/`produces` would not do. A client that states no preference
    (no `Accept`, or `*/*`, as a browser's `fetch`) is taken to want HTML (`WebConfig`), and a request that does not
    fit falls to the move of `POST /{repository}/{*path}` (400). So the controller takes every request on
    `/.markdown` and checks the type itself, and the answer's type is set on it.
  - The type check of the CSRF rule (JSON) and this one are one helper, `MediaTypes.is` (dryer found the copy).
  - Tests: `HtmlMarkdownWebTest` (8: converted, nothing active, empty, the limit, only HTML, 401, no token with a
    session, other posts still need theirs), `MediaTypesTest`, `OpenApiDocumentationTest` (`post /.markdown`).

### 3. The switch and the paste in the editor  ☑
- `editor.html` / `editor/page.js`: the switch only for Markdown files; its setting remembered in the browser (D4).
- Pure JS (`node --test`): which paste is converted (HTML mode and `text/html` in the clipboard), the request, the
  fallback to the text.
- `page.js`: the `paste` event of CodeMirror: prevent the default only when converting; insert the answer at the
  cursor (one undo step).
- Tests: page test (the switch on `.md`, not on other text files), JS for the pure part.
- *Done 2026-12-04:* `ui/editor/paste.js` (pure; tests `src/test/js/paste.test.mjs`, 7):
  - `offersHtmlPaste` (Markdown files only);
  - `pasteMode` / `keepPasteMode` (`localStorage`, Text when it is switched off);
  - `pasteOf` (text, no HTML in the clipboard, or HTML);
  - `toMarkdown` (the request);
  - `pasted` (the Markdown without its last line breaks, so a word pasted in a line stays in it; on a failure the
    text and the reason, "Not logged in: pasted as text." and the like).
- The page:
  - `editor.html` has the switch, hidden; `page.js` shows it for Markdown files only, and in HTML mode takes the
    paste over (prevents the default) and inserts the answer at the cursor.
  - The field (CodeMirror, `tools/codemirror/entry.js`) gained `insert` (over the selection, one step of Undo,
    `input.paste`) and `onPaste` (a CodeMirror paste handler: a listener that prevents the default takes the paste
    over). The bundle was rebuilt from the locked versions: 191 bytes more, nothing else changed. The textarea
    fallback does the same.
- Tests:
  - `EditorPageTest.theSwitchForPastingHtmlWaitsForAMarkdownFile`.
  - `EditorEndToEndTest.pastedHtmlBecomesMarkdown`: the real `paste.js` against the real server with a browser's
    session and the browser's `Accept`, no token.
  - `PageToolbarTest` (the switch after Save and Reload); `IconButtonsTest` (icon, label and tooltip as every
    button).
- Untested, browser only (no test runs the page script or the bundle): the switch's clicks, the paste event,
  the insertion at the cursor.
- Mutation testing: `paste.js` 7 of 9 killed, the two left are `??` against `||` on lookups of non-empty
  strings (the same). The controller's are killed (the size boundary by its own case); the rest is the
  annotation's description text.

### 4. Live check  ☑
- Pasting from a web page, a Gmail mail, a Word document, a spreadsheet (a table); on the phone (the switch fits).
- *Live check 2026-12-04 by the user:* "works well".

## Decisions

- **D1 — where it converts:** **Decided 2026-12-04 as proposed** (the user: "implement f18"): on the server, with the converter f17 builds (one converter, tested once,
  usable by MCP later). Alternative: in the browser (Turndown as a vendor library): no request, but a second
  converter with other results than the mail unpack.
- **D2 — the address:** **Decided 2026-12-04 as proposed:** `POST /.markdown`, outside any repository (a dot name is never a repository's,
  as `/.mail`… is inside one). Alternative: `POST /{repository}/…/file.md?markdown` (ties it to a file it does not
  need).
- **D3 — limits:** **Decided 2026-12-04 as proposed:** the upload size limit for the body; no repository access needed, only a login.
  Alternative: a smaller limit of its own (e.g. 1 MB), as pasted HTML is rarely larger.
- **D4 — the switch:** **Decided 2026-12-04 as proposed:** a two-state toggle in the editor's toolbar, only for `.md` files, default
  **Text**, its last state kept in the browser (`localStorage`), so a user who pastes HTML often sets it once.
  Alternatives: per file opened (always Text at first, as 0.1); a second paste key (Ctrl+Shift+V as text, Ctrl+V
  converted), without a switch.
- **D5 — no CSRF token for the conversion:** **Decided 2026-12-04 in step 2; confirmed by the user the same day ("f18 D5 - yes").**
  `POST /.markdown` needs no token, from an API client (Basic) or a browser session alike: it reads and writes
  nothing, so a forged request gains nothing, and another site cannot read the answer (no CORS). Without this, a
  `POST` with Basic needs the token too (f02 D11), and curl or a script could not use the API. Only this address
  is exempt: every other `POST` still needs its token (tested). Alternative: the token as for every `POST` (as
  planned): the editor works the same, API clients cannot use it.
