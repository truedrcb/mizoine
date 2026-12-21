# f23 — Navigation: the header menu, system pages in the breadcrumbs, links on the search page (planned 2026-12-21)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f23 step N", "f23 D…".*

*Requested 2026-12-21* by the user (their ideas list), three ideas about finding one's way:
- The header has buttons that are rarely used (**Copy link**, **Log out**) and a menu whose name, **Pages**, confuses;
  the search index page, which matters more, should be easy to reach.
- The breadcrumbs of a system page look like a folder's: `/repo/.git/` shows "repo / Git", the same as a folder
  `/repo/Git/`. The user prefers the page's name as in the address, with its dot, drawn as a chip; **no icons in the
  breadcrumbs** (decided by the user 2026-12-21: icons belong elsewhere, and folders may get icons of their own later,
  from their tags or metadata).
- The search page should link to the search index and to the tags.

**What a user sees (the goal):**
- The header: logo, breadcrumbs, search box, **Inbox** and **Git** with their counts, and one menu button **☰**
  (no word). The menu holds the repository's pages (Search, Search index, Tags, Git), then **Copy link** and
  **Log out**.
- A system page's crumb is a chip with its dot name, `repo /` `.git`, never mistaken for a folder; its tooltip says
  what it is ("Git page of repo").
- The search page has **Search index** and **Tags** in its toolbar.

**Scope now:** the frame of every server page and the search page. **Not now:** icons for folders (from tags or
metadata; when they come, they are shown outside the breadcrumbs), a user or settings page, the editor's own
breadcrumbs beyond what they share with the frame.

### 1. The header menu  ☑
- The menu button shows only **☰** (`fa-bars`), its name for screen readers and as its tooltip ("Menu", D1). Its list:
  Search, Search index, Tags, Git (Git only with Git access, as now), then a separator, **Copy link** (shown by the
  script, as now) and **Log out** with the user's name (D1, D2).
- The header itself loses the Copy link and Log out buttons and the user's name; on the phone it has one icon fewer.
- Without JavaScript: the menu is a `<details>` as now, so it opens; Log out stays a form (POST with the CSRF token).
- Tests: the frame's markup (`FrameTest`, `IconButtonsTest`); the gallery shows the open menu. `frame.js` (Copy link)
  has no test of its own; if moving it into the menu brings a decision, that part goes into a tested function.
- *Done 2026-12-21:* `fragments/frame.html`: `<details class="menu">` with two lists, the pages and the user's actions;
  the line between them comes from the stylesheet. `frame.js` is unchanged (no new decision in it).
  - The menu is now on every page with a user, the start page too (there only Copy link and Log out); an error page
    without login has none, so no Copy link either. The editor's header keeps its Copy link button (out of scope).
  - Seen in Chrome at 360 px and fixed: the frame wrapped to a third line and the open menu was cut off at the left.
    The menu button now always stands at the right edge, the search field may shrink, and the menu opens over the
    cards' links.
  - Tests: `FrameTest`, `ErrorPagesTest`, `GalleryPageTest`; the menu keeps its words where a narrow bar hides them.

### 2. System pages in the breadcrumbs  ☑
- A crumb knows whether it is a system page's (`.git`, `.search`, `.tags`, `.mail`, and what lies below them, such as
  `.search` / `index` or `.git` / `diff`): such a crumb shows its name as in the address and is drawn as a chip
  (rounded, tinted background, D3), with a tooltip and an accessible name such as "Git page of repo".
- Folder crumbs never get the chip, whatever their name, tags or metadata say. No icons in any crumb (decided by the
  user).
- A clash is impossible: names starting with a dot are hidden (glossary "Hidden name"), so no folder crumb can show
  one.
- Tests: `FrameTest` (the crumbs of each system page and of a folder named `Git`); the CSS class defined
  (`GalleryPageTest`); the gallery shows both kinds in both colour schemes.
- *Done 2026-12-21:* `Frame.Crumb.system` says what the page is, or is null for a repository, folder or file
  (`FrameInterceptor.system`): "Git page of notes", "Search index of notes", "Search page of all repositories". On a
  diff every step after `.git` is a chip too, the file's folders as well ("Changes in projects/plan.md"): they belong
  to the Git page, not to the folders.
  - Links unchanged (D3), except on a diff: `diff` and the file's folders led to "Not found" since f22, and so did the
    file when only staged changes exist (its link has no `?staged`). They all lead to the Git page now (the user,
    2026-12-21: "yes, point the diff breadcrumbs to the Git page").
  - Tests: `FrameTest`, `MailWebTest` (the mail page needs a mail account), `GalleryPageTest`.

### 3. Links on the search page  ☑
- The search page's toolbar gets **Search index** (`fa-database`) and **Tags** (`fa-tags`), as buttons with icon and
  label like every toolbar (D4). The search of all repositories (`/.search`) links to its own index page; it has no
  tags page, so no Tags there.
- Tests: `SearchPageTest` (both links, and their absence where the page does not exist).
- *Done 2026-12-21:* `search.html`, a bar under the heading that keeps its words on the phone; also there when the search
  cannot answer because the index is missing.
- *Review with the tools (2026-12-21, steps 1–3):* crapper: highest 8.0 (`FrameInterceptor.system`, a `switch` over the
  four pages); dryer: only two short CSS checks in `GalleryPageTest` of the same shape, left; mutator on
  `FrameInterceptor`: 45 of 46 killed, the survivor an older guard against a page without a view name, not touched.

### 4. Live check  ☐
- The header on the computer and on the phone (the menu, Copy link, Log out); the breadcrumbs of the Git page, a
  diff, the search, its index, the tags and the mail page, against a folder named `Git`, light and dark; the search
  page's links.
- *Checked by the user 2026-12-21:* the menu in the browser on the computer, "works as expected". Open: the phone, the
  breadcrumbs, the search page's links.

## Decisions

- **D1 — the menu:** **Decided 2026-12-21 as proposed** (the user: "f23 D1–D4 - yes"): one menu button, icon only (☰, named "Menu" for screen readers and in its tooltip),
  holding the repository's pages, then Copy link and Log out (with the user's name, "Log out alice"). The header keeps
  only what is used often or shows a count: Inbox, Git, the search box. Alternative: a second menu for the user
  (Copy link, Log out) beside the pages' menu: clearer groups, but one button more, where the user asked for fewer.
- **D2 — the search index within reach:** **Decided 2026-12-21 as proposed** (the user: "f23 D1–D4 - yes"): second in the menu, right after Search, and on the search page
  itself (step 3). Alternative: an icon of its own in the header: one click less, one button more.
- **D3 — the chip:** **Decided 2026-12-21 as proposed** (the user: "f23 D1–D4 - yes"): the dot name as in the address (`.git`, `.search`, `index` below it), a rounded
  tinted background from the stylesheet's existing colours, the same link as now; checked in both colour schemes in the
  gallery. Alternatives considered by the user (2026-12-21): an icon of the page (would clash with future folder
  icons), brackets `[Git]` (looks raw), another separator `repo › Git` (easy to miss), marking folders instead (noise
  on every path), a suffix "Git page" (longer).
- **D4 — the search page's links:** **Decided 2026-12-21 as proposed** (the user: "f23 D1–D4 - yes"): plain links, without the index's state: the index page shows the state,
  and the search page then needs no extra reading of the index on every search. Alternative: the state beside the
  link ("out of date"), as the index page computes it.
