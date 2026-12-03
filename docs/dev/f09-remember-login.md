# f09 — Remember login (planned 2026-11-30)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f09 step N", "f09 D…".*

*Requested 2026-11-30:* on the login page, a possibility to remember the login.

### 79. "Remember me" on the login page  ☑
- A checkbox **Remember me** on the login form. Checked, the browser gets a remember-me cookie (`HttpOnly`, `Secure` behind HTTPS) for **30 days** (D98); a new session then starts logged in without the form.
- Spring Security's remember-me with signed cookies (no token store: no database, BACKLOG principle 1). The signature covers the user's password hash: **a changed password or a removed user ends it**; **Log out** ends it too.
- **The signing key** comes from the setting `mizoine.remember-me-key` (a long random secret, e.g. from an environment variable), so remembered logins survive a restart (D99). Without it, a random key per start: remembered until the next restart, said so in the log.
- **Never for a Connect (D100):** a remembered login does not count for the OAuth authorization: the authorization server's endpoints need a login with the password in this session (`fullyAuthenticated`), so a Connect always shows the login form and is evidence of access (D18, D19) — also when the phone's browser remembers the person's own user.
- Tests (red first): the checkbox on the login page; the cookie only when checked, 30 days, `HttpOnly`; a new session with only the cookie is logged in; Log out clears it; a removed user's cookie no longer works; with a remembered login a Connect goes to the login form, not to the app; the key from the setting.
- README (Users / login): the checkbox, the setting, what ends it.
- *Done 2026-11-30 (ub-mode):*
  - `SecurityConfig.rememberMe`: Spring Security's `TokenBasedRememberMeServices` with SHA-256, 30 days, the key from `mizoine.remember-me-key` (`MizoineProperties.rememberMeKey`), else a random one per start (logged). Spring's login page shows the checkbox ("Remember me on this computer") by itself; Log out clears the cookie.
  - **D100, confirmed as a real hole before the fix:** with remember-me on and the authorization server's chain on `authenticated()`, a session logged in only by the cookie got an authorization code for claude.ai without any password (the test failed with the callback's `code=…`). Now `fullyAuthenticated()` there: such a session goes to the login form.
  - Tests: `RememberMeTest` (6: the checkbox; the cookie only when checked, 30 days, `HttpOnly`; a new session logged in by it alone; Log out clears it; a removed user's cookie is refused; a cookie signed with the configured key is taken, one with another key refused) and `OAuthTest.aRememberedLoginNeverAuthorizesAConnect` (a phone remembering guest's login, after browsing Mizoine, is sent to the login form by Connect).
  - Tools: crapper all below 10; dryer nothing new; mutator on `SecurityConfig` 13 of 13 killed; the `OAuthConfig` change (`fullyAuthenticated`) has no mutant, checked by hand as above.
- *Review with the tools (2026-11-30, after commit c635160):*
  - **Fixed:** the remember-me cookie had no `SameSite`, unlike the session and the CSRF cookie (`Lax`, set on purpose). Most browsers then assume `Lax`, Safari does not; the CSRF checks still held, but the 30-day cookie should be no weaker than the session's. Now `SameSite=Lax` too (`setCookieCustomizer`), `Secure` following the request as theirs. Red first: `RememberMeTest.rememberedForThirtyDaysInANewSession`.
  - Read without findings: `LoginSuccessHandler` (the continue page leads only to the saved, relative, escaped address); remember-me against `/mcp` and the JSON writes (cross-site requests with JSON or custom headers need CORS, which Mizoine does not allow; other `POST`s need the CSRF token).
  - crapper all below 10; dryer nothing new (the 4 known pairs); mutator on `SecurityConfig` and `LoginSuccessHandler` 27 of 27 killed.

## Decisions

### Remember login (step 79) — decided 2026-11-30
- **D98 — how long:** **Decided 2026-11-30:** 30 days; a changed password, a removed user or Log out end it earlier. Not chosen: 14 or 90 days.
- **D99 — surviving a restart:** **Decided 2026-11-30:** yes, with the signing key from the setting `mizoine.remember-me-key`; without it a random key per start (remembered until the next restart). Not chosen: a key file made by Mizoine (a secret file on the server); always only until restart.
- **D100 — remember-me and Connect:** **Decided 2026-11-30 (found while planning step 79):** a remembered login never authorizes an OAuth Connect; the authorization asks for the password in that session, so a phone that remembers the person's own login cannot hand their full access to a chat app (D18, D19).
