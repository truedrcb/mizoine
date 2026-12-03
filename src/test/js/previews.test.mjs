// Step 103: Update previews on the folder page (src/main/resources/ui/folder/folder.js), without a browser.
// Run: node --test src/test/js/   (also part of mvn verify)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { makePreviews, previewsSaid } from '../../main/resources/ui/folder/folder.js';

/** A fake fetch: answers with the given responses (status, headers, JSON body) in turn, records every request. */
function fakeFetch(...responses) {
	const calls = [];
	const fetch = async (url, options = {}) => {
		calls.push({ url, method: options.method ?? 'GET', headers: options.headers ?? {} });
		const next = responses.shift() ?? { status: 500 };
		if (next.throws) {
			throw new TypeError('Failed to fetch');
		}
		return {
			status: next.status, ok: next.status >= 200 && next.status < 300,
			headers: new Headers(next.headers ?? {}), json: async () => next.body,
		};
	};
	fetch.calls = calls;
	return fetch;
}

const job = (state, done, total, failed = []) => ({ id: 'j1', state, done, total, failed });
const JOB_URL = '/notes/.thumbnail-jobs/j1';

test('a job is started for the folder and followed until it is done, each state told', async () => {
	const fetch = fakeFetch(
		{ status: 202, headers: { Location: JOB_URL }, body: job('queued', 0, 3) },
		{ status: 200, body: job('running', 1, 3) },
		{ status: 200, body: job('done', 3, 3) });
	const told = [];
	const waits = [];

	const last = await makePreviews(fetch, '/notes/.thumbnails/photos/', async ms => waits.push(ms), state => told.push(state));

	assert.deepEqual(last, job('done', 3, 3));
	assert.deepEqual(told.map(state => state.state), ['queued', 'running', 'done']);
	assert.deepEqual(fetch.calls.map(call => `${call.method} ${call.url}`),
		['POST /notes/.thumbnails/photos/', `GET ${JOB_URL}`, `GET ${JOB_URL}`]);
	assert.equal(fetch.calls[0].headers['Content-Type'], 'application/json');
	assert.equal(fetch.calls[1].headers.Accept, 'application/json');
	// a pause before each question, not before the start
	assert.deepEqual(waits, [1000, 1000]);
});

test('a refused start is told once and nothing is followed', async () => {
	const fetch = fakeFetch({ status: 404 });
	const told = [];

	const last = await makePreviews(fetch, '/notes/.thumbnails/x/', async () => {}, state => told.push(state));

	assert.deepEqual(last, { state: 'error', status: 404 });
	assert.deepEqual(told, [last]);
	assert.equal(fetch.calls.length, 1);
});

test('a job that is gone (the server restarted) ends the following', async () => {
	const fetch = fakeFetch({ status: 202, headers: { Location: JOB_URL }, body: job('running', 0, 2) }, { status: 404 });

	assert.deepEqual(await makePreviews(fetch, '/notes/.thumbnails/x/', async () => {}, () => {}),
		{ state: 'error', status: 404 });
});

test('no answer from the server is an error without a status', async () => {
	const fetch = fakeFetch({ throws: true });

	assert.deepEqual(await makePreviews(fetch, '/notes/.thumbnails/x/', async () => {}, () => {}), { state: 'error', status: 0 });
});

test('what the notice says while it runs and when it ends', () => {
	assert.deepEqual(previewsSaid(job('queued', 0, 3)), { text: 'Previews: waiting for other jobs …', kind: '', over: false });
	assert.deepEqual(previewsSaid(job('running', 1, 3)), { text: 'Previews: 1 of 3 …', kind: '', over: false });
	assert.deepEqual(previewsSaid(job('done', 3, 3)), { text: 'Previews made.', kind: 'done', over: true });
	assert.deepEqual(previewsSaid(job('done', 3, 3, ['broken.png', 'scans/x.png'])),
		{ text: 'Previews made, none for: broken.png, scans/x.png.', kind: 'refused', over: true });
	assert.deepEqual(previewsSaid({ state: 'error', status: 404 }),
		{ text: 'Previews could not be made (404).', kind: 'refused', over: true });
	assert.deepEqual(previewsSaid({ state: 'error', status: 0 }),
		{ text: 'Previews could not be made (no answer from the server).', kind: 'refused', over: true });
});
