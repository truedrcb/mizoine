// The folder page after a change (step 93): loaded anew at the changed item, which is marked.
import { itemAsked } from './folder.js';

/** Step 93: after a change the page reloads at the changed item (its name as fragment), when it is still here. */
export function reloadAt(name) {
	window.location.hash = name ? encodeURIComponent(name) : '';
	window.location.reload();
}

/** Step 93: the item the page was reloaded at, scrolled to and briefly marked. */
export function showChanged() {
	const name = itemAsked(window.location.hash);
	const item = [...document.querySelectorAll('[data-file], [data-folder]')]
		.find(element => (element.dataset.file ?? element.dataset.folder) === name);
	if (name && item) {
		item.classList.add('changed');
		item.scrollIntoView({ block: 'center' });
	}
}
