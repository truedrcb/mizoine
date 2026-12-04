// f16: files and folders dropped onto a folder page (src/main/resources/ui/folder/drop.js), without a browser.
// Run: node --test src/test/js/   (also part of mvn verify)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { FolderActions } from '../../main/resources/ui/folder/folder.js';
import { readDropped, dropPlan, uploadDropped, asksFirst, MANY } from '../../main/resources/ui/folder/drop.js';

/** A fake fetch: answers with the given statuses in turn and records every request. */
function fakeFetch(...statuses) {
	const calls = [];
	const fetch = async (url, options = {}) => {
		calls.push({ method: options.method ?? 'GET', url, headers: options.headers ?? {} });
		const status = statuses.shift() ?? 500;
		return { status, ok: status >= 200 && status < 300, headers: new Headers() };
	};
	fetch.calls = calls;
	return fetch;
}

const actions = fetch => new FolderActions('/notes/projects/', fetch, () => 'token');

/** A dropped file as the browser gives it (FileSystemFileEntry): its File through a callback. */
const fileEntry = (name, size = 1) => ({ isFile: true, isDirectory: false, name,
	file: ok => ok({ name, size }) });
/** A dropped file that cannot be read (gone, or not allowed). */
const brokenEntry = name => ({ isFile: true, isDirectory: false, name,
	file: (ok, fail) => fail(new Error('NotFoundError')) });

// step 1: files

test('dropped files are read as they are', async () => {
	assert.deepEqual(await readDropped([fileEntry('a.pdf', 3), fileEntry('b.jpg', 5)]),
		[{ name: 'a.pdf', file: { name: 'a.pdf', size: 3 } }, { name: 'b.jpg', file: { name: 'b.jpg', size: 5 } }]);
});

test('a file that cannot be read is said so', async () => {
	assert.deepEqual(await readDropped([brokenEntry('gone.pdf')]), [{ name: 'gone.pdf', error: 'could not be read' }]);
});

test('the plan: each file into this folder; hidden ones left out, a name Mizoine does not allow refused', () => {
	const a = { name: 'a.pdf' };
	const plan = dropPlan([{ name: 'a.pdf', file: a }, { name: '.DS_Store', file: {} }, { name: '50%.txt', file: {} },
		{ name: 'gone.pdf', error: 'could not be read' }]);

	assert.deepEqual(plan, {
		top: ['a.pdf', '.DS_Store', '50%.txt', 'gone.pdf'],
		folders: [],
		files: [{ path: ['a.pdf'], file: a }],
		left: [{ name: '.DS_Store', reason: 'hidden: left out.' }, { name: '50%.txt', reason: 'A name cannot contain %.' },
			{ name: 'gone.pdf', reason: 'could not be read.' }],
	});
});

test('names are normalised to NFC, as every name typed or picked', () => {
	assert.deepEqual(dropPlan([{ name: 'Rück.pdf', file: {} }]).files[0].path, ['Rück.pdf']);
});

test('the files are uploaded one by one as Upload does: never over a file without asking', async () => {
	const fetch = fakeFetch(201, 412, 204);
	const asked = [];
	const plan = dropPlan([{ name: 'a.pdf', file: 'A' }, { name: 'b.pdf', file: 'B' }, { name: '.env', file: '' }]);

	const uploading = [];
	const done = await uploadDropped(actions(fetch), plan, async name => asked.push(name) > 0,
		(name, index, total) => uploading.push(`${index}/${total} ${name}`));

	assert.deepEqual(fetch.calls.map(call => `${call.method} ${call.url} ${call.headers['If-None-Match'] ?? ''}`), [
		'PUT /notes/projects/a.pdf *', 'PUT /notes/projects/b.pdf *', 'PUT /notes/projects/b.pdf ']);
	assert.deepEqual(asked, ['b.pdf']);
	assert.deepEqual(uploading, ['1/2 a.pdf', '2/2 b.pdf']);
	// something left out: the lines stay to be read, the page does not reload at once
	assert.deepEqual(done, { changed: true, complete: false, results: [
		{ name: 'a.pdf', result: { state: 'uploaded' } },
		{ name: 'b.pdf', result: { state: 'replaced' } },
		{ name: '.env', result: { state: 'refused', error: 'hidden: left out.' } },
	] });
});

test('nothing uploaded is no change: the page stays', async () => {
	const done = await uploadDropped(actions(fakeFetch(412)), dropPlan([{ name: 'a.pdf', file: 'A' }]), () => false);

	assert.deepEqual(done, { changed: false, complete: false, results: [{ name: 'a.pdf', result: { state: 'exists' } }] });
});

test('all uploaded is complete: the page shows the folder at once', async () => {
	const done = await uploadDropped(actions(fakeFetch(201)), dropPlan([{ name: 'a.pdf', file: 'A' }]), () => false);

	assert.deepEqual(done, { changed: true, complete: true, results: [{ name: 'a.pdf', result: { state: 'uploaded' } }] });
});

test('more than 100 files are asked about first', () => {
	const files = count => dropPlan(Array.from({ length: count }, (_, i) => ({ name: `f${i}.txt`, file: {} })));

	assert.equal(MANY, 100);
	assert.equal(asksFirst(files(100)), false);
	assert.equal(asksFirst(files(101)), true);
});

// step 2: folders

/**
 * A dropped folder as the browser gives it (FileSystemDirectoryEntry): its entries in batches, as Chrome gives at
 * most 100 at a time, until an empty batch.
 */
const folderEntry = (name, children, batch = 2) => ({ isFile: false, isDirectory: true, name,
	createReader: () => {
		let next = 0;
		return { readEntries: ok => {
			ok(children.slice(next, next + batch));
			next += batch;
		} };
	} });
const brokenFolder = name => ({ isFile: false, isDirectory: true, name,
	createReader: () => ({ readEntries: (ok, fail) => fail(new Error('NotReadableError')) }) });

test('a dropped folder is read with everything in it, all its batches', async () => {
	const dropped = await readDropped([folderEntry('trip', [fileEntry('1.jpg'), fileEntry('2.jpg'), fileEntry('3.jpg'),
		folderEntry('raw', [fileEntry('1.cr2')]), folderEntry('empty', [])])]);

	assert.deepEqual(dropped, [{ name: 'trip', folder: [
		{ name: '1.jpg', file: { name: '1.jpg', size: 1 } }, { name: '2.jpg', file: { name: '2.jpg', size: 1 } },
		{ name: '3.jpg', file: { name: '3.jpg', size: 1 } },
		{ name: 'raw', folder: [{ name: '1.cr2', file: { name: '1.cr2', size: 1 } }] },
		{ name: 'empty', folder: [] }] }]);
});

test('a folder that cannot be read is said so', async () => {
	assert.deepEqual(await readDropped([brokenFolder('locked')]), [{ name: 'locked', error: 'could not be read' }]);
});

test('the plan of a folder: its folders first, each before what is in it, then its files', () => {
	const plan = dropPlan([{ name: 'trip', folder: [{ name: '1.jpg', file: 'J' }, { name: 'raw', folder: [
		{ name: '1.cr2', file: 'R' }] }, { name: 'empty', folder: [] }] }, { name: 'note.md', file: 'N' }]);

	assert.deepEqual(plan, {
		top: ['trip', 'note.md'],
		folders: [['trip'], ['trip', 'raw'], ['trip', 'empty']],
		files: [{ path: ['trip', '1.jpg'], file: 'J' }, { path: ['trip', 'raw', '1.cr2'], file: 'R' },
			{ path: ['note.md'], file: 'N' }],
		left: [],
	});
});

test('a hidden folder is left out with all in it; a folder name Mizoine does not allow is refused with all in it', () => {
	const plan = dropPlan([{ name: 'code', folder: [{ name: '.git', folder: [{ name: 'HEAD', file: 'H' }] },
		{ name: '.DS_Store', file: 'D' }, { name: '50%', folder: [{ name: 'a.txt', file: 'A' }] },
		{ name: 'gone', error: 'could not be read' }, { name: 'main.java', file: 'M' }] }]);

	assert.deepEqual(plan.folders, [['code']]);
	assert.deepEqual(plan.files, [{ path: ['code', 'main.java'], file: 'M' }]);
	assert.deepEqual(plan.left, [{ name: 'code/.git/', reason: 'hidden: left out.' },
		{ name: 'code/.DS_Store', reason: 'hidden: left out.' }, { name: 'code/50%/', reason: 'A name cannot contain %.' },
		{ name: 'code/gone', reason: 'could not be read.' }]);
});

test('the folders are made first, by New folder\'s request; one that exists is used as it is', async () => {
	const fetch = fakeFetch(412, 201, 201, 201);
	const plan = dropPlan([{ name: 'trip', folder: [{ name: 'raw', folder: [{ name: '1.cr2', file: 'R' }] },
		{ name: 'a b.jpg', file: 'J' }] }]);

	const done = await uploadDropped(actions(fetch), plan, () => false);

	assert.deepEqual(fetch.calls.map(call => `${call.method} ${call.url} ${call.headers['If-None-Match']}`), [
		'PUT /notes/projects/trip/ *', 'PUT /notes/projects/trip/raw/ *',
		'PUT /notes/projects/trip/raw/1.cr2 *', 'PUT /notes/projects/trip/a%20b.jpg *']);
	assert.deepEqual(done, { changed: true, complete: true, results: [
		{ name: 'trip/raw/1.cr2', result: { state: 'uploaded' } },
		{ name: 'trip/a b.jpg', result: { state: 'uploaded' } },
	] });
});

test('the files of a folder that could not be made are not sent', async () => {
	const fetch = fakeFetch(404, 201);
	const plan = dropPlan([{ name: 'trip', folder: [{ name: 'raw', folder: [{ name: '1.cr2', file: 'R' }] }] },
		{ name: 'a.jpg', file: 'J' }]);

	const done = await uploadDropped(actions(fetch), plan, () => false);

	assert.deepEqual(fetch.calls.map(call => `${call.method} ${call.url}`), ['PUT /notes/projects/trip/',
		'PUT /notes/projects/a.jpg']);
	assert.deepEqual(done.results, [
		{ name: 'trip/', result: { state: 'not-found' } },
		{ name: 'trip/raw/1.cr2', result: { state: 'refused', error: 'Not uploaded: its folder could not be made.' } },
		{ name: 'a.jpg', result: { state: 'uploaded' } },
	]);
});

test('a folder of its own is reached by its URL below this one', () => {
	const fetch = fakeFetch();
	assert.equal(actions(fetch).within(['trip', 'a b']).fileUrl('c.jpg'), '/notes/projects/trip/a%20b/c.jpg');
	assert.equal(actions(fetch).within([]).fileUrl('c.jpg'), '/notes/projects/c.jpg');
});

test('an empty folder dropped is a change when it is made, none when it was there', async () => {
	const plan = dropPlan([{ name: 'empty', folder: [] }]);

	assert.deepEqual(await uploadDropped(actions(fakeFetch(201)), plan, () => false),
		{ changed: true, complete: true, results: [] });
	assert.deepEqual(await uploadDropped(actions(fakeFetch(412)), plan, () => false),
		{ changed: false, complete: true, results: [] });
});
