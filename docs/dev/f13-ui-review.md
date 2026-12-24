# f13 — UI review and responsive layout (planned 2026-12-02, reviewed the same day)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f13 step N", "f13 D…".*

*Requested 2026-12-02:* plan a responsive layout (e.g. text on the buttons when there is room); then: review the UI's consistency and usability as a UX expert, improve that plan, and suggest more.

### Review of the current UI (2026-12-02)
Read from the templates, `mizoine.css` and the page scripts (not yet seen at several widths: step 98 does that).

**Consistency**
1. **Actions sit in a different place on every page:** the folder page's forms at the very end; the Markdown page's Folder / Raw / Edit as text links at the top; the editor's Save in a bar at the top; Git's Pull / Push mid-page; the search index's in a table cell. A user has to look for them anew on each page.
2. **Links that act and buttons that act look different:** Edit is an icon link in lists, a text link on the Markdown page, a button-like link nowhere; "reload" on the search index page is a text link inside a sentence.
3. **Tags look and behave in three ways:** plain labels on the folder page (not links), links to their search on the Markdown page and in search results; the folder's tag editor at the end of the page repeats the tags shown at the top (the script removes the top ones).
4. **Headings follow no pattern:** "Hello, artem" (start), "notes /projects/shared/" (folder: the path again, the breadcrumbs above already show it), none of its own on the Markdown page, "notes Git", "Tags in notes", "Search in notes", "404" (error page: a number as heading).
5. **Dates in three forms:** "2026-11-30 14:05" in the server's time zone (folder lists), the same form in the browser's time zone (inbox dialog), raw `2026-11-30T13:05:00Z` (search index page).
6. **Internal codes shown to people:** index states `not-indexed`, `reindexing` (search, tags and search index pages); `kind-…` only in classes (fine).
7. **Feedback in many places and kinds:** a `.status` span beside each form, `refused`/`done` colours, the browser's `confirm()` for Delete and Replace, `prompt()` for Rename; results of the inbox dialog in a list.
8. **Words:** "Search index", "Search indexes", "Index", "Update", "Reindex" for related things; "Add description" creates `README.md` without saying so; "Upload from phone" and "upload link" for one feature.

**Usability**
9. **Icon-only buttons (step 88) hide meaning on touch screens:** a phone has no hover, so `title` never shows; a new user must guess or try. Text where there is room (the request) fixes the computer; on the phone at least the main action of each bar needs its word.
10. **The folder page's main actions are at its end:** below a long description and many previews they are out of sight.
11. **Rename with `prompt()`:** a small browser box, no checking while typing, on the phone awkward; it also moves when a path is typed (powerful, but nobody will find it). Delete's `confirm()` looks like a browser warning, not part of Mizoine.
12. **No "busy" state:** a click on New folder or Move sends a request, nothing changes until the answer; a second click sends it again ("exists").
13. **After a change the page reloads** at the top: the user loses the place and does not see what changed.
14. **The Tags page is not linked from anywhere** (only reachable by URL); Search index only from the search and tags pages; a repository's technical pages have no common place.
15. **Lists without signs of kind:** folders, notes, pictures and PDFs look alike apart from the details text; the icon font is there now.
16. **"…" to read on** is a tiny target; a preview card cannot be opened as a whole.
17. **No visible keyboard focus** defined (`:focus-visible`): the browser's default is lost on the styled buttons in some browsers; the "⋯" summary has none.
18. **Empty states say nothing to do:** "Empty folder." without "upload or create here"; the start page leads with "Search indexes", a technical link.
19. **The upload link page** (a person with a phone, often not the user) shows no logo and a plain file field; it is the one page where a big clear button matters most.
20. **"Upload from phone" on the phone** offers a QR code to scan with the same phone: useless there; the plain Upload already opens the camera.

**Good and to keep:** works without JavaScript for reading; one frame on every page; breadcrumbs as the place; every view its own URL; light and dark by the system; readable Markdown; few colours; no external resources.

### The improved plan (replaces the first plan's steps 90–95)
Building blocks first (they help every later step), then each page; the layout by the room there is, by CSS alone (no JavaScript for the layout, nothing new in the API). Widths (D118): *narrow* below 40em (phones), *medium* from 40em, *wide* from 64em.

### 90. Building blocks  ☑
- In `mizoine.css`, named once and used everywhere: a spacing and type scale (CSS variables); **buttons** in three kinds: default, primary (the main action of a bar, filled with the accent), danger (Delete, in `--refused`); **toolbar** (a row of buttons that wraps); **card** (a preview); **badge** (a count, a state); **notice** (one message area per page, `role="status"`, success / refused); a visible **focus ring** (`:focus-visible`, also on the "⋯" summary); a **busy** state (D131).
- A **gallery page** `/ui/gallery.html` (static, in the jar like the editor page, no data): every building block once, for the live checks at three widths and in both colour schemes (D123).
- Tests: the gallery is served and uses only the building blocks' classes; `IconButtonsTest` as before.
- *Done 2026-12-02:* `mizoine.css` names spaces (`--space-1…4`), type sizes, radius and control height once; buttons
  `.primary`, `.danger` (and a link that is a page's action looks the same, `a.button`), `.toolbar`, `.card`,
  `.badge`, `.notice` (`:empty` hidden), `.label`, `:focus-visible` (summary too), `.busy` (a turning icon, still
  with `prefers-reduced-motion`). `/ui/gallery.html` (static, CSP 'self'). `GalleryPageTest`: served without login,
  each block present, every class it uses defined in the stylesheet, focus and scale variables there.

### 91. Buttons: icon and text by room  ☑
- Every button holds icon and name: `<i class="fa-solid …" aria-hidden="true"></i><span class="label">Save</span>`; `title` stays; `aria-label` goes (the label is the name).
- **Which shows the text** (D117, D118): a toolbar shows the labels when the toolbar itself has room (container query on `.toolbar`, so a bar in a table cell or card decides by its own width); in a narrow bar only the **primary** action keeps its word, the others hide it visually (still read by screen readers).
- Always icon only (D119): actions inside a line of a list (Edit, "⋯", the tag's ×). Inside the "⋯" menu always with text (Rename, Delete).
- Short labels: Commit, Update, Reindex, From inbox, Add description; the longer meaning in `title`.
- Busy (D131): `page.js` disables a button while its request runs and shows `fa-spinner` in place of its icon; a second click does nothing.
- Tests: `IconButtonsTest`'s rule: one icon and one label (or `aria-label` for the icon-only ones), `title` present; the icon names still checked; the busy state's logic in `folder.js` (a pure helper), tested in Node.
- *Done 2026-12-02:* the container query hides the labels of all but `.primary` below 36em of the bar's own width
  (visually hidden: still read). `header.frame` is such a container too (step 94). A bar in a table cell is no
  container (it would have no width of its own and collapse): it keeps its words. The frame's search button is the
  one icon-only button of the server pages (the field beside it names it); `IconButtonsTest` allows only it.
  `whileBusy(button, work)` in `folder.js` (Node: busy while running, a second click does nothing, usable again after
  a failure); `page.js` wraps every request button and form in it. The editor's Save keeps its own state (disabled
  without changes). Copy link changes its label, not an `aria-label`.

### 92. One page toolbar under the heading  ☑
- Every page has its actions in one toolbar right under its heading (D120), primary action first:
  - folder: New file (primary), Upload, New folder, From inbox, Tags, Add description, Upload from phone (only with a fine pointer and medium width, D130); each action with a field opens its small form under the bar, one at a time; Upload opens the file picker at once;
  - Markdown page: Edit (primary), Raw (Folder goes: the breadcrumbs lead there);
  - editor: Save (primary), Reload; Git: Pull, Push, and Commit (primary) in its form; search index: Update, Reindex per row as a small toolbar.
- **The tags at one place:** the folder's tags under the heading, each a link to its search (as on the Markdown page); where the user may write, each with its × and an "add" field there (no second list at the end).
- Tests: per page, the toolbar directly after the heading with its buttons in order; the forms present and hidden; tags as links on the folder page.
- *Done 2026-12-02:* `PageToolbarTest` (folder, Markdown page, editor, Git, search index). Folder page: heading,
  tags (`p.tags` with `data-search`; hidden while empty), the bar (hidden until the script shows it), then the forms
  (`#new-file`, `#upload`, `#new-folder`, `#from-inbox`, `#tags`, `#phone-upload`; their submit buttons "Create",
  "Add", "Move here", primary), one `p.notice` for the page (it replaces the `.status` beside each form), the
  content. `opened(current, clicked)` and `tagSearchUrl(search, tag)` in `folder.js` (Node). Upload's field is not
  shown: the bar's Upload clicks it. A subfolder's tags in its card stay labels (the card opens as a whole, step 95).
  D130 by CSS: hidden with `(pointer: coarse)`, `(hover: none)` or below 40em. The search index has no page bar (no
  action for the page as a whole), only one per row.

### 93. Dialogs instead of the browser's boxes  ☑
- Rename, Move, Delete and Replace (upload) in an HTML `<dialog>` (D126, built into browsers, no library): the item's name, a field checked while typing (the rules of `folder.js`), the result in the dialog; Delete in danger style naming what goes ("Delete plan.md?"); focus back where it was.
- **Rename and Move apart:** Rename takes a name only; **Move** (rarer) its own item in "⋯" with a path field that shows the resolved place while typing (step 36d's rules).
- After a change the page reloads **at the changed item** (its id as `#fragment`), briefly highlighted (point 13).
- Tests: Node tests for the checking and the messages (as now, `folder.js`); the markup of the dialog in the page; the rest in the live check.
- *Done 2026-12-02:* one `<dialog id="ask">` in the folder page, filled for each question (`ask` and `fill` in
  `page.js`). `renameCheck` (a name only) and `moveCheck` (a path, "Moves to notes/archive/plan.md" or "Stays here,
  renamed to …") give `{error}`, `{unchanged}` (OK disabled, nothing said) or `{destination, hint}`; `dialogState`
  turns that into text, refusal and readiness; `itemHere` names the item to reopen at. `uploadOne` awaits its
  `replace` answer (a dialog's promise). The page reloads with the item's name as fragment and marks it (`.changed`,
  3 s). Removed: `renameBy` (the `prompt()` flow) and `moveTarget`'s branch for a cancelled prompt (dead).
  Untested in Java or Node: the DOM wiring of `page.js` (focus back, Esc), for the live check (step 98).
- *Fixed 2026-12-24 (found in a review of the folder page's script, checked in Chrome):*
  - **A refusal never stayed in the dialog:** after the action the dialog showed the field's check again, over the
    server's answer. Now `dialogState(said, refusal)` decides both; the refusal stays until the next typing.
  - **An address with a `#…` that cannot be decoded** (`#100%`) stopped the script before the toolbar was shown:
    `itemAsked` takes it as no item.
  - To check live: delete a folder that is not empty.

### 94. The frame by width and the repository menu  ☑
- Wide and medium: one line: logo and name, breadcrumbs, search field (growing), Inbox (n), Git (n), the repository menu, the user and Log out with text.
- Narrow (D122): two lines: logo and breadcrumbs; then search across, Inbox, Git, menu, Log out as icons with badges; the user's name in Log out's `title`.
- **The repository menu** (D125): one "⋯"-like menu on a repository's pages with its pages: Search, Tags, Git, Search index (point 14).
- Copy link: on phones **Share** (`navigator.share`, the phone's share sheet), else Copy.
- Long breadcrumbs: middle steps shortened with "…" on narrow widths, the last one whole.
- Tests: the frame's markup (parts in order, the menu's links only to pages the user may see, the user in the title).
- *Done 2026-12-02:* `Frame.pages` (Search, Tags, Git only with Git access, Search index) as `<details class="menu">`
  "Pages"; Inbox and Git as icon, label and `.badge` with the number, their `title` in words ("Git: 2 changes",
  "Inbox: 1 item to sort"); Log out with label, `title="Log out <user>"`. The breadcrumbs are links only, the "/"
  from the stylesheet; below 40em the steps between the first and the last two hide behind "/ …", the user's name
  hides, labels too. `frame.js`: Share (`navigator.share`) with a coarse pointer, else Copy link. `FrameTest`,
  `InboxTest`, `inbox-flow.mjs` (prints the inbox link's title) follow the markup.

### 95. Lists and previews  ☑
- A **kind icon** before each entry (D129): folder, Markdown, text, picture, PDF, other (`fa-folder`, `fa-file-lines`, `fa-file-code`, `fa-file-image`, `fa-file-pdf`, `fa-file`).
- Narrow: one column, a file's details on a second line, "⋯" at the end of the first; long names wrap. Medium: details on the same line, right-aligned. Wide (D121): previews as **cards** side by side (each at least 18em, as many as fit), the description one column of reading width, the page up to about 80em.
- A whole preview card opens its note or folder; "…" becomes "Read on" (point 16).
- The inbox dialog: "Select all".
- Tests: the markup (kind classes and icons, cards, details in their own element).
- *Done 2026-12-02:* `Link.icon()` by kind (a Markdown note apart from other text: `MarkdownPage.isMarkdown(name)`,
  now the one place, `FolderPage`'s copy removed); subfolder links have the kind `folder`. Notes and subfolders are
  `li.card`; the name's link covers the card (`::after`), its other links stay on top. The files: one flex line
  each, the details to the right, below 40em on a second line. From 64em: the page up to 80em, cards in a grid
  (`minmax(18em, 1fr)`), description and Markdown pages one column of 45em. "Read on" instead of "…". "Select all"
  in the inbox form (`InboxTest`; its wiring for the live check).

### 96. Words, headings, dates and states  ☑
- **Headings** (D127): the current thing's name: a folder's own name (its README's title shows in the description), the repository's name at its root, "Search", "Tags", "Git", "Search index" on technical pages, "Not found" (not "404") on the error page; the path only in the breadcrumbs.
- **Dates** (D128): one form "2026-11-30 14:05" in the reader's time zone everywhere, as `<time datetime="…">` (the server writes the exact instant; a small script turns it into local time; without script the UTC form stays readable).
- **States in words:** "Not indexed yet", "Being rebuilt", "Up to date", "Out of date" with a badge colour, instead of the codes (point 6).
- **Empty states with the next step:** "Nothing here yet: upload files or create a note." with those actions; start page without "Search indexes" in front.
- **One word per thing**, kept in the glossary: upload link (and "Upload from phone" as its button), search index, description (README.md), inbox.
- Tests: headings per page; no internal code shown (`not-indexed`, `reindexing`) on the pages; `<time datetime>` on dated entries; the empty folder's actions.
- *Done 2026-12-02:* `WordsAndDatesTest`, `IndexStateWordsTest`, `dates.test.mjs`. Headings: the folder's name (the
  repository's at its root), "Search", "Tags", "Git", "Search index" / "Search indexes"; the error page "Not found",
  "Refused", "Server error", "Not possible" (`ErrorPagesTest`: MockMvc renders no error pages). Dates:
  `fragments/time.html` with `pages.Times.utc` ("2026-11-30 13:05 UTC"), `ui/times.js` (in the head of every server
  page) with `dates.js` `localTime`; the inbox dialog's `describe` uses it too. `Link` holds size and instant
  apart. States: `IndexStatus.words()`, `IndexReport.stateWords()` ("Out of date" when the newest file is later than
  the last change) and `stateKind()` for the badge; the JSON keeps the codes (`docs/openapi.yaml` unchanged).
  Empty folder: "Nothing here yet: upload files or create a note." — the actions are the bar right above it, not
  repeated (a change from the plan's "with those actions"). The text for a read-only empty folder ("Nothing here
  yet.") is untested: only folders above a grant are read-only, and they always show the way down.

### 97. Start page, upload link page and the rest  ☑
- **Start page:** a search field first; the repositories as cards: name, its description's title, Inbox (n), Git (n) where the user may see them.
- **Upload link page:** the logo (no link into Mizoine), one large primary button "Choose files" (the file field styled behind it), each file's progress; the same at every width (one action only).
- **Editor:** the text area fills the screen's height on the phone; the toolbar stays at the top while scrolling (sticky).
- **Touch** (D124): buttons and list rows at least 44 px high with a coarse pointer.
- Tests: the start page's search field and cards; the upload page's button and logo; the rest in the live check.
- *Done 2026-12-02:* `StartPageCardsTest`, `UploadLinkPageTest`. `pages.RepositoryBadges` (the Git and Inbox links,
  taken out of `FrameInterceptor`) serves the frame and the cards; `RepositoryFiles.title` / `FolderPage.title` (the
  root README's heading, only where the user may read it). The JSON of `/` is unchanged. "Search indexes" moved to
  the end of the start page. Upload link page: the logo (`alt="Mizoine"`, no link), the file field invisible over a
  large primary label "Choose files" (a tap anywhere opens the picker). Editor: sticky bar, text area
  `100dvh − 12em`. Touch (D124): 44 px with `pointer: coarse`. The CSS-only parts are for the live check.

- *Tools 2026-12-02 (steps 90–97):* crapper: every method under 10 (`page.js` `ask` was 12: split into `ask` and
  `fill`, its decision moved to `folder.js` `dialogState`, tested). dryer: only the four known pairs (`Tag`/`Tags`,
  `GitController`). mutator: JavaScript 98 of 99 killed, the survivor the known equivalent `checkMove` `??` → `||`;
  `moveCheck` for a folder deeper down and `IndexReport`'s "no change known" were added as tests to kill theirs.
  Java: no survivor in the changed lines; the survivors listed lie in older code of the same files
  (`RepositoryFiles`, `RepositoryController.size`, `MarkdownPage.isWanted`, `FrameInterceptor.postHandle`/`user`,
  `StartPageController.summary`), outside these test groups' reach, as before.
- *Review 2026-12-02 (consistency after steps 90–97):*
  - Every page message is now a **notice** (`<p class="notice …" role="status">`). Before, Git, search, the search
    index, tags, upload, start and error pages each had their own `<p class="refused">` / `done` / `status`. Git
    gives `notice done` or `notice refused`. The search index gives a plain `notice`, because its outcome is only
    "started" or a refusal. The other pages give `notice refused`. Tests first: `GitActionsPageTest`,
    `SearchIndexPageTest`, `SearchPageTest`, `ErrorPagesTest` (and the existing ones on tags, upload and start).
  - `mizoine.css`: the loose `.refused`, `.done` and `.status` rules are gone (`.status` was unused). Their colours
    now belong to the blocks: `.badge.done/.refused`, `.notice.done/.refused` and the dialog's `.hint.refused`.
  - `folder/page.js`: `button` and `iconButton` share one `titledButton`.
  - Left as it is: the editor's `#status` line and the upload page's list of lines. They report on each file and
    are not page messages. Button labels were checked across pages: verbs, one name per action.
  - README, Development: how the pages are built (templates and frame, building blocks in `mizoine.css`, the
    gallery, widths, tested decision modules versus `page.js`).
  - Tools: crapper `page.js` all 1–8. dryer: only the four known pairs. mutator: no Java or tested JavaScript
    module changed, so there was nothing new to mutate. `mvn clean verify` green, with 1263 Java and 166 JavaScript
    tests.

### 98. Live check  ☐
- The gallery and the pages at 360 px, 768 px and 1280 px, light and dark; and on the phone itself: the start page, a folder with description, notes, subfolders and files, its toolbar and forms, the dialogs, the inbox dialog, the editor, Git, search, the upload link page. Keyboard only once through a folder page (focus visible, dialogs closable with Esc).
- *Checked 2026-12-02 by the user:*
  - The toolbar buttons show and hide their labels by the room they have: ok.
  - The gallery's cards go 4 → 3 → 1 columns as the window narrows: works. Two questions came up:
    - **Why is there no 2-column step?** The cards become a grid only from 64em (D121). At that width the page
      already has room for three 18em cards, and below it the previews are one list. So two columns never show.
    - **Why do the cards get wider as the window narrows?** The grid fills each row with as many 18em columns as fit
      (`auto-fill`), whether or not there are cards for them. With 3 cards, at 4 columns the fourth column stays
      empty and each card is a quarter of the row. At 3 columns each card is a third of the row, so wider. The user
      found this acceptable.
  - **Changed on the user's request (D121 amended):** the card grid starts at 40em (medium) instead of 64em, so the
    previews go 1 → 2 → 3 → 4 columns as the window widens. The 80em page and the 45em reading column stay at 64em.
    The gallery now lists five cards as a folder page does, to check the columns there (`GalleryPageTest`). The
    widths themselves are for the live check (D123).
  - Still open: the other pages, both colour schemes, the phone, and the keyboard.
- *Checked 2026-12-03 by the user on the phone, the Git page:* three problems, fixed the same day (`PageToolbarTest.gitFitsThePhone`):
  - **The message field was too wide and did not follow the screen:** it had a fixed width of 60 characters
    (`cols`). Now it takes the width there is, up to 40em, styled as the other fields.
  - **Pull and Push showed no words although there was room:** every toolbar below 36em keeps only the primary
    action's word (D117). A bar of two or three actions has room for them on any phone: such a bar
    (`toolbar few`) is not a size container, so its buttons keep their words, as a bar in a table cell does.
  - **The file lists had bullets and misplaced boxes:** they were plain lists. Now `ul.changes`, like the inbox
    list: one file per line with a line between, the box first, the kind muted in a column of its own, the whole line
    a tap target (44 px with a finger), long names wrapped. The gallery shows both.
  - Still to check on the phone: these three again.
- *Reported 2026-12-03 by the user (their issues list): the frame does not span the page
  width.* The frame's band (background and bottom line) ended with the page, at 60em (80em from 64em), centred in a
  wider window. Now it reaches both edges of the window; its content stays in line with the page. Drawn as a border
  image with an outset of 100vw, which takes no room: the page never scrolls sideways. Where border images fail, the
  plain bottom border stays (`GalleryPageTest.theFramesBandSpansTheWholeWindow`). Still to check live: a wide window,
  both colour schemes, the phone.

## Decisions

### UI review and responsive layout (steps 90–98) — decided 2026-12-02
- **D117 — button text on narrow widths:** **Decided 2026-12-02 as proposed:** the primary action of each toolbar keeps its word at every width; the others show only the icon there, their text visually hidden (still read by screen readers) and in `title`. Alternatives: all icons only on narrow widths (the first proposal; on a phone nobody sees a tooltip); text everywhere (bars wrap to several lines on the phone).
- **D118 — what decides the layout:** **Decided 2026-12-02 as proposed:** the window's width for the page (media queries, 40em and 64em) and each toolbar's own width for its labels (container queries, supported by every current browser), so a bar in a narrow place shows icons even on a wide screen. Alternative: the window's width only (the first proposal; simpler, but a bar in a table cell would overflow).
- **D119 — always icon only:** **Decided 2026-12-02 as proposed:** the actions inside a line of a list (Edit, "⋯", the tag's ×); inside the "⋯" menu always with text. Alternative: every button follows D117.
- **D120 — where actions are:** **Decided 2026-12-02 as proposed:** one toolbar under the heading on every page, primary action first; the folder page's forms open under it on demand, one at a time. Alternative: only the folder page changes, the other pages keep their links.
- **D121 — wide screens:** **Decided 2026-12-02 as proposed:** previews as cards side by side (at least 18em each), the description one reading column, the page up to about 80em. Alternative: one column at every width. *Amended 2026-12-02 (step 98, the user):* the cards side by side already from 40em (medium width), so there is a two-column step; the rest stays at 64em.
- **D122 — the frame on the phone:** **Decided 2026-12-02 as proposed:** two lines, search across; Inbox, Git, the repository menu and Log out as icons with badges; the user's name in Log out's tooltip. Alternative: everything in one menu (fewer icons, one more tap).
- **D123 — testing the layout:** **Decided 2026-12-02 as proposed:** the markup in Java tests as now; the logic of the scripts in Node; a static gallery page of the building blocks; what shows at which width in the live check (step 98). Alternative: a headless browser in the build comparing screenshots per width (needs npm packages, which this project does not use for tests, AGENTS.md).
- **D124 — touch targets:** **Decided 2026-12-02 as proposed:** at least 44 px high with a coarse pointer (`pointer: coarse`), as Apple and Google advise; 2.2em with a mouse. Alternative: one size for both.
- **D125 — the repository's pages:** **Decided 2026-12-02 as proposed:** one menu in the frame on a repository's pages: Search, Tags, Git, Search index (only those the user may use). Alternatives: links on the repository's root page only; each page linking the others (as now, partly). *Changed by f23 D1, D2:* the menu also holds Copy link and Log out, with Search index second.
- **D126 — dialogs:** **Decided 2026-12-02 as proposed:** the browser's built-in `<dialog>` element for Rename, Move, Delete and Replace, styled as the pages, with checking while typing. Alternative: keep `prompt()` and `confirm()` (no work; unchecked input, a foreign look, awkward on the phone).
- **D127 — the folder page's heading:** **Decided 2026-12-02 as proposed:** the folder's own name (the repository's name at its root); the path only in the breadcrumbs. Alternatives: the README's title when there is one (then the folder's name is missing on the page); the path (as now, twice on the page).
- **D128 — dates:** **Decided 2026-12-02 as proposed:** one form "YYYY-MM-DD HH:MM" in the reader's time zone everywhere, as `<time datetime>` turned local by a small script (UTC readable without it). Alternatives: the server's time zone (as now in lists; wrong for a reader elsewhere); relative ("2 hours ago": friendly, but changes while the page is open and is harder to compare).
- **D129 — kind icons in lists:** **Decided 2026-12-02 as proposed:** yes, one per kind (folder, Markdown, text, picture, PDF, other). Alternative: none (as now).
- **D130 — "Upload from phone" on the phone:** **Decided 2026-12-02 as proposed:** offered only with a fine pointer (mouse) and medium width; on a phone the plain Upload opens the camera. Alternative: everywhere (as now).
- **D131 — busy state:** **Decided 2026-12-02 as proposed:** a button is disabled and shows a spinner while its request runs. Alternative: none (as now; double clicks send twice).
