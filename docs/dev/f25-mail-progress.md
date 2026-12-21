# f25 — The mail list appears step by step (planned 2026-12-21)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f25 step N", "f25 D…".*

*Requested 2026-12-21* by the user: reading the mails takes quite long. Show some progress, or the list in parts, if
the process allows: first how many mails there are, then the details one by one.

**Where the list waits today** (read in the code, not measured): the page sends one request and shows nothing but
"Searching …" until everything is there. For each account (all at once, f15 step 109) the server
1. connects over TLS and logs in, anew for every search;
2. opens the mailbox: from here on the number of mails is known;
3. with words only: lets the mail server search senders, subjects and whole texts; then the number of matches is known;
4. fetches the headers of the newest 50 in one request.

The answer comes when the slowest account is done, at most after its timeouts. So the process has natural steps to
show; only step 3 gives no progress of its own, as the mail server says nothing until it is done.

**What a user sees (the goal):**
- At once a line for each account with what it is doing: "home: connecting …", "home: searching 12 480 mails …",
  "home: 20 of 50 mails read", "work: the login was refused".
- The newest mails appear as soon as the first ones are read, more below them; a fast account does not wait for a
  slow one. They can be ticked while the rest arrives.
- At the end the page looks as today: the list, "The newest 50 of 312 mails: search to find others.", the accounts
  that failed.
- A new search while one runs replaces it.

**Scope now:** the mail page's list and search. **Not now:** progress of the import (the same way could serve it later),
paging beyond 50 (f15 D147), a cache of mails on the server, MCP.

### 1. The search in steps  ☑
- `MailServers.Open` and `MailSearch` report each step to a listener: connected, the mailbox's count, the matches'
  count, a batch of mails (D2), done or failed. Today's `search` stays, built on the same steps, so there is one search.
- How long each step took goes to the log (debug; the account's name and times, never the words or a mail): the user's
  real accounts then show whether D4 is worth it.
- Tests (GreenMail): the events and their order, with and without words; the batches newest first; an account that
  fails while another goes on; the same final list as today's search.
- *Done 2026-12-21:* `MailStep` (started, opened, matched, read, done, failed), told through a `Consumer` by
  `MailServers.Open.search` and `MailSearch.search`; the list in one piece is the same search with nobody listening.
  A listener ends the search with a `CancellationException`, which is not logged as a failure.
  - The times are logged at debug level, one line per account: `Mail account 'home': logged in 812 ms, opened 40 ms,
    matched 2100 ms, read 300 ms, …, done 0 ms`. To see them: `--logging.level.com.gratchev.mizoine.mail=DEBUG`.
  - Tests: `MailServersTest.theStepsAreToldAsTheyAreDone`, `MailSearchTest` (a slow account held back, a failure as the
    last step, nobody listening, the times without the words).

### 2. The stream over HTTP  ☑
- The list's address gives the events as they happen (D1); the JSON in one piece stays as it is for API clients.
- The header `X-Accel-Buffering: no`, so that nginx passes each event on at once; the time limit of an answer fits the mail
  timeouts. When the browser is gone, the search of its accounts ends and the connections are closed.
- The same checks before the first event (404, 401 as now). OpenAPI.
- Tests: the first event arrives while another account is still held back; the browser gone; the refusals.
- *Done 2026-12-21:* `MailController.steps` at `GET /{repository}/.mail` with `Accept: application/x-ndjson`;
  `MailStepWriter` writes a line per step and flushes it. Differs from the plan: no asynchronous request; the request's
  own thread waits for the accounts as it already did for the list, and the accounts' threads write, one at a time.
  So there is no answer time limit to fit.
  - The browser gone: the next step that is written fails and stops that account; the others stop at their next step.
    An account waiting for its mail server goes on until it answers, at most the mail timeout.
  - Not logged in: 401 for the page's script (`X-Requested-With`, as the editor's), else the login redirect as for any
    page; an API client sends its login anyway.
  - Tests: `MailStreamTest` (real HTTP: the fast account's steps arrive while the slow one is held back; a broken
    connection stops the search), `MailWebTest` (the lines, the header, the refusals), `OpenApiDocumentationTest`.

### 3. The page  ☑
- `mail.js` (pure): from the events so far, the state of each account, the merged list (D3) and what is said;
  `page.js` reads the stream, adds lines in place, keeps the ticks, stops the old search when a new one starts.
- Screen readers hear the start and the end, not every batch. **Import** may be used before the end.
- When the stream breaks off, the page says so and keeps the mails that arrived.
- Tests: `mail.test.mjs` (the merge, the ticks, an event cut in two by the network, a stream broken off); the gallery
  shows the accounts' lines.
- *Done 2026-12-21:* `mail.js`: `readList` (whole lines only, also when a letter is cut in two), `Progress` (the accounts
  and the merged list) and `placed` (which lines to add where, none moved). The search button shows a spinner but stays
  in use, so Enter starts a new search in place of the running one. During the search a line per account (`ul.progress`);
  at the end the page reads as before.
  - Looked at in Chrome against a stand-in server that sends the steps slowly: the first mails while other accounts
    connect, a ticked line kept with its tick and place, a second search replacing the first, the end as before.
  - Untested by tests (no test runs the page script): the page itself; seen in Chrome as above.
- *Review with the tools (2026-12-21, steps 1–3):* crapper: highest 9.0 (`MailServers.reason`, unchanged); the
  JavaScript has no coverage figures for crapper, its tests are `mail.test.mjs`. dryer: nothing. mutator on `MailSearch`
  and `MailServers`: 29 of 32 killed; left: the milliseconds in the log line (`/` and `-`), and f15's untested `Math.max(0,
  size)`. The new JavaScript, mutated by hand the same way: 30 of 30 killed after two more test cases.

### 4. Live check  ☐
- With the real accounts, on the computer and the phone, behind nginx: the first mails before the last; words; an
  account that fails; the times in the log (D4).

## Decisions

- **D1 — how the parts reach the page:** *Proposed:* one request whose answer grows: a JSON object per line
  (`application/x-ndjson`), at the same address, asked for with `Accept`. No state on the server, no library, and the
  page can stop it. Alternatives: server-sent events (`EventSource`: reconnects by itself, which would start the search
  again); a job in the background that the page asks every second, like Update previews (state on the server to keep and
  clean up, and parts come later).
- **D2 — how fine the parts are:** *Proposed:* the headers in batches of 10, newest first. One by one, as the idea
  says, means one round trip to the mail server for each mail: 50 instead of 5, so the whole list would take longer.
  Alternative: one by one; or all 50 at once, with only the steps shown.
- **D3 — the order while mails arrive:** *Proposed:* always newest first over all accounts, so a slower account's
  mails slide in between; at most 50 lines, the oldest drop out, but never one that is ticked. Alternative: a list per
  account (nothing moves, but no longer one list, f15 D147).
- **D4 — faster, not only visible:** *Proposed:* first measure (step 1), then decide. The likely gain is keeping the
  connection for a minute or two after a search, so that the next search and the import need no new login; the price
  is state on the server and open connections (mail servers limit their number). Alternative: build it now.
