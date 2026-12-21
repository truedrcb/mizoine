// f24 step 2 (D3): the "Select all" box of a list (src/main/resources/ui/select-all.js), without a browser.
// Run: node --test src/test/js/   (also part of mvn verify)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { showSelected } from '../../main/resources/ui/select-all.js';

const shown = (selected, listed) => {
	const box = { checked: true, indeterminate: true };
	showSelected(box, selected, listed);
	return box;
};

test('all selected: checked', () => {
	assert.deepEqual(shown(3, 3), { checked: true, indeterminate: false });
});

test('some selected: neither checked nor empty, but mixed', () => {
	assert.deepEqual(shown(1, 3), { checked: false, indeterminate: true });
	assert.deepEqual(shown(2, 3), { checked: false, indeterminate: true });
});

test('none selected, or nothing listed: empty', () => {
	assert.deepEqual(shown(0, 3), { checked: false, indeterminate: false });
	assert.deepEqual(shown(0, 0), { checked: false, indeterminate: false });
});
