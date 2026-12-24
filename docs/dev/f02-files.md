# f02 — Files: read and write (planned 2026-11-19)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f02 step N", "f02 D…".*


Requested 2026-11-19:
- read, create, replace and delete files with standard HTTP;
- logged-in users only, with the existing folder grants (a grant allows reading and writing);
- usable by AI agents and by a future JavaScript UI.

Options and recommendations: [docs/technology-decisions.md](../../docs/technology-decisions.md) (T1 file API, T2 AI connection, T3 UI). Steps 28–32 follow T1 (decided: REST on the file URLs) and need D10–D15 below. Steps 33–35 implement T2 (decided: remote MCP with OAuth, for agents on the smartphone). Steps 36–37 build the browser UI and a plain text editor (T3, T3.1 decided); step 39 adds CodeMirror 6 later.

Rules for all of them:
- same 404 as today for unknown, hidden or not granted paths (D2, D3);
- folders above a grant (D4) stay read-only;
- every endpoint annotated for OpenAPI (smoke test in `OpenApiDocumentationTest`);
- writes never touch `.git` or any hidden name.

### 28. Download a file  ☑
`GET /{repository}/{path}` without trailing slash: a file → its content, a folder → redirect to `…/` (as now).
- **Red:**
  1. `GET` of a granted file → 200, the exact bytes, `Content-Type` from the file name (unknown → `application/octet-stream`).
  2. File responses are safe in the browser: `Content-Security-Policy: sandbox`, `X-Content-Type-Options: nosniff`; HTML, SVG, XML, JavaScript and unknown types with `Content-Disposition: attachment` (D10).
  3. `ETag` and `Last-Modified`; `If-None-Match` → 304; `Range` → 206; `HEAD` without body.
  4. Hidden files, files above a grant, files outside the grants, missing files, links leading outside the root → 404, the same for all; file URL with trailing slash → 404.
  5. Non-ASCII and special names (`a <b>.md`, `Rücksendeportal.pdf` in NFD) download by their encoded URL.
- **Green:** in `RepositoryController`: return a `Resource` (Spring gives `Range` and `HEAD`); `RepositoryPaths.resolveFile` with the same checks as folders.
- The HTML listing links file names (removes the "names only" decision of step 26).
- *Done 2026-11-23 (ub-mode), with findings:*
  - **Redesign of the controller:** `Target` is now a sealed type (`Problem`, `Redirect`, `Folder`, `File`), so each request has exactly one answer; before, a record carried an optional redirect next to the listing data.
  - **Routing by `Accept`:** the HTML and JSON methods (`produces`) answer for files too: a browser navigates with `text/html`, a JSON client gets the raw `.json`. A third method without `produces` answers every other `Accept` (`image/*`, `text/markdown`, …), for files only; a folder there → 406.
  - **Types:** Spring's type table has no `.md` and no `.yaml`, so Markdown would always be downloaded. `FileDownload` has its own small table (`md`, `markdown` → `text/markdown`; `yaml`, `yml` → `application/yaml`), then Spring's.
  - **Inline is an allow-list** (images except SVG, audio, video, PDF, plain text, Markdown, CSV, JSON, YAML); everything else is `attachment`. The file CSP is the application's CSP plus `sandbox` (`SecurityConfig.FILE_CONTENT_SECURITY_POLICY`). Spring Security keeps the header that the controller set (checked live).
  - **ETag:** strong, from size and modification time in nanoseconds. 304, 206 and `HEAD` come from Spring.
  - **`HEAD`:** MockMvc does not drop the body (Tomcat does), so the test checks only the headers; the empty body was checked live with `curl -I`.
  - **Coverage:** JaCoCo 0.8.16 added to the build (`target/site/jacoco/jacoco.xml`, needed for Java 25). Uncovered new lines got behaviour tests. Left uncovered: the `catch` for a file removed between the check and the read (a race, no honest test).
  - **ub-mode tools** (crapper, dryer, mutator) could not be installed: running them was blocked by the permission system. See "Quality gates (ub-mode)" in CLAUDE.md.
  - **Live:** the jar with a test repository, `curl -I` and `curl`: `text/markdown`, `inline`, CSP with `sandbox`, `nosniff`, ETag, exact bytes.
  - *Bug fix 2026-11-23:* Russian text in `.md` showed as `Ð¼Ð¾Ð¹ Ð´Ð¾Ð¼` instead of `мой дом`. Text was sent without charset, and browsers then read it as Windows-1252, two characters per UTF-8 byte pair. Now every `text/*` type is sent with `charset=UTF-8` (`FileDownload.withCharset`); other types unchanged. Red: `FileDownloadTest.textIsDeclaredAsUtf8`. Files in another encoding than UTF-8 would now show wrongly; for a Markdown knowledge base UTF-8 is the norm.

### 29. Writing prerequisites: CSRF for API clients  ☑
- **Red:**
  1. `PUT` / `DELETE` with HTTP Basic and without CSRF token are not rejected by CSRF (before: 403).
  2. With a session cookie and without token → 403; with the token in the `X-CSRF-TOKEN` header → passes (D11).
  3. `POST` with HTTP Basic and without token → still 403.
- **Green:** `SecurityConfig.isApiClientWrite`: CSRF is not required for `PUT` / `DELETE` with an `Authorization` header.
- *Done 2026-11-23 (ub-mode), with findings:*
  - **`POST` is not exempt:** browsers also send a cached Basic login on cross-site form posts. Only `PUT` and `DELETE` are, which cross-site forms cannot send (and there is no CORS).
  - **A `PUT` without any credentials** has no `Authorization` header, so CSRF answers first with 403. An API client always sends credentials; with a wrong password it gets 401 (`FileWriteTest`).
  - **The size limit (planned item 3) moved to step 30:** it needs the `PUT` handler.
  - `ApiClientCsrfTest` writes to a folder that does not exist (`/notes/no-such-folder/`): requests that pass CSRF get 409 and never write into `src/test/resources`.

### 30. Create or replace a file  ☑
`PUT /{repository}/{path}`; the body is the new content.
- **Red:**
  1. New file → 201 with `Location` and `ETag`; existing file → 204 with the new `ETag`; content exactly the body bytes.
  2. `If-Match` with the current `ETag` → written; with an old one → 412, file unchanged. `If-None-Match: *` on an existing file → 412 (D13).
  3. Atomic: a reader during the write sees the old or the new content, never a part; the temporary file is hidden and removed after errors.
  4. Missing parent folder → 409 (D14).
  5. Not writable: hidden names, folders above a grant, outside the grants, `.git/…`, names with `%`, links leading outside the root → 404; a folder at that path → 409.
  6. Works with HTTP Basic (AI agents, curl); HTML page unchanged.
- *Done 2026-11-23 (ub-mode), with findings:*
  - **`RepositoryWriter`** does all writes and answers with a sealed result (`Created`, `Replaced`, `PreconditionFailed`, `ParentMissing`, `IsFolder`, `NotFound`, `TooLarge`); `FileWriteController` only maps results to status codes.
  - **Atomic:** the body is streamed into a hidden temporary file in the target folder (`.mizoine-upload-…`), then moved over the target with `ATOMIC_MOVE`; the temporary file is removed after every outcome, also after a broken upload (tested with a failing stream).
  - **One writer at a time:** the version check and the move run under one lock, so two clients with the same `If-Match` cannot both win. Editors outside Mizoine cannot be locked; the ETag still sees their changes.
  - **Size (D12, was item 3 of step 29):** `mizoine.max-file-size`, default 100 MB. A known `Content-Length` over the limit → 413 before reading; otherwise counted while streaming (chunked uploads, checked on a real server in `FileApiServerTest`).
  - **Permissions:** a replaced file keeps its POSIX permissions; a new one gets the usual ones (umask). A plain temporary file would be readable only by the owner.
  - **Symbolic links:** a link to a visible file inside the root is written through to that file; any other link → 404.
  - **Shared pieces** (one decision in one place): `GrantedRepository` (repository + access, or the one 404) and `RepositoryUrls` (path ↔ segments, encoded URLs), used by both controllers.
  - **Writable** = inside a granted folder and not hidden (`RepositoryAccess.canWriteIn`); folders above a grant stay read-only (D4).
  - The planned "a reader during the write sees old or new" test was not written: `ATOMIC_MOVE` gives it, and a timing test would be flaky. The no-leftover tests cover what can be checked.

### 31. Create a folder  ☑
`PUT /{repository}/{path}/` (trailing slash = folder, as in the Solid Protocol; empty body). Folders are created only explicitly (D14).
- **Red:**
  1. → 201 with `Location`.
  2. Existing folder → 204, nothing changes (PUT is idempotent). With `If-None-Match: *` → 412, as for files.
  3. Missing parent → 409 (D14, as WebDAV `MKCOL`). A file at that path → 409.
  4. A body → 415 (as WebDAV `MKCOL`: a folder has no content).
  5. Same "not writable" cases as step 30.
- *Done 2026-11-23 (ub-mode):* `RepositoryWriter.createFolder` with its own result type (`Created`, `Exists`, `PreconditionFailed`, `ParentMissing`, `FileInTheWay`, `NotFound`). A body, also a chunked one, → 415 (real server). The repository root → 409.

### 32. Delete a file or an empty folder  ☑
`DELETE /{repository}/{path}`, or `…/` for a folder. Folders are removed only explicitly and only when empty (D15).
- **Red:**
  1. File → 204; `If-Match` → 412 if it changed.
  2. Empty folder → 204. Folder with content → 409 with a short reason (D15, as the Solid Protocol), nothing deleted.
  3. A folder whose only content is hidden (`.git`, `.gitkeep`, …) counts as not empty → 409: the user cannot see what would be lost.
  4. The repository root and the top of a grant (the user's own granted folder) → 409.
  5. `DELETE` of a file URL with trailing slash, or of a folder URL without → 404 (the type must match the URL, D5).
  6. Same "not writable" cases as step 30; missing → 404.
- *Done 2026-11-23 (ub-mode):* `RepositoryWriter.delete` with its own result type (`Deleted`, `NotEmpty`, `PreconditionFailed`, `NotFound`). A symbolic link is removed, never its target (file and folder links tested). The top of a grant is recognized by `RepositoryAccess.isGrantedFolder` → 409, before the write check (which would give 404 there).

### 33. MCP endpoint for agents  ☑
T2 decided 2026-11-19: remote MCP in Mizoine, so that Claude (also on the smartphone) and other agents store and retrieve knowledge.
- Tools return files raw, exactly as stored: `read_file` gives the Markdown text, never rendered HTML (step 38 renders only for browsers).
- `/mcp` over Streamable HTTP, with tools built on the same file service as steps 28–32 and the same grants: `list_repositories`, `list_folder`, `read_file`, `write_file`, `create_folder`, `delete`.
- Tool descriptions tell the agent that writes are plain files that a human reviews with `git diff` and commits.
- Login in this step: HTTP Basic, for Claude Code (`--header`), the MCP Inspector and tests. OAuth follows in step 34.
- The agent is a normal user in `users.yaml` with grants only to its folders (e.g. `agent: [knowledge, inbox]`), so hiding and limits come from the existing rules.
- **Red** — an MCP client in the test (Java MCP SDK) against the real server:
  1. `tools/list` shows the tools with descriptions.
  2. The agent user lists, reads and writes in its folders; content round-trips byte for byte (Markdown, non-ASCII).
  3. Paths outside its grants, hidden names, `.git`, `..`, links leading outside: an error without details, the same for "missing" and "not allowed" (D2).
  4. Without login → 401.
- Library (D16): Spring AI's MCP server, or the Java MCP SDK directly; decided by what supports Spring Boot 4 at the time.
- *Done 2026-11-23 (ub-mode), with findings:*
  - **D16 decided:** the official MCP Java SDK 2.2.0 (`mcp-core` + `mcp-json-jackson3`, fits Spring Boot 4 and Jackson 3), without Spring AI.
    - Stateless Streamable HTTP: `HttpServletStatelessServerTransport` as a servlet at `/mcp`, no MCP sessions.
    - Spring AI 2.1 would also work, but brings a framework for one endpoint.
  - **Redesign first** ("do not bolt it on"): the file rules lived in the HTTP controllers. New `RepositoryFiles` is the one place for what a user may do: list repositories and folders, read text, write, create folder, delete. It works with usernames; "not visible" is its own exception (`NotVisibleException`: 404 for HTTP, a tool error for MCP).
    - `FileWriteController` uses it; `GrantedRepository.find` returns an `Optional`.
    - Deleting the top of a grant is a result of its own (`DeleteResult.IsGrantedFolder`), so MCP gets the same rule.
    - `TextFile` (valid UTF-8, up to 2 MB, D21) moved out of `MarkdownPage`; both the Markdown page and `read_file` use it.
  - **Tools** (`McpTools`): `list_repositories`, `list_folder`, `read_file` (raw, never rendered), `write_file` (optional `if_match`), `create_folder`, `delete`. They are adapters over `RepositoryFiles`; descriptions tell the agent that a human reviews with `git diff`; error texts say what to do ("create it with create_folder first").
  - **Login and CSRF:**
    - The user comes from the request that Spring Security's filters already checked (`contextExtractor`).
    - `POST /mcp` with `Content-Type: application/json` needs no CSRF token: cross-site forms cannot send JSON, a text/plain form post gets 403 (tested).
    - Without credentials the answer is **401, not 403**: found in the live check; chat apps need the 401 to find the OAuth login (step 34).
  - **Other changes:** `mcp` is a reserved repository name. The common API description mentions `/mcp` (not a controller, so not listed).
  - **Tests:** `McpEndpointTest`, 19 tests with the SDK's own client against the real server. The agent (test user guest, grants `knowledge` and `inbox`) lists, reads byte for byte and writes; it sees nothing else; the same "Not found" for missing and not allowed; an old version is not overwritten.
  - **Live** (jar + curl, JSON-RPC): initialize, `tools/list`, `write_file`, `read_file` outside the grant → "Not found"; no warnings in the log.
  - **Make it right (2026-11-24):**
    - CRAP from JaCoCo showed `McpTools.createFolder` at 10.7: only the success cases were tested.
    - `McpToolsTest` (8 tests, no server: the real `RepositoryFiles` on a temporary folder) now checks every answer of every tool: parent missing, file in the way, folder exists, not empty, granted folder, too large, not text, missing argument.
    - It found two different "Not found" texts (the folder's '/' lost in one): now the tool always repeats the agent's path.
    - `OAuthConfigTest`: OAuth without `mizoine.public-url` stops the start with a clear message.
    - None at CRAP 10 or more.


### 34. OAuth for chat apps  ☑
What Claude's "custom connector" (and other chat apps) need to log in.
- Mizoine becomes an OAuth 2.1 authorization server (Spring Security's authorization server) and protects `/mcp` with its tokens (resource server).
- Discovery:
  - `/.well-known/oauth-protected-resource` (RFC 9728);
  - authorization server metadata (RFC 8414);
  - `401` on `/mcp` with `WWW-Authenticate: Bearer resource_metadata=…`.
- One client from the configuration (D17): client ID, secret (only a hash stored), allowed redirect URIs (Claude's callback). It is entered in Claude as "your own OAuth client". Dynamic client registration later, if other agents need it.
- Authorization code with PKCE. The login page is the existing form login; the agent user logs in (D19).
- The token stands for that user: the same grants as the user. Tokens kept in memory (D18).
- **Red:**
  1. Metadata endpoints and the 401 challenge.
  2. The full code + PKCE flow in a test gives a token; with it, `/mcp` works as the agent user, with only its grants.
  3. A wrong secret, a wrong redirect URI, a missing PKCE verifier, an expired or foreign token → rejected.
  4. User removed from `users.yaml` → its tokens stop working.
- *Done 2026-11-23 (ub-mode), with findings:*
  - **Spring's authorization server and resource server** (Boot 4.1 starters with the `security-` prefix), configured by Mizoine in `OAuthConfig`, only when `mizoine.oauth.client-id` is set.
    - **D17:** one client from the settings, secret only as bcrypt hash; code + PKCE required, no consent page, no client registration endpoint.
    - **D18:** signing key and authorizations in memory; access tokens 1 h, refresh tokens 30 days.
    - **D19:** Mizoine's own login form, the agent user logs in.
  - **`mizoine.public-url` is required with OAuth:** issuer, resource and metadata must name the public address; behind the user's nginx the request's host is `localhost`.
  - **Tokens:** a JWT is valid at Mizoine only if all of these hold:
    - signature, time and issuer are right;
    - the audience is `<public-url>/mcp` (set by a token customizer);
    - its user still exists in the users file, so removing the user stops its tokens.
  - **Discovery:**
    - Spring Security 7 already serves the protected resource metadata (RFC 9728); my own controller for it was removed again ("Subtract"). The built-in endpoint gets the public address, and loses the claim `tls_client_certificate_bound_access_tokens: true` (tokens are not bound to client certificates).
    - A 401 at `/mcp` carries `WWW-Authenticate: Bearer resource_metadata="…"` (`McpOAuthEntryPoint`).
  - **Root cause found:** Spring Boot's authorization-server auto-configuration creates its own key and `JwtDecoder` whenever the starter is on the classpath. The first version took "a `JwtDecoder` exists" as "OAuth is on", which broke every context without OAuth. Now the setting decides (`MizoineProperties.oauthEnabled()`), and Boot's OAuth auto-configurations are excluded (no key generated without OAuth).
  - **Tests:** `OAuthTest`, 10 tests on a real server.
    - Discovery: both metadata documents, and the 401 with its pointer.
    - The whole flow as phone and chat app: authorize → login page → agent logs in → code → token with PKCE → MCP with the agent's grants only. Renewal with the refresh token.
    - Refused: wrong client secret, unregistered redirect URI, missing PKCE verifier, forged token, user removed.
  - **Live** (jar with the settings as command-line options): metadata with the public address, 401 with `resource_metadata`, authorize → `/login`; no warnings.
- *Decided with this step:* D17, D18, D19 as proposed.
- *Option 1, 2026-11-24 (requested): several OAuth clients.*
  - `mizoine.oauth.clients` is a list (`MizoineProperties.Client`: id, secret, redirect URIs); `OAuthConfig` registers each.
  - Checked at startup, with messages naming the setting: each client needs an id, a bcrypt hash as secret (plain text refused) and at least one callback; ids unique.
  - The single-client settings (`client-id`, …) are gone without a compatibility layer: they were never committed.
  - **Tests:** `MizoinePropertiesTest` (binding, four invalid cases, a duplicate id); `OAuthTest` with two clients: the second app connects with its own client; one app's secret does not work for the other; one app's callback is not allowed for the other.
  - **A runtime deprecation the compiler cannot see**, caught by the "starts without warning" tests: Hibernate Validator warns that `@Valid List<Client>` is deprecated; now `List<@Valid Client>`.
  - **Red not seen** for the two-client tests (written after the change). Instead a manual mutation test: registering only the first client makes `eachConfiguredAppConnectsWithItsOwnClient` fail.


### 35. Connect Claude from the smartphone  ☐
- README section "Connect an AI agent":
  - create the agent user and its grants;
  - configure the OAuth client;
  - on claude.ai: Connectors → add a custom connector with `https://<host>/mcp` and the client ID/secret → Connect → log in as the agent user;
  - it then works in the Claude mobile app.
- nginx: `/mcp` without response buffering (streaming); `/.well-known/` passed through.
- Check live with the real server behind Cloudflare: from the Claude app on the phone, store a note, read it back, and see it as a new file in `git status` on the server.
- *2026-11-23:* the README section "Connect an AI agent (MCP)" is written (agent user, Claude Code with Basic, Claude on web and phone with OAuth, restart, Cloudflare). nginx needs nothing special for `/mcp`: the stateless endpoint answers with JSON, not a stream. **Open: the live test from the Claude app on the phone** against the real server behind Cloudflare.
- *2026-11-24:*
  - README: a check before Connect (the RFC 9728 metadata and the 401 of `/mcp` must name the public address).
  - **Security review of the write operations**, asked for with this step.
    - Tests added:
      - `WritePermissionMatrixTest` (unit, through `RepositoryFiles`, the layer HTTP and MCP share). Write, create folder, delete and move in both directions are tried against every kind of forbidden place: above a grant, beside it, other repositories, the root, hidden names, `..`, absolute paths, and links out of the repository and to non-granted folders. Each case must be refused with nothing changed on disk (a snapshot of the whole temporary tree). A control test checks that everything inside the grants works.
      - `UnsafeWriteUrlTest` (real server). PUT, DELETE and move with the encoded traversal forms of `UnsafeUrlTest`, in the URL and in the `Destination` header: each gives 400 or 404 and changes nothing.
    - **Found and fixed: a symbolic link inside a granted folder that points to a non-granted folder of the same repository led around the grants.**
      - It worked for reading, listing, writing, creating folders, deleting and moving there.
      - Cause: the grants were checked on the requested path only, while the file system follows the link. `RepositoryPaths` only kept real paths inside the root and not hidden.
      - Fix, one rule in one place: the grants must hold for the requested path *and* for where it really leads. `RepositoryPaths.realSegments` follows links as far as the path exists. `RepositoryFiles.mayEnter`, `readable` and `mayWriteIn` check both, and `RepositoryController` reuses them. Listings hide such links.
      - Links to granted places keep working.
    - Untested branch: the `catch` in `RepositoryPaths.realRoot`. The root would have to vanish between resolving a path below it and resolving the root itself, a race.
    - CRAP of the changed methods ≤ 6, branch coverage 100 %.
- *Refactored 2026-12-24 (after the review of the whole code; nothing changes for a user):*
  - **The access rule has one place, `GrantedRepository`:** `mayEnter`, `readableFile`, `readableFolder`, `mayCreateIn`,
    `mayChange`, `visibleFolders`, `visibleFiles`, `isBare`. Before, they were static in `RepositoryFiles`, and every
    caller passed the pair of configuration and access. `FolderLister` makes the listing; `RepositoryFiles` keeps the
    operations (from about 650 to 500 lines).
  - **The MCP tools share `McpTool`** (declaring, arguments, errors), `search` and `list_tags` too, and `ToolArgument` for
    their JSON schemas. The tool list agents get is the same as before (compared between the two jars).
  - `JsonAnswer` in place of the same method in six controllers.
  - Crapper highest 9.0; dryer only the known pairs in `GitController` (pull/push, stage/unstage); mutator on the four new or rewritten classes: 25 of 31 killed by the fast tests; for the other six `ToolArgumentTest` was added (what is required), and `InboxTest` kills `isWritableFolder`.
- *2026-11-24, live test:* the phone reaches Mizoine's MCP, but the first Connect failed. It only worked after logging in to the Mizoine UI first, in the desktop browser and again in the phone's browser.
  - Cause: the pages' CSP `form-action 'self'`. Browsers apply it also to the redirects after a form is sent: login form → `/oauth2/authorize` → `https://claude.ai/api/mcp/auth_callback`, and the last step was blocked. Already logged in, the authorize step is a plain navigation without a form, which is why the workaround helped.
  - The test's HTTP client does not enforce CSP, so `OAuthTest` passed.
  - Fix: `form-action` also allows the origins of the configured `redirect-uris` (`SecurityConfig.contentSecurityPolicy`). Without OAuth the policy is unchanged.
  - Tests: `OAuthTest.theLoginFormMayLeadOnToEachAppsCallback`, `ContentSecurityPolicyTest`.
  - **Open: re-check live after deploying.** Remove the connector, add it again, and Connect without logging in to the UI first. Then tick the step.
- *2026-11-27, live: the same symptom after a restart of Mizoine.* claude.ai had to connect anew (tokens in memory, D18, as expected); the Connect only finished after logging in to Mizoine in the browser first.
  - **Cause, again `form-action`:** the 2026-11-24 fix allowed the origins of the configured callbacks. But browsers check every redirect after the form, also the ones the chat app's callback makes itself (to an address not in the list), so the chain could still be blocked. Allowing origins chases the app's own redirects.
  - **Fix at the root:** after the login form, a saved OAuth authorization is no redirect any more: `LoginSuccessHandler` answers with Mizoine's own small page ("Logged in. Continue"), which goes on with `<meta http-equiv="refresh">` (and a link) as a plain navigation; `form-action` covers only form submissions and their redirects. Every other login redirects as before (302, relative). The CSP is one constant again, `form-action 'self'`, without the callbacks' origins; `ContentSecurityPolicyTest` (which tested the list of origins) is removed.
  - Tests (red first): `OAuthTest.tokens` (the login answers 200 with the continue page and no `Location`; the page leads to `/oauth2/authorize?…`; from there to the callback), `OAuthTest.formsPostOnlyToMizoineItself` (`form-action 'self'` only).
  - Tools: crapper all below 10 (`LoginSuccessHandler.onAuthenticationSuccess` 4); dryer nothing new; mutator 25 of 26 killed in the group's tests; the survivor (the editor's script requests are no page to return to, step 37) is killed by `EditorPageTest`, checked by hand.
  - **Open: re-check live after deploying** (as above).
- *2026-11-24, review after commit 61d9852:*
  - **Two more ways around the grants through links, found and fixed.**
    - Writing to a link to a file wrote through to that file, while only the link's folder was checked: `granted/link-secret` → `private/secret.md` was overwritten.
    - A granted folder reached through a link (`granted/link-here/empty/` with `link-here` → `granted`, with `granted/empty` also granted) could be deleted or moved; only the requested path was compared with the grants.
  - **Fix: each operation checks the place it really touches.**
    - Reading and writing follow every link: `RepositoryPaths.realSegments`.
    - Deleting and moving act on the entry itself, a link stays a link: the new `RepositoryPaths.realEntry`.
    - `RepositoryAccess.canChange(entry)` is the rule "the entry's folder is writable".
    - `RepositoryFiles.holds(rule, requested, real)` applies a rule to both paths; the root and grant tops are recognized on both paths too.
    - The pre-check before an upload or creating a folder (`checkWritable`) is the same as for writing, so HTTP and MCP answer alike.
  - MCP: an `if_match` that is not text gave an internal error (`ClassCastException`); now the tool error "Not a text: if_match".
  - Simplified:
    - `RepositoryWriter.delete` uses `entry()`, as `move` does;
    - `McpTools` builds the destination text with `where()`.
  - Uncovered branches, unchanged, and why:
    - MCP switch arms for results these tools cannot get (create-only, `If-Match` on delete);
    - a move across file systems;
    - disk-error `catch` blocks.


### 36. Browser UI: one frame for all pages  ☑
*Rewritten 2026-11-27, with what steps 37–77 built.* Upload (step 72), rename and delete of files (73), Edit and New file (71) are done; no UI library (D79): server pages (Thymeleaf) and small plain JavaScript modules, tested in Node.

**What there is (each view its own URL, BACKLOG "Every object has an address"):**

| URL | View | Actions |
|---|---|---|
| `/` | your repositories | search all |
| `/{repo}/…/` | folder | subfolders and files, tags; where writable: Edit, New file, Upload, Rename, Delete; search; Up; Git (root only) |
| `/{repo}/…/note.md` | Markdown page | Folder, Raw, Edit |
| `/{repo}/…/other.ext` | the file itself | inline (pictures, PDF, text) or download (D10) |
| `/ui/editor.html?file=…` | editor | Save, Reload; Page, Folder |
| `/{repo}/.search?q=…`, `/.search?q=…` | search | tags as links, pages |
| `/{repo}/.tags/` | tags in use | links to their search |
| `/{repo}/.git/` | Git | stage, unstage, commit, pull, push |
| `/{repo}/.search/index`, `/.search/index` | index state | reindex, update |
| `/.upload/{token}/` | upload link | pick files (no login) |

**What is missing for convenient work (found by going through the pages):**
- No common frame: every page has its own few links; deep in a repository there is no way back to the start or the repository root but "Up" step by step; the file pages do not show where they are; **no logout anywhere**; no "logged in as".
- Folders cannot be created, renamed or deleted in the browser (the API can: `PUT …/`, move, `DELETE …/`). Files cannot be moved to another folder, only renamed.
- The listing shows names only: no size, no date, no kind; nothing tells a picture from a text file before clicking.
- A Markdown page does not show its folder's tags; tags are edited only as the `.tags` file.
- No "copy link" for the object on screen, though its URL is the permalink.
- Upload links (step 75) can be made only by an agent or the API; from a computer to the phone would need a QR code.
- The editor saves only with the button (no Ctrl+S); errors (404, 500) are Spring's plain pages without a way back.
- The Git page is reachable only from the repository root, and nothing shows that there are uncommitted changes.

**Rules for all of it (kept from BACKLOG and the decisions so far):**
- **Every view has its own URL** and opens directly from a bookmark, a note or a chat; after a login it leads straight there (as now). Search terms and pages: in the query (`?q=`, `?offset=`), never only in the browser.
- **Windows are independent:** no state shared between tabs (no `localStorage` for content or navigation; BACKLOG: each window works on its own object); a dialog is no view and needs no URL; after an action the page shows the new state of its URL (reload), never an old picture.
- **Nothing is overwritten unknowingly:** the editor's `If-Match` (D20), uploads and New file create-only, rename and move never overwrite (D30).
- **Works without JavaScript for reading** (links, pages); the actions need it. On the phone first: the frame and the actions fit a narrow screen, buttons large enough to tap.
- **The same API as curl and the agents:** the browser UI adds no endpoint of its own; what it does, the API can do (principle "automation is transparent").

**Later input, not part of these parts (2026-11-27):** the display concept "a repository like a ticket system" in [BACKLOG.md](../../BACKLOG.md) §4: a folder shown with its `README.md` as description and its subfolders as comments or attachments, with no fixed levels. With it, the **folder page layout** (BACKLOG §4): a default layout for any folder (title and menu; `README.md` rendered; previews (first lines) of the other Markdown files, by name; previews of pictures, documents and subfolders), and special layouts chosen by the folder's own `layout:…` tag; the repository's root with its own layout (README and a tree). To plan on its own; the frame (36a) is the default layout's "title / menu", and the fuller listing (36e) should be built so that it can become its previews part.

**The parts, each one done and checked before the next (red first, as always):**
- **36a. The frame (D90):** one Thymeleaf fragment for the server pages, the same markup in the editor and upload pages:
  - a top bar: "Mizoine" (to `/`), the place as breadcrumbs (repository / folder / folder / file, each a link to its URL), a search field for this repository (all repositories on `/`), the user's name and **Log out** (a `POST /logout` form with the CSRF token);
  - Git status where the user has Git access: a link "Git" with the number of changed files (from `GitStatus`, only for the root of the working tree, D33), on every page of the repository;
  - **Copy link** for the object on screen (its URL, as is; `navigator.clipboard`, falls back to selecting the text).
  - Tests: the frame's links on each page type (start, folder, Markdown, search, tags, Git, index, error); breadcrumbs encoded as the URLs are (non-ASCII, spaces, `#`); no Git link without Git access; logout logs out and needs the token.
- **36b. Error pages (D91):** 404 and 500 in the frame, saying what is known without revealing more (D2: "not found or no access"), with links to the start and, if the repository is known and visible, its root. 403 for a missing CSRF token: "the page was open too long, reload it".
- **36c. Folders in the browser** *(asked again 2026-11-27: create and delete folders, also in the root's tree of BACKLOG §4)*: **New folder** (as New file: a name, `PUT …/name/`, then that folder opens), **Rename** and **Delete** for subfolders (Delete only when empty, D15, with D70's `.tags` rule; a folder with content says so). In the same `folder.js`, tested in Node; end to end as step 73.
- **36d. Move (D92):** *Note 2026-11-27: moving folders is rare, so one plain way is enough, low priority; moving out of an inbox is a special case, planned separately (BACKLOG §4).* Rename takes a path too: a plain name stays in the folder, `archive/plan.md` or `../done/` moves (step 41: `POST` with `Destination`, never overwriting). The path is shown resolved before it is sent ("Move to notes/archive/plan.md?").
- **36e. A fuller listing (D93):** size, last change and kind (folder, text, picture, PDF, other) for each entry, from the listing JSON (new fields, nothing taken away); always by name (BACKLOG §4: the date goes into the name where it matters, no hidden order); on the phone a compact line per entry with the actions behind one "⋯" button.
- **36f. Tags in the pages (D94):** the Markdown page shows its folder's tags (links to their search); the folder page edits its tags with a small field (add, remove, statuses as `key:value`), through `PUT ?tags` (checked, D65); the vocabulary of step 65 as suggestions where search is on.
- **36g. Upload link from the browser (D95):** "Upload from phone" on the folder page makes a link (`POST ?upload-link`) and shows it with a **QR code** to scan with the phone's camera, its expiry and Copy link.
- **36h. Small editor comforts (D96):** Ctrl+S / ⌘S saves (the same Save, `If-Match`); the frame's breadcrumbs instead of the two links; the title says when there are unsaved changes ("• plan.md").
- **36i. Look (D97):** one stylesheet for all pages; light and dark by the system setting (`prefers-color-scheme`); no web fonts, no external resources (CSP `'self'`); readable on the phone first.
- **Checked live** after each part on the phone and on a computer, as for steps 39 and 72.
- *Done 2026-11-30 (ub-mode), parts 36a–36i:*
  - **36a, 36b:** package `pages`: `Frame` and `FrameInterceptor` (a `HandlerInterceptor`: every server view gets the frame in its model, no controller builds it; not the upload link's page). The place from the URL; a repository named only if the user may see it (`RepositoryFiles.visible`), on an error page only the repository, never the rest of the path (D2, D91). Git (n) from `GitStatus.changes()`. Fragment `fragments/frame.html` (Log out with the CSRF field), `ui/frame.js` (Copy link). `templates/error.html` for every status (404, 403 "reload the page", 500, other). The per-page links the frame replaces are gone (folder: All repositories, Git, Up, its search form; search, tags, index, Git pages: Files/Search/All repositories; start: its search form); four tests changed with them (`GitPageTest`, `GitStatusPageTest`, `RepositoryListingTest` ×2: the Git link is now on every page of the repository, the way back the breadcrumbs).
    - **Found by a test:** the crumb "Search" on `/notes/.search/index` led to `/notes/.search/`, not the search page `/notes/.search`.
    - Error pages tested on a real server (`ErrorPagesTest`): MockMvc does not forward to them.
  - **36c, 36d:** `folder.js`: `checkFolderName`, `createFolder`, `moveTarget` (a name stays, a path moves: relative, `..`, `/` from the root, never out of the repository), `renameBy` (refused, nothing to do, or a move only after "Move to …?"); `rename`/`remove` for folders (`not-empty`). `page.js`: New folder, Rename and Delete for files and subfolders behind one "⋯" (`<details>`). End to end in `FolderEndToEndTest` (New folder, again, a file moved into it by path, a full folder not deleted).
  - **36e:** `FolderListing.details` (size, modified, kind; `JsonInclude.NON_NULL`: a folder has no size); the page shows "12 KB · 2026-11-30 14:05" and the kind as a class; `RepositoryController.size` (`FileSizeTest`).
  - **36f:** the Markdown page shows its folder's tags (read from the file's real folder: a readable file lies inside a grant, D68); the folder page's `#tags`: chips with ×, Add with the tags in use as a `datalist` (`/{repo}/.tags/`, none without search), every change a `PUT ?tags` with `If-Match` (`loadTags`, `saveTags`, `withTag`, `withoutTag`).
  - **36g:** `ui/vendor/qrcode.mjs` (qrcode-generator 2.0.4, MIT, copied unchanged, `qrcode.LICENSE.txt`; served as `text/javascript`); `createUploadLink`, `qrPath` (the code as one SVG path, drawn as elements: the CSP allows no `data:` images); `#phone-upload` with the link, Copy link and the expiry.
  - **36h:** editor: the frame's breadcrumbs (`crumbs`) instead of Page and Folder, Ctrl+S / ⌘S (`isSaveKey`), "• " in the title while changed (`titleFor`).
    - *Reported 2026-12-04 by the user:* the editor's breadcrumbs showed every "/" twice. Cause: the script put a
      " / " of its own between the links, and the frame's CSS draws one too (`.crumbs a + a::before`, step 92), as
      on the server pages, which have links only. Fix: `crumbLinks` (`editor.js`) makes the links only; `page.js`
      shows them. Test: `editor.test.mjs` "the breadcrumbs are links only". Check again: the editor's breadcrumbs
      on the computer and the phone (there the middle steps become "…").
  - **36i:** `mizoine.css`: colours as variables, light and dark by `prefers-color-scheme`, tap-sized buttons and fields, the frame, the "⋯" menus, tag chips, the QR code.
  - Written with their code, not run red on their own first: the Markdown page's tags, the tag form, the phone upload section (page markup).
  - *Tools:*
    - crapper: all below 10; `moveTarget` was CC 20 → `resolve`, `target` (≤ 9); the page's Rename decisions moved into `renameBy` (tested), `page.js` only shows (highest CC 6).
    - dryer: nothing new.
    - mutator: `editor.js` 41/41, `RepositoryController` 26 killed (one survivor in older code, repository names, step 14), `RepositoryFiles`: the new code killed, nine survivors in older code outside these tests' reach (search areas, tag writing, path checks; killed by their own tests). Found by survivors and fixed:
      - **a bug in `moveTarget`:** only the last step was checked as a folder name, so a path through `.tags/` was taken; every step but a file's last is a folder now (D81);
      - tests for a rename deeper down, the tags `PUT`'s URL, a folder named `index`, an error page without login;
      - removed as dead: `FrameInterceptor`'s case for a `.tags` file (a download, never a page with a frame), `moveTarget`'s unused default.
      - After that: `FrameInterceptor` 42/42, `folder.js` 65/65.
  - **Open:** checked live in a browser and on the phone (the layout, the "⋯" menus, scanning the QR code).
  - *Fixed 2026-12-24 (found in a review of the folder page's script):* 36f: a refused tag stays in its field to be
    corrected (checked in Chrome). 36g: opened again after its 15 minutes, "Upload from phone" makes a new link; before,
    it showed the expired one (not checked in a browser).
- *Review with the tools (2026-11-30, after commit e525514):* crapper all below 10 (highest `resolve`, CC 9, fully tested); dryer over main and test code: nothing new; mutator was clean after step 36. Read by hand, in the untested `ui/folder/page.js`:
  - **messages in three places:** the tag editor and "Upload from phone" had their own texts inline, and `message()` gave "undefined" for a state it did not know; now one table with every state, an unknown one falls back to the error text;
  - **adding an empty or present tag still wrote:** `withTag` gives back the same list then, but the page saved it anyway: a needless write and a new version of `.tags`, which another open window would then take for "changed meanwhile". Now no write; pinned by a test that `withTag` keeps the very same list.
  - **Noted, not changed (D101, postponed 2026-11-30 by the user: decide later):** the frame runs `git status` on every page view (for users with Git access) to show "Git (n)"; fast in a small repository, but every page waits for it in a large one. If it shows: keep the count a few seconds per repository, or fill it in after the page from the Git JSON.

- *Fixed 2026-12-24 (found in a review of the whole code):* when Git failed or hung, every page of a repository with Git
  access was an error 500, the start page and the error page too, each after waiting for `mizoine.git.timeout`. The
  number at the Git link is an extra: now it is left out (logged), after 2 s at most per command
  (`RepositoryBadges`, `GitCommands.within`; `RepositoryBadgesTest`, `GitFailsTest`). D101 (when to count at all) stays
  postponed.

### 37. Text editor in the browser (plain textarea)  ☑
*Requested 2026-11-19:* edit text files in the browser; usable on the smartphone. T3.1 decided: CodeMirror 6 later (step 39). For now a plain `<textarea>`, so that everything except highlighting is built and tested here.
- Builds the editor page described in step 39 (`/ui/editor.html?file=…`, save button, links), with a textarea; step 39 then puts CodeMirror in its place.
- **The editor only uses the public file API** (requested 2026-11-19): it reads with `GET`, creates and saves with `PUT` on the file's URL (steps 28 and 30), the same requests as curl and the MCP tools use. There is no editor-specific endpoint, and the server knows nothing about the editor: the editor is a static file under `/ui/`.
- Open from the listing: text files up to a size limit (D21) open in the editor, others download.
- Save = `PUT` with `If-Match` (D20). On 412 the editor offers to reload or to keep its text; nothing is overwritten silently.
- New file: name + empty editor, saved with `If-None-Match: *`. *Changed in step 66 (D76): the editor no longer creates files; New file is a separate action on the folder page.*
- Content stays exactly UTF-8, line endings unchanged.
- **Red:**
  1. JavaScript tests (Node test runner, with a fake `fetch`): loading is a `GET` of the file URL; saving is a `PUT` of the same URL with `If-Match` and the text as body; a new file is a `PUT` with `If-None-Match: *`; 412 leads to the conflict choice; text round-trips without changes to line endings or non-ASCII.
  2. Java: the editor page loads under the strict CSP.
- The editing part (get and set the text) sits behind a small interface, so that step 39 only replaces the textarea.
- *Done 2026-11-23 (ub-mode), with findings:*
  - **The page:**
    - `ui/editor.html` and `ui/editor/editor.css`;
    - `ui/editor/editor.js`: all decisions, without the DOM;
    - `ui/editor/page.js`: only connects them to the page, through the field interface `{getText, setText, onChange}` that step 39 replaces.
  - **No UI library needed** for one page (D26 stays open for step 36).
  - **JavaScript tests** (`src/test/js/editor.test.mjs`, Node's runner with a fake `fetch`, 29 tests) are part of `mvn verify` through exec-maven-plugin: **Node.js must be on the PATH** to build. `-DskipTests` skips them too. `page.js` has no unit tests (no DOM in Node without npm packages); it holds no decisions and was checked live.
  - **Line endings:** a textarea turns CRLF into LF. `restoreLineEndings` gives a file that used CRLF throughout its CRLF back on save, otherwise every line would change in `git diff`.
  - **Login:**
    - A 401 shows "Log in", which opens a new tab, so the text stays.
    - The script's requests carry `X-Requested-With: XMLHttpRequest`, so Spring Security sends no Basic challenge (no browser dialog).
    - Root cause found by a test: the own request cache (clean URLs, step 12) also remembered script requests as "the page to return to after login". Now it skips them, as Spring's default does.
  - **D27 in practice:**
    - `csrf.spa()` (cookie `XSRF-TOKEN`, header `X-XSRF-TOKEN`);
    - a `CsrfCookieFilter`, because Spring creates the token only when asked and a static page never asks;
    - the cookie gets `SameSite=Lax` (and `Secure` behind HTTPS).
  - **Consequence: `GET /login` no longer creates a session** (the token was what needed one). `ReverseProxyTest` and `UntrustedProxyTest` checked the session cookie of the login page; they now log in for real through the proxy.
  - **Test tooling:** spring-security-test's `csrf()` replaces the token repository of the whole test context with a session-based one. `EditorPageTest` therefore runs in its own context and logs in like a browser (login page → cookie + form token → POST). One assertion of `ApiClientCsrfTest` that relied on `csrf().asHeader()` was removed; `EditorPageTest` covers it.
  - **Bug found live, fixed at the root:** `curl --data-binary` sends `application/x-www-form-urlencoded` by default, and Spring Boot's `FormContentFilter` read such `PUT` bodies as form fields, so the file was saved **empty**. The filter is off (`spring.mvc.formcontent.filter.enabled: false`); Mizoine has no form `PUT`s. Red: `FileWriteTest.contentIsStoredWhateverTheContentType`.
  - **Live** (jar, curl with a cookie jar, the editor's requests):
    - the page and its modules load without login;
    - load before login → 401;
    - form login, then load as the script;
    - save with the cookie's token → 204; with a stale ETag → 412; without token → 403;
    - the bytes on disk are exact, with CRLF and `ü`.


### 38. Markdown as a readable page  ☑
*Requested 2026-11-19.* Needs only step 28 (reading files), so it can be done right after it.
- `GET /{repository}/…/document.md` from a browser shows the rendered document on the same URL, chosen by `Accept` (D22).
- Pictures and links are relative Markdown links, resolved by the browser against the document's folder: `![](images/a.png)`, `[x](other.md#part)`, `[y](sub/)`.
- Bookmarks: every heading has an `id`, GitHub style (D23), so `document.md#topic` works.
- Options and reasons: [docs/technology-decisions.md](../../docs/technology-decisions.md), T3.2.
- **Agents always get raw files** (requested 2026-11-23): access through the MCP API or with an OAuth token (steps 33–34) never renders a page, whatever `Accept` says. Rendering is only for people in a browser.
- **Red:**
  1. Which version is returned:
     - `Accept: text/html` (as browsers send it) → 200 `text/html`, rendered;
     - `Accept: text/markdown`, `*/*` or none → the exact bytes as `text/markdown; charset=UTF-8`;
     - `?raw` → raw;
     - all answers have `Vary: Accept`;
     - with an OAuth token (`Authorization: Bearer …`, step 34) → raw even with `Accept: text/html` (written when step 34 exists, or step 38 adds the rule with a fake bearer request if it comes first).
  2. Relative references stay as written in the HTML (`<img src="images/a.png">`, `<a href="other.md#part">`), and the picture itself downloads at that URL. A test fetches both.
  3. Heading IDs:
     - `## Costs and Risks` → `id="costs-and-risks"`;
     - a repeated heading → `-1`;
     - `## Über uns` → `id="über-uns"`;
     - a link to `#costs-and-risks` in the same page matches.
  4. GitHub's Markdown features: tables, strikethrough, task lists, autolinks, fenced code blocks (with a `language-…` class for highlighting later).
  5. Safety:
     - HTML inside the Markdown (`<script>`, `<img onerror=…>`) appears as text;
     - `[x](javascript:…)` gives no such link;
     - the strict CSP header is unchanged.
  6. The page:
     - its title is the first heading, else the file name;
     - links to the folder (`./`) and to the raw file (`?raw`);
     - an **Edit** link to the editor page, `/ui/editor.html?file=<the file's path, encoded>` (step 39). Only shown when the user may write the file (`canWriteIn` of its folder); read-only users see no edit link.
  7. The same 404 cases as step 28. A file over the size limit (D21), or not UTF-8, is returned raw, not rendered.
  8. OpenAPI: the file `GET` lists both media types (smoke test only).
- **Green:** commonmark-java with its GFM extensions and heading anchors (D23); a Thymeleaf page around the rendered HTML; the `Accept` choice in `RepositoryController`.
- The folder listing links `.md` files to this page; other files download (step 28).
- *Done 2026-11-23 (ub-mode), with findings:*
  - **Two pure pieces:**
    - `MarkdownRenderer` (Markdown → title + HTML) with commonmark-java 0.33.0 and its GFM extensions;
    - `MarkdownPage` (whether the request gets the page; whether the file can be one).
    The controller only joins them.
  - **D23 needs no own generator:** commonmark's heading-anchor extension gives GitHub's IDs, also for non-ASCII (`über-uns`, `мой-дом`) and punctuation (`whats-new-2026`).
  - **D22 in practice:** with an HTML and a JSON method on one URL, Spring sends `*/*` and requests without `Accept` to the HTML method (D6). So the method itself checks whether `text/html` is named explicitly (and not refused with `q=0`). A `Bearer` token or `?raw` gives the raw file; the token is not checked yet (step 34), but the header already decides.
  - **`?raw` has no value:** MockMvc passes it as `null`, Tomcat as `""`. The controller checks whether the parameter is present, and documents it on the method for OpenAPI.
  - **`rel="nofollow"`:** commonmark adds it to every link when it sanitizes URLs. It is harmless, so the tests check `href` and link text, not whole tags.
  - **No `sandbox` on the page:** a sandboxed page has an opaque origin, so its pictures would be loaded cross-site, without the `SameSite=Lax` session cookie, and would end at the login page. The page keeps the application's strict CSP; HTML from the file is escaped (D24).
  - **`Vary: Accept`** on raw files too (`FileDownload`), so caches keep page and file apart.
  - **Edit link for everyone who can read:** every grant allows reading and writing, so the planned "only for writers" check would always be true, and dead code. Add it when read-only grants come.
  - **The Edit link leads to `/ui/editor.html`, which does not exist yet** (steps 37, 39): 404 until then.
  - **Changed test:** `FileDownloadTest.contentIsTheExactBytesWhateverTheBrowserAccepts` now uses a `.txt` file; for a browser, a `.md` is a page since this step.
  - **Untested:** the `catch` for a file removed between the check and the read (a race).
  - **Live** (jar, `curl` with a browser's `Accept`): Russian title, heading ID `расходы`, links, `Vary: Accept`; raw for curl's default and `?raw`.
- *Reported 2026-12-04 by the user:* a link in a Markdown file to another website opened in the same window;
  expected: other websites in a new window, links within Mizoine in the same. Cause: the links were rendered as
  written. Fix (`MarkdownRenderer`, the page and a folder's preview alike): a link starting with `https://`,
  `http://` or `//` gets `target="_blank"` and `rel="nofollow noopener noreferrer"` (the new window gets no access
  to the page, nor its address); relative links, links from the root (`/…`), to a heading and `mailto:` stay. A
  full address of this Mizoine itself counts as another website (the renderer does not know its own address).
  Tests: `MarkdownRendererTest.linksToOtherWebsitesOpenInANewWindow`,
  `aPreviewOpensLinksToOtherWebsitesInANewWindowToo`. crapper all under 10 (highest `relocate` 6.0), mutator 14 of
  14 killed. Check again: a Markdown page and a folder's preview with both kinds of links.


### 39. Syntax highlighting with CodeMirror 6  ☑
*When highlighting is wanted* (T3.1). Replaces the textarea of step 37; loading, saving and conflicts stay as they are.

**The editor page** (requested 2026-11-23; first built in step 37 with a textarea):
- A static page under `/ui/`: `/ui/editor.html?file=/notes/projects/plan.md`. The URL parameter `file` is the file's path on the server, URL-encoded (D28).
- It shows the editor with the file's content, and a **Save** button.
- It uses only the existing file API:
  - load with `GET` of that path (`Accept: text/markdown` or `*/*`, so never the rendered page);
  - save with `PUT` and `If-Match`;
  - a missing file opens empty and is created with `If-None-Match: *`. *Changed in step 66 (D76): a missing file is shown as missing, without Save.*
- It sends `X-Requested-With: XMLHttpRequest`. Without login, Spring Security then answers 401 without the Basic challenge, so the browser shows no login dialog of its own. The page shows a "Log in" link instead and keeps the text.
- CSRF: the page reads the token from Spring Security's CSRF cookie and sends it as a header (D27).
- `file` must be a path on this server: starting with `/`, not with `//`, no scheme. Anything else is rejected before any request.
- Links back to the rendered page (`…/plan.md`) and to the folder (`…/`).
- Save is disabled while nothing changed; leaving the page with unsaved changes asks first.
- The language comes from the file name: `.md`, `.json`, `.yaml`/`.yml`, `.html`, `.css`, `.js`, `.xml`, `.java`, `.properties`, `.sh`, …; plain text otherwise.
- **Red:**
  1. JavaScript: choice of language by file name; the step 37 tests pass unchanged with CodeMirror in place of the textarea.
  2. JavaScript (with a fake `fetch`):
     - `?file=` decides the URL of `GET` and `PUT`;
     - an absolute URL, `//host/…` or `javascript:` in `file` makes no request at all;
     - 401 shows the login link and keeps the text;
     - the CSRF header is sent with `PUT`;
     - the links point to the page and to the folder.
  3. Java: the editor page and `ui/vendor/` load under the strict CSP without login. If CodeMirror needs a style nonce, a nonce per response in the CSP header.
  4. Java: with the CSRF cookie (D27), a `PUT` with the cookie's token in the header passes; without the header → 403.
- The vendor bundle is made by a small script in the repository (`ui/vendor/README` says how and which versions). It runs only when the editor is updated, not in `mvn verify`.
- *Done 2026-11-23 (ub-mode), with findings:*
  - **Bundle:** CodeMirror 6.0.2 with the language packages for Markdown, JSON, YAML, HTML, CSS, JavaScript/TypeScript, XML, Java, and `legacy-modes` for properties and shell.
    - Built with npm in `tools/codemirror/` (`npm ci`, `npm run build`: esbuild; exact versions in `package-lock.json`; `.npmrc` pins exact versions and turns install scripts off) into `ui/vendor/codemirror.js`, about 700 kB, with `codemirror.LICENSE.txt` (MIT).
    - Not part of `mvn verify`; `tools/codemirror/node_modules/` is git-ignored.
  - **Upgrading the libraries** (added on request): plain npm, described in `tools/codemirror/README.md` (`npm outdated`, `npm install <package>@latest …`, `npm run build`). No shell scripts (requested). Checked: `npm run build` gives the same bundle byte for byte.
  - **Language choice** is plain logic in `editor.js` (`languageFor`, 20 tests); the bundle only maps the name to the package.
  - **Same interface as the textarea:** `codeMirrorField(host, language)` → `{getText, setText, onChange}`. `page.js` loads the bundle with a dynamic `import`; if it fails, the textarea stays (logged in the console). The step 37 tests pass unchanged.
  - **CSP:** CodeMirror's style library inserts a `<style>` element into a normal document, which the strict CSP blocks. In a shadow root it uses a constructed style sheet (`adoptedStyleSheets`) instead, so the editor is mounted in one. No nonce and no CSP change needed. The bundle has no `eval` or `new Function`.
  - **Checked in a real browser** (headless Chrome on the Windows side, against the jar):
    - CodeMirror is styled: gutter, active line, frame;
    - `?file=/ui/editor/editor.js` (a public file, so no login needed) shows JavaScript highlighting, folding markers and wrapped lines;
    - no CSP errors in the console;
    - not logged in: the page says so.
  - **Gap found by that check, fixed test-first:** when `fetch` itself fails (no answer: network down, server stopped), the editor showed nothing; the error stayed in the console. Now every request goes through one place in `FileSession`, which turns "no answer" into status 0. The page says "no answer from the server" and keeps the text (2 JavaScript tests).
  - **Not checked in the browser:** highlighting of a logged-in Markdown file. Headless Chrome with a session needs a scripted login; the styles come from the same mechanism as the JavaScript highlighting that was checked.
- *Bug fix 2026-11-23: every save was "Changed elsewhere"* (reported from the real setup, behind Cloudflare):
  - **Reproduced** by a new end-to-end test, `EditorEndToEndTest`:
    - the real `editor.js` runs in Node (`src/test/js/e2e/editor-flow.mjs`) against the real server, with a browser's session (form login, cookies, CSRF header): load, save, save again;
    - once direct (passed), once through `WeakeningProxy`, which does to ETags what compressing proxies and CDNs do: `"x"` → `W/"x"`. That run gave "conflict" on every save.
  - **Cause:** `If-Match` was compared as exact text, and the editor sends back the weak tag it received.
  - **Fix:** `FileDownload.isSameVersion` compares the tag values without `W/`, for save and delete. Mizoine's tags are strong (size and modification time); `W/` only shows that the response was compressed on the way. An old tag, weak or not, still fails (`RepositoryWriterTest`).
  - The end-to-end test stays as the harness for such problems: it runs in `mvn verify` (needs Node.js).


### 40. Review and refactoring (ub-mode)  ☑
*Requested 2026-11-23:* review UI and backend, improve with the development skills (ub-mode). Behaviour unchanged except the two UI improvements below.
- **Measured first** ("Build the Lever"): crapper is not installed, so CRAP = CC² × (1 − coverage)³ + CC was computed from JaCoCo's report. Before: 2 of 276 methods at 10 or more, highest 12.0 (`HashPasswordCommand.fromSystem`, never run in tests), then `RepositoryWriter.delete` 10.2, `FileWriteController.put` 9.0. After: none at 10 or more; highest 8.1.
- **Subtracted dead code** (JaCoCo: never run, nothing refers to it): `UsersFileException(message, cause)`, `FolderGrant.toString`.
- **One rule in one place — `files.FileVersion`:** "the version of a file is its size and modification time" was written three times:
  - in `RepositoryRegistry` and in `FileUserDetailsService`, each with its own private record (the latter with a special `UNREADABLE` value);
  - in `FileDownload.etag` with `isSameVersion`.
  Now one record gives the version (`Optional`: empty = missing or unreadable), the ETag and the `If-Match` check. Red: `FileVersionTest`; the four users were switched with the existing tests as pin.
- **Split by job:** `RepositoryWriter.delete` → `refuseFolder` (D15) and `refuseFile` (D13); `FileWriteController.put` → `writeFile`.
- **Covered:** `HashPasswordCommand.fromSystem`, its piped mode (`echo … | java -jar … hash-password`), tested with replaced standard input and output. The terminal branch cannot be reached in a test.
- **UI on the smartphone (improvement):** none of the four server pages had `<meta name="viewport">`, so phones showed them shrunk to desktop width, and each repeated its `<head>`. Now one fragment, `templates/fragments/head.html`, gives every page the viewport and the shared stylesheet `/ui/mizoine.css` (readable width, images and tables). The editor page uses it too; `editor.css` keeps only what the editor adds. Red: `PageLayoutTest`.
- **Tests: one helper instead of seven copies.** Seven test classes each wrote their own code to create a temporary repositories folder, register it and delete it; now `TestRepositories` (builder: `file`, `folder`, `link`, `repository`, `path`, `register`, `delete`). The test count did not change, so the trees are the same. While migrating, two classes lost their `max-file-size` setting; their own tests caught it.
- **Glossary** added below (ub-mode "Model the Domain").
- **Looked at and left:**
  - `RepositoryController` (folder listing, file download, Markdown page) is the largest class at about 260 lines, but each part is one `Target` case and short ("if the code is already clear and local, leave it");
  - `editor.js` and `page.js`: decisions in the tested module, the page file only shows them.
- **Result:** 22 files changed, 185 lines added, 335 removed; 593 Java and 51 JavaScript tests green.
- *Follow-up 2026-11-24 (requested): no deprecated APIs.*
  - The compiler now reports deprecated and for-removal APIs as errors (`-Xlint:deprecation,removal -Werror` in `pom.xml`, main and test code), so none creep back in.
  - **Main code:** `McpSchema.Tool.builder()` → `Tool.builder(name, inputSchema)`.
  - **Test code:**
    - `new CallToolRequest(…)` → `CallToolRequest.builder(name).arguments(…)`;
    - `httpRequestCustomizer` → `addHttpRequestCustomizer`;
    - Spring's `isPayloadTooLarge()` → `isContentTooLarge()` (HTTP 413's new name).
  - **One MCP helper:** `McpEndpointTest` and `OAuthTest` each built their MCP client and tool calls; now one helper, `TestMcp`, also used by `McpToolsTest`.
  - **After:** 633 Java tests green, highest CRAP 8.1, no unused imports.

### 41. Move and rename files and folders  ☑
*Requested 2026-11-24:* move files or folders, for the HTTP file API and as an MCP tool. Renaming is a move within the same folder.

**Behaviour (the same for HTTP and MCP, decided once in `RepositoryFiles` and `RepositoryWriter`):**
- **Where:**
  - source and destination are paths in the **same repository** (D31);
  - both must be writable for the user, i.e. inside granted folders (possibly two different grants), never hidden, never `.git`;
  - not the repository root and not the top of a grant (as for delete, step 32).
- **Folders and files alike:** a folder moves with everything in it, including hidden content such as `.gitkeep`.
  - It must not be moved into itself (`a/` → `a/b/`): 409.
  - A symbolic link moves as a link, never its target.
- **Destination:**
  - its folder must exist (D14): 409;
  - an existing destination is **never overwritten** (D30): 412;
  - the type must match the URLs (D5): a folder URL for a folder, a file URL for a file.
- **Version:** `If-Match` on a source file (D13): moved only if unchanged, else 412.
- **Atomic:** one `Files.move` with `ATOMIC_MOVE` under the writer's lock. Readers and Git see the old or the new place, never both or neither. Where the file system cannot move atomically (a mount point inside the repository): 409, nothing moved.
- **Git:** shows the move as delete + add; `git status` and `git diff` recognize it as a rename.
- **Not changed:** links in other Markdown files that point to the old place (D32).

**HTTP (D29, proposed):** `POST /{repository}/{path}` with header `Destination: /{repository}/{new path}`, the semantics of WebDAV `MOVE`.
- Answers:
  - 201 with `Location` of the new place;
  - 404 not visible (D2);
  - 409 destination folder missing, into itself, root or grant top, not atomic;
  - 412 destination exists, or `If-Match` not met.
- CSRF: cross-site forms cannot send a `Destination` header, so `POST` with it is exempt like the agents' `PUT` (D11). A form `POST` without it stays CSRF-protected and gets 400.

**MCP:** new tool `move(repository, from, to, if_match?)`:
- the same rules;
- answers that say what to do ("The destination exists. Choose another name or delete it first.");
- the description reminds of review with `git diff`.

**Red:**
1. `RepositoryWriterTest`, plain logic on a temporary folder:
   - file and folder moved, contents and hidden content along;
   - rename in place;
   - destination exists → nothing changes;
   - destination folder missing;
   - into itself;
   - a link moves as a link;
   - an old `If-Match` → nothing moved;
   - nothing left behind after a refused move.
2. `RepositoryFiles` grants (through `McpToolsTest` and the HTTP test):
   - from a grant into another grant: allowed;
   - out of the grants, from above a grant, from or to hidden names: "not found";
   - root and grant top: refused.
3. HTTP (`FileMoveTest`):
   - `POST` + `Destination` → 201 + `Location`;
   - all refusals with their status;
   - a `Destination` in another repository or on another host → 400;
   - `POST` without `Destination` → 400 (with session: CSRF 403 first);
   - the moved file downloads at the new URL, 404 at the old.
4. MCP:
   - `McpToolsTest`: every answer of `move`;
   - `McpEndpointTest`: the agent moves a note from `inbox` to `knowledge`.
5. OpenAPI smoke test: `post /{repository}/{path}` has a summary.
- *Done 2026-11-24 (ub-mode), after step 42, with findings:*
  - **Writer:** `RepositoryWriter.move` with its own result type (`Moved`, `DestinationExists`, `DestinationParentMissing`, `IntoItself`, `PreconditionFailed`, `NotAtomic`, `NotFound`, `IsGrantedFolder`).
    - One `Files.move(…, ATOMIC_MOVE)` under the writer's lock; a link moves as a link.
    - "Is the file still at the client's version" is one helper now, for delete and move.
  - **Grants:** `RepositoryFiles.move` checks the user's rights; HTTP and MCP use it alike.
    - Source and destination must both be writable (also two different grants).
    - Root and grant tops are refused.
  - **HTTP:** `POST` + `Destination` (D29). `RepositoryUrls.destination` takes only an encoded path on this server, in the same repository, of the source's kind; else 400.
    - CSRF: a `POST` with `Destination` is exempt, because a form cannot send that header.
    - Without `Destination`, a `POST` stays CSRF-protected also with HTTP Basic (403 before 400): browsers send a cached Basic login with cross-site forms. The first version of the test expected 400 there; the test was wrong, not the rule.
  - **MCP:** tool `move(repository, from, to, if_match?)` with answers that say what to do.
  - **CRAP:** `RepositoryWriter.move` was at 10.0 (complexity 10, fully covered); split (`entry`, `isInside`). None at 10 or more.
  - **Untested:**
    - `NotAtomic` needs a second file system inside the repository;
    - `FileAlreadyExistsException` at the move, and a file vanishing in `readText`, are races.
  - **Tests:** `RepositoryWriterTest` (+9), `McpToolsTest` (+3), `McpEndpointTest` (the agent files a note from its inbox), `FileMoveTest` (17), OpenAPI smoke test for `post`.
  - **Live** (jar):
    - HTTP move to an encoded name → 201 with `Location`; the same again → 404;
    - MCP `read_file` gives `{text, version}`; `move` moves;
    - no warnings in the log.


- *Fixed 2026-12-24 (found in a review of the whole code):* `If-Match` of a move was checked before the writer's lock was
  taken, so a file changed while the move waited was moved all the same. Now it is checked right before the move, as for
  a write and a delete (`RepositoryWriterTest.aFileChangedWhileItsMoveWaitsIsNotMoved`).

### 42. Versions for agents  ☑
*Found while planning step 41:* `write_file` returns the file's version, but `read_file` does not. An agent that reads, changes and writes back cannot pass `if_match`, so it may silently overwrite a change made in between (by the user, the editor or another agent). The same holds for `move`.
- `read_file` also returns the version, as `structuredContent` `{ "text": …, "version": … }` next to the plain text content, so older clients still get the text.
- `list_folder` stays as it is (no versions: reading every file would be needed).
- The `write_file` description: "pass the version from read_file as if_match".
- **Red:** `McpToolsTest` + `McpEndpointTest`: `read_file` gives the version; `write_file` with it writes; after a change in between, the same version → refused.
- *Done 2026-11-24 (ub-mode), before step 41 (it makes `move` safe too):*
  - `RepositoryFiles.readText` returns `FileText(content, version)`. `read_file` gives the text as plain content (every client) and `{text, version}` as structured content.
  - **The version is read before the content:** if the file changes in between, the agent holds new content with an old version, and its write back fails safely (412). The other order could pair old content with a new version and overwrite the change.
  - Tool descriptions: `read_file` names the version; `write_file` says "always pass it when changing a file you read".
  - **Tests** (Red first):
    - `McpToolsTest`: text and version; the version protects the write back, and after a change in between it is refused; the description;
    - `McpEndpointTest`: the structured content over the real protocol.
- *Reported 2026-12-21 by the user (their issues list); fixed 2026-12-21:* an agent that passes the version
  from its last `write_file` (or `read_file`) as `if_match` is refused ("was changed since that version"), although
  nothing changed the file; it then reads again or writes without `if_match`, so the protection is lost in practice.
  - **Cause (found in the code):** every place takes the version from the one `FileVersion`, but its value is the
    HTTP ETag with its quotes (`"35a5-18f0…"`), and `FileVersion.isNamedBy` accepts only exactly that (or `W/` before
    it). MCP shows it in a sentence (`Replaced …, version "35a5-…"`) and as a JSON string holding the quotes; an agent
    passes it back without them (the versions in the report have none), and the comparison fails.
  - **Fix (the user chose "without quotes"):** `FileVersion.value()` is the version without quotes, `etag()` that value
    in quotes for HTTP (RFC 9110, unchanged). One rule, `FileVersion.value(tag)`, reads every form a client sends
    (spaces around it, `W/`, the quotes) and `isNamedBy` compares by it, so every `if_match` and `If-Match` takes the
    value with or without quotes. MCP shows the value (`write_file`'s and `upload_file`'s answer, `read_file`'s
    structured content and text, `set_tags`' answer).
  - **Tests (Red first, each failed for the reason expected):** `FileVersionTest.theVersionIsNamedWithOrWithoutQuotes`
    and `theValueOfATagInAnyForm`; `McpToolsTest.theVersionFromAWriteProtectsTheNextWrite` (three writes in a row with
    the version as the answer shows it, then the quoted form, then a change in between refused) and
    `theVersionOfTagsProtectsTheNextChange`; the answers and `read_file`'s version without quotes;
    `FileWriteTest.ifMatchWithoutQuotesIsTheSameVersion` (HTTP: a bare `If-Match` writes, an old one 412, the `ETag`
    still quoted).
  - Tools: crapper all below 10 (`McpTools.written` 8.0); dryer no candidates; mutator `FileVersion` 9 of 10, the
    survivor (`>= 2` → `> 2`: a tag of two quotes only) killed by a new case.
  - Still to check in use: an agent edits a file twice in a row with the version of its last answer.

## Decisions

### Files: read and write (steps 28–36) — to decide
Proposals; details in [docs/technology-decisions.md](../../docs/technology-decisions.md).
- **T1 — file API style:** **Decided 2026-11-19:** REST on the file URLs (GET / PUT / DELETE), a subset of WebDAV, so that WebDAV (`MOVE`, `PROPFIND`, …) can be added later on the same URLs. Not chosen: WebDAV now; own JSON operations.
- **T2 — AI connection:** **Decided 2026-11-19:** remote MCP server in Mizoine (`/mcp`) with OAuth (steps 33–35). Requirement: Claude or another agent on the smartphone stores and retrieves knowledge as a technical agent user limited to a few folders, connected in the most standard and easy way. Only a remote MCP connector reaches smartphone chat apps, and the same connection serves Claude Code. Not chosen: REST + Skill, local MCP program, WebDAV mount.
- **T3 — UI technology:** **Decided 2026-11-19:** a small library without build step, Preact + htm or Lit, copied into `ui/vendor/` (D26). Not chosen: plain JavaScript modules only; server pages only; htmx; SPA with a Node build.
- **D26 — Preact + htm or Lit:** **Closed 2026-11-26 by D79: no library.** (Was: to decide in step 36.) Preact + htm: React-style components and state, ~5 kB. Lit: web components, a browser standard, ~6 kB. Both run without build and under the strict CSP.
- **D10 — showing files in the browser:** **Implemented 2026-11-23 as proposed (step 28):** inline only for types a browser does not execute (images, PDF, plain text, …), always with `CSP: sandbox` and `nosniff`; `attachment` for HTML, SVG, XML, JavaScript and unknown types. Alternative: a separate domain for downloads.
- **D11 — CSRF for writes:** **Implemented 2026-11-23 as proposed (step 29), limited to PUT and DELETE:** token required for session-cookie requests (the UI), not for requests with an `Authorization` header (agents, curl). Cross-site forms cannot send PUT or DELETE, and there is no CORS. Alternative: a token endpoint that API clients must call first.
- **D12 — maximum file size:** **Implemented 2026-11-23 as proposed (step 30):** `mizoine.max-file-size`, default 100 MB (nginx at the server has `client_max_body_size 100M`).
- **D13 — concurrent changes:** **Implemented 2026-11-23 as proposed (steps 30, 32):** `ETag` from size and modification time; `If-Match` / `If-None-Match: *` honoured, not required. Alternative: require `If-Match` for every replace (safer, but more work for every client).
- **D14 — missing parent folders:** **Decided 2026-11-19:** 409; folders are created only explicitly (`PUT …/`, step 31). The same rule as WebDAV (`PUT` and `MKCOL` answer 409 when the parent is missing). Not chosen: create parents automatically, as the Solid Protocol does (handier for agents, but a typo creates a new folder tree).
- **D15 — deleting folders:** **Decided 2026-11-19:** only empty folders; with content → 409, as the Solid Protocol. Not chosen: recursive delete, as WebDAV `DELETE` (one request removes a whole tree; Git keeps the history only of what was committed). If WebDAV is added later, its recursive `DELETE` needs a decision of its own.
- References for the folder API: WebDAV ([RFC 4918](https://www.rfc-editor.org/rfc/rfc4918)) and the [Solid Protocol](https://solidproject.org/TR/protocol). Mizoine takes from each the part that matches D14 and D15. `PUT …/` instead of WebDAV's own `MKCOL` method: Spring MVC and Spring Security's firewall accept only the standard HTTP methods, and OpenAPI 3.1 cannot describe others. `MKCOL` can be added as an alias when WebDAV comes.
- **D16 — MCP library:** **Decided 2026-11-23 (step 33):** the official MCP Java SDK 2.2.0 directly (`mcp-core`, `mcp-json-jackson3`), stateless servlet transport. Not chosen: Spring AI 2.1 (a framework for one endpoint).
- **D17 — OAuth clients:** **Decided 2026-11-23, changed 2026-11-24 (option 1, requested):** one client per chat app, configured as a list `mizoine.oauth.clients` (id, secret hash, redirect URIs): each app can be shut out on its own, no secret is shared between vendors. No open registration. Before: exactly one client. Not chosen: dynamic client registration (any app registers itself; an open endpoint to protect).
- **D18 — token storage:** **Decided 2026-11-23 as proposed (step 34):** in memory, so no database (BACKLOG principle 1); after a restart the connector logs in again. Not chosen: a token file. **Confirmed 2026-11-27:** the login on reconnect after a restart is wanted, not a gap: each new Connect is evidence that the person still has the agent user's access (D19). Only one login, on Mizoine's page that Connect opens (step 35, 2026-11-27).
- **D19 — who logs in during "Connect":** **Decided 2026-11-23 as proposed (step 34):** the agent user itself (its password is entered once in the phone's browser). Not chosen: the human logs in and picks which agent user the connector acts as (more code: a consent page with a choice).
- **T3.1 — text editor:** **Decided 2026-11-19:** CodeMirror 6, bundled once into `ui/vendor/` (best on the phone; Markdown, JSON, YAML packages). For the moment it is more than needed: the editor starts as a plain `<textarea>` (step 37), and CodeMirror 6 replaces it when highlighting is wanted (step 39). Not chosen: Ace; Monaco (not supported on mobile browsers).
- **D20 — saving from the editor:** **Decided 2026-11-23 as proposed:** always with `If-Match`; on 412 offer reload or keep. (D13 makes `If-Match` optional for API clients; the UI always uses it.)
- **D21 — what opens in the editor:** **Decided 2026-11-23 as proposed:** text files (valid UTF-8, no NUL bytes) up to 2 MB; others are downloaded.
- **T3.2 — Markdown page:** **Decided 2026-11-23 as proposed:** rendered on the server with commonmark-java, on the file's own URL (step 38). Not chosen: flexmark-java (more dialects, heavy); rendering in the browser (needs JavaScript; agents and curl get no page).
- **D22 — rendered or raw:** **Decided 2026-11-23 as proposed:** rendered when the request asks for `text/html` (browser navigation); raw for `text/markdown`, `*/*` or no `Accept` (curl, downloads, agents); `?raw` forces raw; `Vary: Accept`. This is the opposite default of folders (D6), because a file has bytes to give. Not chosen: a separate URL prefix for rendered pages (e.g. `/view/…`); rendered also for `*/*`. **Added 2026-11-23:** never rendered for agents: MCP tools and requests with an OAuth token (`Bearer`) always get the raw file.
- **D23 — heading IDs:** **Decided 2026-11-23 as proposed:** GitHub's rules (lower case, spaces → `-`, punctuation removed, non-ASCII letters kept, repeats `-1`, `-2`), so that links written for GitHub or VS Code keep working. To check in step 38: whether commonmark-java's heading-anchor extension follows these rules exactly, else a small own ID generator.
- **D24 — HTML inside Markdown:** **Decided 2026-11-23 as proposed:** shown as text, not rendered; unsafe link schemes dropped. Not chosen: allow a safe subset with an HTML sanitizer (e.g. OWASP Java HTML Sanitizer).
- **D25 — external pictures:** **Decided 2026-11-23 as proposed:** not shown (CSP allows only Mizoine's own files): no tracking, no mixed content. Not chosen: allow `https:` pictures (`img-src 'self' https:`).
- **D27 — CSRF token for the static UI pages:** **Decided 2026-11-23 as proposed:** Spring Security's cookie token (`CookieCsrfTokenRepository`, readable by JavaScript), sent back in the `X-XSRF-TOKEN` header: the standard setup for pages without a server template. The session-bound default cannot reach a static file under `/ui/`. Not chosen: a small endpoint that returns the token (one more endpoint).
- **D28 — the editor's URL:** **Decided 2026-11-23 as proposed:** `/ui/editor.html?file=/repository/path/file.md`, the file's path on the server as one parameter, so that the page needs no knowledge of repositories. Not chosen: two parameters (`repository`, `path`).
- **D29 — HTTP form of a move:** **Decided 2026-11-24 as proposed:** `POST` on the source URL with a `Destination` header (WebDAV `MOVE` semantics, standard methods only: Spring MVC, the firewall and OpenAPI 3.1 accept it; a `Destination` header cannot come from a cross-site form). Not chosen: WebDAV `MOVE` itself (needs firewall and Spring changes, not describable in OpenAPI 3.1; can be an alias later, like `MKCOL`); `POST` with a JSON body `{"to": …}` (own format).
- **D30 — overwriting at the destination:** **Decided 2026-11-24 as proposed:** never; an existing destination gives 412, the client deletes it first if wanted. Not chosen: WebDAV's `Overwrite: T` (one request replaces a file or a whole folder tree).
- **D31 — between repositories:** **Decided 2026-11-24 as proposed:** no, same repository only (roots may be on different disks, then no atomic move; different access rules). Not chosen: copy + delete across repositories, not atomic.
- **D32 — links pointing to a moved file:** **Decided 2026-11-24 as proposed:** not changed (plain files: Mizoine does not rewrite content it was not asked to write). Later, maybe a separate "find links to …" tool for agents.
### Browser UI (step 36) — decided 2026-11-30
- **D90 — the frame:** **Decided 2026-11-30 as proposed:** a top bar on every page: Mizoine, breadcrumbs, search, the user and Log out, the Git link with the number of changes, Copy link. Server-rendered (a Thymeleaf fragment), so it is there without JavaScript; only Copy link needs it. Alternative: no bar, links per page as now.
- **D91 — error pages:** **Decided 2026-11-30 as proposed:** own 404/500/403 pages in the frame, revealing nothing more than now (D2). Alternative: Spring's default pages.
- **D92 — moving in the browser:** *(2026-11-27: moving is rare; the inbox case is planned separately.)* **Decided 2026-11-30 as proposed:** Rename takes a path relative to the folder (or `/…` from the repository root), shown resolved before it is sent. Alternative: a folder picker (a tree to click through: more code, more requests).
- **D93 — the listing's details:** **Decided 2026-11-30 as proposed:** size, date, kind as new JSON fields and on the page; by name only (BACKLOG §4, decided 2026-11-27: no sorting by date or size); folders first. On the phone the actions behind "⋯". Alternative: names only, as now.
- **D94 — tags in the UI:** **Decided 2026-11-27 as proposed:** the folder's tags editable on its page (checked through `?tags`), shown on its Markdown pages; suggestions from the vocabulary. Alternative: tags only through the `.tags` file (as now).
- **D95 — QR code for upload links:** **Decided 2026-11-30 as proposed:** yes, drawn in the browser by a small vendored library (MIT, no build, e.g. `qrcode-generator`, about 20 kB, in `ui/vendor/` with its license and version, as CodeMirror). Alternative: drawn on the server (a Java library, e.g. ZXing); no QR, only the link to copy.
- **D96 — editor shortcuts:** **Decided 2026-11-30 as proposed:** Ctrl+S / ⌘S only, nothing else (CodeMirror's own keys stay). Alternative: none.
- **D97 — look:** **Decided 2026-11-30 as proposed:** system fonts, light/dark by the system setting, no theme switch. Alternative: a switch kept per browser (would need `localStorage`; allowed only because the look is no content and no navigation).

### Frame (step 36) — postponed
- **D101 — the Git count in the frame:** **Postponed 2026-11-30 (decide later):** "Git (n)" runs `git status` on every page view; fast in a small repository, every page waits for it in a large one. Options: keep the count a few seconds per repository; or show the link at once and fill in the number after the page from the Git JSON; or leave it.
