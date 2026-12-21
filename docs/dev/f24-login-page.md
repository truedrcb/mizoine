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

### 1. A login page of Mizoine's own  ☑
- `GET /login` is a template of Mizoine's with the shared stylesheet (D1); Spring Security uses it
  (`formLogin().loginPage("/login")`); `POST /login`, the CSRF token, the limiter (f00), "Remember me" (f09 D98–D100)
  and the end of a chat app's Connect on Mizoine's own page (f02 step 35) work as before.
- Each field and the switch has its `<label>`; "Remember me" wraps its box, so its words take the click (the fix).
- The messages (D2): `?error`, `?logout`, and too many attempts as a page with the time to wait (status 429 stays).
- Tests (red first): the page's markup (labels around the box, autocomplete names, the stylesheet, no frame); the
  messages; logging in with and without "Remember me" (`RememberMeTest`), a Connect still asks for the password
  (`OAuthTest`), the limiter (`LoginRateLimitTest`), the redirects to `/login` (`StartPageTest`, proxy tests), the
  CSRF token that `ErrorPagesTest` takes from the page.
- *Done 2026-12-21:* `security/LoginPageController` (`GET /login`), `templates/login.html`; open to all whatever the
  query, not only `?error` and `?logout`.
  - Too many attempts: `LoginLimitFilter` renders the same page itself, with the minutes rounded up; a forward would
    have sent the POST through the login again. Basic logins still get the empty 429.
  - Spring's generated pages are gone with it: its stylesheet `/default-ui.css` (so that name is no longer reserved
    for repositories) and its "Are you sure?" page at `GET /logout` (Log out is a button, a POST, as before).
  - Tests: `LoginPageTest`, `LoginLimitFilterTest`; the login page added to `IconButtonsTest` and
    `OpenApiDocumentationTest`. The CSRF token is now read by one helper, `TestBrowser.csrfToken`, instead of six
    patterns tied to Spring's markup.
  - Untested: the `catch` around rendering the page (a broken template), which only wraps the exception.

### 2. Switches and checkboxes  ☑
- A switch (D3, D4) for "Remember me": a real checkbox with `role="switch"`, drawn as a track and a knob by the
  stylesheet only; the same class serves any later on/off setting.
- Checkboxes that choose items keep being checkboxes (D3), drawn by the stylesheet: rounded, the accent colour, a check
  mark, the indeterminate state for "Select all", at least 44 px to tap on a touch screen (f13 D124), focus visible.
- Both in the gallery, light and dark (f13 D123); motion only when the user does not ask for less
  (`prefers-reduced-motion`).
- Tests: the classes defined in the stylesheet (`GalleryPageTest`); the switch's markup on the login page
  (`role="switch"`, inside its label).
- *Done 2026-12-21:* in `mizoine.css` for every `input[type="checkbox"]`, so no page needed new markup; the label
  around a box is one row to click. With the system's high-contrast colours the system draws the boxes.
  - "Select all" had no mixed state yet: `ui/select-all.js` sets it, on the mail page and in "From inbox"
    (`select-all.test.mjs`).
  - The 44 px for a finger is now the label's height: the rule for `input[name]` would have stretched the drawn boxes.
  - Looked at in Chrome (static copies of the pages, light and dark, 360 px and 900 px wide); the phone is step 3.
- *Review with the tools (2026-12-21):* crapper: highest of the changed methods 5.0 (`isApiClientWrite`, unchanged),
  new ones at most 4; dryer: nothing; mutator on `LoginLimitFilter`: 15 of 16 killed, the survivor (the older rounding
  of `Retry-After` at whole seconds) removed by the same formula as the minutes, with a test. Mutants in
  `LoginPageController`: only its API description.

### 3. Live check  ☐
- The login page on the computer and the phone, both schemes: a wrong password, Log out, "Remember me" by its words;
  the checkboxes on the Git page, the mail page and "From inbox" (tap, keyboard, "Select all").
- *Checked by the user 2026-12-21:* the login in the browser on the computer, "works as expected". Open: the phone, the
  checkboxes.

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
