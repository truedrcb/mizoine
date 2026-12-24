# f03 — Git in the browser (planned 2026-11-24)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f03 step N", "f03 D…".*

*Requested 2026-11-24:* `/{repository}/.git/` is a reserved address for Git in the browser, not the real `.git` folder.
- The page shows the Git status of the repository, with stage / unstage (all or single files), a commit message, commit, pull and push.
- The same functions are an HTTP API. MCP is not needed (T4.4).
- Git access is granted like a subfolder in the repository file: `/` includes it; `.git` grants only it.

**Principles kept (BACKLOG):**
- Plain files and Git stay the truth. Mizoine runs the same `git` commands a human would (T4: "the same thing can be done by hand"), and adds no state of its own.
- An independent layer: without a Git grant, or without `git` installed, nothing else changes.
- Agents write, humans commit: the MCP tools stay without commit and push (BACKLOG §4).

**HTTP (D35):**

| Request | What |
|---|---|
| `GET /{repository}/.git/` | The status: HTML page (D6 default) or JSON |
| `POST /{repository}/.git/stage` | `paths` (one or more), or `all` |
| `POST /{repository}/.git/unstage` | the same |
| `POST /{repository}/.git/commit` | `message` |
| `POST /{repository}/.git/pull` | fast-forward only (D37) |
| `POST /{repository}/.git/push` | the current branch to its upstream, never forced (D37) |

- **Answers:**
  - 404 without Git access, the same as for anything else not visible (D2);
  - 409 when Git refuses, with Git's message (nothing to commit, not fast-forward, push rejected, no upstream);
  - 504 when the remote does not answer in time.
- **Browser:**
  - plain forms with the CSRF token;
  - after an action, 303 back to the page, which shows the result (Post/Redirect/Get).
- **API clients:** JSON bodies, answered with the new status. JSON POSTs need no CSRF token, as for `/mcp`: cross-site forms cannot send JSON.
- **Every other path under `.git`** (`/{repository}/.git/config`, …) is 404 for everyone, also with grant `/`. The real `.git` folder is never read or written as files (D3 stays).

### 43. Git access in the repository file  ☑
- A grant `.git` (only at the top, not `public/.git`) gives Git access to the repository. `/` includes it.
  - Every other hidden name in `access` is still rejected (D3).
  - Example: `access: {artem: ["/"], editor: [notes, .git]}`.
- `RepositoryAccess.canUseGit()`.
- Git access covers the whole repository (D33). The status names every changed file, and a commit takes everything staged, also outside the user's file grants. A `.git` grant is therefore given only to someone who may see the whole repository's changes.
- Routing: `/{repository}/.git/…` is matched before the file URLs and never reaches `RepositoryPaths`.
  - Without Git access: 404.
  - With access: the page (step 45).
- The repository's folder page links to `.git/` for users with Git access.
- Tests:
  - parsing the grant (`.git` accepted; `a/.git`, `.gitx`, `.github` as hidden names rejected);
  - `canUseGit`;
  - 404 for guest;
  - `/{repository}/.git/config` is 404 also for artem;
  - `UnsafeUrlTest` still green.

- *Done 2026-11-24:*
  - **Data shape:** the `.git` grant is not a folder. `RepositoryConfig.gitUsers` holds the users with an explicit `.git`; `FolderGrant.isGit` recognizes it once, in the parser (`.git`, `/.git`, `.git/`). The folder grants never contain it, so no folder rule can mistake it for a folder. `a/.git`, `.git/objects`, `.gitx` and `.github` stay rejected (D3).
  - **Access:**
    - `RepositoryAccess.canUseGit()` = `.git` or `/`.
    - A user with `.git` alone has access to the repository (start page), and may enter the root, which shows nothing: the way to Git, as above a grant (D4).
  - **Address:** `RepositoryFiles.gitRoot(user, repository)` decides, for HTTP and later for anything else. The Git page lives in its own package `git`: `GitController` serves `GET /{repository}/.git/` (HTML, for now only the heading and a link back; the status comes in step 45) and `GET /{repository}/.git` (redirect). Everything else under `.git/` still reaches the file URLs, where `.git` is hidden: 404 for everyone, also for `/`.
  - The repository's root page links to `.git/` for users with Git access.
  - Tests:
    - `RepositoryFileParserTest`, `RepositoryAccessTest`;
    - `GitPageTest`: page, redirect, 404 without Git access; the `.git` folder neither read nor written by GET, PUT or DELETE, also with `/`; the root link; Git access alone;
    - the OpenAPI smoke test;
    - `UnsafeUrlTest` unchanged and green.
  - README: the grant in the repository file section.

### 44. Running Git and reading its status  ☑
- The data shape first (D36):
  - `GitStatus(branch, upstream, ahead, behind, List<Change>)`;
  - `Change(path, renamedFrom, staged, unstaged)`, with an enum `Kind` (modified, added, deleted, renamed, untracked, conflict).
- Read from `git status --porcelain=v2 --branch -z --untracked-files=all`: the stable machine format; `-z` keeps any file name intact (spaces, UTF-8, newlines).
- `GitCommands` runs the `git` program (T4):
  - always `git -C <root> …`, with a fixed list of arguments and no shell;
  - paths after `--`, with `--literal-pathspecs`;
  - not interactive: `GIT_TERMINAL_PROMPT=0`, and SSH with `BatchMode=yes`;
  - a time limit (`mizoine.git.timeout`, default 60 s), and Git's output kept to a limit.
- Git runs only where the repository root is the top of a working tree (`git rev-parse --show-toplevel` = the real root). Otherwise the page says "not a Git repository", and actions give 409 (D34).
- One at a time with Mizoine's own writes: Git commands run under `RepositoryWriter`'s lock. A pull changes files, and a commit reads the working tree. Changes outside Mizoine are handled by Git's own `index.lock`.
- Tests:
  - the parser, plain, on recorded `-z` output, including renames, conflicts, names with spaces and UTF-8, a detached HEAD and no upstream;
  - `GitCommands` on `@TempDir` repositories, with the test's Git cut off from the machine's settings (`GIT_CONFIG_GLOBAL`, `GIT_CONFIG_NOSYSTEM`);
  - a time limit that ends a hanging command.

- *Done 2026-11-24:*
  - **Data shape:** `GitStatus(branch, hasCommits, upstream, changes)`, `Upstream(name, gone, ahead, behind)`, `Change(path, renamedFrom, staged, unstaged)`, `Kind`.
    - `hasCommits` is needed in step 46: before the first commit, unstaging is `git rm --cached`.
    - `gone`: the upstream is set, but its branch no longer exists.
  - `GitStatusParser`, pure, reads porcelain v2 with `-z` (D36). A record it does not know is an error, not skipped.
  - `GitCommands`, the only place that starts `git`:
    - `git --literal-pathspecs -C <root> …`, arguments as a list, no shell;
    - no input;
    - the environment without the variables of `git rev-parse --local-env-vars` (`GIT_DIR`, `GIT_WORK_TREE`, …, which would point Git to another repository);
    - `GIT_TERMINAL_PROMPT=0`;
    - `GIT_SSH_COMMAND=ssh -o BatchMode=yes`, unless the server sets `GIT_SSH_COMMAND` or `GIT_SSH`. That also overrides a `core.sshCommand` setting; such a server sets `GIT_SSH_COMMAND` in its start script (README in step 48).
    - Each output stream is read in its own virtual thread, so Git cannot block on a full pipe.
    - Past the time or output limit, Git and everything it started (shell, SSH) are ended: `GitTimeoutException`, or `GitException`.
  - `status(root)`:
    - empty unless the root is the top of a working tree (`rev-parse --show-toplevel` = the real root, D34);
    - leaves out Mizoine's temporary upload files (`RepositoryWriter.TEMPORARY_PREFIX`, now public).
  - **Changed from the plan:** no lock with `RepositoryWriter` for the status. An upload copies into its temporary file *outside* the writer's lock, so a lock would not keep those files out of the status; filtering does. Reading the status changes no file. Whether pull (step 48) shares the writer's lock is decided there.
  - **Moved to step 45:** the setting `mizoine.git.timeout` and the Spring bean. `GitCommands` takes the time limit, output limit and environment in its constructor; nothing uses it before the page does.
  - Tests:
    - `GitStatusParserTest` (pure, on recorded output): spaces, UTF-8, a newline in a name, rename, copy, type change, conflict, ahead / behind, gone upstream, detached HEAD, no commits, unknown records;
    - `GitCommandsTest`, on real `@TempDir` repositories with Git cut off from this machine's settings (`TestGit`: own home, `GIT_CONFIG_NOSYSTEM`): not a repository, a subfolder, no commits, staged and unstaged changes, temporary files left out, a conflict after a merge, ahead and behind a bare remote, a detached HEAD, the time limit (an alias running `sleep 30` ends after 0.5 s), the output limit, Git not installed, literal paths, the environment.
    - Proven by removing `--literal-pathspecs` and the temporary-file filter: one test failed each time.
  - Untested branches, and why:
    - in `GitCommands.run`, a failing read of Git's output and an interrupted thread;
    - `status` when `rev-parse` succeeds but `status` fails (e.g. a damaged index);
    - `isTopOfWorkingTree` when the root vanishes between the two calls.
  - CRAP ≤ 9 (`GitStatusParser.parse`).
- *2026-11-25, review and refactoring of steps 43–44 (behaviour pinned by the tests, all green before and after):*
  - `GitCommands`:
    - the stream reader with its mutable thread field and `volatile` flags is replaced by a `FutureTask` per stream (`readNBytes(limit + 1)`, run in a virtual thread);
    - one deadline covers both streams and the exit;
    - starting the process is a method of its own;
    - `run`: CRAP 6.2 → 3.1.
  - `GitStatusParser`: an iterator over the records instead of index arithmetic, so a rename takes its old path as "the next record"; one `switch` per record type. `parse` CRAP 9 → < 5. Pinned additionally: a rename without its old path is an error.
  - `FolderGrant`: `of` and `isGit` split a path in one place.
  - `RepositoryFileParser`: returns its result as records (`Access`, `UserAccess`) instead of filling a `Set` passed in.
- *2026-11-25, the ub-mode tools installed and run for the first time (crapper, dryer, mutator; CLAUDE.md says how), on the files of steps 43–44:*
  - **crapper:** worst `GitStatusParser.kind` 9.0. It is a one-to-one `switch` over Git's letters, kept as it is. Then `GitCommands.run` 7.7. crapper also counts `catch` and `switch` labels, so it is higher than the JaCoCo estimate used before.
  - **dryer:** no candidates at 0.8.
  - **mutator**, per group of files with their test classes:

    | Files | Result |
    |---|---|
    | `git` package | 50 killed, 0 survived |
    | `FolderGrant`, `RepositoryFileParser` | 61 killed, 0 survived |
    | `RepositoryAccess`, `RepositoryFiles` | 42 + 34 killed (second run: only `RepositoryAccess` again), 1 survived (equivalent) |

    - Survivors, and what was done:
      - `GitStatusParser`: `substring(1)` before `parseInt` of "+2" was dead code (`parseInt` takes the '+'). Removed.
      - `GitCommands.remaining`: `Math.max(0, …)` was not needed (`Future.get` and `waitFor` treat a negative wait as none). Removed.
      - `GitCommands` output limit: exactly the limit was untested. New test `outputUpToTheLimitIsKept`.
      - `FolderGrant.of`: a backslash or NUL *at the start* of a folder was untested. New cases in the parser test.
      - **`RepositoryFileParser`: `git = false` → `true` survived.** Every user would have got Git access unnoticed: the Git test listed only users with `.git`. Now the test has a user without it, and the plain test checks `gitUsers` is empty.
      - `RepositoryAccess.canReadFile`: a *file* whose path equals a grant (a file `public` next to the granted folder `public`) was untested. New test `aFileWhosePathIsAGrantIsNotReadable`.
      - Left: `visibleChildren` `>` → `>=` (code from step 16) is an equivalent mutant. With equal sizes, a grant starting with the folder *is* the folder, handled by the branch above.

### 45. The Git page  ☑
- `mizoine.git.timeout` (default 60 s) and the `GitCommands` bean, with the server's environment (moved from step 44).
- `GET /{repository}/.git/`:
  - the branch, ahead / behind its upstream;
  - two lists, staged and not staged, each file with its kind;
- JSON with `Accept: application/json` (D6).
- A server page like the folder page (Thymeleaf, D35): it works without JavaScript and on the phone, under the strict CSP.
- File names link to the file's page where the user may read it.
- OpenAPI: `@Tag("Git")`, every status.
- Tests: page and JSON for a temporary repository with changes; "not a Git repository".

- *Done 2026-11-25:*
  - `mizoine.git.timeout` (default 60 s). `GitConfig` makes the `GitCommands` bean: `git` from the `PATH`, the server's environment, 16 MB output limit.
  - **Domain:** `GitStatus.staged()`, `unstaged()`, `conflicts()`, `isClean()`. A file changed again after staging is in both of the first two lists; a conflict is only in its own list.
  - **View:** `GitStatusView` (pure) gives the page's text.
    - the branch, or "detached HEAD";
    - the upstream: "origin/main: 2 ahead, 3 behind", "… up to date", "… gone", "no upstream";
    - lines of kind, path, old name and link.
    - The old name belongs only to the side that is the rename or copy: changed again after staging, the not-staged line has none.
  - **Links:** `RepositoryFiles.fileLinks(user, repository)` gives the file's URL by the same rule as reading (`readable`). None for a user with `.git` alone, for hidden names, for deleted files.
  - **Controller:** `GET /{repository}/.git/` as HTML (`git.html`, server page, no JavaScript) or JSON (`GitStatus`). A folder that is not the top of a working tree: the page says so, JSON gives 409 (D34).
    - Git failing (not installed, time limit) gives the default error page, 500, no details. Steps 46–48 add Git's messages for the actions.
  - **Moved to steps 46–48:** the forms for the actions, each with its own step.
  - README: "Git in the browser", with the "dubious ownership" case (`safe.directory`).
  - Tests:
    - `GitStatusTest`, `GitStatusViewTest` (pure);
    - `GitStatusPageTest`: real repositories with staged and not staged changes, rename, deletion, new file, UTF-8 and spaces; links for artem, none for Git access alone; JSON; clean; not a Git repository;
    - `MizoinePropertiesTest`.
  - Tools:
    - crapper: nothing new above 7;
    - dryer: no candidates;
    - mutator: 33 killed, 1 survived. The survivor: `ahead == 0 && behind == 0` → `||` wrote "up to date" for "0 ahead, 1 behind". Killed with the one-sided cases.
    - "Uncovered" only the text concatenations in the OpenAPI annotations, which are not executed.
  - Untested: the 500 when Git fails on the page (Spring's default error handling; Git missing is tested in `GitCommandsTest`).

- *2026-11-25, OpenAPI and README reviews:*
  - OpenAPI: the descriptions say what an endpoint does, with no dev steps, decision ids, setting or framework names. `OpenApiDocumentationTest.describesTheApiNotItsDevelopment` checks it.
    - Operation ids `gitStatus`, `gitRedirect`, `repositoryRedirect`.
    - Field descriptions on all JSON schemas.
    - The browser's CSRF header corrected to `X-XSRF-TOKEN`.
  - README:
    - the settings table complete (`public-url`, `oauth.clients`, `git.timeout`);
    - the reserved names complete;
    - Git needed for the build;
    - the intro describes today's Mizoine.
  - **Found by the README check:** `oauth2` was not a reserved repository name. With OAuth on, such a repository would have shared its URLs with `/oauth2/authorize` and `/oauth2/token`. Now reserved. The parser's message lists all reserved names from the one set (`RepositoryNames.reserved()`) instead of a hand-written part of them.

### 46. Stage and unstage  ☑
- Stage: `git add -- <paths>`, or `git add --all`. Unstage: `git restore --staged -- <paths>`, or everything. Before the first commit, `git rm --cached`.
- Paths must be in the current status. Others give 409, so the request cannot name any path in the working tree.
- Tests:
  - single files, all files;
  - names with spaces and UTF-8;
  - a path not in the status;
  - a path with `..`;
  - CSRF (a form without token: 403; JSON without token: allowed).

- *Done 2026-11-25:*
  - **Domain:** `GitActions`, one place for every action. Each starts from the current status, and a repository that is no working tree (D34) is refused before Git runs. The outcome is `GitOutcome.Done(message)` or `Refused(message)`, the latter often in Git's own words.
  - **Input checked where it comes in:** `Selection` is all, or a non-empty list of paths, never blank. JSON `{"all": true}` and the page's form both become one.
  - **Stage:** `git add -- <paths>`.
    - Only paths of the not-staged list; anything else is refused naming the path (`../outside.md`, `.git/config`, `*.md`, unchanged files).
    - "All" is that list, not `git add --all`, so Mizoine's temporary upload files (left out of the status) are never staged.
    - Conflicts are in neither list, so they are not staged (D37).
  - **Unstage:** `git restore --staged -- <paths>`; before the first commit `git rm --cached`. A rename is unstaged with its old name.
  - **HTTP:**
    - `POST /{repository}/.git/stage` and `/unstage` with JSON: 200 with the new status, 400 for a selection of nothing, 409 `{"message": …}`, 404 without Git access.
    - The page's forms (checkbox per file, "… selected", "… all") post to the same URLs as forms. A hidden handler answers 303 back to the page, which shows the result (flash attribute).
  - **CSRF:** the rule for `/mcp` became "a JSON POST" (`SecurityConfig.isJsonPost`): a cross-site form cannot send JSON, wherever it posts. Form posts keep the token, also with HTTP Basic (D11).
  - **Found while testing:**
    - (a) With `produces = JSON`, a POST without `Accept` was routed to the file move on the same pattern (400). The mappings have no `produces`.
    - (b) Without `Accept`, the pages' default type (HTML, D6) gave 406 for the JSON answer. The answers set `Content-Type: application/json` themselves.
    - (c) Jackson 3 refuses a missing primitive `boolean`. The controller reads `SelectionRequest(paths, Boolean all)` and turns it into a `Selection` once.
  - Tests: `GitActionsTest` (real repositories) and `GitActionsPageTest` (JSON, forms with token and cookie as a browser sends them, 403 without token).

### 47. Commit  ☑
- `git commit -m <message>`; the message is not empty (else 400).
- Nothing staged: 409.
- Author: the Mizoine user (D38). Committer: the server's Git settings.
- Hooks in the repository run as with a commit by hand. They are the owner's: users cannot write into `.git`.
- Tests:
  - the commit is in `git log` with the user as author;
  - empty message;
  - nothing staged;
  - a failing `pre-commit` hook gives 409 with its message.

- *Done 2026-11-25:*
  - `git commit -q -m <message> --author=<user>`. `CommitMessage` is never blank. Nothing staged is refused before Git runs. Hooks run; a refusing hook gives its own message.
  - **Author (D38):** `Author.of(username, email)`; `<`, `>` and line breaks are removed, as they would end the name or the email in Git's form.
    - `users.yaml` has an optional `email` per user (`UserEntry.email`), parsed and checked to be text.
    - `UserEmails` (since the review: `KnownUsers`; implemented by `FileUserDetailsService`, reloaded like the users) is all the Git page knows of the users.
    - The committer is the server's own Git identity.
  - `POST /{repository}/.git/commit` with `{"message": …}`; the page shows a message field and "Commit the staged changes" when something is staged.
  - Tests:
    - the commit in `git log` with author `artem <artem@example.org>` and the server as committer;
    - nothing staged;
    - a `pre-commit` hook that refuses;
    - an empty message (400);
    - the form.

### 48. Pull and push  ☑
- Pull: `git pull --ff-only`. Diverged or conflicting: 409 with Git's message; resolved by hand on the server (D37).
- Push: `git push` of the current branch to its upstream, never `--force`. Without upstream: 409.
- Access to the remote: the server user's SSH key or credential helper. Mizoine stores no Git passwords.
- Tests:
  - with a local bare repository as remote: pull fast-forward, pull diverged, push, push rejected, no upstream;
  - a remote that does not answer gives 504 (time limit).
- README section "Git in the browser":
  - the grants;
  - what each button runs;
  - credentials on the server;
  - what stays by hand: merge, conflicts, branches.

- *Done 2026-11-25:*
  - **Pull:** `git pull --ff-only --no-rebase -q`. Never a merge or a rebase, also where the server sets `pull.rebase`. A diverged branch is refused with Git's message.
  - **Push:** `git -c push.default=upstream push -q`: the current branch to its upstream only, never forced. Rejected when behind.
  - Without upstream, both are refused before Git runs.
  - **One at a time with Mizoine's writes (decided here, open since step 44):** a pull runs under the writer's lock (`RepositoryWriter.exclusively`). An upload keeps reading its body meanwhile; only its final replace waits. Push and staging change no file of the working tree and run without the lock.
    - Tested with a "remote" whose upload-pack writes a marker and sleeps: a write started during the pull waits (thread state WAITING) and completes after it.
    - Proven by removing the lock: the test failed.
  - **Time limit:** a remote that does not answer (upload-pack `sleep 30; true`; Git appends the remote's path to the command) ends after the limit. JSON gives 504 `{"message": "Git did not finish within …"}`, the page shows it.
  - `POST /{repository}/.git/pull` and `/push` (JSON content type, body may be empty); Pull and Push buttons on the page.
  - README "Git in the browser": what each button runs, author and committer, credentials (the server user's SSH key or credential helper, SSH in batch mode), what stays by hand, the JSON API with curl. `users.example.yaml` mentions `email`.
- *Tools for steps 46–48:*
  - crapper: `UsersFileParser.toUser` rose to 11.1 with the email check. The check is its own method now: 8.1.
  - dryer:
    - the two exception handlers were one shape: now one handler, its status taken from the exception;
    - the five JSON endpoints share `act(…)`.
    - Left: `stage` and `unstage` at 0.81. Their signature and the annotation structure OpenAPI needs per endpoint are alike by design; merging them into one `{action}` endpoint would make the API description worse.
  - mutator, per group of files with their test classes:

    | Files | Result |
    |---|---|
    | `GitActions`, `Selection`, `CommitMessage`, `Author` | 25 killed |
    | `GitController`, `GitConfig` | 4 killed; "uncovered" only the annotation texts |
    | `SecurityConfig` | 16 killed, with the CSRF tests (`ApiClientCsrfTest`, `FileWriteTest`, …) |
    | `UsersFileParser`, `FileUserDetailsService`, `RepositoryWriter` (first run on the whole files) | survivors in code of earlier steps, below |

    - Killed with new tests (gaps from earlier steps):
      - a replaced file keeps its permissions (`RepositoryWriter.keepPermissions`, step 30);
      - the users are counted from 1 in messages ("User #2").
    - Left, equivalent, and why:
      - `UsersFileParser` `||` → `&&` on the root check: a scalar root is refused by the next check anyway;
      - `RepositoryWriter.isInside` `>` → `>=`: a folder moved onto itself is refused as "destination exists" anyway;
      - `isVersion` `orElse(false)` → `true`: only for a file that vanishes between two checks, a race;
      - `copy` `read >= 0` → `> 0` and `0` → `1`: `read` returns 0 only for an empty buffer.
- *Review of the Git feature (steps 43–48), with the tools and for security, 2026-11-25:*
  - **Fixed: the JSON exemption from CSRF was wider than JSON.** `isCompatibleWith` also let `*/*` and `application/*` through, and a malformed `Content-Type` threw out of the security filter. Now only `application/json` itself (with parameters such as `charset`) is exempt; anything else, or a type that cannot be read, needs the token (`ApiClientCsrfTest`). Browsers could not send these types cross-site anyway, so it was no open hole: the rule now says exactly what its reason covers.
  - **dryer over all production code (not only `--changed`)** found `exists(UserDetailsService, …)` twice, in `RepositoriesConfig` and `OAuthConfig`. The question "does the users file name this user" is now asked once, `KnownUsers.exists` (the interface was `UserEmails`; `FileUserDetailsService` implements it). Left by design: `pull`/`push` at 0.87 and `stage`/`unstage` at 0.81, the annotations of separate endpoints around one-line bodies.
  - crapper: all methods of the feature below 10 (the highest: `GitStatusParser.kind`, a switch, 9.0). mutator on `SecurityConfig` and `FileUserDetailsService`: 24 killed, none left.
  - Checked, nothing to change:
    - Git gets only paths from its own status, after `--`, with `--literal-pathspecs`; no shell. The message is one argument after `-m`; `--author` is always `Name <email>` with `<`, `>` and line breaks removed.
    - Hooks, `.git/config`, `.gitattributes`, `.gitmodules` and nested `.git` folders cannot be written through Mizoine: hidden names are refused for every write (D3), also behind links. Git config and hooks stay the server administrator's.
    - Git's environment has no variable that points it at another repository; the root must be the top of the working tree.
    - No CORS anywhere, which the JSON and `Destination` exemptions rely on; cookies are `SameSite=Lax`.
    - The page shows Git's messages and paths escaped (`th:text`); redirects use the repository name only after the access check.
    - Git access reveals every changed path and Git's messages for the whole repository: as decided (D33).
- *Fixed 2026-12-24 (found in a review of the whole code):* the pull's lock held up writes in **all** repositories, up to
  the time limit of a remote that does not answer. Now one writer at a time **per repository** (`RepositoryTurns`);
  repositories whose folders overlap (the same root, or one inside the other, links followed) still take turns, as they
  share files. Tests in `RepositoryWriterTest`. Untested: a root that vanishes
  meanwhile (a race).

## Decisions

### Git in the browser (steps 43–48) — decided 2026-11-24
Proposals; T4 in [docs/technology-decisions.md](../../docs/technology-decisions.md).
- **T4 — how Mizoine runs Git:** **Decided 2026-11-24 as proposed:** the `git` program on the server (as a human would), with a fixed argument list, no shell, a time limit. Not chosen: JGit, a Java library (no `git` needed, but its own behaviour, and SSH or credential setup separate from the server's).
- **T4.4 — Git for agents (MCP):** **Decided 2026-11-24 as proposed:** none for now (BACKLOG §4: a human reviews and commits). Possible later: a read-only `git_status`. Not chosen: commit and push as MCP tools.
- **D33 — what Git access covers:** **Decided 2026-11-24 as proposed:** the whole repository. The status shows all changed files, and a commit or push takes everything; filtering by file grants would look safe without being safe, since a push publishes all commits. Not chosen: status and staging limited to the user's file grants.
- **D34 — which repositories:** **Decided 2026-11-24 as proposed:** only those whose root is the top of a Git working tree; others say "not a Git repository". Not chosen: a repository in a subfolder of a Git working tree (its commit would take files outside the repository).
- **D35 — the page:** **Decided 2026-11-24 as proposed:** a server page with plain forms (like the folder page), JSON at the same URLs for API clients. Not chosen: a static page under `/ui/` with JavaScript, like the editor (needs D26 first).
- **D36 — status format:** **Decided 2026-11-24 as proposed:** `git status --porcelain=v2 --branch -z`, Git's stable machine format. Not chosen: the human-readable `git status` output (changes between Git versions and languages).
- **D37 — pull and push:** **Decided 2026-11-24 as proposed:** pull only fast-forward, push only the current branch to its upstream, never forced; everything else by hand on the server. Not chosen: merge or rebase from the browser (conflicts need a UI of their own).
- **D38 — the commit's author:** **Decided 2026-11-24 as proposed:** the Mizoine username, with an optional `email` per user in `users.yaml` (else `<username>@mizoine`); committer from the server's Git settings. Not chosen: always the server's identity (the history would not say who committed).

- **Later, not planned yet:** a diff of a file (only for users who may read it), discard changes, branches, history.
