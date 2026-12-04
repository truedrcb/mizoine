# f19 — Paste pictures and files into the editor (planned 2026-12-04)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f19 step N", "f19 D…".*

*Requested 2026-12-04* by the user: pasting a picture or other binary content into the editor.

**What a user sees (the goal):**
- In the editor of a Markdown file, a screenshot or a copied picture pasted (Ctrl+V) is uploaded beside the file,
  and `![name](name)` is put at the cursor; the page then shows the picture.
- A file copied in the file manager and pasted (a PDF, a zip) is uploaded the same way, with a link `[name](name)`.
- While it uploads the editor says so; if it fails (too large, no write access), nothing is inserted and the reason
  is said.

**Scope now:** the editor of `.md` files, the upload Mizoine has (f07). **Not now:** dropping files onto the
editor, resizing or converting pictures, pasting into other text files.

### 1. What a pasted file becomes (pure)  ☐
- Pure JS (`node --test`): the files of a paste (clipboard items of kind `file`); a name for each (D2); a free name
  when it is taken (D3); the Markdown inserted (a picture or a link, the address encoded as every link).

### 2. Upload and insert  ☐
- `editor/page.js`: on a paste with files, prevent the default, upload each with f07's `PUT` (`If-None-Match: *`,
  the size limit), then insert the links at the cursor in one undo step. A paste with text and no file stays a text
  paste (and f18's switch).
- The editor's own text stays unsaved: the upload is saved at once, the link only with Save (D4).
- Tests: JS for steps 1–2 with a fake `fetch`; page test: nothing new on the page (no field), or the hint if D5
  shows one.

### 3. Live check  ☐
- A screenshot (Windows Snipping Tool, macOS), a picture copied from a browser, a PDF copied in the file manager;
  on the phone (pasting a picture from the gallery where the keyboard offers it).

## Decisions

- **D1 — where the file goes:** **Decided 2026-12-04 as proposed:** beside the Markdown file, in its folder (the folder page shows it with
  its preview, f14; a link is just its name). Alternative: a folder per document (`notes.files/`) or one
  `attachments/` folder, which keeps the folder tidy but hides the files from its page.
- **D2 — the name:** **Changed by the user 2026-12-04:** "use the same name convention like for email import"
  (f15 D149): `YYYY-MM-DD HHMM <name>`, the date and time of the paste (the browser's local time), then the file's
  own name when the clipboard has one (a copied file), else `pasted` with the type's extension (a screenshot:
  `2026-12-04 1530 pasted.png`); made plain by the same rules as an imported mail's name (separators, `%`,
  control and Windows-forbidden characters become spaces; at most 80 characters, the extension kept). Was
  proposed: the file's own name, else `pasted YYYY-MM-DD HHMMSS.png`. Alternative: ask for a name each time.
- **D3 — a name that is taken:** **Decided 2026-12-04 as proposed:** never replaced, never asked: the next free ` (2)`, ` (3)` (as f17 D7),
  so a paste never overwrites. Alternative: ask "Replace?" as Upload does.
- **D4 — unsaved text:** **Decided 2026-12-04 as proposed:** the file is uploaded at once, the link becomes part of the text, saved with
  Save as all edits. If the user leaves without saving, the uploaded file stays (it is visible in the folder).
  Alternative: upload only on Save (keeps no orphan files, but the preview cannot show the picture before).
- **D5 — a hint:** **Decided 2026-12-04 as proposed:** none in the toolbar; the README and the editor's message after the first paste say
  it. Alternative: a "Paste a picture" button for the phone, where Ctrl+V is missing (opens the file picker, as
  Upload).
