// f15 step 112: the Mail dialog on the inbox page (src/main/resources/ui/mail/mail.js), without a browser.
// Run: node --test src/test/js/   (also part of mvn verify)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { listUrl, listMail, importMail, line, listSaid, failedSaid, resultSaid, errorSaid, afterImport }
	from '../../main/resources/ui/mail/mail.js';

/** A fake fetch: answers with the given responses (status, JSON body) in turn, records every request. */
function fakeFetch(...responses) {
	const calls = [];
	const fetch = async (url, options = {}) => {
		calls.push({ url, method: options.method ?? 'GET', headers: options.headers ?? {}, body: options.body });
		const next = responses.shift() ?? { status: 500 };
		if (next.throws) {
			throw new TypeError('Failed to fetch');
		}
		return { status: next.status, ok: next.status >= 200 && next.status < 300, json: async () => next.body };
	};
	fetch.calls = calls;
	return fetch;
}

const MAIL = { account: 'home', id: '7-42', date: '2026-11-30T09:15:00Z', from: 'Carol <carol@example.com>',
	subject: 'Holiday photos', size: 2048 };

test('the list is asked for with the words, trimmed; without words the newest', () => {
	assert.equal(listUrl('/notes/.mail', ''), '/notes/.mail');
	assert.equal(listUrl('/notes/.mail', '   '), '/notes/.mail');
	assert.equal(listUrl('/notes/.mail', ' invoice  café&x '), '/notes/.mail?q=invoice%20%20caf%C3%A9%26x');
});

test('the list as the server gives it', async () => {
	const listed = { mails: [MAIL], total: 1, failed: [] };
	const fetch = fakeFetch({ status: 200, body: listed });

	assert.deepEqual(await listMail(fetch, '/notes/.mail', 'holiday'), { state: 'listed', ...listed });
	assert.deepEqual(fetch.calls, [{ url: '/notes/.mail?q=holiday', method: 'GET',
		headers: { Accept: 'application/json' }, body: undefined }]);
});

test('a list that could not be had says why', async () => {
	assert.deepEqual(await listMail(fakeFetch({ status: 401 }), '/notes/.mail', ''), { state: 'login', status: 401 });
	assert.deepEqual(await listMail(fakeFetch({ status: 404 }), '/notes/.mail', ''), { state: 'not-found', status: 404 });
	assert.deepEqual(await listMail(fakeFetch({ status: 502 }), '/notes/.mail', ''), { state: 'error', status: 502 });
	assert.deepEqual(await listMail(fakeFetch({ throws: true }), '/notes/.mail', ''), { state: 'error', status: 0 });
});

test('only the account and the id of each chosen mail are sent, as JSON', async () => {
	const results = [{ account: 'home', id: '7-42', result: 'imported', name: 'n.eml', url: '/notes/inbox/n.eml' }];
	const fetch = fakeFetch({ status: 200, body: { mails: results } });

	assert.deepEqual(await importMail(fetch, '/notes/.mail', [MAIL]), { state: 'imported', results });
	assert.deepEqual(fetch.calls, [{ url: '/notes/.mail/import', method: 'POST',
		headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
		body: '{"mails":[{"account":"home","id":"7-42"}]}' }]);
	assert.deepEqual(await importMail(fakeFetch({ status: 404 }), '/notes/.mail', [MAIL]), { state: 'not-found', status: 404 });
});

test('a line: when (in the given time zone), from whom, the subject, and its account and size', () => {
	assert.deepEqual(line(MAIL, 'Europe/Berlin'), { when: '2026-11-30 10:15', from: 'Carol <carol@example.com>',
		subject: 'Holiday photos', details: 'home · 2 KB' });
	assert.deepEqual(line({ ...MAIL, from: '', subject: '' }, 'UTC'), { when: '2026-11-30 09:15', from: '(no sender)',
		subject: '(no subject)', details: 'home · 2 KB' });
});

test('what the list says: how many, and whether there are more than shown', () => {
	assert.equal(listSaid({ mails: [], total: 0 }), 'No mails found.');
	assert.equal(listSaid({ mails: [MAIL], total: 1 }), '1 mail.');
	assert.equal(listSaid({ mails: [MAIL, MAIL], total: 2 }), '2 mails.');
	assert.equal(listSaid({ mails: [MAIL, MAIL], total: 120 }), 'The newest 2 of 120 mails: search to find others.');
});

test('the accounts that could not be searched, each with its reason', () => {
	assert.equal(failedSaid([]), '');
	assert.equal(failedSaid([{ account: 'work', reason: 'the login was refused' },
		{ account: 'old', reason: 'the server cannot be reached' }]),
	'Not searched: work (the login was refused); old (the server cannot be reached).');
});

test('what each mail\'s line says after the import', () => {
	assert.deepEqual(resultSaid({ result: 'imported', name: 'n.eml', url: '/notes/inbox/n.eml' }),
		{ text: 'Imported as n.eml.', kind: 'done' });
	assert.deepEqual(resultSaid({ result: 'exists', name: 'n.eml' }),
		{ text: 'n.eml is in the inbox already: skipped.', kind: 'refused' });
	assert.deepEqual(resultSaid({ result: 'too-large' }), { text: 'Too large to import.', kind: 'refused' });
	assert.deepEqual(resultSaid({ result: 'failed', reason: 'the login was refused' }),
		{ text: 'Not imported: the login was refused.', kind: 'refused' });
});

test('a request that failed as a whole says why', () => {
	assert.equal(errorSaid({ state: 'login', status: 401 }), 'Not logged in: reload the page and log in.');
	assert.equal(errorSaid({ state: 'not-found', status: 404 }), 'Mail is not available here (any more): reload the page.');
	assert.equal(errorSaid({ state: 'error', status: 500 }), 'Error (500).');
	assert.equal(errorSaid({ state: 'error', status: 0 }), 'Error (no answer from the server).');
});

test('all imported: the page shows the inbox at once; some: the results stay, and closing shows it', () => {
	const imported = { result: 'imported' };
	const exists = { result: 'exists' };
	assert.deepEqual(afterImport([imported, imported]), { now: true, onClose: true });
	assert.deepEqual(afterImport([imported, exists]), { now: false, onClose: true });
	assert.deepEqual(afterImport([exists]), { now: false, onClose: false });
});
