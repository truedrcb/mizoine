# f21 — A page shown large from its preview (planned 2026-12-04)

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

### 1. A large image of a page (pure)  ☐
- f14's thumbnail maker with the size as a parameter: the long side at most D2's size, never enlarged; the phone
  photo upright (f14 D136) and the limits against bombs (f14 D138) as for a thumbnail. A PDF page drawn at that
  size.
- Tests: a large picture, a small one (stays small), a landscape and a portrait page, a turned phone photo.

### 2. Made with the thumbnails, and the address  ☐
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

### 3. The lightbox  ☐
- Pure JS (`node --test`): from the document's thumbnails, the list of pages (large address, file address, number);
  the next and previous page (stopping at the ends); the words; which keys do what; a swipe from the touch points.
- `ui/folder/page.js`: a `<dialog>` (modal: focus stays inside, Esc closes, the page behind cannot be scrolled);
  the thumbnail shown at once, the large image when loaded; when it is missing (not made yet) or fails to load,
  the lightbox says so ("No large view yet: Update previews makes it.") and keeps the thumbnail.
- The thumbnails stay links to the file (`href`); only a plain click opens the lightbox.
- Tests: JS for the pure part; page test (the dialog's markup, the thumbnails still links); the gallery shows the
  lightbox open.

### 4. Live check  ☐
- A photo, a scanned letter (a picture document), a PDF of many pages; on the computer and on the phone (swipe,
  the size on a small screen and turned sideways).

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
