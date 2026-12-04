// f21 step 3: a page shown large from its preview, the decisions (src/main/resources/ui/folder/folder.js) without a
// browser. Run: node --test src/test/js/   (also part of mvn verify)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { opensLightbox, lightboxPages, steppedPage, pageSaid, lightboxKey, swiped, NO_LARGE_VIEW }
	from '../../main/resources/ui/folder/folder.js';

const click = (more = {}) => ({ button: 0, ctrlKey: false, metaKey: false, shiftKey: false, altKey: false, ...more });

test('only a plain click opens the lightbox; with a key held or another button the link opens the file', () => {
	assert.equal(opensLightbox(click()), true);
	for (const held of [{ ctrlKey: true }, { metaKey: true }, { shiftKey: true }, { altKey: true }, { button: 1 }]) {
		assert.equal(opensLightbox(click(held)), false, JSON.stringify(held));
	}
});

test('the pages of one document: from its thumbnails, those with a large image', () => {
	const link = (href, src, large, alt) => ({ href, image: large === undefined ? { src, alt, dataset: {} }
		: { src, alt, dataset: { large } } });

	assert.deepEqual(lightboxPages([
		link('https://m/notes/letter.pdf#page=1', '/t/1', '/t/1?size=large', 'letter.pdf, page 1'),
		link('https://m/notes/letter.pdf#page=2', '/t/2', '/t/2?size=large', 'letter.pdf, page 2'),
		link('https://m/notes/other', '/t/x', undefined, 'x'),
	]), [
		{ file: 'https://m/notes/letter.pdf#page=1', small: '/t/1', large: '/t/1?size=large', alt: 'letter.pdf, page 1' },
		{ file: 'https://m/notes/letter.pdf#page=2', small: '/t/2', large: '/t/2?size=large', alt: 'letter.pdf, page 2' },
	]);
});

test('previous and next stop at the ends', () => {
	assert.equal(steppedPage(0, 3, 1), 1);
	assert.equal(steppedPage(2, 3, 1), 2);
	assert.equal(steppedPage(1, 3, -1), 0);
	assert.equal(steppedPage(0, 3, -1), 0);
	assert.equal(steppedPage(0, 1, 1), 0);
});

test('where it is: the page of how many, and what is missing', () => {
	assert.equal(pageSaid(2, 12, false), 'Page 3 of 12');
	assert.equal(pageSaid(0, 1, false), '');
	assert.equal(pageSaid(0, 2, true), `Page 1 of 2 · ${NO_LARGE_VIEW}`);
	assert.equal(pageSaid(0, 1, true), NO_LARGE_VIEW);
	assert.equal(NO_LARGE_VIEW, 'No large view yet: Update previews makes it.');
});

test('the arrow keys go back and on; other keys do nothing here (Esc closes the dialog itself)', () => {
	assert.equal(lightboxKey('ArrowLeft'), -1);
	assert.equal(lightboxKey('ArrowRight'), 1);
	for (const key of ['Escape', 'Enter', ' ', 'a', 'ArrowUp']) {
		assert.equal(lightboxKey(key), 0, key);
	}
});

test('a swipe to the left goes on, to the right back; a short or mostly upright move is no swipe', () => {
	assert.equal(swiped({ x: 300, y: 100 }, { x: 100, y: 120 }), 1);
	assert.equal(swiped({ x: 100, y: 100 }, { x: 300, y: 80 }), -1);
	assert.equal(swiped({ x: 100, y: 100 }, { x: 130, y: 100 }), 0);
	assert.equal(swiped({ x: 100, y: 100 }, { x: 200, y: 300 }), 0);
	assert.equal(swiped({ x: 100, y: 100 }, { x: 200, y: 200 }), 0, 'as far down as across: no swipe');
	assert.equal(swiped({ x: 100, y: 100 }, { x: 150, y: 100 }), 0);
	assert.equal(swiped({ x: 100, y: 100 }, { x: 151, y: 100 }), -1);
});
