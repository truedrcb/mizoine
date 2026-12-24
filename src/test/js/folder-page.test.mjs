// The folder page's modules (src/main/resources/ui/folder/page.js and what it imports) fit together: a name one of them
// imports and another does not export would leave the page without any action.
import { test } from 'node:test';
import assert from 'node:assert/strict';

test('the modules of the folder page load, and do nothing on a page without its forms', async () => {
	const asked = [];
	const nothing = name => {
		asked.push(name);
		return null;
	};
	globalThis.document = { getElementById: nothing, querySelector: nothing };
	try {
		await import('../../main/resources/ui/folder/page.js');
	} finally {
		delete globalThis.document;
	}
	assert.deepEqual(asked, ['p.notice', 'new-file']);
});
