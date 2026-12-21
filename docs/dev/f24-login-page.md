# f24 — The login page in Mizoine's look; switches and checkboxes (planned 2026-12-21)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f24 step N", "f24 D…".*

*Requested 2026-12-21* by the user: improve the login page, its design compatible with Mizoine's pages; fix
"Remember me", which reacts only to a click on the box, not on its text; and give checkboxes a modern design, as a
"slider" (a switch).

**Why the fix needs its own page:** the login page today is the one Spring Security generates (f00, f09 step 79). Its
markup is built in: the box and the words "Remember me on this computer" stand side by side without a `<label>`, so
only the box takes the click, and the page has its own look. Only a page of Mizoine's own can change either.

**What a user sees (the goal):**
- The login page looks like the rest of Mizoine: the logo and name, a narrow card in the middle with **User name**,
  **Password**, the **Remember me** switch and **Log in**, in the light and dark scheme, on the phone as on the computer.
- A click (or tap) anywhere on "Remember me" turns it on or off.
- A wrong password, a logout and too many attempts are said in words on the same page.
- Checkboxes elsewhere (Git's files, the mails to import, the items from the inbox, "Select all") look modern and
  are easy to tap.

**Scope now:** the login page and the look of switches and checkboxes. **Not now:** new settings, the password's
"show" eye, a forgotten-password flow (users are a file on the server, f00), the OAuth consent screen.

### 1. A login page of Mizoine's own  ☐
- `GET /login` is a template of Mizoine's with the shared stylesheet (D1); Spring Security uses it
  (`formLogin().loginPage("/login")`); `POST /login`, the CSRF token, the limiter (f00), "Remember me" (f09 D98–D100)
  and the end of a chat app's Connect on Mizoine's own page (f02 step 35) work as before.
- Each field and the switch has its `<label>`; "Remember me" wraps its box, so its words take the click (the fix).
- The messages (D2): `?error`, `?logout`, and too many attempts as a page with the time to wait (status 429 stays).
- Tests (red first): the page's markup (labels around the box, autocomplete names, the stylesheet, no frame); the
  messages; logging in with and without "Remember me" (`RememberMeTest`), a Connect still asks for the password
  (`OAuthTest`), the limiter (`LoginRateLimitTest`), the redirects to `/login` (`StartPageTest`, proxy tests), the
  CSRF token that `ErrorPagesTest` takes from the page.

### 2. Switches and checkboxes  ☐
- A switch (D3, D4) for "Remember me": a real checkbox with `role="switch"`, drawn as a track and a knob by the
  stylesheet only; the same class serves any later on/off setting.
- Checkboxes that choose items keep being checkboxes (D3), drawn by the stylesheet: rounded, the accent colour, a check
  mark, the indeterminate state for "Select all", at least 44 px to tap on a touch screen (f13 D124), focus visible.
- Both in the gallery, light and dark (f13 D123); motion only when the user does not ask for less
  (`prefers-reduced-motion`).
- Tests: the classes defined in the stylesheet (`GalleryPageTest`); the switch's markup on the login page
  (`role="switch"`, inside its label).

### 3. Live check  ☐
- The login page on the computer and the phone, both schemes: a wrong password, Log out, "Remember me" by its words;
  the checkboxes on the Git page, the mail page and "From inbox" (tap, keyboard, "Select all").

## Decisions

- **D1 — the login page:** **Decided 2026-12-21 as proposed** (the user: "f24 D1–D4 - yes"): a template of Mizoine's own with the shared stylesheet: the logo and name
  above a narrow centred card, labelled fields (`autocomplete="username"` / `"current-password"`, so password
  managers fill them), **Log in** as the primary button; no frame (no breadcrumbs, search or menu before login).
  Alternative: keep Spring's page and only add styles (not possible: its markup and its missing label are built in).
- **D2 — the messages:** **Decided 2026-12-21 as proposed** (the user: "f24 D1–D4 - yes"): "Wrong user name or password." (never which of the two), "You are logged out.",
  and for too many attempts the page itself with "Too many attempts: try again in N minutes.", instead of today's empty
  answer (still status 429 with `Retry-After`; scripts with Basic login get the same as now). Alternative: keep the
  empty 429 for the form too.
- **D3 — switch or checkbox:** **Decided 2026-12-21 as proposed** (the user: "f24 D1–D4 - yes"): a switch for a setting that is simply on or off (**Remember me** now, later
  settings); a checkbox, in a modern look, for choosing items in a list (Git's files, mails, inbox items, "Select
  all"). That is the platforms' rule (Apple, Material, WAI-ARIA): a switch turns something on, a checkbox picks; a list
  of files with switches would read as settings, and "Select all" has a third, mixed state that a switch cannot show.
  Alternative: switches everywhere, as asked: one look for all, at the price above.
- **D4 — how the switch is built:** **Decided 2026-12-21 as proposed** (the user: "f24 D1–D4 - yes"): stylesheet only, around a real `<input type="checkbox" role="switch">`
  inside its `<label>`: it stays a form field, works without JavaScript, with Space on the keyboard, and screen readers
  say "switch, on". No library. Alternative: a `<button aria-pressed>` with a script (needs JavaScript and a hidden
  field for the form).
