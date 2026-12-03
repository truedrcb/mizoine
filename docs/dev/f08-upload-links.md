# f08 — Upload links (planned 2026-11-26)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f08 step N", "f08 D…".*

*Requested 2026-11-26:* agents in a chat app (Claude on the phone) cannot upload photos or documents over MCP (base64 is no way for a model, and it never has the bytes of a photo attached in the chat). MCP is not for binary uploads; the workaround: Mizoine gives a temporary HTTP upload address.

**How it is used:**
1. In the chat: "save this photo of the receipt in receipts/". The agent calls `create_upload_link(repository, folder, name?)`.
2. Mizoine answers with a link, e.g. `https://mizoine.example.org/.upload/k3J9…/`, valid 15 minutes. The agent shows it in the chat.
3. The person taps it on the phone: a small page with one button (the phone's picker: camera, gallery, files), no login. The photo goes straight from the phone to Mizoine, never through the chat.
4. The agent sees the file with `list_folder` and works with it (`read_file` shows a picture to the model, step 74).

The same link takes `curl -T photo.jpg <link>photo.jpg`, for any program that has the file (e.g. a code sandbox of the chat app, where its network allows Mizoine).

**Principles kept (BACKLOG):** plain files (the upload is an ordinary file in the folder, uncommitted, for `git diff`); one write path (`RepositoryFiles.write`, with its checks); the link only adds who may write, for a short time.

### 75. Upload links: the model  ☑
- `UploadLink`: a token (256 random bits, base64url), the user who made it, repository, folder, an optional fixed file name, the expiry, files left. In memory (D85).
- `UploadLinks`: create (limits of D84), find a valid one, count a use, forget expired ones. Time from a `Clock`, so tests need no waiting.
- Plain unit tests: valid until the expiry, not after; used up after its files; a fixed name takes one file; at most 20 open links per user; an unknown token and an expired one are the same "no link"; tokens differ and are never logged (only a short id).
- *Done 2026-11-27 (ub-mode):* package `uploads`: `UploadLink` (record; `toString` shows the id, never the token) and `UploadLinks` (in memory, every method synchronized: one writer). Token 32 random bytes in base64url (43 characters), a separate 8-hex id for logs. `reserve` takes a file before the write, `release` gives it back if the file is not written. **Found by its test:** a link was forgotten as soon as its last file was reserved, so a refused last upload could not give it back; now a used-up link stays until it expires, but is not found and does not count as open. 7 unit tests with a test clock.

### 76. The upload page and endpoint  ☑
- `GET /.upload/{token}/`: a page with the target ("Upload to notes/receipts/"), time left, the file picker (several files, or one with a fixed name), a line per file; plain JavaScript as the folder page (`folder.js`'s name check and NFC, D78).
- `PUT /.upload/{token}/{name}`: the body is the file, stored through `RepositoryFiles.write` **as the link's user**, so the grants are checked at upload time (D86); never over an existing file (412, as `If-None-Match: *`); `mizoine.max-file-size` as for every write (413).
- No login; the token is the permission. CSRF is not needed there (nothing a session allows; a cross-site page would need the token): only `/.upload/**` is exempt.
- Headers: `Referrer-Policy: no-referrer`, `Cache-Control: no-store`, `X-Robots-Tag: noindex`; the strict CSP as everywhere.
- An unknown, expired or used-up token, a name refused, a grant gone meanwhile: 404 with a page "This upload link is not valid (any more). Ask for a new one." Nothing is read or listed through a link: only the files uploaded with it are named on its page.
- Tests: upload as the link's user; a folder outside the user's grants refused when the grant was removed after the link was made; never overwrite; fixed name; files left; expiry (with the test clock); 413; curl-style `PUT` without the page; CSRF exempt only here; headers; the page under the strict CSP; MockMvc and an end-to-end flow in Node as for the folder page.
- OpenAPI: both endpoints.
- *Done 2026-11-27 (ub-mode):*
  - `UploadLinkController`: `GET /.upload/{token}/` (page `upload.html`, script `ui/upload/page.js` with `folder.js`'s `FolderActions` and `uploadOne`, never replacing) and `PUT /.upload/{token}/{name}` (201, 404, 412, 413). `UploadLinkService.upload` writes through `RepositoryFiles.write` as the link's user with `Precondition.CREATE_ONLY`; a refused file gives its use back.
  - Security: `/.upload/**` permitted without login, CSRF not asked there (`PathPatternRequestMatcher`; the first try with `getServletPath()` did not match under MockMvc, where the servlet path is empty).
  - **Gap found by a test:** without login, every other request below `/.upload/` (a `GET` of a file, `DELETE`, a move) fell through to the repository handlers with no user and failed with 500. A catch-all now answers 404: nothing is read, listed or changed through a link.
  - Headers `Referrer-Policy: no-referrer`, `Cache-Control: no-store`, `X-Robots-Tag: noindex` on every answer below `/.upload/`.
  - Tests: `UploadLinkPageTest` (8: no login, as its user; never overwrite or read; one name, a refused file does not count; a folder in the way, the folder gone; 15 minutes with a test clock; the grant checked again; only where the user may write; 20 per user) and `UploadLinkEndToEndTest` (`e2e/upload-link-flow.mjs`: link over HTTP Basic, then the real `folder.js` without cookie or token; asked to replace, still 412).

### 77. Creating links: MCP and HTTP  ☑
- MCP tool `create_upload_link(repository, folder, name?)`: only where the agent may write (as `write_file`); the answer is the link, its expiry and a sentence to pass on ("Open this link on your phone and choose the photo"). The description says to use it for photos, scans and documents the person has, instead of `upload_file`.
- HTTP `POST /{repository}/{folder}/?upload-link` (JSON `{"name": …}` optional) → `{"url", "expires"}`: the same rule, for API clients and tests (D87).
- The absolute URL from `mizoine.public-url` (as for OAuth); without it, the tool says it cannot make links (D89).
- Tests: as the agent only in its folders; no link above a grant; the URL from `public-url`; the limits of D84 answered with a message.
- README: a section "Upload links"; the MCP tool list.
- *Done 2026-11-27 (ub-mode):*
  - `POST /{repository}/{folder}/?upload-link` (hidden: one operation per path and method, described on the move, pinned in `OpenApiDocumentationTest`). As every `POST` without a `Destination`, it needs `Content-Type: application/json` to be free of CSRF (a cross-site form cannot send it); the body may be empty.
  - MCP `create_upload_link(repository, path, name?)`: the answer is the link and what to tell the person. `McpTools` gets the `UploadLinkService`.
  - `RepositoryFiles.checkWritableFolder` (the folder exists and the user may write in it, also through a link) and `isFileName`.
  - The URL from `mizoine.public-url` (trailing `/` removed); without it 409 / an error saying so.
  - The tool was written test first together with its code (not run red on its own).

### 78. Live check on the phone  ☑
- Claude on the phone, connected to Mizoine (step 35): "save this receipt in …", tap the link, take a photo, the agent finds it with `list_folder` and reads it. Notes in this step.
- *Done 2026-11-27 (by the user, live):* files uploaded from the phone through a temporary link. The reconnect after a restart showed the Connect problem of step 35 again: fixed there (2026-11-27).
- *Before (2026-11-27): to be done on the phone by the user.* Covered without the phone: the end-to-end flow on the real server (link as the agent's tool makes it, upload without login, never overwrite). To check: `mizoine.public-url` set on the server; reconnect the connector if Claude does not list `create_upload_link`; the camera picker on the phone; the photo found and shown by the agent.
- *Tools for steps 75–77:*
  - crapper: all below 10. `UploadLinkService.write` was 13.7 (CC 11, 72 %): the impossible results under one `default`, the name rule in `takes`, two tests (a folder in the way, the folder gone): now 8, 100 %.
  - dryer: nothing new.
  - mutator: no survivors (`UploadLinks`/`UploadLink` 26, the service and controller 16, `RepositoryFiles` 19, `McpTools` 124, `SecurityConfig` 17). Uncovered: annotation texts; `McpTools`' "too many" answer got a test, and so did the HTTP answer without a public address (409, no mutant there).

## Decisions

### Upload links (steps 75–78) — decided 2026-11-26
- **D82 — how a file from a chat gets into Mizoine:** **Decided 2026-11-26 as proposed:** a temporary upload link that the person opens in the browser (or a program sends the file to with `PUT`). Not chosen: base64 through MCP (`upload_file`, step 74: stays for agents that have the bytes, e.g. Claude Code; impossible from a chat); Mizoine downloading a URL the agent names (D80: it would reach the server's own network); email to Mizoine (a mail server of its own).
- **D83 — what a link allows:** **Decided 2026-11-26 as proposed:** uploading into one folder, nothing else: no reading, no listing, no overwriting (an existing name → 412). Files keep their own names (NFC, D78), or the one name the agent gave (then exactly one file). Alternative: a link per single file always.
- **D84 — lifetime and limits:** **Decided 2026-11-26 as proposed:** 15 minutes, at most 10 files per link (1 with a fixed name), each up to `mizoine.max-file-size`; at most 20 open links per user. Used up or expired, it is gone. Alternatives: single use always (a second photo needs a new link); longer (the link stays in the chat history).
- **D85 — where links are kept:** **Decided 2026-11-26 as proposed:** in memory, as the OAuth tokens (D18): no database; a restart ends all links (the agent makes a new one). Not chosen: signed links without state (they need a secret key file, and cannot count uses or be ended early).
- **D86 — as whom the file is written:** **Decided 2026-11-26 as proposed:** as the user who made the link (usually the agent), with that user's grants checked again at upload time; the person who taps the link needs no login. In Git the file is an uncommitted change like any agent write.
- **D87 — who may make links:** **Decided 2026-11-26 as proposed:** any user, where that user may write; through MCP (`create_upload_link`) and HTTP (`POST …/?upload-link`). Alternative: MCP only. Note: a person can also hand a link to someone else (a drop box for 15 minutes); the limits of D84 hold.
- **D88 — the token:** **Decided 2026-11-26 as proposed:** 256 random bits in base64url in the path (`/.upload/{token}/`); never written to logs (a short id instead); `Referrer-Policy: no-referrer`, `Cache-Control: no-store`. The link is in the chat's history: the short lifetime is what protects it.
- **D89 — the link's address:** **Decided 2026-11-26 as proposed:** from `mizoine.public-url` (set already where OAuth is used); without it, no links (the tool says so). Not chosen: the request's host (behind a proxy it may be wrong, as for OAuth).
