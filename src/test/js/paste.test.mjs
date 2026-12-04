// f18 step 3: pasting HTML as Markdown in the editor (src/main/resources/ui/editor/paste.js), without a browser.
// Run: node --test src/test/js/   (also part of mvn verify)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { offersHtmlPaste, pasteMode, keepPasteMode, PASTE_SETTING, pasteOf, toMarkdown, pasted }
	from '../../main/resources/ui/editor/paste.js';

/** localStorage as the browser has it; `broken` throws as a browser with storage switched off does. */
function storage(values = {}, broken = false) {
	return {
		getItem: key => { if (broken) throw new Error('off'); return values[key] ?? null; },
		setItem: (key, value) => { if (broken) throw new Error('off'); values[key] = value; },
		values,
	};
}

/** A clipboard (DataTransfer) holding these types. */
const clipboard = types => ({ getData: type => types[type] ?? '' });

test('the switch only in the editor of Markdown files', () => {
	assert.equal(offersHtmlPaste('markdown'), true);
	for (const other of ['text', 'yaml', 'html', 'json']) {
		assert.equal(offersHtmlPaste(other), false, other);
	}
});

test('D4: Text until HTML is chosen, the choice kept in the browser', () => {
	const kept = storage();
	assert.equal(pasteMode(kept), 'text');

	keepPasteMode(kept, 'html');
	assert.equal(kept.values[PASTE_SETTING], 'html');
	assert.equal(pasteMode(kept), 'html');

	keepPasteMode(kept, 'text');
	assert.equal(pasteMode(kept), 'text');
	assert.equal(pasteMode(storage({ [PASTE_SETTING]: 'something else' })), 'text');
});

test('without storage in the browser the switch still works, starting at Text', () => {
	const off = storage({}, true);
	assert.equal(pasteMode(off), 'text');
	assert.doesNotThrow(() => keepPasteMode(off, 'html'));
});

test('only HTML mode with HTML in the clipboard converts', () => {
	const copied = clipboard({ 'text/html': '<b>Hi</b>', 'text/plain': 'Hi' });

	assert.deepEqual(pasteOf('html', copied), { kind: 'html', html: '<b>Hi</b>', text: 'Hi' });
	assert.deepEqual(pasteOf('text', copied), { kind: 'text' });
	assert.deepEqual(pasteOf('html', clipboard({ 'text/plain': 'Hi' })), { kind: 'no-html' });
	assert.deepEqual(pasteOf('html', clipboard({ 'text/html': ' \n', 'text/plain': 'Hi' })), { kind: 'no-html' });
	assert.deepEqual(pasteOf('html', null), { kind: 'no-html' });
});

test('the request: the HTML to /.markdown, the Markdown back', async () => {
	const requests = [];
	const fetch = async (url, options) => {
		requests.push({ url, options });
		return { ok: true, status: 200, text: async () => '# Hi\n' };
	};

	assert.deepEqual(await toMarkdown(fetch, '<h1>Hi</h1>'), { state: 'converted', markdown: '# Hi\n' });
	assert.equal(requests.length, 1);
	assert.equal(requests[0].url, '/.markdown');
	assert.equal(requests[0].options.method, 'POST');
	assert.equal(requests[0].options.body, '<h1>Hi</h1>');
	assert.equal(requests[0].options.headers['Content-Type'], 'text/html;charset=UTF-8');
	assert.equal(requests[0].options.headers['X-Requested-With'], 'XMLHttpRequest');
});

test('a refused conversion says why', async () => {
	const answering = status => async () => ({ ok: false, status, text: async () => '' });

	assert.deepEqual(await toMarkdown(answering(401), '<p>x</p>'), { state: 'login', status: 401 });
	assert.deepEqual(await toMarkdown(answering(413), '<p>x</p>'), { state: 'too-large', status: 413 });
	assert.deepEqual(await toMarkdown(answering(500), '<p>x</p>'), { state: 'error', status: 500 });
	assert.deepEqual(await toMarkdown(async () => { throw new TypeError('offline'); }, '<p>x</p>'),
		{ state: 'error', status: 0 });
});

test('what is inserted: the Markdown without its last line break, else the text and the reason', () => {
	assert.deepEqual(pasted({ state: 'converted', markdown: 'A **bold** word\n' }, 'A bold word'),
		{ insert: 'A **bold** word', message: 'Pasted as Markdown.' });
	assert.deepEqual(pasted({ state: 'converted', markdown: '# Hi\n\n- one\n\n' }, ''),
		{ insert: '# Hi\n\n- one', message: 'Pasted as Markdown.' });

	assert.deepEqual(pasted({ state: 'login', status: 401 }, 'Hi'),
		{ insert: 'Hi', message: 'Not logged in: pasted as text.' });
	assert.deepEqual(pasted({ state: 'too-large', status: 413 }, 'Hi'),
		{ insert: 'Hi', message: 'Too large to convert: pasted as text.' });
	assert.deepEqual(pasted({ state: 'error', status: 500 }, 'Hi'),
		{ insert: 'Hi', message: 'Not converted (500): pasted as text.' });
	assert.deepEqual(pasted({ state: 'error', status: 0 }, 'Hi'),
		{ insert: 'Hi', message: 'Not converted (no answer from the server): pasted as text.' });
	assert.deepEqual(pasted({ state: 'no-html' }, 'Hi'),
		{ insert: null, message: 'No HTML in the clipboard: pasted as text.' });
});
