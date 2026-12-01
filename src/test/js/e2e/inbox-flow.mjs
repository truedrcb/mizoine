// End-to-end flow of "Move here from inbox" (step 80) against a running server (started by InboxEndToEndTest): the
// real folder.js, real HTTP, a browser's session with the CSRF cookie the folder page gives. Not a node --test file.
//
// Usage: node inbox-flow.mjs <base URL> <user> <password> <folder URL>
// Prints one line per step, then "done".
import { csrfToken } from '../../../main/resources/ui/editor/editor.js';
import { FolderActions, moveFromInbox } from '../../../main/resources/ui/folder/folder.js';
import { browser } from './browser.mjs';

const [base, user, password, folder] = process.argv.slice(2);
const session = browser(base);

console.log(`login ${await session.login(user, password)}`);
// the folder page names the inbox, as the browser's script finds it
const page = await (await session.fetch(folder, { headers: { Accept: 'text/html' } })).text();
const inboxUrl = /<section id="from-inbox" hidden data-inbox="([^"]+)">/.exec(page)[1];
console.log(`inbox ${inboxUrl} ${/class="inbox"[^>]*>(?:<i [^>]*><\/i>)? ?([^<]+)</.exec(page)[1]}`);
const csrf = () => csrfToken(session.cookies());
const here = new FolderActions(folder, session.fetch, csrf);
const inbox = new FolderActions(inboxUrl, session.fetch, csrf);

const listed = await inbox.list();
console.log(`list ${listed.items.map(item => item.name).join(', ')}`);
const photos = listed.items.filter(item => item.name.endsWith('.jpg'));
const receipt = await moveFromInbox(inbox, here, folder, photos, 'Receipt', null);
console.log(`receipt ${receipt.url} ${receipt.results.map(moved => moved.result.state).join(', ')}`);
const notes = listed.items.filter(item => item.name.endsWith('.md'));
const note = await moveFromInbox(inbox, here, folder, notes, '', null);
console.log(`note ${note.results.map(moved => `${moved.name} ${moved.result.state}`).join(', ')}`);
console.log('done');
