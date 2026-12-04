# f15 — Mail import into the inbox (planned 2026-12-03, built 2026-12-03)

*Part of the development plan: [DEV.md](../../DEV.md) has the status and the index of features. Steps and decisions keep their numbers; name them with the feature: "f15 step N", "f15 D…".*

*Requested 2026-12-03* (the user's ideas list): fetch mail by POP or IMAP on the inbox page.
One search field over all of a user's mail accounts. The user picks mails and imports them, and each lands in the
inbox as an `.eml` file. Each user's mail accounts and passwords are configured on the server. This is a first piece
of BACKLOG §4's "automated import" (Email → text + attachments comes later, from the `.eml` files). Its open
points are D142–D151 below, decided 2026-12-03 as proposed (D143: the mail into the one inbox, as every upload).

**What a user sees (the goal):**
- On the inbox page, **Mail** in the toolbar opens a dialog with one search field. Left empty, it lists the newest
  mails; with words, the mails that contain them, from all the user's accounts in one list, newest first.
- Each line: date, sender, subject, size and the account. Tick some (or **Select all**), press **Import**, and each
  becomes a file in the inbox, its result said on its line (as "From inbox" does, step 80).
- From there the inbox is sorted as always. Nothing changes in the mailbox: no mail is marked as read, moved or
  deleted (D148).
- A user without mail accounts, or without write access to the inbox, sees no **Mail**.

**Scope now:** IMAP with a password (for Gmail an app password, D144), any IMAP server over TLS. Not now: POP
(D142), OAuth 2.0 (a second kind of credential, later), MCP tools (D151), turning mail into Markdown and
attachments (BACKLOG §4), showing an `.eml` file on the folder page.

### 107. Mail accounts  ☑
- The accounts of each user (D143), read where the users file is read, reloaded when changed (as the users file,
  `FileVersion`), checked when read: name, host, port, TLS (D144), login, password, mailbox (D146). A broken file
  logs a warning and gives that user no accounts. It never stops the server or the login.
- The passwords are never logged, never sent in an answer and never shown on a page. The example file holds made-up
  accounts (`mail-accounts.example/alice.yaml`); the real folder is git-ignored. README: setting up Gmail (2-step
  verification, an app password, `imap.gmail.com:993`).
- Tests: parsing (valid, missing fields, unknown fields warned, plain-text port 143 refused), reload after a change,
  `toString` without the password.
- *Done 2026-12-03:* `mail.MailAccounts`, `MailAccountsParser`, `MailAccount`, `MailPassword`; the settings
  `mizoine.mail.accounts-dir` and `mizoine.mail.timeout` (`MizoineProperties.Mail`). Differs from the plan: instead
  of "port 143 refused", each account names its `security`, `tls` (default, 993) or `starttls` (143, made
  mandatory), so a plain connection cannot be configured at all. The accounts folder inside a repository is not used
  (an error logged once per start, no accounts). A user's file is read when used and again when it changed
  (`FileVersion`), not at start. `MailPassword` shows `***` and has no getter outside the package. Jackson's YAML
  reads `~` as text, not as nothing: an empty field is `null` or left out. TDD lapse: `MizoineProperties.Mail` was
  written before its test had run red.

### 108. Searching one account  ☑
- An IMAP client (D142: Jakarta Mail, Eclipse Angus) that opens the account's mailbox **read-only** (D148). It
  searches the words (D145) and fetches only the headers of the newest matches (D147: at most 50). It never fetches
  the bodies for the list.
- One entry per mail: account, the mail's id (the mailbox's UIDVALIDITY and the UID), date, sender, subject, size.
- Limits: connect and read timeouts (20 s). Failures become a reason in words ("the login was refused", "the server
  cannot be reached"), never a crash.
- Tests with an IMAP server in the test (GreenMail, test dependency only): the newest first, the limit, words in the
  subject, sender and body, nothing found, wrong password, server gone, no mail marked as read afterwards.
- *Done 2026-12-03:* `MailServers` (Angus Mail from Spring Boot; GreenMail 2.1.16 in the tests only, its own copy
  of Jakarta Mail excluded). Besides read-only, `peek` so that no server sets the "read" mark when a mail is fetched.
  GreenMail's quirks: its plain IMAP port offers STARTTLS, so "no STARTTLS" is tested against a small fake server
  that offers none (no LOGIN is sent to it); its FROM search matches whole addresses only (real servers match parts),
  so the test searches a whole address. The reasons in words are tested directly for the causes no test server
  makes (no route, a timeout, a name that does not resolve). Untested: a server error in the middle of a search or
  fetch, a mail that cannot be read, the arrival date of a mail without `Date` (GreenMail adds one on delivery), a
  sender that is no internet address, a server that gives no size; they need a server that misbehaves on purpose.

### 109. All the user's accounts in one list  ☑
- Every account of the user searched at once, the lists merged, newest first, cut to the limit. An account that
  fails adds its reason ("work: the login was refused") and the others still answer.
- Tests: two GreenMail accounts merged by date; one failing, the other's mails still listed.
- *Done 2026-12-03:* `MailSearch`: the accounts are asked at once (a virtual thread each), so the list waits for
  the slowest, at most the timeout. The list says "The newest 50 of 312 mails: search to find others." (D147).

### 110. Importing into the inbox  ☑
- For each chosen mail: fetch it whole (its MIME source, exactly as stored), write it as `<name>.eml` directly into
  the repository's **one inbox**, the same folder for all users (D143: no folder per user or per account).
- **An imported mail is an upload like any other into the inbox (D143):** the same writer and the same checks
  (access, the file size limit `mizoine.max-file-size`, never over an existing file, D83), the same change event
  (the search index takes it at once), counted in the frame's **Inbox (n)** and sorted with **From inbox** like a
  photo from the phone. Nothing marks it as mail beyond its `.eml` name.
- The file's name (D149) comes from the mail's date and subject, made a plain name (`FolderNames`), never hidden.
  A name already in the inbox: that mail is skipped and said so (D150).
- The account and id are checked against the user's own accounts. A user can never import from another user's
  mailbox.
- Tests: the stored bytes equal the source; the name from date and subject, with odd characters and a long subject;
  a clash skipped; too large refused; another user's account 404; two users' imports in the same inbox; the
  search index finds the new file; the frame's inbox count includes it.
- *Done 2026-12-03:* `MailImport` and `MailFileName` (a pure function). Differs from D149: format characters
  (such as a right-to-left override, which could disguise the extension) and all kinds of spaces also become one
  space; leading dots need no rule, the name begins with the date. A folder of that name counts as "exists" too. One
  connection per account for all its mails. A request naming any account that is not the user's is refused as a
  whole (404). `Inbox.file(name)` gives the place in the inbox. Untested: "too large" when writing (the server
  saying a smaller size than it sends), the inbox removed or the access withdrawn between the check and the write
  ("the inbox cannot be written"), a server error while fetching. Decided by the user afterwards: `:`, `?`, `*`,
  `"`, `<`, `>`, `|` also become a space, so a clone of the repository on Windows can hold the files.

### 111. The HTTP API  ☑
- `GET /{repo}/.mail?q=words`: the list of step 109 (the mails and the accounts that failed);
  `POST /{repo}/.mail/import` with `{"mails": [{"account": "gmail", "id": "…"}]}`: the result per mail
  (`imported` with the file's address, `exists`, `too-large`, `failed` with a reason). Both only for a user with
  mail accounts who may write in the repository's inbox, anything else 404 (D2, D151).
- In the API description as every endpoint (AGENTS.md). Tests: `@SpringBootTest` with GreenMail: access (no
  accounts, no inbox, no write access: 404), list, import, `OpenApiDocumentationTest`.
- *Done 2026-12-03:* `MailController`, `MailConfig`. A mail's id as text, `<uidvalidity>-<uid>` (`MailId`, also in
  JSON). At most 50 mails per import (400). The list has no 500: an account's failure is in the answer. The Spring
  test (`MailWebTest`) uses GreenMail with a `@Primary MailServers` that trusts its certificate (test only), and finds
  the imported mail with the search. TDD lapse: the limit of 50 was in the code before its test.

### 112. The Mail dialog on the inbox page  ☑
- **Mail** in the inbox page's toolbar (only where step 111 allows it), opening a dialog (the building blocks of
  step 93). It holds the search field (Enter searches, empty means the newest), the list with a box on each line,
  **Select all**, **Import**, the progress and each line's result, and the failed accounts as a notice. On the phone,
  one mail per line: date and sender above, the subject below.
- After an import the page reloads, so the new files show in the inbox.
- Without JavaScript: no **Mail** (as Update previews).
- Tests: the page's markup in Java (where the button shows); the dialog's decisions as pure functions in a new
  `ui/mail/mail.js` (Node): what the list shows, what is sent, what each result says. The gallery gets the dialog.
- *Done 2026-12-03:* `MailInterceptor` (as `PreviewsInterceptor`) gives the inbox page the list's address when
  `MailImport.offeredIn` (the inbox itself, accounts, write access); `ui/mail/mail.js` (pure, 10 Node tests) and
  `ui/mail/page.js` (the page); `size` now exported from `folder.js`. After an import: all imported, the page
  reloads at once; otherwise the results stay on their lines and closing the dialog (Close or Esc) reloads. On the
  phone each line shows date and sender above, the subject below. The gallery shows the dialog, open in place (its
  check came after the markup). Untested: `page.js`, in the live check (113).
- *Tools (2026-12-03):* crapper: every method below 10 (`MailAccountsParser.parse` split, 10.0 before; highest now
  `MailServers.reason`, 9.0). dryer: nothing in the mail code. mutator: the survivors killed by tests (the port's
  edges, "logged once" from the first time, the reasons in words) or by removing what made no difference (resetting
  the "logged once", closing the folder before the store, a single word without `AndTerm`, a second null check);
  left: `Math.max(0, size)` (a server that gives no size, untested above) and in `mail.js` `??` → `||`, the same
  for the texts it chooses from.

### 113. Live check  ☑
- With a Gmail account and an app password: search (empty, words, a sender), import three mails, one of them a
  second time (skipped), a large one; open an `.eml` from the inbox; the mailbox unchanged (still unread); a wrong
  password; on the phone.
- Before the user commits steps 107–112: a security review of the changes (Claude Code's `/security-review`). Mail
  passwords are the first real secrets Mizoine holds; check that they never reach a log, an answer or a page, that
  no user reaches another user's accounts, and that only TLS is used.
- *Reported 2026-12-03 by the user:* opening Mail on the inbox page with a Gmail account gave an error page; the log
  said only "Task completed with exception" (`MailSearch`), without the cause. Cause: an account's search (and an
  import) caught only the library's checked errors; an unchecked one (Jakarta Mail failing on something, e.g. a mail
  it cannot read, which `MailServers` wraps unchecked) escaped, so all accounts failed together and the cause was
  lost. Fix: the account (or the mail) fails alone with "the server answered with an error", the others still
  answer (D147), and the cause is logged as a warning naming the account. Tests:
  `MailSearchTest.anAccountThatFailsUnexpectedlySaysSoTooAndItsCauseIsLogged`,
  `MailImportTest.anAccountThatFailsUnexpectedlySaysSoAndItsCauseIsLogged`. Untested: an unchecked failure while
  fetching one mail (it needs a mailbox that opens and then fails; `MailServers.Open` cannot be faked). Check again:
  Mail with Gmail; if the account says "the server answered with an error", the warning in the log names the cause,
  which still needs its own fix. crapper all under 10 (highest `write` 7.4), mutator 7 of 7 killed.
- *Reported 2026-12-03 by the user (the cause, from that warning):* "Failed to load IMAP envelope" for a Gmail mail.
  The list read date, sender and subject from the server's summary of each mail (its IMAP ENVELOPE); a server can
  fail to make one, e.g. for an unusual or broken sender (`Undisclosed recipients:;`, an address group, an unclosed
  quote: GreenMail fails the same way), and one such mail failed the whole account. Fix (`MailServers`): the mail's
  own `Date`, `From` and `Subject` headers, its size, arrival and UID are fetched instead, and read here; the same for
  an import (its size check also needed the ENVELOPE). The sender is shown as written, encoded words decoded (the
  lenient address parser mangled some, `(comment` → `omment`); a date that is no date: when it arrived; a subject in
  an unknown character set: as written. Tests: `MailServersTest.aMailWithAnUnusualOrBrokenSenderIsListedAndFetched`
  (failed as in the live check first), `whatCannotBeReadIsShownAsWellAsItCanBe`. Untested as before: the server
  failing on the arrival date. crapper all under 10 (highest `reason` 9.0), dryer none, mutator 27 of 28 killed (the
  survivor `Math.max(0, size)` as before, equivalent). Check again: Mail with Gmail lists the inbox.
- *Checked 2026-12-03 by the user:* with that fix, Mail with Gmail lists the inbox and imports a chosen mail.
- *Done 2026-12-03:* the user reports the live check done. Security review (`/security-review`) of steps 107–112:
  no finding; checked: passwords never in a log, answer or page; only the user's own accounts; TLS or mandatory
  STARTTLS with the certificate and name checked; the file name cannot leave the inbox nor replace a file; the
  import is a JSON POST (CSRF rule); both endpoints need write access to the inbox; no HTML from a mail in the
  dialog; search words sent as IMAP strings. Below the bar: on a file system that ignores case, user names that
  differ only in case would share one accounts file.

## Decisions


### Mail import (steps 107–113) — decided 2026-12-03
- **D142 — protocol and library:** **Decided 2026-12-03 as proposed:** IMAP, with Jakarta Mail (Eclipse Angus Mail, its usual implementation; Eclipse license, pure Java, its version managed by Spring Boot). IMAP searches on the server, can be opened read-only and fetches a single mail; POP can only download the mailbox in order, has no search, and with Gmail sees only what its settings let it. Alternative: POP besides IMAP for servers without IMAP (rare today).
- **D143 — where the accounts and passwords live, and where the mail goes:** **Decided 2026-12-03 by the user (where the mail goes):** into the **same `inbox` folder for all users**, the repository's one inbox (D102), with no folder per user. The imported content **counts as every other upload into the inbox**: the same writer, limits and change event, in the inbox count, sorted the same way (step 110). **Decided 2026-12-03 as proposed (the accounts):** not in the users file (it holds only BCrypt hashes, which cannot log in to a mail server). Instead a folder of their own, `mizoine.mail.accounts-dir` (default `mail-accounts`, git-ignored), with **one file per user**, `<username>.yaml`, a list of accounts: `name` (shown in the list, e.g. `gmail`), `host`, `port` (default 993), `login`, `password`, `mailbox` (D146). Per user, as the idea asks: removing someone's mail is deleting one file, and no file holds two users' passwords. Without the setting there is no mail import. The README asks for `chmod 600`. Alternatives: one file for all users; the passwords in environment variables named in the file.
- **D144 — how to log in:** **Decided 2026-12-03 as proposed:** a password over TLS only (port 993, or STARTTLS made mandatory; the server's certificate checked); plain port 143 refused. For Gmail an app password (16 characters, at myaccount.google.com/apppasswords, needs 2-step verification; checked 2026-12-03). OAuth 2.0 (XOAUTH2) later, as a second kind of credential in the same file, if Google withdraws app passwords or a Workspace admin disables them. Alternative: OAuth now (lasting, but an app registered in Google Cloud with a consent screen, and a flow to store and renew the tokens).
- **D145 — what the search field searches:** **Decided 2026-12-03 as proposed:** IMAP `SEARCH TEXT` with every word (sender, recipients, subject and body; all words must match), the same on every server. Gmail's own syntax (`from:… has:attachment`, `X-GM-RAW`) later, if wanted. Empty: the newest mails. Alternative: Gmail's syntax now on Gmail accounts (more power, but a field that means different things per account).
- **D146 — which mailbox:** **Decided 2026-12-03 as proposed:** one per account, `mailbox` in its file, default `INBOX`. A Gmail user who also wants archived mail sets `[Gmail]/All Mail`. Alternative: all folders of the account (slower, and a mail with several Gmail labels is listed several times).
- **D147 — how many in the list:** **Decided 2026-12-03 as proposed:** the newest 50 matches over all accounts, newest first; the list says when there are more ("50 newest of 312: narrow the search"). No paging now. Alternative: paging (more requests, more to build).
- **D148 — the mailbox after an import:** **Decided 2026-12-03 as proposed:** unchanged: opened read-only, so no mail is even marked as read; nothing moved, labelled or deleted. Mizoine copies, the mail program stays in charge. Alternative: a label or flag "imported" (needs write access, and changes the mailbox behind the user's back).
- **D149 — the file's name:** **Decided 2026-12-03 as proposed:** `YYYY-MM-DD HHMM subject.eml` (the mail's date in the server's time zone; the subject made a plain name: no `/`, `\`, `%`, control characters or leading dots, spaces collapsed, at most 80 characters; no subject: `(no subject)`). The inbox then sorts by date, and the name says what it is. Alternatives: the old Mizoine's short ID (BACKLOG §4, automatic naming; not built yet); one folder per mail with the `.eml` in it (the ticket view's "email" folder; later, when mail becomes Markdown and attachments).
- **D150 — importing the same mail twice:** **Decided 2026-12-03 as proposed:** nothing remembers what was imported: a name that already exists in the inbox is skipped and said so ("already in the inbox"). Once moved away, the same mail can be imported again. No state beside the files (BACKLOG: plain files are the source of truth). Alternative: remember the `Message-ID`s imported, per user (mark them in the list; one more file to keep).
- **D151 — who, where, and agents:** **Decided 2026-12-03 as proposed:** only on a repository's inbox, for a user who has mail accounts and may write in that inbox; anything else 404. The mail goes into the repository whose inbox page it is. No MCP tools now: reading someone's mailbox is a large step for an agent, and agents already store what they find in the inbox. Alternative: an MCP tool to search and import (later, with its own grant).
