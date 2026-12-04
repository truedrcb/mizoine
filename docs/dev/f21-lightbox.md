# f21 — A page shown large from its preview (planned and implemented 2026-12-04)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f21 step N", "f21 D…".*

*Requested 2026-12-04* by the user: "in the preview thumbnails make the lightbox feature for the selected (clicked)
document page: show bigger version of the preview (sized about the web page size)".

**What a user sees (the goal):**
- On a folder page, a click on a page's thumbnail (a picture, a page of a PDF, a page of a picture document, f14)
  shows that page **large, over the page**: as large as the window allows, the ratio kept, on a dark background.
- It appears at once (the thumbnail, enlarged) and becomes sharp when the large image has arrived.
- **← / →** (keys, buttons, a swipe on the phone) go to the previous and next page of the same document; the
  position is said ("Page 3 of 12").
- **Esc**, **✕** or a click beside the page close it; the folder page is where it was.
- **Open the file** in it opens the file as the thumbnail did before (a PDF at its page). Ctrl+click or the middle
  button on a thumbnail still opens the file in a new tab, as a link; without JavaScript a thumbnail stays the link.

**Scope now:** the previews of f14 on folder pages (pictures, PDFs, picture documents). **Not now:** zoom and pan
inside the lightbox, a slideshow, going on from one document to the next, pictures inside Markdown pages.

### 1. A large image of a page (pure)  ☑
- f14's thumbnail maker with the size as a parameter: the long side at most D2's size, never enlarged; the phone
  photo upright (f14 D136) and the limits against bombs (f14 D138) as for a thumbnail. A PDF page drawn at that
  size.
- Tests: a large picture, a small one (stays small), a landscape and a portrait page, a turned phone photo.
- *Done 2026-12-04:* `ThumbnailMaker` gained `largeSide` (1600) and makes `PageImages` (thumbnail and large) for
  each page. A picture is read once (limits of D138 as before) and scaled twice, upright (D136), never enlarged; the
  large one at JPEG quality 0.85. A PDF page is drawn once, at the larger of the two scales, and both images are
  resized from that drawing (in halving steps, on white, so transparency never turns black). Tests in
  `PictureThumbnailTest` (large photo to its long side, a small picture stays small, a panorama, a phone photo upright)
  and `DocumentThumbnailTest` (portrait and landscape pages drawn large; a very narrow page at least 1 px wide).

### 2. Made with the thumbnails, and the address  ☑
- The thumbnail job (f14: **Update previews**, and after Mizoine's own uploads, D141) makes each page's large image
  together with its thumbnail (D4), from one drawing of the page: a PDF page is drawn once, at the large size, and
  the thumbnail scaled from it. Kept in the cache beside the thumbnail (`.1.large.jpg`, f14 D137); the file's
  description (`.pages.json`) says that it has them. The time limit of a page (f14 D138) covers both.
- Thumbnails made before f21 have no large images: such a file counts as out of date, so the folder page offers
  **Update previews**, which makes them.
- `GET /{repository}/.thumbnail/{page}/{*path}?size=large` (D3) serves it from the cache and never makes it: 404
  when it is missing. Access as for the file (404 alike); `Cache-Control` and ETag as the thumbnails; cleanup (f14
  step 106) takes them too.
- OpenAPI as everywhere; tests: the job makes both; an older description without them is out of date; served;
  404 when missing, without read access, or for a page beyond the document's pages; cleanup removes both.
- *Done 2026-12-04:* `ThumbnailCache.store` writes `.N.jpg` and `.N.large.jpg` and marks the description
  (`"large": true`); a description without the mark counts as out of date (`pages()`), so **Update previews** remakes
  it; a failure stays a failure. `ThumbnailCache.Size` names the two files; remaking and cleanup remove both
  (`\.\d+(\.large)?\.jpg`). `ThumbnailsController`: `?size=large` serves the large file with the thumbnail's access,
  ETag and caching; any other size is 400; nothing is made by the request (404). The JSON of a file's pages and the
  folder page carry each page's `large` address. Tests in `ThumbnailCacheTest` and `ThumbnailsApiTest` (served
  1600×800 from a 4000×2000 picture; 404 before it is made, beyond the pages, and for a guest; 400 for another size).

### 3. The lightbox  ☑
- Pure JS (`node --test`): from the document's thumbnails, the list of pages (large address, file address, number);
  the next and previous page (stopping at the ends); the words; which keys do what; a swipe from the touch points.
- `ui/folder/page.js`: a `<dialog>` (modal: focus stays inside, Esc closes, the page behind cannot be scrolled);
  the thumbnail shown at once, the large image when loaded; when it is missing (not made yet) or fails to load,
  the lightbox says so ("No large view yet: Update previews makes it.") and keeps the thumbnail.
- The thumbnails stay links to the file (`href`); only a plain click opens the lightbox.
- Tests: JS for the pure part; page test (the dialog's markup, the thumbnails still links); the gallery shows the
  lightbox open.
- *Done 2026-12-04:* the decisions in `ui/folder/folder.js` (`opensLightbox`, `lightboxPages`, `steppedPage`,
  `pageSaid`, `lightboxKey`, `swiped`, `NO_LARGE_VIEW`), tested in `src/test/js/lightbox.test.mjs`. The page wiring
  is a module of its own, `ui/folder/lightbox.js`, not `page.js`: page.js is loaded only where the user may write,
  and the lightbox is for every reader. `folder.html` gives each thumbnail `data-large` and, when there are previews,
  the `<dialog id="lightbox">` with **Previous**, **Next**, **Close** (icon and label, as every button), a status
  line and **Open the file**. Styles in `mizoine.css` (the whole window, dark; the page behind does not scroll); the
  gallery shows it. Tests: `FolderPreviewsPageTest` (the `data-large` addresses, the dialog and script only where there
  are previews, the thumbnails still links), `GalleryPageTest`.
  - **Not tested automatically:** `lightbox.js` itself (the DOM events, `showModal`, the preload of the large image,
    the touch events): it holds no decision and needs a browser; the live check (step 4) covers it.
- *Review with the tools (2026-12-04), steps 1–3:* crapper: all below 10 (highest `ThumbnailMaker.drawn` 6.4);
  dryer: no candidates. mutator: `ThumbnailCache` 34 killed of 34; `ThumbnailMaker` 33 of 35; `Thumbnails` and
  `ThumbnailsController`, with every thumbnail test class, all killed but one, which the new test
  `ThumbnailsAfterUploadTest.onlyAWrittenPictureOrPdfThatIsThereStartsAJob` kills (f14 code: a text file written
  would have started a job that fails); `folder.js` 141 of 145, after a new case (a diagonal move is no swipe).
  - Left, equivalent: `ThumbnailMaker.resized` `>=` → `>` (halving exactly to the size, then drawing at the same
    size, gives the same pixels); `lightboxKey` and f16's `checked` `??` → `||` (the values are never falsy);
    `swiped`'s last comparison (`across` is beyond ±50 there). The annotations' text constants count as uncovered.

### 4. Live check  ☐
- A photo, a scanned letter (a picture document), a PDF of many pages; on the computer and on the phone (swipe,
  the size on a small screen and turned sideways).
- *Fixed in use 2026-12-04 (the user's live check):* "buttons under the big picture are in a column over each
  other". Cause: a toolbar is a size container (`container-type: inline-size`, f13 D118, so its labels follow its own
  width), and a size container has no width from its content; centred in the lightbox's column
  (`align-items: center`) it got none, so each button wrapped onto a line of its own. The gallery did not show it:
  there the lightbox is not a full-window dialog. Now the bar takes the column's whole width (`align-self: stretch`),
  its buttons centred in it; its labels still follow its width. Test:
  `GalleryPageTest.theLightboxBarTakesTheWholeWidth` (the rule itself; the look is for the live check, f13 D123).
  Still to check: the bar in a row, then the rest of this step.

## Decisions

- **D1 — what is shown large:** **Decided 2026-12-04 as proposed** (the user: "other D* - yes"): a large image made on the server for pictures and PDF pages alike
  (D2): one way for every kind; a 50-megapixel photo is not sent to the phone, and a PDF page needs drawing anyway.
  Alternative: the picture file itself for pictures (no new image, but slow and heavy for large photos on the
  phone; only PDF pages made on the server).
- **D2 — the size:** **Decided 2026-12-04 as proposed:** the long side at most 1600 px, JPEG quality 0.85 (sharp on a full-HD window, about
  200–400 KB). Alternatives: 2400 px (sharp on high-density screens, about twice the size); the window's size sent
  by the browser (exact, but a cache entry per window size).
- **D3 — the address:** **Decided 2026-12-04 as proposed:** the thumbnail's address with `?size=large`: the same access, page numbering and
  any file name (f14 D139). Alternative: an address of its own, `.page/{page}/{*path}`.
- **D4 — when it is made:** **Changed by the user 2026-12-04:** "render together with preview generation": made
  by the thumbnail job with each thumbnail (step 2), so the lightbox opens at once; the address only serves them.
  Was proposed: at the first request, in the request (one page, the time limit of f14 D138),
  at most one at a time for the whole server besides the thumbnail jobs (f14 D133), a second request waiting; the
  lightbox shows the enlarged thumbnail meanwhile. The cost of the choice: large images of pages nobody looks at
  (the job takes longer, the cache about twice as much disk or more).
- **D5 — the lightbox:** **Decided 2026-12-04 as proposed:** our own small `<dialog>`, no library: the pages of one document, ← / →,
  swipe, Esc, **Open the file**. Alternative: a vendor library such as PhotoSwipe (zoom and pan included, one more
  library to keep up to date, its own styles under the strict CSP).
