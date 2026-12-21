# f01 — Repositories, access and the listing (steps 14–27)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f01 step N", "f01 D…".*

## Repository file format (steps 14–22)

One file per repository in the folder set by `mizoine.repositories-dir` — **default: the current directory** (decided 2026-11-18). The file name is the repository name: `notes.yaml` → `/notes/`. Every `*.yaml` in that folder counts, except the users file (never a repository). A dedicated folder (e.g. `--mizoine.repositories-dir=repositories`) keeps other YAML files out.

```yaml
# repositories/notes.yaml
path: /home/artem/notes        # root folder of the repository; relative paths are resolved against this file's folder
access:                        # username → folders the user may access (including everything below them)
  artem: ["/"]                 # "/" = the whole repository
  guest: [public, projects/shared]
```

Rules (implemented in step 14; decisions D1–D8 below):
- Repository name: from the file name `<name>.yaml`; letters, digits, `.`, `_`, `-`; not starting with `.`; case-sensitive. Names used by the application itself (`login`, `logout`, `error`, `default-ui.css`, `favicon.ico`, `ui`) are rejected.
- `path` should be an existing folder. If it is missing or wrong, the file is still readable and the repository has a *problem* (D8).
- `access` keys are usernames (case-sensitive, like `users.yaml`); each a list of folders. Missing or empty `access` → nobody has access (warning). A user not in `users.yaml` gives a warning, not an error: users can be added later (step 16).
- Folders in `access` are relative to the repository root, written with `/`; a leading `/` also means the root (`/public` = `public`). `.`, `..`, hidden names (D3), backslashes and NUL are rejected.
- Duplicate keys (e.g. a username twice) are rejected; unknown fields are ignored with a warning (same as `users.yaml`).

### Repositories: overview of steps 14–22
*Planned 2026-11-18.* Covers request 1 ("ok" page per repository: steps 14, 16–18), the start page with the user's repositories (step 19), request 2 (subfolder listing: steps 20–21), plus docs (step 22). Step 15 (OpenAPI) was inserted on request and applies to all endpoints from then on. Repository files are read lazily on request, which also gives reload without restart (step 16).
Read-only for now: nothing is written to the repository. Writing and the AI-agent role (BACKLOG §7) come later.

### 14. Repository file model and parser  ☑
Pure unit tests, `@TempDir`, like step 3.
- **Red** — `RepositoryFileParserTest`:
  1. valid file → `RepositoryConfig(name, root, grants)`; name taken from the file name without `.yaml`
  2. relative `path` is resolved against the folder of the file; absolute path kept
  3. `path` missing, not existing, or a file instead of a folder → the file is still **readable**: the config is returned with a *problem* ("root folder /x does not exist"), not an exception (D8)
  4. invalid repository names (`.hidden.yaml`, `my repo.yaml`, reserved `login.yaml`) → exception
  5. folder grants: `"/"` = root; `public`, `public/`, `/public` all mean the same (a leading `/` is the repository root, not the disk root); `..`, `a/../../b` and hidden names are rejected
  6. empty `access` → valid, nobody has access (warning logged)
  7. malformed YAML → exception with line/column, not the content (same as step 3)
  8. unknown fields → ignored, warning names each field (same as step 3.8)
  9. **two levels of failure (D8):** *unreadable* — malformed YAML, invalid repository name, invalid `access` section (e.g. a grant with `..`) → `RepositoryFileException`, permissions unknown; *readable with problems* — everything else (root folder) → config with a list of problems
- **Green:** `record RepositoryConfig(name, root, grants, problems)`, `record FolderGrant`, `RepositoryFileParser` (Jackson YAML tree, as in `UsersFileParser`). `access` is parsed and checked first, so permissions are known even when the rest is wrong.
- *Done, with additions:* 57 test cases (`RepositoryFileParserTest`, many parameterized).
  - `RepositoryNames.isValid` is separate, for the lookup by URL in step 16. Reserved: `login`, `logout`, `error`, `default-ui.css`, `favicon.ico` (and `ui` since step 24).
  - `FolderGrant` = path segments; `/` = whole repository. Rejected (file unreadable): empty, `.`/`..`, hidden names (D3), backslash, NUL; folders not given as a list; `access` not a mapping; blank username.
  - **Duplicate keys** (e.g. a username twice under `access`) make the file unreadable instead of silently using the last one (Jackson `STRICT_DUPLICATE_DETECTION`).
  - Missing `access` = empty: nobody has access, warning. Missing or non-text `path`, missing folder, file instead of folder → *problems* (D8).
  - Refactoring: YAML reading with position-only error messages moved to `config/YamlFiles`, shared by users and repository files. Duplicate keys are now rejected in `users.yaml` too (new test first).

### 15. OpenAPI documentation  ☑
*Requested 2026-11-18:* all API methods are annotated so OpenAPI documentation can be generated; the build generates it. *Decided 2026-11-18 (D9):* no Swagger UI, and the **application does not serve the description** — it exists only as a file in the repository.
- **Dependencies:** `io.swagger.core.v3:swagger-annotations-jakarta` 2.2.55 (compile: annotations only); `org.springdoc:springdoc-openapi-starter-webmvc-api` 3.2.0 (**test** scope: builds the description in tests, not part of the jar). *Updated 2026-12-21:* swagger-annotations 3.0.0 and springdoc 3.3.0; swagger 3 has the Jakarta annotations in `swagger-annotations` itself, the `-jakarta` artifact is gone. `docs/openapi.yaml` came out unchanged.
- **Output:** `docs/openapi.yaml`, committed. Written by `OpenApiDocumentationTest` during `mvn verify`; changes show up in `git diff`.
- **Red** — `OpenApiDocumentationTest` (`@SpringBootTest` + MockMvc, test user):
  1. description has title "Mizoine" and an API version
  2. `GET /` is documented: summary, `200` as `text/html`, `401`
  3. security scheme HTTP Basic declared and required for all operations
  4. `docs/openapi.yaml` is written and equals the description served in the test
- **Green:** `@Tag`, `@Operation`, `@ApiResponse` on `HelloController`. The API-wide part (`@OpenAPIDefinition`: title, version, server; `@SecurityScheme` HTTP Basic) is in **test code**, `OpenApiDocumentationTest.ApiDescription` — a configuration class in the application would suggest that it serves API docs (refactored 2026-11-18, output unchanged).
- **Check:** the built jar contains no springdoc classes; `/v3/api-docs` on the running jar → 404 for a logged-in user.
- **From now on (CLAUDE.md):** every endpoint step adds annotations, and its tests check the endpoint in the description (summary, parameters, response codes and media types — JSON and HTML).
- *Done, with findings:*
  - The springdoc Maven plugin (planned first) was dropped: it starts the application and fetches `/v3/api-docs`, which the jar no longer has (D9). The test generates the file instead.
  - *(added)* `servers` is the relative `/`: springdoc puts the test instance's `http://localhost` there by default, which is wrong for every real installation.
  - `GET /` documents `200 text/html`, `302` (browser not logged in) and `401` (HTTP Basic challenge).
  - API version in the description is `1.0` (an annotation constant): the swagger model classes are test-only, so the pom version cannot be set from main code. API version ≠ artifact version anyway.
  - The description endpoint `/v3/api-docs` (constant `OpenApiDocumentationTest.API_DOCS_PATH`) exists only in `OpenApiDocumentationTest`: springdoc is switched off for all other tests in `src/test/resources/config/application.yaml`; `ApiDocsNotServedTest` checks 404 there (added 2026-11-18).
  - Checked: the jar contains `swagger-annotations-jakarta` only, no springdoc; on the running jar `/v3/api-docs`, `/v3/api-docs.yaml` and `/swagger-ui.html` → 404 for a logged-in user.

### 16. Lazy repository lookup  ☑
*Decided 2026-11-18:* repository files are **not** loaded at startup. On each request to `/{repository}/…` the matching file `<repositories-dir>/<repository>.yaml` is looked up and read when needed.
- **Red** — `RepositoryRegistryTest` (unit, `@TempDir`, counting parser as in step 9):
  1. first request for `notes` reads `notes.yaml` and returns its config; other files in the folder are not read
  2. unchanged file → not read again (modification time + size, as in step 9)
  3. changed file → read again on the next request; new grants apply
  4. removed file → repository unknown (404)
  5. file added while running → found on the next request
  6. unreadable file → repository treated as unknown (404, D2); error logged **once** per file version, naming the file; a previously loaded valid version is **not** kept (D7)
  7. readable file with problems (e.g. root folder missing) → returned with its problems, error logged once; the controller decides what the user sees (D8, step 18)
  8. **name check before any file access:** names that are not valid repository names (`..`, `.git`, `a/b`, `a%2fb`, reserved `login`) → unknown without touching the file system
  9. lookups of names without a file do not grow the cache (random URLs cannot fill memory)
  10. a username in `access` that is not in `users.yaml` → warning when the file is read, naming user and repository
- **Red** — `RepositoriesStartupTest` (`ApplicationContextRunner`):
  1. `mizoine.repositories-dir` not set → the current directory is used, no warning *(decided 2026-11-18; first planned as "no repositories, warning")*
  2. folder missing → starts, warning; requests answer 404 until the folder exists
  3. empty folder → starts (no warning needed; the start page tells the user)
  4. *(added)* the users file in the repositories folder (e.g. `./users.yaml` with the default `.`) is never a repository
- **Red** — also in `RepositoryRegistryTest`: `all()` lists the repositories of all `*.yaml` files in the folder, reading only new or changed files (same cache as `find`); non-`.yaml` files and invalid names are skipped; unreadable files are left out (permissions unknown).
- **Green:** `RepositoryRegistry.find(name)` → `Optional<RepositoryConfig>` and `all()`; cache `name → (file version, config)`; `RepositoryFileParser` from step 14.
- *Done, with findings:*
  - 22 unit tests (`RepositoryRegistryTest`) + 5 startup tests (`RepositoriesStartupTest`) + 2 property tests.
  - Unreadable files are cached as "unreadable" with their file version, so they are neither parsed nor logged again until they change.
  - "User exists" for the warning uses Spring's `UserDetailsService` (`loadUserByUsername`), so the users code did not change. Unit tests pass a plain predicate.
  - *(added)* broken files in the folder are not even mentioned at startup (nothing is read); `all()` also drops cache entries of removed files; a folder created after startup is picked up.
  - `mizoine.repositories-dir` defaults to `.` (the current directory). `RepositoriesConfig` warns at startup only when the folder is missing; an empty folder gives no warning.
  - The users file is never a repository: compared as normalized absolute path, so `./users.yaml` and `data/../users.yaml` match.
  - **Finding:** Spring's default text → `Path` conversion first looks for the text on the **classpath**: `.` became `target/test-classes`, and `mizoine.users-file=application.yaml` would have pointed to the copy inside the application. A `@ConfigurationPropertiesBinding` converter fixed only defaults, not explicit values. So `MizoineProperties` binds both paths as text and offers `usersFilePath()` / `repositoriesDirPath()` (`Path.of`, relative to the working directory). Test: `MizoinePropertiesTest.pathsAreFileSystemPathsNotClasspathResources`.
  - Checked with the jar: starts without the setting, logs the warning, start page as before.

### 17. Access rules  ☑
Pure unit tests — the core of the security of this feature.
- **Red** — `RepositoryAccessTest`:
  1. grant `/` → user may enter every folder
  2. grant `public` → may enter `public` and `public/a/b`; not `publicity`, not `private`
  3. a folder *above* a granted one (e.g. root when only `projects/shared` is granted) may be entered, but shows only the way to the granted folders (D4)
  4. user without any grant → no access to the repository at all
  5. usernames are case-sensitive
- **Green:** `RepositoryAccess` with `canEnter(user, folder)` and `visibleChildren(user, folder, children)`.
- *Done, with additions:* 12 unit tests (`RepositoryAccessTest`).
  - API: `RepositoryAccess.of(config, username)` → `hasAccess()`, `isWholeRepository()` (decides D8 details), `canEnter(folder)`, `visibleChildren(folder, children)`. Folders are path segments, like `FolderGrant`.
  - *(added)* several grants add up; an empty folder list means no access; anonymous (`null`) has no access; folder names are case-sensitive.
  - *(added)* hidden names (D3) are filtered here too — never visible nor enterable, even with grant `/` — so no caller can forget it. Step 20 still blocks them at the path level.
  - `visibleChildren` keeps the given order; sorting is the listing's job (step 21).

### 18. `/{repository}/` — "ok" page  ☑
- **Red** — `RepositoryControllerTest` (`@SpringBootTest` + MockMvc, test repositories in `src/test/resources/repositories/`):
  1. user with access → 200, small page with `ok`
  2. unknown repository → 404
  3. existing repository, user without any grant → 404, same response as unknown (D2)
  4. anonymous → login redirect / 401, as for every page (step 5)
  5. `/notes` without trailing slash → redirect to `/notes/` (D5)
  6. `/`, `/login`, `/logout`, `/default-ui.css` still work (no clash with `/{repository}/`)
  7. readable file with problems, user with grant `/` → **500 with details**: what is wrong (e.g. "root folder /x does not exist") and which file to fix (`notes.yaml`); as JSON or HTML like step 21 (D8)
  8. same, user with a partial grant → 500 without details ("repository not available"); no paths in the response
  9. same, user without grant → 404 (D2)
  10. unreadable file → 404 for everyone, details only in the log
- **Green:** `RepositoryController` with `GET /{repository}/`, Thymeleaf template `repository.html`.
- **OpenAPI** (step 15): annotations; `OpenApiDocumentationTest` checks the path, parameter `repository` and responses 200/302/401/404/500.
- *Done, with findings:* 15 tests (`RepositoryControllerTest`) + 2 OpenAPI tests.
  - Test repositories in `src/test/resources/repositories/` (`notes`, `private`, `moved`, `broken`) use `path: .` (their own folder), so no empty folders are needed in Git.
  - **HTML only for now:** the page and the 500 details are `text/html`; `Accept: application/json` → 406 (test `jsonIsNotAvailableYet`). JSON comes with step 21.
  - 404 for unknown, unreadable and "no grant" is one `ResponseStatusException(NOT_FOUND)`: identical status, headers and body (tested).
  - `/{repository}` redirects to `/{repository}/` for every valid name (reveals nothing); invalid names (e.g. `/.hidden`) → 404 without redirect.
  - **springdoc leaves out methods that return `ModelAndView`.** First taken for "springdoc drops trailing slashes" — wrong; with a view name (`String`) and the 500 status set on the response, both `/{repository}` and `/{repository}/` are documented under their real paths.
  - Live-tested with the jar: all cases as in the tests; the problem file and the unreadable file are logged once each.

### 19. Start page: the user's repositories  ☑
*Requested 2026-11-18.* Extends the start page of step 7: the greeting stays as heading, the list of repositories comes below it.
- **Red** — `StartPageTest` (`@SpringBootTest` + MockMvc, test repositories folder):
  1. user with grants in two of three repositories → page lists exactly those two, as links `<a href="notes/">notes</a>`, sorted by name
  2. user without any grant → page says "No accessible repositories configured for you." (HTML-escaped username in heading as before)
  3. no repositories at all (folder missing or without repository files) → same message; status 200
  4. repository whose file is readable with problems (D8): listed with a "not available" note; the note shows the problem only to users with grant `/`
  5. unreadable repository files are not listed (permissions unknown, D7)
  6. `Accept: application/json` → `{"repositories":[{"name":"notes","available":true}, …]}` (same content negotiation as step 21, D6)
  7. anonymous → login (unchanged)
- **Green:** `HelloController` → `StartPageController`, using `RepositoryRegistry.all()` and `RepositoryAccess`; template `hello.html` → `start.html`. Update `HelloControllerTest` and the greeting tests from step 7.
- **OpenAPI** (step 15): `GET /` gets the JSON response (`application/json`) next to `text/html`; `docs/openapi.yaml` changes accordingly.
- *Done, with findings:* 16 tests (`StartPageTest`) + 1 (`StartPageWithoutRepositoriesTest`); `HelloControllerTest` was folded into `StartPageTest` (it would have needed a mocked registry); `HelloController` → `StartPageController`, `hello.html` → `start.html`.
  - JSON: `{"user":"guest","repositories":[{"name":"moved","available":false},{"name":"notes","available":true}]}`; `problems` only for users with grant `/` (D8), otherwise left out.
  - **D6 needed a setting:** with an HTML and a JSON method for one URL, Spring chose **JSON** for no `Accept` header and for `*/*` (plain curl). `WebConfig` sets HTML as default content type for requests without preference. App-wide: error responses without `Accept` are HTML pages now too (JSON when asked for) — consistent with D6. Browsers send `text/html` explicitly and were not affected.
  - Side effect in tests: `OpenApiDocumentationTest` now asks for `application/json` / `application/vnd.oai.openapi` explicitly.
  - springdoc merges the HTML and JSON methods into one operation and takes the texts from one of them: both methods use the same summary, description and response texts.
  - Live-tested with the jar: plain curl → HTML list; JSON for guest without and for artem with problems; 404 as HTML by default, as JSON when asked for.

### 20. Safe paths inside a repository  ☑
Before anything below the root is exposed.
- **Red** — `RepositoryPathsTest` (unit, `@TempDir`) and a few MockMvc cases:
  1. `a/b` resolves inside the root
  2. `..`, `a/../../x`, URL-encoded `%2e%2e`, `%2f`, backslashes, NUL → rejected (404 over HTTP; Tomcat or Spring Security's firewall may already answer 400 for some — the test accepts 400 or 404, never 200)
  3. a symbolic link pointing outside the root → not followed, treated as not existing
  4. `.git` and other names starting with `.` → not visible, not reachable (D3)
  5. not existing folder → 404; a file instead of a folder → 404 for now (files come later)
- **Green:** `RepositoryPaths.resolve(root, relative)` using `normalize()` + `toRealPath()` and a check that the result is still under the root's real path.
- *Done, with findings:* 21 unit tests (`RepositoryPathsTest`) + 31 HTTP tests (`UnsafeUrlTest`: 14 unsafe URLs in-process and on a real server, plus session tests).
  - API: `RepositoryPaths.resolveFolder(root, segments)` → real path of an existing folder inside the root, or empty; `childFolders(root, segments)` → visible subfolder names, sorted (for step 21).
  - Rejected: `.`, `..`, empty, `/`, `\`, NUL in a segment; hidden names (D3); symbolic links whose real target is outside the root **or hidden** (*added:* a link `git` → `.git` would otherwise make `.git` reachable). Links staying inside the root work; a root that is itself a link works.
  - **Finding — rejected URLs became login redirects with the session id in the URL.** On a real server, URLs like `/notes/../private/` or `/notes/%2e%2e/` are rejected by Spring Security's firewall with 400; Tomcat then renders the error via `/error`, which required a login, so the client got `302 /login;jsessionid=…`. Fixed:
    - error dispatch needs no login (`dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()`); a direct `GET /error` still needs login (tested). Error pages show no internals (step 8).
    - `server.servlet.session.tracking-modes: cookie`: the session id is never put into URLs (tested via the effective tracking modes).
  - MockMvc did not show the problem (no error dispatch, no URL normalization): only the real-server tests did.
  - Live-tested with the jar: all unsafe URLs → 400; first anonymous visit → `302 /login` without session id.

### 21. Subfolder listing: JSON and HTML  ☑
Replaces the "ok" page of step 18 for folders. Also: replace the temporary test `RepositoryControllerTest.jsonIsNotAvailableYet` and give the 500 problem page (D8) a JSON variant.
- **Red** — `RepositoryListingTest` (MockMvc):
  1. `GET /notes/` with `Accept: application/json` → 200, `{"repository":"notes","path":"/","folders":["a","b"]}`; sorted by name; only folders, no files
  2. same with `Accept: text/html` → HTML page with a link per subfolder (`<a href="a/">a</a>`) and a link to the parent folder below the root
  3. deeper folder `GET /notes/projects/shared/` → its subfolders; `path` is `/projects/shared/`
  4. only folders the user may see (D4); hidden folders never listed (D3)
  5. no `Accept` header or `*/*` → HTML (D6); `Accept: application/xml` only → 406
  6. folder names with spaces, `#`, `%`, non-ASCII → correctly encoded in links and JSON, HTML-escaped in the page
  7. `/notes/projects` (no trailing slash) → redirect to `/notes/projects/` so relative links work
- **Green:** controller method with `GET /{repository}/**`, content negotiation by `produces` (`application/json` and `text/html` handler methods; HTML default already set by `WebConfig`, step 19), `record FolderListing(repository, path, folders)`, template `folder.html`.
- **OpenAPI** (step 15): both media types, the path parameter, 302/404/406/500.
- *Done, with findings:* 14 tests (`RepositoryListingTest`, tree with special names created in a temporary folder) + step 18 tests updated (JSON listing, JSON problem page, problems below the root) + 4 double-encoded attack URLs in `UnsafeUrlTest`.
  - One pattern `/{repository}/{*path}` for all folders (HTML and JSON method); `/{repository}` (no slash) keeps its own redirect from step 18. `{*path}` is already URL-decoded.
  - Below the root, the trailing-slash redirect is given **only for folders the user may open** — otherwise 404 (a redirect would tell that the folder exists; also keeps e.g. `/v3/api-docs` at 404).
  - Links: `UriUtils.encodePathSegment` per name (`with%20space/`, `hash%23/`, `%C3%9Cn%C3%AFcode/`, `a%20%3Cb%3E/`), text HTML-escaped by Thymeleaf. The redirect URL is fully encoded, so names with `{` are not taken for URI template variables. Root: link to the start page; below: link `../`.
  - JSON problem page (D8): `{"repository","error":"repository not available","file","problems"}`, `file`/`problems` only for grant `/`.
  - **Finding — Spring Security's firewall rejects an encoded `%` (`%25`):** folders with `%` in their name were listed but not reachable (400). *Decided 2026-11-18:* keep the firewall unchanged (a first fix allowed `%25`; reverted) and **hide folders with `%` in the name**, like hidden folders (`RepositoryPaths`): not listed, not reachable. Very rare in practice. Double-encoded attacks (`%252e%252e`, `%252egit`, …) stay in `UnsafeUrlTest` (rejected with 400).
  - **Finding — springdoc's merging of an HTML and a JSON method for one URL depends on method order:** here it dropped the HTML variant (on the start page it happened to work). Now each such URL is documented on the HTML method with both media types, and the JSON method is `@Hidden` (also changed on the start page). springdoc writes `{*path}` as `{path}`.
  - Folder names with `;`, `\` or NUL stay unreachable (firewall) — on Linux only `;` is realistic.
  - Live-tested with the jar: links and JSON for special names, guest sees only `public`, `.git` → 404, redirect without slash.

### 22. Documentation  ☑
- `repositories.example/notes.yaml` (committed, checked by a test like step 10); real repository folder git-ignored if kept in the project.
- README: already describes `mizoine.repositories-dir`, the file format and browsing (2026-11-18, after step 21); check that it is complete, add an example repository folder.
- *Done:*
  - `repositories.example/`: `notes.yaml` (grant `/` for `alice`, the example user) and an example tree `notes/public`, `notes/projects/shared` (each folder with a README: Git keeps no empty folders).
  - `RepositoriesExampleTest`: the example is valid together with `users.example.yaml` — no problems, no warnings (so `alice` exists), expected folders listed.
  - `.gitignore`: `/repositories/` (real repositories folder in the project). Checked with `git check-ignore`.
  - README checked against the application and completed: run steps with `repositories` (not the default `.`, which would read `users.example.yaml` as a repository); all reserved names; JSON example matching the example repository; 404 for no access; new section "Development" (TDD, `mvn verify` with Checkstyle and `docs/openapi.yaml`, dependency check).
  - Followed the README literally with the jar: own user sees `notes`; the curl example returns exactly the documented JSON; no warnings in the log.

### 23. Favicon  ☑
*Requested 2026-11-19:* the favicon of the old version, also without login.
- **Red** — `FaviconTest`: anonymous and logged-in `GET /favicon.ico` → 200, `image/x-icon`, the archived file (ICO header checked); `Cache-Control: max-age=604800, public`; `POST` stays forbidden; `/favicon.png` still needs login. `OpenApiDocumentationTest`: entry with `image/x-icon` and `security: []`.
- **Green:** `src/main/resources/favicon.ico` (copied unchanged from the old version, 48×48 and 32×32), `FaviconController` (replaced by a resource handler in step 25), and `GET /favicon.ico` → `permitAll` in `SecurityConfig`.
- *Done, with findings:*
  - A static file would not work: `/{repository}` matches `/favicon.ico` before the static resources and answers 404 (reserved name). Hence a controller; `favicon.ico` stays a reserved repository name.
  - No `produces` on the mapping: without an `Accept` header D6 assumes `text/html`, then `/{repository}` would win again. The content type is set on the response.
  - Spring Security keeps the controller's `Cache-Control` (it adds its no-cache headers only when none are set).
  - `RepositoryControllerTest` used `/favicon.ico` as an example of an invalid name; now `/.hidden`.
  - Checked on the real server with a browser's `Accept` header: 200, the same bytes as the old version.

### 24. Public files under `/ui/`  ☑
*Requested 2026-11-19:* `/ui/**` without login, for the user interface later; logos and other public files go there.
- **Red** — `UiResourcesTest` (real server): anonymous and logged-in `GET /ui/…` → 200 with the file's content type, also in subfolders (`ui/test/hello.txt` exists only in the test resources); missing files and folders (`/ui/`, `/ui/test/`, `/ui`) → 404; `POST` → 403; ten traversal variants (`..`, `%2e%2e`, `%2f`, `%5c`, `%252e`, `//`, `;x=1`) serve nothing from outside `ui/`; `/notes/` still works. `RepositoryFileParserTest`: `ui` is no repository name.
- **Green:**
  - `WebConfig`: resource handler `/ui/**` → `classpath:/ui/`, ordered before the controllers.
  - `spring.web.resources.add-mappings: false`.
  - `SecurityConfig`: `GET /ui/**` → `permitAll`.
  - `ui` reserved in `RepositoryNames`.
  - `favicon.ico` moved to `src/main/resources/ui/`, so it is also at `/ui/favicon.ico`.
- *Done, with findings:*
  - Same clash as in step 23: `/{repository}/{*path}` matches `/ui/…` and wins over static resources. Ordering the resource handlers first works only without Spring Boot's own `/**` mapping, which would then answer every URL. Checked: with it on, the start page and repositories give 404 (tests fail).
  - The traversal tests passed before the fix too (firewall, Tomcat and the resource handler reject them already). They stay as a guard.
  - Not an operation in the OpenAPI description: springdoc lists controllers, not resource handlers. Mentioned in the common description (`info.description`) instead, together with `/favicon.ico` (requested).
  - Caching: Spring Security's default `no-cache` applies to `/ui/**` for now; set caching when the user interface has real files.

### 25. Consistency and simplification  ☑
*Requested 2026-11-19:* check the docs against the code; remove duplication in code and tests. Behaviour unchanged, except that grants of `%` folders are now rejected (they were never reachable).
- **Docs:** DEV.md (old port in the smoke test of step 9, `ui` in the reserved names, `/favicon.ico` no longer an example of an invalid name); OpenAPI (folder listing: `%` names are hidden too; `GET /{repository}`: login redirect and the same 401 text as elsewhere).
- **Code:**
  - `ApiTexts`: the texts several endpoints share (login redirect, 401, 406) and the note on HTML + JSON on one URL, instead of copies in both controllers.
  - `FolderNames`: one rule for hidden (`.` or `%`) and plain names, used by `FolderGrant`, `RepositoryAccess` and `RepositoryPaths` (before: three checks, two of them without `%`). Red: `FolderNamesTest`, `%` in `RepositoryAccessTest` and in the grants of `RepositoryFileParserTest`.
  - `FaviconController` removed: `/favicon.ico` is a resource handler for `ui/favicon.ico` in `WebConfig` (7 days cache), possible since step 24. `FaviconTest` stayed green throughout.
- **Tests:**
  - `src/test/resources/config/application.yaml` sets `mizoine.users-file` and `mizoine.repositories-dir` for all Spring Boot tests (was repeated in 18 classes; tests without `repositories-dir` read the project root before).
  - `TestUsers` (names, `password(user)`, `loggedInAs(user)` for MockMvc, `basicAuthHeader(user)`) and `TestHttp` (requests to the real test server) instead of credentials and `HttpClient`/Base64 code in many classes; `ProxyHttp` builds on `TestHttp`.
  - `OpenApiDocumentationTest` reduced to smoke tests (requested): title and common description, every endpoint has a summary, the file is written. Details are reviewed in `docs/openapi.yaml`; CLAUDE.md updated.
  - `FaviconTest` reduced to `/favicon.ico` itself; the general rules for `/ui/**` are in `UiResourcesTest`.

### 26. Files in the folder listing  ☑
*Requested 2026-11-19:* show files too, not only folders.
- **Red:**
  - `RepositoryPathsTest`: `childFiles` lists only regular files, sorted, without hidden names (`.` or `%`), without links leading outside the root or to hidden files; links inside work; nothing for missing or unsafe folders.
  - `RepositoryAccessTest`: `visibleFiles` — all files inside a granted folder, none above one (D4: only the way down), none outside the grants, never hidden ones.
  - `RepositoryListingTest`: JSON has `files` next to `folders`; for `guest` no files at `/` and `projects/`, the files of `projects/shared/`; HTML shows file names as text without links (escaped); "Empty folder." only when there are neither.
  - `RepositoriesExampleTest`: the README's curl example (`projects/` has `README.md`).
- **Green:** `RepositoryPaths.childFiles` (same checks as folders: `children(...)` with the kind of entry), `RepositoryAccess.visibleFiles`, `FolderListing.files`, `folder.html`.
- *Decided:* files are names only, no links: they cannot be opened yet, and a link would lead to 404. JSON gets a new field `files`; `folders` is unchanged, so existing clients keep working.

### 27. File names with non-ASCII characters  ☑
*Reported 2026-11-19:* the browser showed `Ru��cksendeportal - Statusverfolgung.pdf` instead of `Rücksendeportal - Statusverfolgung.pdf`.
- **Cause** (reproduced with the jar): Java decodes file names with the charset of the process locale (`sun.jnu.encoding`), not `file.encoding` (UTF-8 by default since Java 18). Started without a UTF-8 locale (`LANG=POSIX` or none, typical for services), it is `ANSI_X3.4-1968`: every non-ASCII byte becomes `�`. The name was decomposed (NFD, `u` + combining diaeresis, as macOS writes it), hence `Ru` + two `�`. `-Dsun.jnu.encoding=UTF-8` is ignored. HTML and JSON were correct.
- **Fix:** run with a UTF-8 locale (`LANG=C.UTF-8`; systemd: `Environment=LANG=C.UTF-8`); the application itself cannot change it. Documented in the README; start script `docs/mizoine.sh` sets `LANG=C.UTF-8` and removes `LC_ALL`/`LC_CTYPE`, which would override it.
- A startup warning (`FileNameEncoding` with its test) was added first and removed again on request: the documentation and the start script are enough.
- *2026-11-24 (requested):* `docs/mizoine.sh` starts Mizoine **in the background** (`nohup`, log `mizoine.log`, process ID `mizoine.pid`). It refuses a second start, replaces a stale PID file, and waits until Spring logs "Started MizoineApplication" or Java ends (then the end of the log is shown). Stop: `kill $(cat mizoine.pid)` (graceful shutdown). README: section "Start and stop on a server".
  - Tested by hand: start → 200; second start refused; `kill` → graceful shutdown; stale PID file plus a port in use → "did not start" with Spring's reason, no PID file left.
  - A first version waited a fixed 3 s and reported "started" before the server answered, or even when the port was in use; now it waits for the log line.
- Guard: `RepositoryListingTest.nonAsciiFileNamesStayAsTheyAreOnDisk` (an NFD name comes out unchanged in JSON and HTML).
- **Checked live:** with `LANG=POSIX` the names are broken; with `LANG=C.UTF-8` both NFD and NFC names are correct. `docs/mizoine.sh` from an empty environment with `LC_ALL=POSIX`: names correct; without a jar it stops with a message; of several jars it takes the newest (`sort -V`: 1.0.10 after 1.0.9).
- *Not changed:* names are not normalized (NFD stays NFD): plain files are the source of truth, and browsers show both forms the same.

## Decisions

### Repositories and API documentation (steps 14–22) — decided 2026-11-18
- ~~Load all repository files at startup?~~ **Decided 2026-11-18:** no — lazy lookup per request (step 16).
- **D1 — file format:** `access` as a map `username → [folders]` (shown above). **Decided:** yes — short to write, duplicates impossible. Alternative: a list of `{user, folders}` entries.
- **D2 — no access vs. unknown:** **Decided:** both **404**, so a user cannot find out which repositories or folders exist. Alternative: 403 for "exists, but not for you".
- **D3 — hidden folders:** **Decided:** all names starting with `.` (`.git`, `.mizoine`, …) are never listed nor reachable. Alternative: hide only `.git`. *Added 2026-11-18:* names containing `%` are hidden the same way (the firewall rejects them in URLs, step 21).
- **D4 — folders above a granted folder:** with only `projects/shared` granted, **Decided:** the user may open `/notes/` and `/notes/projects/`, but sees only `projects` and `shared` on the way. Alternative: the user must open `/notes/projects/shared/` directly.
- **D5 — trailing slash:** **Decided:** folder URLs end with `/`; without it → redirect. Needed for relative links in the HTML.
- **D6 — default format:** **Decided:** HTML when `Accept` is missing or `*/*` (browsers, plain curl); JSON only when asked for. Anything else → 406.
- **D7 — invalid repository file while running:** **Decided:** the repository becomes unknown (404) until the file is fixed, error logged once. Different from `users.yaml` (step 9 keeps the last valid users): keeping old permissions after the file was changed could keep access the editor wanted to remove. Alternative: keep the last valid version, like users.
- **D8 — error details for entitled users** *(added 2026-11-18 by request):* if the repository file can be read far enough to know the permissions, a user with a grant for the **whole repository** (`/`) gets the details of what is wrong (e.g. a wrong root path), with HTTP 500. Users with partial grants get 500 without details; users without a grant get 404 (D2). If the permissions cannot be read (malformed YAML, broken `access` section), everyone gets 404 and the details go only to the log (D7).
- **D9 — Swagger UI:** **Decided 2026-11-18:** no Swagger UI, and the application does not serve the API description at all; it is generated during the build into `docs/openapi.yaml` in the repository (step 15).
- Repository names share the URL space with the application (`/login`, `/logout`, …): reserved names are rejected (step 14). Alternative: a prefix like `/r/{repository}/` — not chosen: `/{repository}/` was requested.
- ~~The start page `/` could list the user's repositories~~ **Decided 2026-11-18:** yes, step 19.
- ~~Fail to start without repositories?~~ **Decided 2026-11-18:** no; folder missing or empty → start (warning in the log if missing), message on the start page.
- ~~Repositories folder when not set?~~ **Decided 2026-11-18:** the current directory (`.`); the users file in it is never a repository.
