# f20 — A page of its own for the mail import (planned 2026-12-04)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f20 step N", "f20 D…".*

*Requested 2026-12-04* by the user: the mail import (f15) opens as a dialog over the inbox page. A page of its own,
with only what the import needs, is more convenient; after a successful import it returns to the inbox page.

**What a user sees (the goal):**
- **Mail** on the inbox page opens the mail page (a link, so it can also be bookmarked and opened in a new tab).
- The page has the frame (f13) and only the import: the search field, the list of mails, **Select all**, **Import**,
  and **Back to the inbox**.
- When every selected mail was imported, the inbox page opens at once and shows them (as "From inbox" does after a
  move, f10). When some failed, the page stays with each line's result, and **Back to the inbox** leads on.
- On the phone the list uses the whole screen, not a dialog's part of it.

**Scope now:** the page, the inbox's **Mail** becoming a link, the dialog removed. **Not now:** changes to the
search or the import themselves (f15), unpacking at import (f17 does it per file).

### 1. The page  ☑
- `GET /{repository}/.mail/` as an HTML page (D1), its own template with the frame; shown only to a user with mail
  accounts who may write in the inbox, else 404 (as the **Mail** button now, f15). OpenAPI as everywhere.
- The inbox's **Mail** becomes a link to it; the dialog and its markup leave `folder.html`.
- Tests: page test (the page and its controls; 404 without accounts or write access; the link on the inbox page,
  not on other folders).
- *Done 2026-12-04:* `MailPageController` (`GET /{repository}/.mail/`, HTML, `mail.html` with the frame; "Mail" in
  the breadcrumbs through `FrameInterceptor`'s technical pages). It is shown where `MailImport.available` holds and
  the inbox is found, else 404 as the JSON. `MailInterceptor` gives the inbox page the page's address; **Mail** is a
  link (`a.button`), so it works without the script and opens in a new tab. The dialog and its script left
  `folder.html`. Tests: `MailWebTest.theInboxPageLeadsToTheMailPage`, `noMailElsewhere`,
  `theMailPageHasOnlyTheImportAndTheWayBack`, `theMailPageOnlyForAUserWithAccountsWhoMayWriteInTheInbox`;
  `OpenApiDocumentationTest` (`get /{repository}/.mail/`).

### 2. The import on the page, and the way back  ☑
- `ui/mail/page.js` works on the page instead of the dialog; `mail.js` (pure) decides as now; `afterImport`: all
  imported, go to the inbox (D2); else stay.
- Tests: JS for the decision; the gallery shows the page.
- *Done 2026-12-04:* `mail.js`: `backToInbox(results)` in place of `afterImport` (true only when there were results
  and all were imported). `page.js` lists the newest mails when the page opens, and after a complete import opens
  the inbox (`data-inbox`). The CSS is the dialog's, for `#mail` on the page: the list without its own scroll box, the
  toolbar (Import, Back to the inbox) sticky at the bottom so it stays in reach below a long list. Tests:
  `src/test/js/mail.test.mjs`, `GalleryPageTest.theGalleryShowsTheMailPage`. Untested (browser only, no test runs
  the page script): the search, the ticks and going back. Mutation testing: the survivors left are in the
  annotation's description text (no code that runs) and in f15's `mail.js` line 20 (`??` vs `||` on a string, the
  same).

### 3. Live check  ☑
- Search, import, the way back, on the computer and the phone.
- *Live check 2026-12-04 by the user:* "works well".

## Decisions

- **D1 — the address:** **Decided 2026-12-04 as proposed** (the user: "implement F20"): `/{repository}/.mail/` for the page, beside the JSON of f15
  (`/{repository}/.mail` and `/{repository}/.mail/import`), which stays as it is. Alternative: `?mail` on the inbox
  folder's URL (`/{repository}/inbox/?mail`).
- **D2 — after the import:** **Decided 2026-12-04 as proposed** (the user: "implement F20"): all imported: the inbox page at once; some failed: stay, the results said,
  **Back to the inbox** to go on; nothing selected: **Import** is disabled, as now. Alternative: always back to the
  inbox, the failures said there (needs a way to carry them over).
- **D3 — the dialog:** **Decided 2026-12-04 as proposed** (the user: "implement F20"): removed; one way to import. Alternative: keep the dialog for a quick import and
  add the page (two ways to maintain).
