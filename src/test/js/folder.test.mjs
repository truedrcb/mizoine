// Steps 71–73: the folder page's logic (src/main/resources/ui/folder/folder.js), without a browser.
// Run: node --test src/test/js/   (also part of mvn verify)
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

import { checkName, checkNewFileName, checkFolderName, editorUrl, FolderActions, moveTarget, renameBy, uploadOne, reloads, withTag, withoutTag, qrPath, moveFromInbox, describe }
	from '../../main/resources/ui/folder/folder.js';

const FORMATS = JSON.parse(readFileSync(new URL('../../main/resources/ui/editor/text-formats.json', import.meta.url), 'utf8'));

/** A fake fetch: answers with the given responses in turn and records every request. */
function fakeFetch(...responses) {
	const calls = [];
	const fetch = async (url, options = {}) => {
		calls.push({ url, method: options.method ?? 'GET', headers: options.headers ?? {}, body: options.body });
		const next = responses.shift() ?? { status: 500 };
		return { status: next.status, ok: next.status >= 200 && next.status < 300, headers: new Headers(next.headers ?? {}) };
	};
	fetch.calls = calls;
	return fetch;
}

const actions = fetch => new FolderActions('/notes/projects/', fetch, () => 'token');

// names: as the server's rules (D3, D81), normalised to NFC first (D78)

test('a name is normalised to NFC', () => {
	// "ü" decomposed, as macOS may give it: u + combining diaeresis
	assert.deepEqual(checkName('Rückblick.md'), { name: 'Rückblick.md' });
});

for (const [input, error] of [['', 'Write a name.'], ['a/b.md', 'A name cannot contain / or \\.'],
	['a\\b.md', 'A name cannot contain / or \\.'], ['a\u0000b', 'A name cannot contain / or \\.'],
	['50%.md', 'A name cannot contain %.'], ['.env', 'A name cannot start with "." (hidden).'],
	['.Tags', 'A name cannot start with "." (hidden).'], ['..', 'A name cannot start with "." (hidden).']]) {
	test(`${JSON.stringify(input)} is refused: ${error}`, () => {
		assert.deepEqual(checkName(input), { error });
	});
}

test('the tags file and ordinary names are fine', () => {
	assert.deepEqual(checkName('.tags'), { name: '.tags' });
	assert.deepEqual(checkName('Plan 2026 (draft).md'), { name: 'Plan 2026 (draft).md' });
});

// step 71 (D76): a new file is a known text format (D73), so that the editor opens it

test('a new file must be of a known text format', () => {
	assert.deepEqual(checkNewFileName('plan.md', FORMATS), { name: 'plan.md' });
	assert.deepEqual(checkNewFileName('run.bat', FORMATS), { name: 'run.bat' });
	assert.deepEqual(checkNewFileName('photo.png', FORMATS),
		{ error: 'Not a text format: photo.png cannot be edited here. Upload it instead.' });
	assert.deepEqual(checkNewFileName('.env', FORMATS), { error: 'A name cannot start with "." (hidden).' });
});

test('the editor of a file is opened by its URL (D28)', () => {
	assert.equal(editorUrl('/notes/projects/a%20b.md'), '/ui/editor.html?file=%2Fnotes%2Fprojects%2Fa%2520b.md');
});

test('creating a file is one PUT of its URL that never overwrites', async () => {
	const fetch = fakeFetch({ status: 201 });

	assert.deepEqual(await actions(fetch).createFile('Rückblick 1.md'),
		{ state: 'created', url: '/notes/projects/R%C3%BCckblick%201.md' });
	const put = fetch.calls[0];
	assert.equal(put.url, '/notes/projects/R%C3%BCckblick%201.md');
	assert.equal(put.method, 'PUT');
	assert.equal(put.headers['If-None-Match'], '*');
	assert.equal(put.headers['If-Match'], undefined);
	assert.equal(put.headers['X-XSRF-TOKEN'], 'token');
	assert.equal(put.headers['X-Requested-With'], 'XMLHttpRequest');
	assert.equal(put.body, '');
});

for (const [status, state] of [[412, 'exists'], [401, 'login'], [403, 'login'], [404, 'not-found'],
	[409, 'conflict'], [500, 'error']]) {
	test(`creating answered with ${status} is ${state}`, async () => {
		assert.equal((await actions(fakeFetch({ status })).createFile('plan.md')).state, state);
	});
}

test('creating without an answer is an error with status 0', async () => {
	const failing = new FolderActions('/notes/', async () => { throw new TypeError('network'); }, () => null);
	assert.deepEqual(await failing.createFile('plan.md'), { state: 'error', status: 0 });
});

// step 72 (D77): upload, one PUT per file on its URL; never over an existing file without asking

test('an upload is a PUT of the file to its URL in this folder, only if nothing has that name', async () => {
	const fetch = fakeFetch({ status: 201 });
	const picture = new Uint8Array([0x89, 0x50, 0x4e, 0x47]);

	assert.deepEqual(await actions(fetch).upload('Foto 1.jpg', picture), { state: 'uploaded' });
	const put = fetch.calls[0];
	assert.equal(put.url, '/notes/projects/Foto%201.jpg');
	assert.equal(put.method, 'PUT');
	assert.equal(put.headers['If-None-Match'], '*');
	assert.equal(put.headers['X-XSRF-TOKEN'], 'token');
	assert.equal(put.body, picture);
});

test('replacing, after the user said yes, is a PUT without the create-only condition', async () => {
	const fetch = fakeFetch({ status: 204 });

	assert.deepEqual(await actions(fetch).upload('plan.md', 'new', true), { state: 'replaced' });
	assert.equal(fetch.calls[0].headers['If-None-Match'], undefined);
	assert.equal(fetch.calls[0].headers['If-Match'], undefined);
});

for (const [status, state] of [[412, 'exists'], [413, 'too-large'], [401, 'login'], [404, 'not-found'],
	[409, 'conflict'], [500, 'error']]) {
	test(`an upload answered with ${status} is ${state}`, async () => {
		assert.equal((await actions(fakeFetch({ status })).upload('a.pdf', 'x')).state, state);
	});
}

// step 73: rename (a move in the same folder, step 41) and delete (step 32)

test('rename is a move to the new name in the same folder, which never overwrites (D30)', async () => {
	const fetch = fakeFetch({ status: 201 });

	assert.deepEqual(await actions(fetch).rename('old name.md', '/notes/projects/neu%20%C3%BC.md'), { state: 'renamed' });
	const move = fetch.calls[0];
	assert.equal(move.url, '/notes/projects/old%20name.md');
	assert.equal(move.method, 'POST');
	assert.equal(move.headers.Destination, '/notes/projects/neu%20%C3%BC.md');
	assert.equal(move.headers['X-XSRF-TOKEN'], 'token');
});

for (const [status, state] of [[412, 'exists'], [404, 'not-found'], [409, 'conflict'], [403, 'login'], [500, 'error']]) {
	test(`a rename answered with ${status} is ${state}`, async () => {
		assert.equal((await actions(fakeFetch({ status })).rename('a.md', '/notes/projects/b.md')).state, state);
	});
}

test('delete is a DELETE of the file URL', async () => {
	const fetch = fakeFetch({ status: 204 });

	assert.deepEqual(await actions(fetch).remove('plan.md'), { state: 'deleted' });
	assert.equal(fetch.calls[0].url, '/notes/projects/plan.md');
	assert.equal(fetch.calls[0].method, 'DELETE');
	assert.equal(fetch.calls[0].headers['X-XSRF-TOKEN'], 'token');
});

for (const [status, state] of [[404, 'not-found'], [409, 'conflict'], [401, 'login'], [500, 'error']]) {
	test(`a delete answered with ${status} is ${state}`, async () => {
		assert.equal((await actions(fakeFetch({ status })).remove('a.md')).state, state);
	});
}

// the decisions of the page's dialogs, so that the page only shows them

// step 36d (D92): Rename takes a path too; shown resolved before it is sent; never out of the repository

const target = (current, typed, folder = false) => moveTarget('/notes/projects/', current, typed, folder);

test('a typed new name: cancelled or unchanged is nothing to do, else checked', () => {
	assert.deepEqual(target('plan.md', null), { skip: true });
	assert.deepEqual(target('plan.md', 'plan.md'), { skip: true });
	assert.deepEqual(target('plan.md', '50%.md'), { error: 'A name cannot contain %.' });
	assert.deepEqual(target('plan.md', 'Plan neu.md'),
		{ destination: '/notes/projects/Plan%20neu.md', label: 'notes/projects/Plan neu.md', moves: false });
	// the same name once normalised (D78): nothing to do either
	assert.deepEqual(target('R\u00fcck.md', 'Ru\u0308ck.md'), { skip: true });
});

test('a path moves: relative to the folder, or from the repository root with /', () => {
	assert.deepEqual(target('plan.md', 'archive/plan.md'),
		{ destination: '/notes/projects/archive/plan.md', label: 'notes/projects/archive/plan.md', moves: true });
	assert.deepEqual(target('plan.md', '../done/Plan ü.md'),
		{ destination: '/notes/done/Plan%20%C3%BC.md', label: 'notes/done/Plan ü.md', moves: true });
	assert.deepEqual(target('plan.md', '/archive/2026/plan.md'),
		{ destination: '/notes/archive/2026/plan.md', label: 'notes/archive/2026/plan.md', moves: true });
	assert.deepEqual(target('old/', '../done/old', true),
		{ destination: '/notes/done/old/', label: 'notes/done/old/', moves: true });
});

test('a path stays inside the repository and checks every name', () => {
	assert.deepEqual(target('plan.md', '../../other/plan.md'), { error: 'Not inside this repository.' });
	assert.deepEqual(target('plan.md', 'archive/.git/plan.md'), { error: 'A name cannot start with "." (hidden).' });
	assert.deepEqual(target('plan.md', 'archive/'), { error: 'Write a name.' });
	assert.deepEqual(target('old', '.tags', true), { error: 'A folder cannot be named .tags.' });
	// every step before the last is a folder: never .tags (D81), also on the way of a file
	assert.deepEqual(target('plan.md', '.tags/plan.md'), { error: 'A folder cannot be named .tags.' });
	// a file may be named .tags: it is the folder's tags file
	assert.deepEqual(target('plan.md', '.tags'),
		{ destination: '/notes/projects/.tags', label: 'notes/projects/.tags', moves: false });
});

test('the same name in the same folder is nothing to do, also deeper down', () => {
	assert.deepEqual(moveTarget('/notes/a/b/', 'plan.md', 'plan.md', false), { skip: true });
	assert.equal(moveTarget('/notes/a/b/', 'plan.md', 'b', false).moves, false);
});

test('one picked file: a refused name makes no request', async () => {
	const fetch = fakeFetch();
	assert.deepEqual(await uploadOne(actions(fetch), '.env', 'x', () => true),
		{ name: '.env', result: { state: 'refused', error: 'A name cannot start with "." (hidden).' } });
	assert.equal(fetch.calls.length, 0);
});

test('one picked file: an existing name is replaced only if the user says yes', async () => {
	const asked = [];
	const yes = name => { asked.push(name); return true; };
	const replacing = fakeFetch({ status: 412 }, { status: 204 });
	assert.deepEqual(await uploadOne(actions(replacing), 'Ru\u0308ck.pdf', 'x', yes),
		{ name: 'R\u00fcck.pdf', result: { state: 'replaced' } });
	assert.deepEqual(asked, ['R\u00fcck.pdf']);
	assert.equal(replacing.calls[1].headers['If-None-Match'], undefined);

	const keeping = fakeFetch({ status: 412 });
	assert.deepEqual(await uploadOne(actions(keeping), 'a.pdf', 'x', () => false),
		{ name: 'a.pdf', result: { state: 'exists' } });
	assert.equal(keeping.calls.length, 1);
});

test('the listing reloads after a change only', () => {
	for (const state of ['uploaded', 'replaced', 'renamed', 'deleted']) {
		assert.equal(reloads({ state }), true, state);
	}
	for (const state of ['exists', 'refused', 'error', 'login', 'too-large']) {
		assert.equal(reloads({ state }), false, state);
	}
});

// step 36c: folders in the browser

test('a folder name: as a file name, and never .tags (D81)', () => {
	assert.deepEqual(checkFolderName('Projekte 2026'), { name: 'Projekte 2026' });
	assert.deepEqual(checkFolderName('.tags'), { error: 'A folder cannot be named .tags.' });
	assert.deepEqual(checkFolderName('a/b'), { error: 'A name cannot contain / or \\.' });
});

test('New folder is one PUT of its URL with a slash, create-only', async () => {
	const fetch = fakeFetch({ status: 201 });

	assert.deepEqual(await actions(fetch).createFolder('neu ü'), { state: 'created', url: '/notes/projects/neu%20%C3%BC/' });
	assert.equal(fetch.calls[0].method, 'PUT');
	assert.equal(fetch.calls[0].url, '/notes/projects/neu%20%C3%BC/');
	assert.equal(fetch.calls[0].headers['If-None-Match'], '*');
	assert.equal(fetch.calls[0].headers['X-XSRF-TOKEN'], 'token');
});

for (const [status, state] of [[412, 'exists'], [409, 'conflict'], [404, 'not-found'], [500, 'error']]) {
	test(`New folder answered with ${status} is ${state}`, async () => {
		assert.equal((await actions(fakeFetch({ status })).createFolder('x')).state, state);
	});
}

test('a folder is renamed and deleted by its URL with a slash; one with content is not deleted', async () => {
	const fetch = fakeFetch({ status: 201 }, { status: 409 }, { status: 204 });

	assert.equal((await actions(fetch).rename('old', '/notes/projects/new/', true)).state, 'renamed');
	assert.equal(fetch.calls[0].url, '/notes/projects/old/');
	assert.equal(fetch.calls[0].headers.Destination, '/notes/projects/new/');
	assert.equal((await actions(fetch).remove('full', true)).state, 'not-empty');
	assert.equal(fetch.calls[1].url, '/notes/projects/full/');
	assert.equal((await actions(fetch).remove('empty', true)).state, 'deleted');
});

test('Rename from the typed text: refused, nothing to do, or a move only after the user said yes', async () => {
	const ask = answer => label => { ask.asked = label; return answer; };
	assert.deepEqual(await renameBy(actions(fakeFetch()), '/notes/projects/', 'plan.md', '50%.md', false, ask(true)),
		{ state: 'refused', error: 'A name cannot contain %.' });
	assert.equal(await renameBy(actions(fakeFetch()), '/notes/projects/', 'plan.md', null, false, ask(true)), null);

	const declined = fakeFetch();
	assert.equal(await renameBy(actions(declined), '/notes/projects/', 'plan.md', '../plan.md', false, ask(false)), null);
	assert.equal(ask.asked, 'notes/plan.md');
	assert.equal(declined.calls.length, 0);

	const renamed = fakeFetch({ status: 201 }, { status: 201 });
	assert.deepEqual(await renameBy(actions(renamed), '/notes/projects/', 'plan.md', 'neu.md', false, ask(false)),
		{ state: 'renamed' });
	assert.deepEqual(await renameBy(actions(renamed), '/notes/projects/', 'old', '../old', true, ask(true)),
		{ state: 'renamed' });
	assert.equal(renamed.calls[1].headers.Destination, '/notes/old/');
});

// step 36f (D94): the folder's tags on its page, changed through ?tags (checked by the server), with the version

test('the tags are read with their version and saved with it', async () => {
	const fetch = fakeFetch({ status: 200, headers: { ETag: '"v1"' } }, { status: 200, headers: { ETag: '"v2"' } });
	fetch.bodies = [{ tags: ['project', 'status:open'] }, { tags: ['project', 'status:done'] }];
	const folder = actions(jsonFetch(fetch));

	assert.deepEqual(await folder.loadTags(), { state: 'loaded', tags: ['project', 'status:open'], version: '"v1"' });
	assert.equal(fetch.calls[0].url, '/notes/projects/?tags');
	assert.deepEqual(await folder.saveTags(['project', 'status:done'], '"v1"'),
		{ state: 'saved', tags: ['project', 'status:done'], version: '"v2"' });
	const put = fetch.calls[1];
	assert.equal(put.url, '/notes/projects/?tags');
	assert.equal(put.method, 'PUT');
	assert.equal(put.headers['If-Match'], '"v1"');
	assert.equal(put.headers['Content-Type'], 'application/json');
	assert.equal(put.body, '["project","status:done"]');
});

test('saving tags: changed meanwhile, refused by the server with its reason, or the first tags', async () => {
	const changed = fakeFetch({ status: 412 });
	assert.deepEqual(await actions(jsonFetch(changed)).saveTags(['a'], '"old"'), { state: 'changed' });

	const refused = fakeFetch({ status: 400 });
	refused.bodies = [{ message: 'Not a tag: "two words" (letters, digits, -, _, / and one : only).' }];
	assert.deepEqual(await actions(jsonFetch(refused)).saveTags(['two words'], null),
		{ state: 'refused', error: 'Not a tag: "two words" (letters, digits, -, _, / and one : only).' });

	const first = fakeFetch({ status: 200, headers: { ETag: '"v1"' } });
	first.bodies = [{ tags: ['a'] }];
	await actions(jsonFetch(first)).saveTags(['a'], null);
	assert.equal(first.calls[0].headers['If-Match'], undefined);
});

test('a tag is added or removed in the list; the server decides the rest (one value per key)', () => {
	assert.deepEqual(withTag(['project'], ' #status:open '), ['project', 'status:open']);
	assert.deepEqual(withTag(['project'], 'Project'), ['project']);
	assert.deepEqual(withTag(['project'], ''), ['project']);
	assert.deepEqual(withoutTag(['project', 'status:open'], 'project'), ['status:open']);
});

test('nothing new keeps the very same list, so the page saves nothing (the version others know stays)', () => {
	const tags = ['project'];
	assert.equal(withTag(tags, ''), tags);
	assert.equal(withTag(tags, '#PROJECT'), tags);
	assert.notEqual(withTag(tags, 'status:open'), tags);
});

test('the tags in use come from the repository, none without search', async () => {
	const fetch = fakeFetch({ status: 200 }, { status: 503 });
	fetch.bodies = [{ tags: [{ tag: 'project', count: 2 }, { tag: 'status:open', count: 1 }] }];
	assert.deepEqual(await actions(jsonFetch(fetch)).tagsInUse(), ['project', 'status:open']);
	assert.equal(fetch.calls[0].url, '/notes/.tags/');
	assert.deepEqual(await actions(jsonFetch(fetch)).tagsInUse(), []);
});

/** The fake fetch, answering JSON bodies in turn (fetch.bodies). */
function jsonFetch(fetch) {
	const wrapped = async (url, options) => {
		const response = await fetch(url, options);
		const body = (fetch.bodies ?? []).shift();
		return { ...response, headers: response.headers, json: async () => body };
	};
	wrapped.calls = fetch.calls;
	return wrapped;
}

// step 36g (D95): "Upload from phone": an upload link (step 77) for this folder, shown as a QR code

test('an upload link for this folder is one POST, as JSON with the CSRF header', async () => {
	const fetch = fakeFetch({ status: 201 });
	fetch.bodies = [{ url: 'https://mizoine.example.org/.upload/abc/', expires: '2026-11-30T10:15:00Z' }];

	assert.deepEqual(await actions(jsonFetch(fetch)).createUploadLink(),
		{ state: 'created', url: 'https://mizoine.example.org/.upload/abc/', expires: '2026-11-30T10:15:00Z' });
	const post = fetch.calls[0];
	assert.equal(post.method, 'POST');
	assert.equal(post.url, '/notes/projects/?upload-link');
	assert.equal(post.headers['Content-Type'], 'application/json');
	assert.equal(post.headers['X-XSRF-TOKEN'], 'token');
	assert.equal(post.body, '{}');
});

for (const [status, state] of [[409, 'no-public-url'], [429, 'too-many'], [404, 'not-found'], [500, 'error']]) {
	test(`an upload link answered with ${status} is ${state}`, async () => {
		const fetch = fakeFetch({ status });
		fetch.bodies = [{ message: 'why' }];
		assert.equal((await actions(jsonFetch(fetch)).createUploadLink()).state, state);
	});
}

test('the QR code of a link: one SVG path of its dark modules, with a quiet zone', async () => {
	const { qrcode } = await import('../../main/resources/ui/vendor/qrcode.mjs');
	const code = qrcode(0, 'M');
	code.addData('https://mizoine.example.org/.upload/k3J9abcdefghijklmnopqrstuvwxyz0123456789ABC/');
	code.make();

	const { size, path } = qrPath(code);
	assert.equal(size, code.getModuleCount() + 8);
	assert.match(path, /^(M\d+ \d+h1v1h-1z)+$/);
	assert.equal(path.split('M').length - 1,
		[...Array(code.getModuleCount()).keys()].flatMap(r => [...Array(code.getModuleCount()).keys()]
			.filter(c => code.isDark(r, c))).length);
});

// step 80 (D105–D107): "Move here from inbox": the inbox's items, then one move each into this folder

const inbox = fetch => new FolderActions('/notes/inbox/', fetch, () => 'token');

test('the inbox lists its subfolders and files with their details, never its own tags file', async () => {
	const fetch = fakeFetch({ status: 200 });
	fetch.bodies = [{ folders: ['letter'], files: ['.tags', 'IMG 1.jpg'], details: {
		letter: { modified: '2026-11-30T10:00:00Z', kind: 'folder' },
		'IMG 1.jpg': { size: 2048, modified: '2026-11-30T10:05:00Z', kind: 'picture' },
	} }];

	assert.deepEqual(await inbox(jsonFetch(fetch)).list(), { state: 'loaded', items: [
		{ name: 'letter', folder: true, modified: '2026-11-30T10:00:00Z', kind: 'folder' },
		{ name: 'IMG 1.jpg', folder: false, size: 2048, modified: '2026-11-30T10:05:00Z', kind: 'picture' },
	] });
	assert.equal(fetch.calls[0].url, '/notes/inbox/');
	assert.equal(fetch.calls[0].headers.Accept, 'application/json');
});

test('an inbox that is gone or not allowed is said so', async () => {
	assert.deepEqual(await inbox(fakeFetch({ status: 404 })).list(), { state: 'not-found' });
});

test('an item is described by its kind, size and last change', () => {
	assert.match(describe({ kind: 'picture', size: 2048, modified: '2026-11-30T10:05:00Z' }),
		/^picture · 2 KB · 2026-11-30 \d\d:\d\d$/);
	assert.match(describe({ kind: 'folder', modified: '2026-11-30T10:05:00Z' }), /^folder · 2026-11-30 \d\d:\d\d$/);
	assert.equal(describe({}), '');
});

test('sizes read as on the folder page (36e): bytes, KB, MB with one decimal', () => {
	assert.equal(describe({ size: 0 }), '0 B');
	assert.equal(describe({ size: 1023 }), '1023 B');
	assert.equal(describe({ size: 1024 }), '1 KB');
	assert.equal(describe({ size: 1024 * 1024 - 1 }), '1024 KB');
	assert.equal(describe({ size: 1024 * 1024 }), '1.0 MB');
	assert.equal(describe({ kind: 'picture', size: 5 * 1024 * 1024 + 300 * 1024 }), 'picture · 5.3 MB');
});

test('the selected items: one move each from the inbox into this folder, never overwriting', async () => {
	const fetch = fakeFetch({ status: 201 }, { status: 412 }, { status: 201 });
	const items = [{ name: 'IMG 1.jpg', folder: false }, { name: 'plan.md', folder: false }, { name: 'letter', folder: true }];

	assert.deepEqual(await moveFromInbox(inbox(fetch), actions(fetch), '/notes/projects/', items, '', null), {
		state: 'moved', url: '/notes/projects/', results: [
			{ name: 'IMG 1.jpg', result: { state: 'renamed' } },
			{ name: 'plan.md', result: { state: 'exists' } },
			{ name: 'letter', result: { state: 'renamed' } },
		] });
	assert.deepEqual(fetch.calls.map(call => [call.method, call.url, call.headers.Destination]), [
		['POST', '/notes/inbox/IMG%201.jpg', '/notes/projects/IMG%201.jpg'],
		['POST', '/notes/inbox/plan.md', '/notes/projects/plan.md'],
		['POST', '/notes/inbox/letter/', '/notes/projects/letter/'],
	]);
});

test('into a new folder here: it is created first, then the items go into it', async () => {
	const fetch = fakeFetch({ status: 201 }, { status: 201 }, { status: 201 });
	const items = [{ name: 'IMG 1.jpg', folder: false }, { name: 'IMG 2.jpg', folder: false }];

	const moved = await moveFromInbox(inbox(fetch), actions(fetch), '/notes/projects/', items, ' Receipt ü ', null);

	assert.equal(moved.state, 'moved');
	assert.equal(moved.url, '/notes/projects/Receipt%20%C3%BC/');
	assert.deepEqual(fetch.calls.map(call => [call.method, call.url, call.headers.Destination]), [
		['PUT', '/notes/projects/Receipt%20%C3%BC/', undefined],
		['POST', '/notes/inbox/IMG%201.jpg', '/notes/projects/Receipt%20%C3%BC/IMG%201.jpg'],
		['POST', '/notes/inbox/IMG%202.jpg', '/notes/projects/Receipt%20%C3%BC/IMG%202.jpg'],
	]);
	assert.equal(fetch.calls[0].headers['If-None-Match'], '*');
});

test('a new folder whose name exists, or a refused name, moves nothing', async () => {
	const items = [{ name: 'IMG 1.jpg', folder: false }];
	const exists = fakeFetch({ status: 412 });
	assert.deepEqual(await moveFromInbox(inbox(exists), actions(exists), '/notes/projects/', items, 'receipt', null),
		{ state: 'refused', error: 'A folder or file named receipt exists here already: nothing moved.' });
	assert.equal(exists.calls.length, 1);

	const refused = fakeFetch();
	assert.deepEqual(await moveFromInbox(inbox(refused), actions(refused), '/notes/projects/', items, '.tags', null),
		{ state: 'refused', error: 'A folder cannot be named .tags.' });
	const gone = fakeFetch({ status: 404 });
	assert.deepEqual(await moveFromInbox(inbox(gone), actions(gone), '/notes/projects/', items, 'receipt', null),
		{ state: 'not-found' });
	assert.equal(refused.calls.length, 0);
});

test('nothing selected is said, and nothing is sent', async () => {
	const fetch = fakeFetch();
	assert.deepEqual(await moveFromInbox(inbox(fetch), actions(fetch), '/notes/projects/', [], '', null),
		{ state: 'refused', error: 'Select what to move here.' });
	assert.equal(fetch.calls.length, 0);
});

test('one item can get a new name on the way (D107); the name is checked first', async () => {
	const fetch = fakeFetch({ status: 201 }, { status: 201 });
	const photo = [{ name: 'IMG 1.jpg', folder: false }];
	const moved = await moveFromInbox(inbox(fetch), actions(fetch), '/notes/projects/', photo, '', 'Rechnung ü.jpg');
	assert.deepEqual(moved.results, [{ name: 'Rechnung ü.jpg', result: { state: 'renamed' } }]);
	assert.equal(fetch.calls[0].headers.Destination, '/notes/projects/Rechnung%20%C3%BC.jpg');

	const letter = [{ name: 'letter', folder: true }];
	await moveFromInbox(inbox(fetch), actions(fetch), '/notes/projects/', letter, '', 'Brief');
	assert.equal(fetch.calls[1].headers.Destination, '/notes/projects/Brief/');

	const refused = fakeFetch();
	assert.deepEqual(await moveFromInbox(inbox(refused), actions(refused), '/notes/projects/', photo, '', 'a/b.jpg'),
		{ state: 'refused', error: 'A name cannot contain / or \\.' });
	assert.deepEqual(await moveFromInbox(inbox(refused), actions(refused), '/notes/projects/', letter, '', '.tags'),
		{ state: 'refused', error: 'A folder cannot be named .tags.' });
	assert.equal(refused.calls.length, 0);
});

test('a new name is only for one item; with several, each keeps its name', async () => {
	const fetch = fakeFetch({ status: 201 }, { status: 201 });
	const items = [{ name: 'a.jpg', folder: false }, { name: 'b.jpg', folder: false }];
	const moved = await moveFromInbox(inbox(fetch), actions(fetch), '/notes/projects/', items, '', 'ignored.jpg');
	assert.deepEqual(moved.results.map(moved => moved.name), ['a.jpg', 'b.jpg']);
});

test('an empty new name keeps the item\'s name', async () => {
	const fetch = fakeFetch({ status: 201 });
	const moved = await moveFromInbox(inbox(fetch), actions(fetch), '/notes/projects/',
		[{ name: 'a.jpg', folder: false }], '', '  ');
	assert.deepEqual(moved.results, [{ name: 'a.jpg', result: { state: 'renamed' } }]);
});
