# f27 — Mermaid diagrams in Markdown pages (planned 2026-12-23)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f27 step N", "f27 D…".*

*Requested 2026-12-23* by the user (from their ideas list): Markdown pages should draw [Mermaid](https://mermaid.js.org/)
diagrams: a fenced block ` ```mermaid ` becomes a diagram (flowchart, sequence, Gantt …), not code.

**Why:** the diagram stays plain text in the file, readable and diffable in Git; GitHub and Forgejo draw the same
blocks, so a file looks the same there and in Mizoine.

**What stands in the way (read in the code):**
- Markdown is rendered on the server (commonmark-java, `repositories/MarkdownRenderer`); Mermaid is a JavaScript
  library that draws in the browser.
- The pages' Content-Security-Policy is `default-src 'self'` (`SecurityConfig.CONTENT_SECURITY_POLICY`): no scripts or
  styles from elsewhere, and no inline styles. Mermaid writes a `<style>` element and `style` attributes into the SVG it
  makes, which the browser would block on the page: the diagram would come out without its look.
- Mermaid is large (the bundled build is about 3 MB).

**What a user sees (the goal):** a ` ```mermaid ` block on a Markdown page, and in a folder's description (its
README), is drawn as a diagram in the page's colour scheme. Without JavaScript, or when the diagram has an error, the
code stays visible with a short note.

**Scope now:** Markdown pages and folder descriptions. **Not now:** diagrams in the editor's preview (there is none
yet), drawing on the server, other diagram languages.

### 1. Mermaid blocks marked by the server  ☐
- The renderer leaves a ` ```mermaid ` block as code (`<pre><code class="language-mermaid">`, as today) and marks the
  page as having diagrams, so the page loads the script (step 2) only then (D2).
- Tests: the block's HTML; the marker on a page with and without a diagram; a folder description with a diagram.

### 2. Draw the diagrams in the browser  ☐
- Mermaid as a vendor library in `ui/vendor/` (with its license), never from a CDN (D1). A small module finds the
  blocks, draws each with `securityLevel: 'strict'` (D4), and shows it as a picture (D3), keeping the code beside it
  (hidden, one click shows it). An error leaves the code and says "This diagram could not be drawn: …".
- The theme follows the page's light or dark scheme (D5).
- Tests: the module with a stand-in for Mermaid (`node --test`): which blocks, error kept as code, theme; the page in
  Chrome (`gallery.html` gets a diagram) with the policy unchanged and no blocked-content errors in the console.

### 3. Live check  ☐
- The user: a page with a flowchart and a sequence diagram, light and dark, on the computer and the phone; a broken
  diagram.

## Decisions

- **D1 — where the library comes from:** *Proposed:* bundled in the jar under `ui/vendor/`, a pinned release, its
  license beside it (as CodeMirror). Alternative: a CDN (against the policy and the "works offline in a LAN" goal).
- **D2 — loading only where needed:** *Proposed:* the page adds the script only when the server found a mermaid block,
  and the module loads Mermaid itself with a dynamic `import()`: other pages never pay for its 3 MB. Alternative: on
  every Markdown page (simpler, but slow on the phone).
- **D3 — styles under the policy:** *Proposed:* Mermaid makes the SVG text; the page shows it as an `<img>` from a
  `blob:` address, so its styles belong to the picture, not the page; the policy gets `img-src 'self' blob:` and
  nothing else. Alternatives: `style-src 'unsafe-inline'` for the whole page (weakens it for every page); a nonce per
  page (Mermaid's inline `style` attributes are not covered by a nonce). A picture cannot be clicked inside, which
  `strict` forbids anyway; its text is not selectable (the code beside it is).
  **To try first in step 2 (review 2026-12-24):** Mermaid measures its texts by drawing them in the page, before there
  is a picture. If the policy blocks its `<style>` there, the boxes may come out too small for their texts, and the
  console reports the blocked styles, which step 2's test forbids. If so, a way to draw outside the page's policy is
  needed, e.g. a page of its own with its own policy in a sandboxed frame; decide it here before building.
- **D4 — trust:** *Proposed:* `securityLevel: 'strict'` (no clicks, no HTML labels), as files may be written by agents
  and other users. Alternative: `loose` (HTML in labels; against the policy).
- **D5 — colours:** *Proposed:* Mermaid's `default` theme for light and `dark` for dark, chosen from
  `prefers-color-scheme` when drawing. Alternative: one theme drawn from Mizoine's own colours (more work, later).
