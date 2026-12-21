// f15 step 112, f25: the mail page (src/main/resources/ui/mail/mail.js), without a browser.
// Run: node --test src/test/js/   (also part of mvn verify)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { listUrl, readList, importMail, line, listSaid, failedSaid, resultSaid, errorSaid, backToInbox, Progress, placed }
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

// f25 step 3: the list in steps

const bytes = text => new TextEncoder().encode(text);

/** A fake fetch whose answer comes in the given chunks (bytes); an Error among them breaks it off. */
function streaming(chunks, calls = []) {
	return async (url, options) => {
		calls.push({ url, options });
		return { ok: true, status: 200, body: new ReadableStream({
			pull(controller) {
				const next = chunks.shift();
				if (next === undefined) {
					controller.close();
				} else if (next instanceof Error) {
					controller.error(next);
				} else {
					controller.enqueue(next);
				}
			},
		}) };
	};
}

async function read(fetch, signal) {
	const steps = [];
	const answer = await readList(fetch, '/notes/.mail', 'holiday', step => steps.push(step), signal);
	return { steps, answer };
}

test('the list is read in steps, wherever the network cuts them, also inside a letter', async () => {
	const calls = [];
	const whole = bytes('{"step":"started","accounts":["home"]}\n{"step":"read","account":"home","mails":[{"subject":"Grüße"}]}\n'
		+ '{"step":"done","account":"home"}\n');
	const inTheLetter = whole.indexOf(0xc3) + 1;
	const { signal } = new AbortController();
	const { steps, answer } = await read(streaming([whole.slice(0, 5), whole.slice(5, inTheLetter), whole.slice(inTheLetter)],
		calls), signal);

	assert.deepEqual(steps, [{ step: 'started', accounts: ['home'] },
		{ step: 'read', account: 'home', mails: [{ subject: 'Grüße' }] }, { step: 'done', account: 'home' }]);
	assert.deepEqual(answer, { state: 'ended' });
	assert.deepEqual(calls, [{ url: '/notes/.mail?q=holiday',
		options: { headers: { 'X-Requested-With': 'XMLHttpRequest', Accept: 'application/x-ndjson' }, signal } }]);
});

test('a list that breaks off keeps the steps that arrived; half a step is none', async () => {
	const { steps, answer } = await read(streaming([bytes('{"step":"started","accounts":["home"]}\n{"step":"re'),
		new TypeError('network error')]));

	assert.equal(steps.length, 1);
	assert.deepEqual(answer, { state: 'broken' });
	assert.deepEqual((await read(streaming([bytes('{"step":"started","accounts":["home"]}\n{"st')]))).answer, { state: 'ended' });
});

test('a list stopped by a new search is no error', async () => {
	const stopped = new AbortController();
	stopped.abort();

	assert.deepEqual((await read(streaming([new Error('aborted')]), stopped.signal)).answer, { state: 'stopped' });
	assert.deepEqual((await read(fakeFetch({ throws: true }), stopped.signal)).answer, { state: 'stopped' });
});

test('a list that could not be had says why', async () => {
	assert.deepEqual((await read(fakeFetch({ status: 401 }))).answer, { state: 'login', status: 401 });
	assert.deepEqual((await read(fakeFetch({ status: 404 }))).answer, { state: 'not-found', status: 404 });
	assert.deepEqual((await read(fakeFetch({ status: 502 }))).answer, { state: 'error', status: 502 });
	assert.deepEqual((await read(fakeFetch({ throws: true }))).answer, { state: 'error', status: 0 });
});

const mail = (id, day, account = 'home') => ({ ...MAIL, account, id, date: `2026-11-${day}T09:15:00Z` });
const none = () => false;

test('each account says what it is doing', () => {
	const progress = new Progress();
	const said = step => {
		progress.take(step, none);
		return progress.said();
	};
	assert.deepEqual(said({ step: 'started', accounts: ['home', 'work'] }), ['home: connecting …', 'work: connecting …']);
	assert.deepEqual(said({ step: 'opened', account: 'home', mails: 312 }), ['home: searching 312 mails …', 'work: connecting …']);
	assert.deepEqual(said({ step: 'matched', account: 'home', total: 120 })[0], 'home: 0 of 50 mails read');
	assert.deepEqual(said({ step: 'read', account: 'home', mails: [mail('1', 30), mail('2', 29)] })[0], 'home: 2 of 50 mails read');
	assert.deepEqual(said({ step: 'read', account: 'home', mails: [mail('3', 28)] })[0], 'home: 3 of 50 mails read');
	assert.deepEqual(said({ step: 'done', account: 'home' })[0], 'home: done');
	assert.deepEqual(said({ step: 'opened', account: 'work', mails: 1 })[1], 'work: searching 1 mail …');
	assert.deepEqual(said({ step: 'matched', account: 'work', total: 1 })[1], 'work: 0 of 1 mail read');
	assert.equal(progress.complete(), false);
	assert.deepEqual(said({ step: 'failed', account: 'work', reason: 'the server cannot be reached' })[1],
		'work: the server cannot be reached');
	assert.equal(progress.complete(), true);
	assert.deepEqual(progress.failed(), [{ account: 'work', reason: 'the server cannot be reached' }]);
	assert.equal(progress.total(), 121);
	assert.equal(new Progress().complete(), false);
});

test('the mails of all accounts are one list, newest first, as they come', () => {
	const progress = new Progress();
	progress.take({ step: 'started', accounts: ['home', 'work'] }, none);
	progress.take({ step: 'read', account: 'home', mails: [mail('2', 28), mail('1', 26)] }, none);
	progress.take({ step: 'read', account: 'work', mails: [mail('9', 29, 'work'), mail('8', 27, 'work')] }, none);

	assert.deepEqual(progress.mails.map(({ id }) => id), ['9', '2', '8', '1']);
});

test('at most fifty: the oldest drop out, but never one that is ticked', () => {
	const at = (id, minute) => ({ ...MAIL, id: String(id), date: new Date(Date.UTC(2026, 10, 30, 9, minute)).toISOString() });
	const progress = new Progress();
	progress.take({ step: 'started', accounts: ['home', 'work'] }, none);
	progress.take({ step: 'read', account: 'home', mails: Array.from({ length: 50 }, (_, i) => at(i, 49 - i)) }, none);
	progress.take({ step: 'read', account: 'work', mails: [at('new', 59), at('older', 0)] }, ({ id }) => id === '49');

	assert.equal(progress.mails.length, 50);
	assert.equal(progress.mails[0].id, 'new');
	assert.deepEqual(progress.mails.slice(-2).map(({ id }) => id), ['47', '49']);
	// all fifty ticked: even the newest goes, as it is not
	const full = new Progress();
	full.take({ step: 'started', accounts: ['home'] }, none);
	full.take({ step: 'read', account: 'home', mails: Array.from({ length: 50 }, (_, i) => at(i, 49 - i)) }, none);
	full.take({ step: 'read', account: 'home', mails: [at('newest', 59)] }, ({ id }) => id !== 'newest');
	assert.deepEqual([full.mails.length, full.mails[0].id], [50, '0']);
});

test('new lines are put in place, those already there are not moved', () => {
	assert.deepEqual(placed(['b', 'd', 'x'], ['a', 'b', 'c', 'd']),
		{ gone: ['x'], added: [{ line: 'a', before: 'b' }, { line: 'c', before: 'd' }] });
	assert.deepEqual(placed([], ['a', 'b']), { gone: [], added: [{ line: 'a', before: null }, { line: 'b', before: null }] });
	assert.deepEqual(placed(['a'], ['a', 'b', 'c']),
		{ gone: [], added: [{ line: 'b', before: null }, { line: 'c', before: null }] });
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

test('a list that broke off says that mails may be missing', () => {
	assert.equal(errorSaid({ state: 'broken' }), 'The connection broke off: some mails may be missing. Search again.');
});

test('all imported: back to the inbox at once; otherwise the results stay to be read', () => {
	const imported = { result: 'imported' };
	const exists = { result: 'exists' };
	assert.equal(backToInbox([imported, imported]), true);
	assert.equal(backToInbox([imported]), true);
	assert.equal(backToInbox([imported, exists]), false);
	assert.equal(backToInbox([exists]), false);
	assert.equal(backToInbox([]), false);
});
