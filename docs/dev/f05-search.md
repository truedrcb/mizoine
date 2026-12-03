# f05 — Search (planned 2026-11-25)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f05 step N", "f05 D…".*

*Requested 2026-11-25:* search in the documents, for the browser and for agents (MCP).
- As simple as possible.
- Language-aware: synonyms (*postponed 2026-11-25, D52: planned later*); spellings that mean the same letter, e.g. German `Ä`, `A`, `AE`.
- Ranked: the most similar results first.
- *Added 2026-11-25:* email addresses and file names with their extension are found as written, and by their parts (D63).
- *Added 2026-11-25:* only text and names are indexed. PDFs, pictures and emails get a Markdown file beside them from the import layer (BACKLOG §4), which is then indexed as text (D50).
- Looser (fuzzy) when the strict search finds nothing.
- Indexing may take time; searching must be quick.
- Secure: only documents the searching user may read, also over MCP.
- ~~A permission like Git access, by its technical path: `.search`.~~ *Changed 2026-11-25 (D47):* no permission of its own. Whoever may read a file may find it.

**Engine (T5, decided 2026-11-25):** Apache Lucene, embedded in Mizoine (10.5.1, 2026-08), not a search server next to it: the installation stays one jar. It covers:
- German normalization: `ä`/`ae`/`a` → `a`, `ß` → `ss` (`GermanNormalizationFilter`);
- accents folded (`é` → `e`);
- stemming for English, German, French and Russian (others optional);
- synonyms, for later (D52);
- BM25 ranking, fuzzy queries, highlighted snippets.

**Principles kept (BACKLOG):**
- Plain files stay the truth. The index is derived only: it lives outside the repositories, can be deleted at any time, and is rebuilt from the files.
- Changes without the tool are seen: the index state shows the dates of the newest file and the last commit beside the index's own, and the user decides when to update the index (D49).
- An independent layer: with search switched off, nothing else changes.
- Import of PDF, email and the like stays a separate layer (BACKLOG §4): its Markdown output is indexed like any file.

**HTTP and MCP:**

| Request | What |
|---|---|
| `GET /{repository}/.search?q=…` | Results in one repository: HTML page (D6 default) or JSON |
| `GET /.search?q=…` | Results in every repository the user may read in (search box on the start page) |
| MCP tool `search` | `query`, optional `repository` and `limit`; the agent's own grants |
| `GET /{repository}/.search/index` | The index's state: `not-indexed`, `needs-reindexing`, `reindexing`, `indexed`, `failed`, with its dates (step 60) |
| `GET /.search/index` | The states of all repositories the user may search |
| `POST /{repository}/.search/reindex` | Build the repository's index anew from its files, in the background (step 60) |

- A result: repository, path and URL (later also the permalink, once stable URLs exist: steps 49–54, postponed), title, a snippet with the found words marked, and whether it was found strictly or by similar spelling.
- Every user who may read something in a repository may search it; the results are only what that user may read (D47). A repository the user cannot see is 404, as everywhere (D2). Every other path under `.search` is 404.
- `.search` is a technical address only, never a grant: like `.id`, a dot name cannot be a real file or folder (D3).

### 55. Text analysis  ☑
- Lucene `core`, `analysis-common`, `queryparser`, `highlighter` (10.5.x).
- One analyzer per field (D51):
  - `exact`: words, lower case, and every spelling of a letter folded to one:
    - German: `ä`/`ae` → `a`, `ö`/`oe` → `o`, `ü`/`ue` → `u`, `ß` → `ss`;
    - French and other Latin letters: accents folded (`é`, `è`, `ê` → `e`, `ç` → `c`, `œ` → `oe`); elision removed (`l'école` → `école`, `qu'il` → `il`);
    - Russian: `ё` → `е`;
  - one stemmed field per language (D51), each on top of `exact`: `en` (English), `de` (German light), `fr` (French light), `ru` (Russian light). Each stemmer changes only words of its own alphabet and endings, so a mixed note is found in each of its languages;
  - `tokens` (D63): every word as written between spaces, with punctuation at its ends removed (`(siehe bericht-2026.pdf).` → `bericht-2026.pdf`), lower case, German normalization: email addresses, URLs and file names stay whole. Their parts come from the fields above (`artem@example.org` → `artem`, `example.org`);
  - `name`: the file or folder name, whole and in parts: `Bericht 2026-11.pdf` → `bericht 2026-11.pdf`, `bericht`, `2026`, `11`, `pdf`; also split at `-`, `_`, `.` and camelCase (`MeetingNotes` → `meeting`, `notes`), with the same German normalization.

  A query searches all of them; a whole match (`tokens`, whole name) ranks above parts, `exact` above stemmed.
- Languages: `mizoine.search.languages` (default `en,de,fr,ru`). Others that Lucene has a stemmer for (e.g. `es`, `it`, `nl`, `uk`, `pl`) can be added; a changed list makes the indexes `needs-reindexing`, as a changed analysis does (D58).
- Synonyms: not in these steps, postponed (D52). Lucene can apply them at search time later (`SynonymGraphFilter`), without changing the index.
- `ANALYSIS_VERSION`, a constant: raised with every change of fields or analyzers, so that existing indexes say `needs-reindexing` (D58). A test compares the tokens of fixed sample texts (English, German, French, Russian, mixed) with expected tokens kept in the test: it fails when the analysis changes, as a reminder to raise the version and update the expected tokens together.
- Plain unit tests, no Spring:
  - `Äpfel` = `Aepfel` = `Apfel` = `apfel`; `Straße` = `Strasse`; `Café` = `Cafe`;
  - `Häuser` finds `Haus` (stemming);
  - `ue` after a vowel stays (`Feuer` is not `Fer`);
  - French: `l'école` is found by `ecole` and `écoles`; `Noël` by `noel`; `cœur` by `coeur`;
  - Russian: `ёлка` = `елка`; `книги` finds `книга`; capital Cyrillic letters (`Москва` = `москва`);
  - `mizoine.search.languages=en,de` leaves Russian words unstemmed, and the index of another language list says `needs-reindexing`;
  - `artem@example.org` is found by the whole address, by `example.org` and by `artem`; a URL by itself and by its host;
  - `bericht-2026.pdf` is found by `bericht-2026.pdf`, `bericht` and `pdf`; `Übersicht.md` by `uebersicht.md`;
  - `MeetingNotes.md` by `meeting notes`.

### 56. The index  ☑
- **What (D50):**
  - text files (UTF-8, no NUL bytes, up to 2 MB, as D21): file name, path, title (a Markdown file's first heading, else the name) and content;
  - all other files (PDF, pictures, email files, …): name and path only. Their text comes from the import layer (BACKLOG §4) as a Markdown file beside them, indexed like any text file; the search result is that Markdown file, which links to its source;
  - folders: name and path, so that a folder can be found by its name.
  - Hidden names never; links are not followed (D54).
- **Where (D48, D60):** one index per repository, in `mizoine.search.index-dir` (default `search-index` in the directory Mizoine starts from), e.g. `search-index/notes/lucene10-a1/`; never inside a repository.
- **Nothing heavy on its own (D61):**
  - at startup, Mizoine only opens each repository's index and checks its format: milliseconds, no file is read;
  - Mizoine's own writes, deletes and moves update an indexed index at once;
  - changes by hand, by Git or by another tool: no timer, no rescan of its own (D49). The index state shows the dates to compare (step 60); an update or a reindexing runs when the user asks for it;
  - an update (only the changed files) or a full reindexing runs only when asked for (step 60).
- `mizoine.search.enabled` (default `true`): `false` builds no index and answers 404 for search.
- **The state of an index (D59),** per repository:

  | State | Meaning | Search |
  |---|---|---|
  | `not-indexed` | No index yet: first start, a new repository | 503 with the state |
  | `needs-reindexing` | Made by another Lucene major or analysis version (`reason: format`), or cannot be read (`reason: damaged`) | On the old index if it can still be read, the answer says so; else 503 |
  | `reindexing` | A reindexing runs: files done and total | On the old index if there is one, the answer says so; else 503 with `Retry-After` |
  | `indexed` | Current format. Whether it covers the latest changes, the dates tell (step 60) | Normal |
  | `failed` | The last reindexing failed (e.g. disk full), with the reason | On the old index if there is one; else 503 |

  - Every search answer carries the state, so a client can tell that results may be incomplete.
  - At startup, one log line per repository whose state is not `indexed`, naming the request that fixes it.
- **Versions and upgrades (D58):** an index is used only where Mizoine can be sure to read it. Nothing has to be deleted by hand after an upgrade.
  - Each index lives in a folder named after its format, e.g. `lucene10-a1`:
    - `lucene10`: the Lucene major version;
    - `a1`: Mizoine's own analysis version, a constant raised whenever the fields or analyzers change (step 55).
  - The commit data inside the index records the same two values, and Lucene's own version, as a check.
  - **`needs-reindexing`** when:
    - only a folder of another format exists (an upgrade of Lucene's major version, a changed analysis);
    - Lucene cannot open it (`IndexFormatTooOldException`, `IndexFormatTooNewException`, `CorruptIndexException`, missing files);
    - its commit data does not match its folder name.
  - An old index of the same Lucene major (only the analysis changed) still answers until the reindexing is done (D57). One of another major is never opened.
  - A reindexing builds the new format's folder beside the old one. When it is complete, search switches to it and the other folders are deleted. Going back to an older Mizoine finds no index of its format: `needs-reindexing`; it never reads a newer one.
  - A minor Lucene upgrade (10.5 → 10.6) keeps the index: Lucene reads indexes of its own major version, and the analysis version says whether Mizoine's fields changed.
  - The `lucene-backward-codecs` jar is not used: reindexing is simpler than converting, and the files are the truth.
- State and upgrade tests (no real old Lucene index needed):
  - no index → `not-indexed`, search 503;
  - a folder of another analysis version → `needs-reindexing` (`format`), search on it says so;
  - an index whose commit data says another version → `needs-reindexing`;
  - garbage files in the index folder (a damaged or foreign index) → Mizoine starts, logs it, `needs-reindexing` (`damaged`);
  - startup reads no file of the repository (a test counts the files opened);
  - nothing changes the index on its own: a file changed by hand is not found until an update; the state's newest-file date shows the change.
- Tests with `@TempDir`:
  - a change by hand is found after an update request;
  - Mizoine's write is found at once;
  - delete and move;
  - a deleted index becomes `not-indexed`;
  - a binary file is found by its name only, a folder by its name.

### 57. Searching, ranked and filtered  ☑
- **Query (D53):** words, `"a phrase"`, `-without`, `prefix*` (Lucene's simple query syntax, no field or regex syntax). At most 200 characters.
- **Order:** BM25. A match in the name or title ranks above one in the content; `exact` above stemmed.
- **Strict, then loose (D53):**
  1. all words;
  2. if none: any of the words;
  3. if still none: similar spelling (edit distance 1 for words of 4–7 letters, 2 from 8 letters).

  The result says which.
- **Permissions (D54):**
  - the query itself is limited to the folders the user may read, so neither results nor their number reveal anything else;
  - each result is checked again with the same rules as reading (`RepositoryFiles`) before it is shown;
  - grants that change apply at once: the filter is built per search, not stored in the index.
- **Snippets:** up to 3 passages per result with the found words marked; only from results the user may read.
- Paging: `limit` (default 20, at most 100) and `offset`.
- Tests: a security matrix:
  - another user's folder, a repository without any grant, a hidden folder, a grant removed while running, a link out of the grants: never in the results, nor in their number;
  - ranking (title above content); the three levels of strictness; the query length limit.

### 58. Search page and API  ☑
- `GET /{repository}/.search?q=…` and `GET /.search?q=…`: HTML (a search box, the results with title, path and snippet, links to the documents) or JSON.
- A search box on the start page (all repositories) and on each folder page (this repository).
- The search terms are part of the URL, so a search can be bookmarked and opened in several windows (BACKLOG §3).
- OpenAPI: `@Operation`, parameters `q`, `limit`, `offset`; 200, 400 (empty or too long query), 401, 404, 500.
- README: a section "Search": who finds what, the query syntax, German spellings, the languages, the settings, and the index state: after installing or upgrading, reindex where the state says so; deleting `search-index/` is always safe.

- *Done 2026-11-25 (steps 55–58):*
  - **Lucene 10.5.1** (`lucene-core`, `lucene-analysis-common`, `lucene-highlighter`); no query parser: `SearchQuery` reads the query once, `SearchQueries` builds Lucene's queries with its `QueryBuilder`.
  - **Analysis (step 55), `SearchAnalysis`:**
    - one analyzer per field (`exact`, `title`, one per language, `tokens`, `name`, `nameparts`);
    - folding: `ё` → `е` as a char filter; lower case, accents (`ASCIIFoldingFilter`), German spellings (`GermanNormalizationFilter`); French elision;
    - stemmers per `Language`: Porter (en), light (de, fr, ru, es, it, pt, sv). Unknown codes stop the startup with the known ones named.
    - `ANALYSIS_VERSION` 1; the format names the sorted languages: `a1-de-en-fr-ru`. Some stems look odd (German `artem` → `art`, French `meetings` → `meting`) but do no harm: queries are analyzed the same way.
  - **Found on the way:** `TextFile` read a valid UTF-8 file with a NUL byte as text, against D21. Fixed at the cause (`TextFileTest.aNulByteIsNotText`): binary files are no longer text for the Markdown page and `read_file` either.
  - **Index (step 56):**
    - `RepositoryIndex` per repository in `<index-dir>/<repository>/<format>/`, format `lucene10-a1-…` (`IndexFormat`); commit data records the format and Lucene's version.
    - `open` looks at the index folder only; it has no access to the repository's root at all (structural, D61).
    - `reindex` builds `<format>.building` beside the old index, which answers meanwhile; under the lock it applies the changes made during the walk, switches, deletes the other folders. A failure keeps the old index: `failed` with the reason.
    - `update` compares the stored versions (the ETag of each file) with the files; `changed` re-reads one path with everything below it (a write, a new folder, a delete, either side of a move).
    - `IndexDocuments`: files and folders by name (`name` whole, `nameparts`), title (first Markdown heading, else the name), text files' content in the text fields and `tokens`. The index keeps no content: snippets read the file after the hit was checked.
    - Hidden names and links are never indexed; a linked file is found at its own place.
    - Mizoine's own changes: `RepositoryFiles` publishes a `RepositoryChange` (the real path) after each write, new folder, delete and move; the search layer listens (`SearchConfig.IndexUpdates`). A failing index update is logged, never a failed write. The files layer does not know search.
    - `mizoine.search.enabled=false`: no beans, no index folder, the addresses are 404 (`@SearchEnabled`, one condition for configuration and controller; `SearchDisabledTest` found the controller still being scanned).
    - At startup, one warning per repository whose index is not `indexed`.
  - **Searching (step 57), `Search`:**
    - one `MultiReader` over the indexes of all searched repositories: one ranking, one count;
    - field weights: `name` 8, `nameparts` and `title` 4, `tokens` 3, `exact` 2, languages 1;
    - levels: all words, any word, similar spelling (`FuzzyQuery` on `exact` and `nameparts`, words of 4+ letters, prefix of one letter kept);
    - permissions: `RepositoryFiles.searchArea(s)` gives the granted folders; the query filters on repository and path prefixes; `RepositoryFiles.findable` checks each hit with the rules of reading (links followed) before it is shown. A file deleted by hand since the indexing is dropped (`aFileGoneSinceTheIndexingIsNotShown`);
    - folders only on the way to a grant (D4) are not searched;
    - snippets: Lucene's highlighter on the words as written, else on a language's forms, else on `tokens`; returned as plain-text parts, so the page never needs unescaped HTML.
  - **Page and API (step 58), `SearchController`:** `GET /{repository}/.search` (`searchRepository`) and `GET /.search` (`searchAllRepositories`), HTML (D6 default; without `q` the search box) or JSON; 400 with the message, 404 without a grant, 503 with the states when no index can answer. Search boxes on the start page and on every folder page.
  - Enum values in the API (`not-indexed`, `all-words`) come from one interface, `ApiCode` (dryer found the two copies).
  - ~~Not yet usable on a live server~~ (until step 60, done 2026-11-26): there was no request that built an index.
  - **Found by the mutator:** a repository root that is itself a symbolic link was indexed as empty: `walkFileTree` follows no link, also not its start. The walk now starts at the root's real place (`aRootThatIsALinkIsIndexedWhereItLeads`).
  - **Untested branches** (disk errors and races; no honest test):
    - `RepositoryIndex`: `IOException` in `update`, `changed`, `known`, `closeQuietly`, `deleteQuietly`, listing the index folder; `lease` failing to acquire.
    - `RepositoryIndex.reindex` while another reindexing of the same index runs, and changes arriving during its walk (`pending`): a race between two requests; step 60 runs reindexings in the background and will test the "not twice".
    - `IndexDocuments.walk`: a repository root or start path that vanishes between the check and the walk.
    - `SearchAnalysis.terms`, `Snippets`: `IOException` and invalid offsets while analyzing a `String` (cannot happen).
    - `Search.release`: closing a lease fails.
    - `SearchConfig.IndexUpdates.changed`: an index that fails to take a change (a disk error after the write); the startup warning's reason part (only states with a reason: an index of another format at startup).
- *Tools for steps 55–58:*
  - crapper: every new or changed method below 10 (highest `SearchQuery.parse`, 8.0).
  - dryer, over all production code: `IndexStatus` and `Strictness` named their values the same way → one interface `ApiCode` with the rule. Left: the two `GitController` pairs, as before (step 48).
  - mutator, per group with its test classes:

    | Files | First run | After |
    |---|---|---|
    | search core (analysis, index, queries, snippets, search) | 88 killed, 24 survived, 3 uncovered | all killed but 4 equivalent (below) |
    | `SearchController`, `SearchConfig` | 7 killed; uncovered only annotation texts | the same |
    | `TextFile`, `RepositoryAccess` | 35 killed, 3 survived | 37 killed, 1 equivalent (below) |
    | `RepositoryFiles` | 11 killed, 3 survived | 2 were Git code, killed by the Git page tests; 1 dead check removed |

    - Killed with new tests: a 4-letter word spelled loosely, an 8-letter word with two letters wrong, the first letter kept; a grant `public` is no grant for `publicity/`; a changed folder leaves `projects-old/` alone; the prefix of a whole name (`bericht-20*`); a lone `*` asks nothing (the check was not dead: as an empty prefix of the whole-name field it found everything); snippet parts at the start and end of a passage; neighbouring passages stay apart; a NUL byte as the first byte; an update after a whole folder is gone; an unreadable older index; a failed first reindexing has nothing to search.
    - Removed as dead: the `asks` flag of `SearchQueries.query` (a query that asks nothing finds nothing); the root check in `RepositoryFiles.findable` (search never asks for the root); the link check of a path's last part (the walk does not follow it).
    - Left, equivalent, and why:
      - `IndexDocuments.indexable`, `i = 1 → 0` and `< → <=`: the root is already its real path, and the walk does not follow a last part that is a link;
      - `RepositoryIndex.reindex`, the "searchable" of the state while a reindexing runs: only visible during the walk (the race above);
      - `RepositoryAccess.visibleChildren` `> → >=` (step 21 code): a grant as long as the folder is the folder itself, which the branch above already answered.

### 59. Search for agents (MCP)  ☑
- MCP tool `search(query, repository?, limit?)`: the same search, as the agent user. Results: path, title, snippet; then `read_file` reads the document.
- Its description tells the agent the query syntax and that results are limited to its folders.
- Tests: an agent with `[knowledge, inbox]` finds only in those folders; a repository it has no grant in answers as unknown.
- *Done 2026-11-26:*
  - `McpSearchTool`, given to `McpTools` only when search is on (`ObjectProvider<Search>`): without search, agents have no `search` tool.
  - Arguments: `query`, optional `repository` and `limit` (an integer; text is refused). The same `Search` as the page, as the agent user.
  - The answer: a text for every client (one line per result, its first passage below it with the found words in `**bold**`, line breaks as spaces; the level of strictness; repositories without an index), and the results as structured content, as the JSON API.
  - Errors as tool errors: "Not found: other" for a repository without a grant; "Not searched: no search index yet for tree. A person with access to the whole repository can build it."; the query's own messages.
  - The text and error helpers of `McpTools` are shared (dryer).

### 60. Index state and reindexing on request  ☑
- `GET /{repository}/.search/index` (JSON or HTML): the state (D59): `not-indexed`, `needs-reindexing` (with `reason`), `reindexing` (files done and total), `indexed`, `failed` (with the reason). With the dates the user needs to judge whether the index is current (D49):
  - `indexedAt`: when the last full reindexing finished;
  - `updatedAt`: the last change of the index (Mizoine's own write, or an update request);
  - `newestFile`: the newest modification time of a file in the folders the user may read, from the file system, read when asked (names and times only, no content);
  - `lastCommit`: the date of the last Git commit, for users with Git access (D33), where the repository is a Git working tree.

  So "the newest file is younger than `updatedAt`" means: changes are not in the index yet.
  - For everyone who may search the repository: the state and whether a reindexing is running.
  - Only for users with the whole repository (`/`): the number of indexed files and the files that could not be read (names only), since these speak of the whole repository.
- `GET /.search/index`: the states and dates of all repositories the user may search, e.g. for a script after an upgrade.
- `POST /{repository}/.search/update`: indexes only what changed since the index's own record: new, changed (by version: size + modification time) and deleted files. Quicker than a reindexing; for an `indexed` index after changes by hand or a pull. Same rules as the reindexing below (who, background, 202, not twice); for any other state 409 "needs reindexing".
- `POST /{repository}/.search/reindex`: the index is built anew from all the repository's files, beside the old one (D58). For a first index, after an upgrade, for a damaged index, or after many changes by hand.
  - Only for users with the whole repository (`/`, D56); others 404, as for anything not visible (D2).
  - Runs in the background: 202 Accepted at once, with the state `reindexing`. Requested again while it runs: 202, the running one counts; it is not started twice.
  - Searching keeps working on the old index meanwhile, if there is one (D57).
  - JSON POST, no CSRF token needed (as the Git actions); the body may be empty.
- No MCP tool: agents do not update or reindex.
- OpenAPI: 200, 401, 404, 500 for the state; 202, 401, 404, 500 for the reindexing; 202, 401, 404, 409, 500 for the update.
- Tests:
  - the states in order: `not-indexed` → `reindexing` → `indexed`; a failing reindexing (index folder not writable) → `failed`, the old index still answers;
  - a file changed by hand: `newestFile` is later than `updatedAt`; after an update it is found and `updatedAt` moves on;
  - an update removes a deleted file and finds a new one, without reading unchanged files;
  - `lastCommit` only for users with Git access;
  - `newestFile` of a user with folder grants only counts those folders;
  - a second request while running starts nothing new;
  - search during reindexing answers from the old index and says so;
  - a user with folder grants only: the state without counts; reindexing 404;
  - a form POST without token is refused (CSRF).
- README: the state, update and reindexing with curl; after installing and after an upgrade: check the state, reindex where it says so; after changes by hand or a pull: compare the dates, update.
- *Done 2026-11-26:*
  - `RepositoryIndex`:
    - `begin()` marks a reindexing at once (so a second request starts nothing), `build(root)` does it; `reindex` is both.
    - `beginUpdate()` gives `STARTED`, `RUNNING` or `NEEDS_REINDEXING`; `runUpdate`.
    - An update now reads the files without the lock and writes under it, so searches are not held up; unchanged files are not read (`anUpdateReadsOnlyChangedFiles`).
    - `details()`: progress (counted in a first walk, names and times only), `indexedAt` and `updatedAt` in the commit data (kept across a restart; one moment for both after a reindexing), the number of entries, what could not be read.
    - Any failure of a reindexing in the background ends it as `failed`, not only I/O.
  - `SearchIndexes` runs reindexing and updates in the background (virtual threads); closing waits up to 10 s.
  - `IndexReports`: the state for a user. `newestFile` from the user's own folders (names and times, the index's rules: no hidden names, no links); `lastCommit` with Git access (`GitCommands.lastCommit`: `git log -1 --format=%cI`; a failing Git gives no date); `files` and `unreadable` only with the whole repository.
  - `RepositoryFiles.wholeSearchArea`: who may reindex (D56) is decided in the files layer, which alone makes "not found".
  - `SearchIndexController`: `GET /{repository}/.search/index` (`searchIndexState`), `GET /.search/index` (`searchIndexStates`), HTML and JSON; `POST …/reindex` (`searchReindex`) and `POST …/update` (`searchUpdate`), JSON, 202, 409 for an update that needs a reindexing, 404 without the whole repository.
  - The startup warning names the request: `Search index of notes is not-indexed: reindex it (POST /notes/.search/reindex)`.
  - `TestGit` is public now, for tests of other packages with a real Git repository.
  - *Added 2026-11-26 on request:* navigation and buttons in the browser.
    - Links: "Search indexes" on the start page and on the search page of all repositories, "Search index" on a repository's search page; the state pages link back to the files and the search.
    - The state pages have **Update** and **Reindex** buttons where `mayReindex` (new in the state: the whole repository). The buttons are forms (`POST /{repository}/.search/{reindex|update}`, form-encoded, with the CSRF token) beside the JSON endpoints, as on the Git page: 303 back to the page (`back=all`: to the page of all repositories), which says what happened ("Reindexing started.", "The index needs a reindexing first."). While one runs, the page says so, with a link to reload it.
    - Tests as a browser sends them: the browser helpers of `GitActionsPageTest` became the shared test class `TestBrowser` (login form, session, CSRF cookie, the page's token, a cross-site form without it). `formLogin()` of spring-security-test is not used for this: it replaces the context's CSRF token store and broke later browsers in the same context.
  - *Review 2026-11-26 (tools and reading):*
    - **Fixed: a write during an update was undone by it.** The update reads the changed files without the lock and writes them under it; a Mizoine write in between was overwritten by the update's older reading. Now the update has two phases (`readChanges`, `writeChanges`), notes the paths Mizoine changes meanwhile (`touched`, as `pending` of the reindexing) and takes them anew after writing. Tests for a write, a new file and a delete between the phases.
    - **Fixed: a second Mizoine with the same index folder.** Lucene's write lock made its index look `damaged`, and a reindexing there would have deleted the folder the first one uses. Now `needs-reindexing` with reason `in use`, an error in the log, and a reindexing never starts there.
    - Checked, left as it is: an index of a repository removed while running stays open until the restart (a few file handles); the state page walks the user's folders for `newestFile` on each request (D49: read when asked); a page of results may be one short of `limit` when a hit fails the check again (honest, and reveals nothing).
    - crapper: all below 10. dryer: nothing new at 0.8. mutator on `RepositoryIndex`: 48 of 49 killed; the survivor (a Mizoine write counted as a reindexing) was hidden by an update before the restart: killed by `aWriteThroughMizoineIsNoReindexingAlsoAfterARestart`.
  - **Untested branches:** a form of a user without the whole repository (404, the same check as the JSON endpoints: no page gives that user a token for it); `SearchIndexes.close` interrupted while waiting; an update that fails in the background (logged); `IndexReports`' Git failure (logged, no date): a missing or broken `git` program.
- *Tools for steps 59–60:*
  - crapper: all below 10 (highest of the new code `RepositoryIndex.update`, 8.0).
  - dryer: the search tool read its arguments and wrote its errors as `McpTools` does: now it uses `McpTools`' helpers. Left: the two `GitController` pairs (step 48).
  - mutator: first run 186 killed, 12 survived. Killed with new tests: no index has 0 files; a new reindexing counts from 0 again; an update keeps `indexedAt`. Removed as dead: the blank-output check of `GitCommands.lastCommit` (Git exits with an error without a commit). The `RepositoryFiles` survivors (access rules of step 35) were only due to the narrow test selection: killed by the file API's own tests. Left, equivalent: `IndexDocuments.indexable` (step 57, see there); `McpTools.createFolder`'s create-only `false` (step 31: "exists" either way, as its comment says).

## Decisions

### Search (steps 55–60) — decided 2026-11-25
Details of T5 in [docs/technology-decisions.md](../../docs/technology-decisions.md).
- **T5 — search engine:** **Decided 2026-11-25:** Apache Lucene 10.5, embedded (the installation is complicated enough; no second server): one jar, no second program to run and keep in sync. German normalization, stemming, synonyms, BM25, fuzzy queries and snippets are built in. Not chosen:
  - Meilisearch or Typesense: very good typo tolerance, but a second server, and each file change must be sent to it;
  - OpenSearch or Elasticsearch: Lucene inside a large server;
  - SQLite FTS5: simple, but no German normalization or stemming, no fuzzy search.
- **D47 — who may search:** **Decided 2026-11-25:** everyone, with no grant of its own; the results are only what the user may read. Searching reveals nothing that reading does not. Not chosen: a grant `.search`, like `.git` (first requested, then dropped: no protection, one more thing to configure).
- **D48 — where the index lives:** **Decided 2026-11-25 as proposed:** outside the repositories, `mizoine.search.index-dir` (default `search-index` in the start directory). It is derived, may be deleted, and is built anew on request (D61). Not chosen: `.mizoine/` inside each repository (would show up in Git status, and in backups of the repository).
- **D49 — noticing changes by hand:** **Decided 2026-11-25:** nothing runs by timer. The index state shows its own dates (`indexedAt`, `updatedAt`) beside the newest file's date (file system) and the last commit's (Git); the user decides, and asks for an update (changed files only) or a reindexing. Mizoine's own writes still update the index at once. Not chosen: a rescan every 5 minutes (work on its own, also when nothing changed); Java's `WatchService` (misses events on some file systems, e.g. network drives, WSL).
- **D50 — what is indexed:** **Decided 2026-11-25:** the content of text files up to 2 MB, and the names and paths of all files and folders. PDF, JPEG, EML and the like are extracted by the import layer into a Markdown file beside them, which is then indexed as text. Not chosen: text extraction inside the index (Apache Tika: large, and the extracted text would be visible only to search, not as a file).
- **D51 — languages:** **Decided 2026-11-25:** English, German, French and Russian (`mizoine.search.languages`, default `en,de,fr,ru`; others optional, from Lucene's stemmers). One shared normalized field (German spellings, accents, French elision, `ё` = `е`) and one stemmed field per language, all searched at once. Not chosen: detecting the language of each document (more complex, often wrong for short or mixed notes); a language setting per repository; transliteration between alphabets (`Москва` = `Moskva`: needs ICU, a large library; can come later).
- **D52 — synonyms:** **Postponed 2026-11-25:** not in steps 55–60; to be planned later. Ideas kept for then: an optional plain file of your own (Solr format, e.g. from OpenThesaurus), applied at search time, so editing it needs no reindexing.
- **D53 — strict and loose:** **Decided 2026-11-25 as proposed:** all words, then any word, then similar spelling; only when the stricter level finds nothing; the result says which level. Simple query syntax only. Not chosen: always fuzzy (too many weak results); full Lucene syntax (fields, regex: heavy queries).
- **D54 — permissions:** **Decided 2026-11-25 as proposed:** filtered inside the query (the user's readable folders) and every result checked again before it is shown. The index stores files at their path in the repository and does not follow symbolic links. Not chosen: one index per user (grants change while running).
- **D55 — semantic search (by meaning, with embeddings):** **Postponed 2026-11-25:** not in steps 55–60; to be planned later. Notes for then: Lucene can do it (vector fields) without changing the engine, but it needs an embedding model: in the jar (large) or an external AI service (documents would leave the server).
- **D56 — who may reindex:** **Decided 2026-11-25 as proposed:** users with the whole repository (`/`), as for the details of a broken repository file (D8): a rebuild costs the server time, and only they see the whole repository anyway. Not chosen: everyone who may read (anyone could keep the server busy); a separate admin role (none exists yet).
- **D57 — searching during a reindexing:** **Decided 2026-11-25 as proposed:** on the old index, if there is one that can be read, until the new one is complete, then switched at once; the answer says the index is being rebuilt. Not chosen: no results while it runs.
- **D58 — index after an upgrade:** **Decided 2026-11-25 as proposed:** one folder per index format (Lucene major + Mizoine's analysis version). A missing, unreadable or mismatching index is `needs-reindexing`, not rebuilt on its own; reindexing builds the new folder beside the old one, the others are deleted after success. Not chosen: `lucene-backward-codecs` and Lucene's `IndexUpgrader` (only one major version back, and no help when Mizoine's own analysis changed); asking the administrator to delete the index by hand.
- **D59 — the index state:** **Decided 2026-11-25 as proposed:** `not-indexed`, `needs-reindexing` (reason `format` or `damaged`), `reindexing`, `indexed`, `failed`, with the dates of D49; in its own request and in every search answer. Mizoine does not claim "up to date": the dates tell (D49). Search without a usable index: 503 with the state, not an empty result (which would read as "nothing found").
- **D60 — one index per repository:** **Decided 2026-11-25 as proposed:** yes: the state, the format and the reindexing belong to one repository; reindexing one leaves the others alone; a removed repository's index is simply its folder. Not chosen: one index for all repositories (one format, one reindexing for everything).
- **D61 — what runs on its own:** **Decided 2026-11-25 as proposed:** only cheap things: the format check at startup and Mizoine's own writes. An update or a full reindexing only on request (requested 2026-11-25: no big startup, no timer). Not chosen: reindexing automatically at startup or after an upgrade; a setting to switch that on (can be added later).
- **D62 — update and reindexing:** **Decided 2026-11-25 as proposed:** both on request: an update indexes only new, changed and deleted files (by version), a reindexing builds everything anew beside the old index. Not chosen: reindexing only (slow after a small change by hand); an update after each pull through Mizoine (couples the Git and search layers).
- **D63 — email addresses and file names:** **Decided 2026-11-25 as proposed:** two more fields: `tokens` keeps every word whole as written between spaces, punctuation at its ends removed, so email addresses, URLs and file names stay whole (simpler and more predictable than Lucene's `UAX29URLEmailTokenizer`, which knows emails and URLs but not file names); `name` holds each file and folder name whole and in its parts (stem, extension, `-` `_` `.`, camelCase). A whole match ranks first. A query word with `@` or `.` is searched whole and in its parts. Not chosen: a field syntax such as `ext:pdf` (D53: no fields); can come later as a filter parameter (`type=pdf`).
- **Later, needs its own plan — dates:** finding dates written in different ways (`25.11.2026`, `2026-11-25`, `25. November 2026`, `Nov 25`), ranges ("November 2026"), and the dates a file has: its modification time, the date in its short ID (steps 49–54), the date of its last commit. Needs: which formats and languages, where a date comes from, how a range is asked for.
