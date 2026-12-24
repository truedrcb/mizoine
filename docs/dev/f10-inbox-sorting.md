# f10 — Inbox sorting (planned 2026-11-30)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f10 step N", "f10 D…".*

*Requested 2026-11-30:* plan the inbox sorting: moving new items out of an inbox into their place is the frequent case (BACKLOG §4: "a special case, to be planned separately"; moving elsewhere is rare, D92).

**What arrives in an inbox:** photos and scans from the phone (upload links, steps 75–77, and "Upload from phone", 36g), notes and files an agent stores (`write_file`, `upload_file`), uploads in the browser; later email and imports (BACKLOG §4). They arrive unsorted, with names as the camera or the sender gave them.

**What sorting is:** for each item (or several together), decide its place, maybe a better name, then move it; next item. Often: several items make one new thing (the photos of one receipt, the pages of one letter) → a new folder at the target holding them (a new "issue" in the ticket view).

**Principles kept:** plain files and the one move of the API (step 41: atomic, never overwriting, D30); every view its own URL (the inbox is a folder page); nothing an agent cannot do the same way (MCP `move`, `create_folder`).

*Changed 2026-11-30 (asked): sorting goes the other way round.* Not "choose a place for each inbox item", but **in each folder: "Move here from inbox"**: go to the place as to any folder (breadcrumbs, search, a bookmark), then take items from the inbox into it. No place to find (D103, D104 not needed), and the inbox is an ordinary folder (no layout of its own).

### 80. "Move here from inbox"  ☑
- On every folder page where the user may write, and the repository has an inbox the user may write in (D102: the folder `inbox`, setting `mizoine.inbox-folder`, directly below the root): a control **Move here from inbox**. Not on the inbox itself.
- It shows the inbox's items (its listing, by name, with size, date and kind as in 36e; previews later, BACKLOG §4), each with a checkbox.
- **Several at once** (D105): the selected items, one move each (step 41) from the inbox into this folder; each result shown, the others go on when one is refused; the page then shows this folder as it is.
- **Into a new folder here** (D106): optionally a name for a new folder in this folder; it is created first (`PUT …/`, never over an existing one) and the selected items go into it (a receipt with its photos).
- **Renaming** (D107): with one item selected, its new name in the same dialog, prefilled with the current one.
- Never overwrites (D30): a name that exists here → that item stays in the inbox, said so.
- The same API as every client: the inbox's listing (`GET /{repo}/inbox/` as JSON), `PUT …/` for the new folder, the move (`POST` with `Destination`). No endpoint of its own.
- Tests:
  - Java: the control on folder pages where the user may write in this folder and in the inbox; not on the inbox itself, not where the inbox is missing or only readable for the user, not above a grant (D4);
  - JavaScript (`folder.js`, a fake `fetch`): the inbox's items from its listing; the requests in order (new folder first, then one move each, the destinations here); an existing name refused and the others moved; renaming one item;
  - end to end (as `FolderEndToEndTest`): three photos from the inbox into a new folder here; one whose name exists stays.

- *Done 2026-11-30 (ub-mode):*
  - **Server:** `repositories.Inbox` (bean in `RepositoriesConfig`, name from `MizoineProperties.inboxFolder`, `mizoine.inbox-folder`, default `inbox`; a name that is no plain folder name stops the start with the setting named). `Inbox.find(user, repository)` gives its URL and number of items where it exists and the user may write in it, via the new `RepositoryFiles.writableFolder` (never an exception: a page asks about a folder it does not show). The folder page (`RepositoryController`) puts `inbox` into the model where the user may write here, this is not the inbox itself, and the inbox is found; the template shows `<section id="from-inbox" hidden data-inbox="…">`.
  - **Browser:** `folder.js`: `FolderActions.list()` (the folder's JSON listing as items with their details, never the `.tags` file), `moveFromInbox(inbox, here, hereUrl, items, newFolder, rename)` (all names checked before anything is sent; the new folder first, create-only; one move each with the inbox's `FolderActions.rename`; results per item), `describe(item)` (kind · KB · date as 36e). `page.js` `fromInbox`: the button loads the list with checkboxes; the rename field only with one item ticked, prefilled; after the moves the place opens when all moved, else the results stay with a link to it.
  - **The inbox's own `.tags` is no item** (it holds the inbox's tags): left out in two places, the count (`Inbox.find`) and the list (`FolderActions.list`), one per language.
  - **Inside the inbox** (`inbox/sub/`) the control is offered too: it is another folder (D102: only the inbox itself has none).
  - Tests (red first: `InboxTest` did not compile without `Inbox`; the JavaScript tests failed on the missing exports): `InboxTest` (8, with `mizoine.inbox-folder=Eingang` so the setting counts: the control where the user may write here and in the inbox; not on the inbox itself, but on a folder of the same name deeper down; not without write access to the inbox (no grant, above a grant, D4), not without an inbox folder, not above a grant here; the setting refused unless a plain folder name); 11 JavaScript tests in `folder.test.mjs`; `InboxEndToEndTest` with `e2e/inbox-flow.mjs` (the default name; the inbox URL read from the real page; three photos into a new folder `Receipt` here; a note whose name exists here stays in the inbox, both files unchanged).
  - Not tested automatically: `page.js` (DOM only, as the other page scripts; all decisions in `folder.js`): step 82 checks it live.
  - **A repository configured wrongly** shows its problem page with the frame and no inbox (test). A guard against such repositories in `writableFolder` was left out: the test passed without it (a missing root is no folder to enter), so no test required it.
  - Tools: crapper: `moveFromInbox` had CC 11, split into `checkMove` (all names before anything is sent) and `placeFor` (here, or the new folder); now all below 10 (Java at most 6). dryer: nothing new (the 4 known pairs). mutator: `folder.js` 90 of 91 killed, the survivor `??` → `||` in `checkMove` is equivalent (`find` gives an object or `undefined`); Java with `InboxTest`, `InboxEndToEndTest`: every mutant on the new lines (`Inbox`, `RepositoryFiles.writableFolder`, `RepositoryController.fromInbox`, the frame's inbox) killed; the survivors are in older code these two classes do not reach (crumbs, links, file details; the same as in earlier reviews).

- *Review with the tools (2026-12-01, before commit):*
  - **Fixed:** the inbox list showed sizes unlike the folder page: everything in KB, at least 1 ("1 KB" for 100 bytes, "5120 KB" for a 5 MB photo). Now `describe` follows `RepositoryController.size` (B, KB, MB with one decimal). Red first: a new test in `folder.test.mjs`.
  - **Fixed:** after a move that left items in the inbox (a name existing here), the dialog still listed the moved ones; moving again tried them once more ("not found"). Now the list is reloaded after such a move, the results stay shown (`page.js`, no automatic test as the page scripts; step 82).
  - Read without change: moving an inbox folder into a folder inside it (control on `inbox/sub/`, item `sub`) is refused by the server (`IntoItself`, 409) and said as "conflict"; a new-folder name still in the field after a partial move is refused as existing on a second try, said so, nothing moved.
  - crapper all below 10 (`page.js` `fromInbox` 8); dryer nothing new (the 4 known pairs); mutator on `folder.js` 95 of 96 killed, the survivor the known equivalent `??` → `||` in `checkMove`.

### 81. The inbox in the frame  ☑
- "**Inbox (n)**" in the frame (36a) on the pages of a repository whose inbox the user may write in, n its number of items (D108); the link is the inbox folder's URL. The frame looks at that one folder (D102): no search index needed.
- Tests: the link with its count where the user may write in the inbox; none where there is no inbox folder; none where the user may only read in it (or not see it).

- *Done 2026-11-30 (ub-mode):* `Frame.InboxLink(href, items)` with `label()` "Inbox (n)", set by `FrameInterceptor` from `Inbox.find` on every page of a repository (also its search, Git and error pages), shown in `fragments/frame.html` before the Git link. Tests in `InboxTest` (the link with its count of 2: a subfolder and a file, not the `.tags`; none without an inbox, without write access to it, or on the start page).
  - Cost: every page view of a repository lists the inbox folder (names, sizes, tags): small for an inbox; unlike the Git count (D101) no process is started.
  - *Changed 2026-12-24:* the items are only counted by name (`RepositoryFiles.items`), no longer listed with their
    details; with 300 items the start page took half the time.

### 82. Live check  ☐
- On the phone: upload three photos with a link (step 75), go to their place, "Move here from inbox" into a new folder; on a computer: file a few notes an agent left.

## Decisions

### Inbox sorting (steps 80–82) — decided 2026-11-30
- **D102 — what makes a folder an inbox:** **Decided 2026-11-30:** a **fixed name**, `inbox` by default, set by the setting `mizoine.inbox-folder`; the folder **directly below a repository's root** (confirmed 2026-11-30; not at any level: that would need the search index to find it). **The same permissions as any other folder:** no rule of its own (grants, D4, D68); whoever may write in it may sort it, whoever may only read it sees it as a folder. The inbox is an ordinary folder with no layout of its own; its name tells where "Move here from inbox" takes items from (step 80, changed 2026-11-30). Not chosen: a tag `layout:inbox`; a setting per repository file.
- **D103 — finding the place:** **Not needed (2026-11-30):** sorting goes the other way round, "Move here from inbox" in the folder that is the place (step 80). (Was: a field finding folders as you type, or a typed path.)
- **D104 — places used before:** **Not needed (2026-11-30):** as D103. (Was: none, per browser, or in a file.)
- **D105 — several items at once:** **Decided 2026-11-30 as proposed:** yes: select, then one move each; each result shown, the others go on when one is refused.
- **D106 — a new folder at the place:** **Decided 2026-11-30 as proposed:** yes: a new folder here with a name, the selected items moved into it (a new item of the ticket view: a receipt with its photos).
- **D107 — renaming while moving:** **Decided 2026-11-30 as proposed:** the new name in the same dialog, prefilled with the current one; no automatic name (automatic naming is a BACKLOG item of its own, §4).
- **D108 — the inbox in the frame:** **Decided 2026-11-30 as proposed:** "Inbox (n)" for the repository's inbox where the user may write in it. With D102 (a fixed folder below the root) it needs no search index: the frame looks at that one folder.
- Agents: nothing new: they sort with `list_folder`, `create_folder` and `move` as today.
