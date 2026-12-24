# Changelog

What changed in each release of Mizoine, newest first. Details of each feature are in the [README](README.md).

From 1.0.1 on, releases have plain numbers, and the jar's name says which release it is (`mizoine-1.0.1.jar`). Before,
they had names (`1.0.0.alpha` to `1.0.0.echo`), and their jars all had the same number, 1.0.0.

## 1.0.1 (2026-12-24)

Repositories of the old Mizoine move to this one, folders with nothing in them no longer cost a click, and pages open
faster. The first release with a plain version number.

### New

- **From the old Mizoine (0.1) to this one:** `migrate-0.1` turns a repository of the old issue tracker into plain
  folders and files: a folder per project and issue with its `README.md`, tags and statuses in `.tags`, title, author
  and date in `meta.yaml`, comments and attachments beside it, named by date. Links to the old places lead to the new
  ones, and Git's history follows the files. Without `--apply` it only reports what it would do; it never overwrites
  and never commits. How to: [From the old Mizoine](README.md#from-the-old-mizoine-01).
- **A second jar for tools,** `mizoine-tools-1.0.1.jar` (3 MB): `migrate-0.1`, and `hash-password`, which stays in the
  server's jar as well. Running Mizoine needs only the server's jar.
- **Fewer clicks through empty levels:** where a folder has no files in it, only subfolders, its parent's page shows the
  paths to those instead: `projects/garden` and `projects/house`, each with its title, tags, facts and previews. If
  you have access to a folder deep in a repository, you see the way to it as one card.
- **A hint for agents and scripts:** in a folder's JSON and in MCP `list_folder`, `"bare": true` marks a subfolder
  without files, so a client knows to look one level deeper.

### Changed

- **The inbox** has its own icon in the list of folders.
- **The start script `mizoine.sh`** takes only `mizoine-<version>.jar`, never the tools jar beside it.
- **The editor** uses the current CodeMirror libraries.

### Faster

- **Folder pages with many subfolders or pictures** open 2 to 5 times faster, and so does the start page with a full
  inbox.

### Fixed

- **When Git fails or hangs,** pages open all the same, only without the number at the Git link. Before, the start page
  and every page of the repository were an error.
- **A long pull** in one repository no longer holds up writes in the others.
- **Moving a file with `If-Match`** no longer moves a version that was changed at that very moment.
- **When Rename, Move, Delete or Unpack is refused,** the dialog says why. Before, the reason vanished at once.
- **Uploading several files of which some fail:** what went wrong stays on the page, with a link to the folder shown
  anew. Before, the page reloaded and the reason was lost.
- **Folder pages opened at an address ending in `#…%`** have their toolbar again.
- **A tag that is refused** stays in its field to be corrected, and **Upload from phone** makes a new link when the one
  on the page has expired.

### Upgrading from 1.0.0.echo

- **The jar has a new name,** `mizoine-1.0.1.jar`. Change it where you name the jar yourself: a systemd unit, a script,
  `JAR=` for `mizoine.sh`. Without `JAR`, `mizoine.sh` takes the newest version in its folder.
- **If you start Mizoine with `mizoine.sh`:** replace your copy with the new [docs/mizoine.sh](docs/mizoine.sh), or
  keep the tools jar in another folder. The old script would start the tools jar instead of the server.

## 1.0.0.echo (2026-12-24)

Photos, PDFs and mails tell what they are: when and where a photo was taken, who wrote a PDF or a mail. Mizoine keeps
these facts in a plain `meta.yaml` and finds folders by them. A login page in Mizoine's look, a tidier header, and a
mail list that appears step by step.

### New

- **A login page in Mizoine's look,** light and dark, on the phone as on the computer. It says in words when the user
  name or password was wrong, after logging out, and after too many attempts how long to wait.
- **Modern checkboxes and a switch:** larger, easier to tap, and "Select all" shows when only some items are selected.
  **Remember me** is a switch.
- **The mail list appears step by step:** each account says what it is doing ("home: 20 of 50 mails read"), and the
  newest mails show as soon as they are read, ready to be ticked; a slow account no longer holds up the others. A new
  search replaces one that still runs.
- **Facts in `meta.yaml`, found by search:** unpacking a mail, picture or PDF writes the folder's `meta.yaml` with
  its facts: when a photo was taken, with what camera and where, a PDF's title, author and pages, a mail's sender and
  date, and the original file name. Search finds the folder by them; its page shows them above the files, with a map
  link where there is a position, and its card shows the day and who wrote it. Mizoine only adds keys that are
  missing: what you write stays. **Update previews** adds the file to folders unpacked before.
- **Unpack pictures and PDFs,** not only mails: the file goes into a folder of its own, with its facts.

### Fixed

- **The browser tab showed the old logo:** the pages now name their icon, so browsers show the new logo instead of
  an old icon they kept.
- **The breadcrumbs of a file's changes** led to "Not found"; they lead back to the Git page now.
- **Remember me** on the login page now also reacts to a click on its words, not only on the box.
- **Agents' versions without quotes:** an agent that passed back the version of its last `read_file` or
  `write_file` without the quotes was refused ("was changed since that version"), though nothing had changed. MCP
  now gives the version without quotes, and `if_match` and HTTP `If-Match` take it with or without them.

### Changed

- **A tidier header:** one menu button **☰** holds the repository's pages (Search, Search index, Tags, Git), then
  **Copy link** and **Log out**. It replaces the **Pages** menu and the two buttons beside it.
- **Git, Search, Tags and Mail in the breadcrumbs** show as a chip with their name in the address (`.git`), so they no
  longer look like a folder of the same name.
- **The search page** links to the search index and the tags.
- **The logo** is drawn pixel by pixel: rounded squares with a gap between them, each its own shade of the same
  green, mixed, some with a gradient. The browser tab's icon (favicon) is the same logo now.
- **Libraries updated:** Spring Boot 4.2.1, Lucene 10.6.1, the MCP SDK 2.2.1, the editor (CodeMirror) and its
  languages, and the icons (Font Awesome 7.3.1).

### Security

- **Positions of photos go into Git:** an unpacked photo's `meta.yaml` holds where it was taken, as plain text in the
  repository. Keep repositories with such photos private.
- **A `meta.yaml` that is a link is no fact:** it is not read, not indexed and not shown, so it cannot reveal a file
  elsewhere in the repository.
- **Unpack reads the file before it trusts its name:** a file named `.jpg` or `.pdf` that is not one is refused, and
  nothing larger than any upload may be is read.
- **Update previews writes facts only where the user may write;** someone who may only read gets the previews alone.

### Upgrading from 1.0.0.delta

- Nothing to migrate: your files and settings stay as they are. No new settings.
- **Facts of folders unpacked before:** press **Update previews** on the folder that holds unpacked mails (the inbox,
  for example); it adds their `meta.yaml`. The search finds them at once.
- **The new logo in the browser tab:** reload the page once; if the old icon stays, empty the browser's cache.

### Known limitations

- **Facts are kept for a whole folder only,** so an unpacked file has them, a plain upload does not (its original name
  is not kept yet). The search finds the facts' values; a search by key (`from:alice`) is not there yet.
- **The text of pictures and PDFs is not read yet** (no OCR, no PDF text in the unpacked folder).
- **Some things are kept in memory and end at a restart:** upload links, chat apps' OAuth logins, and "Remember
  me" without `mizoine.remember-me-key`.
- **The search index and the previews follow only Mizoine's own changes.** After a `git pull` or edits by hand,
  press **Update** on the search index page and **Update previews** on the folder.
- **No previews of WebP, HEIC and SVG pictures** (their facts are read); PDFs show their first 50 pages.
- **Mail accounts take an app password only;** OAuth for mail may come later. Agents have no mail tools yet.
- **Links are not updated after a move or rename.**
- **Git in the browser covers the everyday steps only.** Merges, conflicts and branches are handled on the
  server.

## 1.0.0.delta (2026-12-04)

Mail now comes into the knowledge base, and pictures and PDFs show what they hold. The Git page shows the recent
commits and what changed in each file.

### New

- **Previews of pictures and PDFs** on the folder page: pictures as thumbnails, each PDF as a line of its pages
  (the first 50), and a subfolder of only pictures, such as the scanned pages of a letter, as one document.
  - Phone photos are shown upright.
  - **Update previews** makes the missing ones in the background and shows its progress. Mizoine's own uploads
    get theirs at once.
  - The thumbnails are kept outside the repositories (`mizoine.thumbnails.dir`) and may be deleted at any time.
    The search index page shows the space they take and removes those of files that are gone.
- **Mail into the inbox:** on the inbox page, **Mail** searches all of a user's mail accounts (IMAP over TLS) in
  one list and imports the chosen mails into the inbox as `.eml` files, named by date and subject.
  - Nothing changes in the mailbox; not even the "read" mark.
  - Each user's accounts are a file of their own on the server (`mizoine.mail.accounts-dir`); for Gmail an app
    password.
  - The import has a page of its own (**Mail** on the inbox page), with only the search, the list and **Import**.
    When every chosen mail is imported, the inbox opens at once.
- **Drop files and folders** from the computer onto a field on any folder page where you may write, the inbox
  too: uploaded as with **Upload**, folders with everything in them.
- **Unpack a mail:** an `.eml` file becomes a folder beside it, with a `README.md` to read (subject, people,
  date, attachments, the text as Markdown), every attachment as a file, all headers in `headers.yaml`, the mail
  itself and the tag `unpacked:email`. All or nothing.
- **Paste HTML as Markdown** in the editor of Markdown files: a switch **Paste: Text | HTML**; with HTML, what is
  copied from a web page or a mail keeps its headings, lists, links and tables, as Markdown. The same conversion is
  `POST /.markdown` for scripts (HTML in, Markdown out; nothing stored).
- **A page shown large from its preview:** a click on a thumbnail on the folder page shows the page about as large as
  the window, with previous and next (keys, buttons, a swipe on the phone) through the pages of the document, and
  **Open the file**.
- **Recent commits and the changes of a file on the Git page:** the last 10 commits of the branch, those not pushed
  marked; a click on a changed file's name shows its lines removed and added (staged or not), or says why not (a
  binary file, too large, not UTF-8). The same as JSON: `GET /<name>/.git/log`, `GET /<name>/.git/diff/<path>`.

### Fixed

- Links in Markdown to other websites open in a new window; links within Mizoine stay in the same one.
- The editor's breadcrumbs showed every "/" twice.

### Security

- **Mail passwords stay out of the repositories:** each user's accounts are a file of their own in
  `mizoine.mail.accounts-dir`, which Mizoine never shows. Mail servers are reached over TLS only, with their
  certificate and name checked. The mailbox is opened read-only.
- **An unpacked mail loads nothing from the web:** its pictures from other websites (often tracking pixels) are left
  out of the `README.md`.
- **Paste HTML as Markdown** needs a login, but no CSRF token: it changes nothing, it only converts.
- **The changes of a file** on the Git page need Git access, as the Git status does. Who may not read the file
  itself sees the changes, but no link to the file.

### Upgrading from 1.0.0.charlie

- Nothing to migrate: your files and settings stay as they are.
- **Previews:** press **Update previews** on the folders with pictures or PDFs; they are made in the background. By
  default they go to `thumbnails/` next to where Mizoine starts, outside the repositories. You can delete it at any
  time.
- **Mail (optional):** put each user's accounts in `mail-accounts/<username>.yaml` (an example:
  `mail-accounts.example/alice.yaml`), never inside a repository. For Gmail, create an app password.
- **New settings, all optional:**
  - `mizoine.thumbnails.dir`: where the previews are kept. Default `thumbnails`.
  - `mizoine.mail.accounts-dir`: the folder of the users' mail accounts. Default `mail-accounts`.
  - `mizoine.mail.timeout`: how long Mizoine waits for a mail server. Default `20s`.

### Known limitations

- **Some things are kept in memory and end at a restart:** upload links, chat apps' OAuth logins, and "Remember
  me" without `mizoine.remember-me-key`.
- **The search index and the previews follow only Mizoine's own changes.** After a `git pull` or edits by hand,
  press **Update** on the search index page and **Update previews** on the folder.
- **No previews of WebP, HEIC and SVG pictures**; PDFs show their first 50 pages.
- **Mail accounts take an app password only;** OAuth for mail may come later. Agents have no mail tools yet.
- **Links are not updated after a move or rename.**
- **Git in the browser covers the everyday steps only.** Merges, conflicts and branches are handled on the
  server. A file in conflict shows its changes against the last commit, with Git's markers.

## 1.0.0.charlie (2026-12-02)

Mizoine now does in the browser what needed `curl` or an agent before. It also searches, keeps tags on folders,
and takes photos from the phone. The pages work on any width, from phone to wide screen.

### New

- **Search**, over one repository or all of them, with a search box on every page.
  - It finds files and folders by name, and text files by their content. A Markdown file's first heading counts
    as its title.
  - Queries take words, `"a phrase"`, `-leftout` and `prefix*`. When nothing has all the words, the results fall
    back to any of them, then to similar spellings.
  - It matches regardless of accents and of spellings like `ß`/`ss`, and finds word forms in the languages you
    choose.
  - Everyone finds only what they may read. Agents search with the MCP tool `search`.
- **The search index** is kept outside the repositories. Mizoine's own changes are added at once. After changes
  made by hand or by `git pull`, press **Update** on the search index page, which shows each index's state.
- **Tags on folders**, including statuses such as `status:open`. They are kept in a plain `.tags` file inside the
  folder, so they move with it and Git versions them.
  - Edit them on the folder page, in the `.tags` file, over HTTP (`?tags`) or by an agent (`set_tags`).
  - Search finds folders by tag (`#status:open`). The Tags page lists the tags in use.
- **Files in the browser:**
  - Upload any file, text or binary. An existing file is replaced only after you confirm.
  - New file, New folder, Rename, Move (a path, shown resolved while you type) and Delete. Folders are deleted
    only when empty.
  - Every question opens in a dialog that checks what you type. Nothing is ever overwritten.
- **Upload from the phone.**
  - **Upload from phone** on a folder page shows a temporary link with a QR code: scan it and take or choose
    photos.
  - An agent in a chat can make the same link (`create_upload_link`), for a photo the chat cannot pass on itself.
  - A link is valid for 15 minutes and at most 10 files. It only uploads, never reads or overwrites.
- **Inbox.** A folder named `inbox` directly below a repository's root collects new things.
  - The top bar shows how many items are waiting.
  - **From inbox** on any other folder page moves the items you tick into that folder, optionally into a new
    folder or under a new name.
- **Folder pages.** The folder's `README.md` shows as its description. Markdown notes and subfolders show as preview
  cards. Each file shows its size, when it last changed, and an icon of its kind.
- **Agents can read and write binary files** (pictures, PDFs) over MCP.
- **Remember me** on the login page keeps a browser logged in for 30 days.

### Changed

- **One frame on every page:** the logo, where you are, a menu of the repository's pages (Search, Tags, Git,
  Search index), and **Git** and **Inbox** with their counts.
- **The pages fit the screen.**
  - Toolbar buttons show their names where there is room, and only their icons where there is not.
  - Preview cards sit side by side: 1 column on the phone, then 2, 3 or 4 as the window widens.
  - On a touch screen, buttons are large enough to tap.
- **Each page has one toolbar** under its heading, with its main action first and highlighted. Messages appear in
  one place on the page.
- **Plainer words:** headings say what the page is. States read as words ("Up to date", "Git: 2 changes"). Times
  show in your own time zone.
- **The start page** lists the repositories as cards, with their Git and Inbox state, and a search over all of them.
- **Error pages** appear in the frame with a way back. They say "Not found, or no access" without naming anything
  you may not see.

### Security

- **The editor never creates a file:** it saves only over a file that exists.
- **The editor opens only text formats.** For any other file it offers the download instead. A file with a text
  name that does not hold text opens without Save, so a misnamed picture can never be overwritten.
- **Upload links act with the access of the user who made them.** That access is checked again when each file
  arrives. Treat a link like a key while it is valid.
- **A remembered login is never enough to connect a chat app** over OAuth. That still needs the password.

### Upgrading from 1.0.0.bravo

- Nothing to migrate: your files and settings stay as they are.
- **Build the search index once:** open **Search index** in the repository menu and press **Update**. By default
  the index goes to `search-index/` next to where Mizoine starts. You can delete it at any time and build it again.
- **New settings, all optional:**
  - `mizoine.remember-me-key`: set it so remembered logins survive a restart.
  - `mizoine.inbox-folder`: the inbox folder's name. Default `inbox`.
  - `mizoine.search.enabled`, `mizoine.search.index-dir`, `mizoine.search.languages`: search on or off, where its
    index is kept, and which languages' word forms it knows.
- **Upload links need `mizoine.public-url`**, the same setting OAuth uses.

### Known limitations

- **Some things are kept in memory and end at a restart:** upload links, chat apps' OAuth logins, and "Remember
  me" without `mizoine.remember-me-key`.
- **The search index follows only Mizoine's own changes.** After a `git pull` or edits by hand, press **Update**.
- **Links are not updated after a move or rename.**
- **Git in the browser covers the everyday steps only.** Merges, conflicts and branches are handled on the
  server.

## 1.0.0.bravo (2026-11-25)

Browsing and reading, the editor, Git in the browser, the file API, and MCP for AI agents with password or OAuth
login. See [docs/release-notes-1.0.0.md](docs/release-notes-1.0.0.md).

## 1.0.0.alpha (2026-11-18)

The first tagged version: the start page, folders and safe paths.
