# f06 — Tags and statuses (planned 2026-11-25)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f06 step N", "f06 D…".*

*Requested 2026-11-25:* folders and files can be tagged; the tags are shown with their attributes and in search results, can be searched, and can be read and edited over the HTTP API and MCP.
*Changed 2026-11-25:* **folders only for now**, in a technical file `.tags` inside the folder. Tags of files are postponed; favourite for later: a sidecar file beside the file, `my_doc.md.tags`, maybe a hybrid (D72).

**The `.tags` file (D64, D65):** the folder's own tags, in the folder itself, so that the tags move with the folder, also when it is moved by hand.

```
# projects/mizoine/.tags
project  status:active
prio:high
```

- Plain text: tags separated by spaces, commas or line breaks; a leading `#` is allowed and ignored (`#project` = `project`). Mizoine writes one tag per line. The same format can serve the sidecar files later (`my_doc.md.tags`).
- A tag (D66): letters of any alphabet, digits, `-`, `_`, `/` (e.g. `project/mizoine`), at most one `:`; no spaces; at most 50 characters and 30 tags per folder; case kept, compared without case.
- **Statuses are tags `key:value` (D67, decided):** `status:open`, `prio:high`; at most one value per key, so setting `status:done` replaces `status:open`. No fixed values.
- `.tags` is a hidden name (D3): never listed, read or written as a file over the API; Mizoine reads and writes it for the tags only. Git versions it like any file; edited by hand, it counts (BACKLOG principle 4).

**Principles kept (BACKLOG):**
- Plain files: a few words in a text file inside the folder; no database.
- An independent layer: without `.tags` nothing changes; a `.tags` that cannot be read is logged and counts as no tags, never an error page.
- Access as everywhere (D68, decided):
  - whoever may read in the folder sees its tags; whoever may write in it may change them;
  - a folder shown only on the way to a grant (D4) shows no tags; the root's tags need the whole repository (`/`) to change.

**HTTP and MCP (D69, decided):**

| Request | What |
|---|---|
| `GET /{repository}/{folder}/?tags` | The folder's tags, JSON, with an `ETag` |
| `PUT /{repository}/{folder}/?tags` | Replace them: a JSON list; `If-Match` honoured (D13) |
| Folder listing (JSON and page) | The folder's own tags, and each visible subfolder's |
| `GET /{repository}/.tags/` | The vocabulary: the tags in use among the folders the user may read, with counts, from the search index (step 65) |
| MCP | `list_folder` with the tags; new tools `set_tags`, `list_tags` |

- `?tags` on a file: 400 "Tags are for folders" until file tags come (D72).

### 61. Tags: the model and the `.tags` file  ☑
- `Tag` (a value type, checked once where it comes in; case kept, compared without case) and `Tags` (a set; one value per key for `key:value`).
- `TagsFile`: reads and writes a folder's `.tags` in the plain format above; written atomically under the writer's lock, like any write (step 30). Comment lines are not part of the format: Mizoine writes only the tags.
- Plain unit tests: spaces, commas, line breaks and `#` read alike; invalid tags (too long, two `:`, empty) refused with a message; `status:done` replaces `status:open`; `Projekt` = `projekt`; an unreadable file counts as no tags and is logged.

### 62. Reading folder tags  ☑
- The folder listing (JSON and page) gives the folder's own tags and each visible subfolder's.
- `GET /{repository}/{folder}/?tags`: `{"tags": [...]}` with an `ETag` (the version of the `.tags` file).
- Tests: the permission matrix (read grant: visible; folder on the way to a grant (D4): no tags; not visible: 404); `GET …/.tags` stays 404 as a file; `?tags` on a file is 400.
- OpenAPI for the new answers.

### 63. Editing folder tags  ☑
- `PUT /{repository}/{folder}/?tags` with a JSON list replaces the tags; an empty list deletes the `.tags` file. With `If-Match` only if the file is unchanged (412 otherwise).
  - Only where the user may write in the folder; otherwise the same answer as a file write there.
  - CSRF as for file writes: the browser's session needs the token, HTTP Basic clients do not (D11).
  - Invalid tags: 400 with the reason.
- Moving a folder needs nothing: `.tags` is inside it.
- **Deleting (D70):** a folder that holds only `.tags` counts as empty: deleting it removes the `.tags` too. Any other content, also hidden, still blocks the delete (D15).
- Tests: replace, remove, `If-Match`, a read-only place (above a grant) refused, the root needs `/`, a folder with only `.tags` deleted, a folder with `.tags` and a file not, a moved folder keeps its tags, two concurrent edits (one 412).
- README: a section "Tags".

### 64. Tags for agents (MCP)  ☑
- `list_folder` returns the folder's and its subfolders' tags.
- `set_tags(repository, path, tags, if_match?)`: replaces a folder's tags.
- `list_tags(repository)`: the vocabulary of step 65, so that an agent keeps to your tags instead of inventing new ones; the descriptions say so.
- Tests: an agent sees and sets tags only in its folders.

### 65. Searching by tags, and the vocabulary  ☑
Builds on steps 55–60: the search index knows the tags, so the vocabulary is one of its answers (D71).
- A field `tag` for folders in the index (normalized like `exact`, step 55). Mizoine's own tag edits update the index at once; a `.tags` edited by hand is taken up by the next update (D49): the update compares the versions of `.tags` files too.
- Query: `#project` or `#status:open` finds folders with that tag (hashtag form; D53 stays: no other field syntax). A plain word also matches tags, ranked like a match in the name. API parameter `tag=` (repeatable) to filter; MCP `search` gets `tags`.
- Results show the folders' tags.
- `GET /{repository}/.tags/` (JSON or page): every tag in use among the folders the user may read, with counts, `key:value` tags grouped by key (all statuses together); each tag links to its search. The same in `list_tags`. With no usable index: 503 with the index state, as search (D59).
- Tests: `#status:open` finds only open folders; tags of folders a user may not read are neither found nor counted; a tag edit is found at once; a hand edit after an update.

- *Done 2026-11-26 (steps 61–65):*
  - **Model (61), package `tags`, no dependencies:** `Tag` (checked once; case kept, compared without case; `#` is the hashtag form), `Tags` (each once, the first spelling kept; one value per key, the later wins; at most 30), `TagsFile` (reads `.tags`: missing, unreadable or not UTF-8 is no tags, logged; words that are no tags are left out and logged, the rest counts). `Tags.of` (API) is strict, `Tags.read` (a hand-edited file) lenient.
  - **Reading (62):** `RepositoryFiles.listing` gives `tags` and `folderTags`, where the user may read inside (one rule, `readableFolder`, also used by the search's second check). `GET …/?tags` (always JSON, also without `Accept`), ETag of the `.tags` file. The folder page shows them.
  - **Editing (63):** `PUT …/?tags` with a JSON list; `RepositoryFiles.setFolderTags` checks access as for a file write in the folder. The writer got two narrow methods, `writeTags` and `deleteTags`: the only ones that write a hidden name, so `write` still refuses every hidden name. A folder with only `.tags` counts as empty for a delete (D70). A tags change publishes a `RepositoryChange` for the `.tags` path.
  - **OpenAPI:** one operation per path and method, so `?tags` would have replaced the folder's `GET` and the `PUT` (found by reading `docs/openapi.yaml`; now pinned in `OpenApiDocumentationTest`). The `?tags` handlers are `@Hidden`; the folder `GET` and the `PUT` describe `?tags`.
  - **Search (65):** analysis version 2: field `tag` (whole, folded like a name), stored `tags`. A folder's entry has the version of its `.tags`, so an update sees hand edits; a change of `.tags` takes only the folder's own entry anew. `#tag` in a query (exact, never loosened to a similar spelling), plain words match tags too (weight 4), `tag=` filter at every level; hits show tags. `Search.vocabulary` from the index, lower case, sorted; `GET /{repository}/.tags/` (page grouped by key, links to the search). `search` and `vocabulary` share one way to lease the indexes (`withIndexes`).
  - **MCP (64):** `list_folder` shows the tags (the listing); `set_tags`; with search on `list_tags` and a `tags` filter for `search`; folders' tags in the search text.
  - **Left out, to decide:** the repository root has no entry in the index, so its tags show in the listing but are not searched or counted. A tag filter finds the tagged folders, not the files inside them (no inheritance).
  - *Tools for steps 61–65:*
    - crapper: all below 10. dryer: `Tag.equals`/`hashCode` and `Tags.equals`/`hashCode` are one line each on other fields: left, no shared decision.
    - mutator: first run 292 killed, 32 survived (most in older code outside the group's tests). Killed with new tests: a `.tags` that is a folder or a link is never written (a link put there by hand would have been written through); the tags of a linked folder are not indexed; a tag changed twice leaves one entry; the vocabulary of an empty index; a lone `#` is a word. Removed as dead: a link check in `IndexDocuments.folder` (a link is no folder without following links). Changed: the tags page groups by `Tag.key()` instead of its own `indexOf(':')`. Left, equivalent: `Tag.key` and the old `indexOf` for a colon at index 0 (no tag starts with `:`); `IndexDocuments.indexable` (step 57); `RepositoryWriter` `isInside`, `isVersion`, `copy` (step 48); `McpTools.createFolder` (step 59). The survivors of `RepositoryFiles` were killed by the Git and index page tests.
  - *Review with the tools (2026-11-26):*
    - **Fixed:** the tags in use counted every tagged folder of the index in the user's folders, without the second check of a search hit; after a tagged folder was moved by hand out of a user's folder, the user still saw its tags until an update. `Search.vocabulary` now counts only folders the user may read now (`findable`), as the hits (test `theTagsInUseOnlyOfFoldersTheUserMayReadNow`).
    - **Refactored:** `Tags.texts()` is the one way from tags to their written form (it was written out five times, once in a test). The result of a tags change is `FolderTags`, as for reading them: `TagsResult.Written` had the same shape, so both handlers of `FolderTagsController` answer with one `tagList`. Imports in order, unused ones removed.
    - **Mutator:** the survivor `IndexDocuments.folder` `&& → ||` is killed: a hidden folder is not indexed also when the index is told that its `.tags` changed (`theTagsOfAHiddenFolderAreNotIndexed`). All changed files: no survivors. "Uncovered": the `required = false` of an annotation (no code), and in `McpTools` the cases the exhaustive switch needs that MCP cannot reach (no version sent, no create-only).
    - crapper: all below 10. dryer: nothing new (the `GitController` pairs, step 48; `Tag`/`Tags` `equals`/`hashCode`, above).

## Decisions

### Tags and statuses (steps 61–65) — decided 2026-11-25
- **D64 — where tags live:** **Decided 2026-11-25:** folders only for now, in the folder's own `.tags` file; it moves with the folder, also by hand. Tags of files: postponed (D72). Not chosen: one tags file per repository; tags in Markdown front matter (D71).
- **D65 — the file's format:** **Decided 2026-11-25 as proposed:** plain text, tags separated by spaces, commas or line breaks, an optional leading `#`; Mizoine writes one per line. The simplest a human can type, and fit for the sidecar files later. Not chosen: YAML (a list needs brackets or dashes; nothing else to say in it now that it holds only the folder's tags).
- **D66 — what a tag may be:** **Decided 2026-11-25 as proposed:** letters of any alphabet, digits, `-`, `_`, `/`, one `:` (D67); no spaces; at most 50 characters and 30 tags per folder; case kept as written, compared without case. Not chosen: tags with spaces (need quoting in queries and in `#…`).
- **D67 — statuses:** **Decided 2026-11-25 as proposed:** tags `key:value`, at most one value per key: `status:done` replaces `status:open`. No fixed values.
- **D68 — who sees and changes tags:** **Decided 2026-11-25 as proposed:** see with read access in the folder, change with write access in it; folders shown only on the way to a grant (D4) show none.
- **D69 — the API's form:** **Decided 2026-11-25 as proposed:** `?tags` on the folder's URL (`GET`, `PUT`, `ETag` / `If-Match`); `/{repository}/.tags/` for the vocabulary, from the search index (D71).
- **D70 — deleting a tagged folder:** **Decided 2026-11-25 as proposed:** a folder that holds only `.tags` counts as empty, and its `.tags` is deleted with it; otherwise tagging a folder would make it undeletable through Mizoine. Any other content still blocks the delete (D15). Moving needs nothing: `.tags` is inside.
- **D71 — the vocabulary:** **Decided 2026-11-25 as proposed:** from the search index (step 65): it has every tag anyway, counted per user's readable folders in milliseconds. Without a usable index, 503 with the state, as search. Not chosen: reading all `.tags` files on each request (a walk of the whole repository); a list of allowed tags (a configuration of its own). Markdown front matter `tags:` (Obsidian) is not read; possible later as a read-only source.
- **D72 — tags of files:** **Postponed 2026-11-25:** to plan later. Favourite: a sidecar file beside the file, `my_doc.md.tags`, in the same format as `.tags` (D65); maybe a hybrid. To think through then: how a sidecar moves and is deleted with its file (by Mizoine, and by hand), how it shows in folder listings and Git, and whether front matter counts too.
