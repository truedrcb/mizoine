# f26 — The HTML-to-Markdown converter checked against the old Mizoine's cases (planned 2026-12-23)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f26 step N", "f26 D…".*

*Requested 2026-12-23* by the user (from their ideas list): run the old Mizoine's test cases against the new
converter, look at the differences, and take over what the old one did better. Not wanted: the old automatic
generation of local links.

**What exists:**
- Old, branch `mizoine0`: `com.gratchev.utils.HTMLtoMarkdown` (about 1 000 lines, its own builder), tested by
  `HTMLtoMarkdownTest` (40 tests) and `HTMLtoMarkdownTablesTest` (23 tests). Eight test files are real HTML pasted from
  browsers and office programs: `paste-tables.html`, `paste-tables-rowspan.html`, `paste-table6x2.html`,
  `paste-simple-table.html`, `paste-inherited-tables.html`, `paste-indented-list-links.html`,
  `paste-multiple-formatting.html`, `paste-error-nosuchelement.html`.
- New: `markdown/HtmlMarkdown` on jsoup (f17 D6), used by mail unpack (f17) and paste as HTML (f18), with 16 tests in
  `HtmlMarkdownTest`.
- The old cases cover broken HTML; bold and italic inside spans and divs, nested and empty emphasis, line breaks and
  rules inside emphasis; pictures; links with line breaks in the address, a picture inside a link, links in forms;
  `pre` over several lines and inline `code`; nested lists (also a `ul` directly inside a `ul`); blockquotes of divs;
  spaces around separators; several line feeds; teletype; tables from 2×1 to 6×2, with `tbody`, divs, rules and line
  breaks inside cells, empty rows and columns, tables inside tables, rowspan.

**What a user sees (the goal):** HTML pasted from a web page, an office program or a mail comes out as clean Markdown
in more cases: tables, nested lists and emphasis as the old Mizoine handled them, or better.

**Scope now:** the converter and its tests. **Not now:** the old local links (the user), changes to the paste switch or
to mail unpack beyond what the converter gives them.

### 1. The old cases as tests, and the list of differences  ☐
- The eight pasted HTML files as test resources (D1); each old case as a test of `HtmlMarkdown`: the HTML and what the
  old converter gave.
- Run them; for each difference a line in this file: the case, old answer, new answer, and a proposal (old, new, or a
  better third). The tests that pass stay; the others wait for step 2, marked as such (D2).
- No production change in this step: it is the measurement.

### 2. Take over what is better  ☐
- The user decides on the list of step 1 (D3). For each "old" or "third": the test with that answer first, then the
  converter's change. The cases decided "new" keep the new answer as their test.
- Mail unpack and paste as HTML get the change for free; their tests must stay green.

### 3. Review  ☐
- crapper, dryer, mutator on `HtmlMarkdown`; the Done notes; CHANGELOG.

## Decisions

- **D1 — the pasted files:** *Proposed:* copy the eight HTML files into `src/test/resources/markdown/` as they are (they
  are the project's own test data, written for the old Mizoine). Alternative: write smaller cases by hand (loses the
  real-world mess that makes them useful).
- **D2 — differences waiting for a decision:** *Proposed:* in step 1 such tests are written with the new converter's
  answer and a comment naming the old one, so the build stays green and nothing is skipped; step 2 changes the
  expected answer where the old one wins. Alternative: `@Disabled` tests (AGENTS.md forbids skipped tests at a step's
  end).
- **D3 — who judges:** *Proposed:* the user decides per difference in one go, from the list in step 1 with a proposal
  each; obvious bugs of the new converter (lost text, broken Markdown) are fixed without asking. Alternative: take the
  old answer wherever it differs (would bring back the local links and the old builder's quirks).
- **D4 — the local links:** **Decided by the user (2026-12-23):** not taken over; old cases about them are left out,
  and named in step 1's list.
